// SPDX-License-Identifier: GPL-3.0-or-later
use std::cell::RefCell;
include!("../generated/react.rs");

#[path = "tempo.rs"]
mod tempo;
#[path = "beatnet.rs"]
mod beatnet;

#[path = "loudness.rs"]
mod loudness;

// Spectral analysis receives overlapping mono windows on a 16 ms grid.
const HOP: f64 = 0.016;
struct Analyzer {
    rate: u32,
    real: Vec<f32>,
    imag: Vec<f32>,
    previous: Vec<f32>,
    window: Vec<f32>,
    level: f32,
    last_sound: f64,
    last_frame: Option<u64>,
    tracker: tempo::Tempo,
    dynamics: loudness::Meter,
    rises: VecDeque<(f32, f32)>,
    bass_history: VecDeque<f32>,
}

impl Analyzer {
    fn new(n: usize, rate: u32) -> Self {
        let window = (0..n).map(|i| {
            0.5 - 0.5 * (std::f32::consts::TAU * i as f32 / n as f32).cos()
        }).collect();
        Self {
            rate, window, real: vec![0.; n], imag: vec![0.; n], previous: vec![0.; n/2],
            level: 0., last_sound: -10., last_frame: None, tracker: tempo::Tempo::default(),
            dynamics: loudness::Meter::new(),
            rises: VecDeque::with_capacity(64), bass_history: VecDeque::with_capacity(8),
        }
    }

    // Bass transients count most. Subtract a broadband noise floor so that
    // loud high hats and changing background levels do not dominate the grid.
    fn attack(&mut self, rms: f32, sense: u8, suppression: i32) -> Option<(f64, f32)> {
        let b = self.bands().map(f32::sqrt);
        let bass = (b[0] + 0.75 * b[1] - 0.09 * rms).max(0.);
        let mid = 0.23 * b[2] + 0.12 * b[3];
        let high = 0.05 * (b[4] + b[5]);
        // A quiet kick under loud broadband sound can rise over several
        // frames. Compare bass magnitude with its preceding 128 ms instead
        // of requiring the entire transient to land inside one 16 ms hop.
        let bin_hz = self.rate as f32 / self.real.len() as f32;
        let low = (30. / bin_hz).ceil() as usize;
        let end = (125. / bin_hz).ceil() as usize;
        let magnitude = self.previous[low..end].iter().sum::<f32>();
        let noise = 0.045 * rms * (end - low) as f32 / 2.
            * (1024. / self.real.len() as f32).sqrt();
        let energy = (magnitude - noise).max(0.) / self.level;
        let baseline = self.bass_history.iter().sum::<f32>()
            / self.bass_history.len().max(1) as f32;
        let kick = (energy - baseline).max(0.);
        if self.bass_history.len() == 8 { self.bass_history.pop_front(); }
        self.bass_history.push_back(energy);
        // Reweight the previous second too, so moving the slider does not
        // masquerade as an onset. At 50% the original band weights apply.
        let mix = (100 - suppression.clamp(0, 100)) as f32 / 50.;
        let bands = (bass / self.level, (mid + high) / self.level);
        let combine = |&(low, upper): &(f32, f32)| low + mix * upper;
        let rise = combine(&bands);
        let n = self.rises.len().max(1) as f32;
        let mean = self.rises.iter().map(combine).sum::<f32>() / n;
        let variance = self.rises.iter().map(combine).map(|x| (x - mean).powi(2)).sum::<f32>() / n;
        let threshold = mean + (3.25 - 0.18 * sense as f32) * variance.sqrt().max(0.007);
        if self.rises.len() == 64 { self.rises.pop_front(); }
        self.rises.push_back(bands);
        if self.rises.len() < 2 { return None; }
        let low_attack = kick > 0.058 - 0.003 * sense as f32 && rise > 0.005;
        if rms < 0.004 || (!low_attack && rise < threshold.max(0.03)) { return None; }
        let rise = rise.max(kick);
        let contrast = (rise / threshold.max(0.03)).min(4.);
        let weight = (rise * 2. + 0.14 * contrast).clamp(0.15, 1.);
        let loudness = (rms / 0.24).min(1.).sqrt();
        let strength = (0.20 + 0.85 * weight) * (0.35 + 0.85 * loudness)
            * (0.80 + 0.035 * sense as f32);
        Some((weight as f64, strength.clamp(0.12, 1.4)))
    }

    fn push(&mut self, wave: &[u8], tick: u64, sense: u8, suppression: i32, offset: i32, beat: &mut [f32; 2]) -> i32 {
        *beat = [0.; 2];
        let t = tick as f64 * HOP;
        if let Some(last) = self.last_frame {
            if tick <= last || tick - last > 12 {
                *self = Self::new(wave.len(), self.rate);
            }
        }
        self.last_frame = Some(tick);
        let n = wave.len();
        let mean = wave.iter().map(|&x| x as f32).sum::<f32>() / n as f32;
        let mut energy = 0.;
        for (i, &x) in wave.iter().enumerate() {
            let v = (x as f32 - mean) / 128.;
            self.real[i] = v * self.window[i];
            energy += v * v;
        }
        let rms = (energy / n as f32).sqrt();
        let quiet = rms < 0.004;
        if !quiet {
            self.last_sound = t;
        } else if t - self.last_sound > self.tracker.silence_limit() {
            if t - self.last_sound > 1.28 && !self.rises.is_empty() {
                self.tracker = tempo::Tempo::default();
                self.dynamics = loudness::Meter::new();
                self.previous.fill(0.);
                self.rises.clear();
                self.bass_history.clear();
                self.level = 0.;
            }
            return 0;
        }
        self.level = rms.max(self.level * 0.985).max(0.004);
        let onset = self.attack(rms, sense, suppression);
        if self.rate == 48000 && n >= 768 {
            self.dynamics.push(wave[n-768..].iter().map(|&v| (v as f32 - 128.) / 128.), onset.is_some());
        }
        self.tracker.push(t, onset, offset, beat)
    }
}

thread_local! {
    static INPUT: RefCell<Option<Analyzer>> = const { RefCell::new(None) };
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn analyze_music(wave: *const u8, n: usize, rate: u32, tick: u64,
                                       sense: i32, suppression: i32, offset: i32, result: *mut f32) -> i32 {
    let samples = unsafe { std::slice::from_raw_parts(wave, n) };
    let beat = unsafe { &mut *result.cast::<[f32; 2]>() };
    INPUT.with(|slot| {
        let mut slot = slot.borrow_mut();
        let a = slot.get_or_insert_with(|| Analyzer::new(n, rate));
        if a.rate != rate || a.real.len() != n {
            *a = Analyzer::new(n, rate);
        }
        let status = a.push(samples, tick, ((sense.clamp(0, 100) + 5) / 10) as u8, suppression, offset, beat);
        unsafe {
            *result.add(2) = a.tracker.confidence();
            *result.add(3) = a.dynamics.gain;
        }
        status
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn attacks_before_tempo_lock_but_no_repeats_on_steady_sound() {
        let mut a = Analyzer::new(1024, 48000);
        let mut wave = [128u8; 1024];
        for tick in 0..90 {
            if tick == 0 || tick == 20 {
                for (i, x) in wave.iter_mut().enumerate() {
                    *x = (128. + (if tick == 0 { 8. } else { 96. }) * (i as f32 * 0.012).sin()) as u8;
                }
            }
            let mut beat = [0.; 2];
            let status = a.push(&wave, tick, 6, 50, 0, &mut beat);
            if tick == 20 { assert_eq!(status, -1); }
            assert_eq!(beat[0] > 0., tick == 20);
        }
    }

    #[test]
    fn offset_and_resume_after_a_gap() {
        let mut early = Analyzer::new(1024, 48000);
        let mut late = Analyzer::new(1024, 48000);
        let mut wave = [128u8; 1024];
        let mut pulses = [Vec::new(), Vec::new()];
        for tick in (0..500).chain(1000..1500) {
            for (i, x) in wave.iter_mut().enumerate() {
                let phase = (tick as f64 * HOP + i as f64 / 48000.) % 0.5;
                let tone = (-24. * phase).exp() * (std::f64::consts::TAU * 65. * phase).sin();
                *x = (128. + 100. * tone).round() as u8;
            }
            for (idx, a) in [&mut early, &mut late].into_iter().enumerate() {
                let mut beat = [0.; 2];
                let status = a.push(&wave, tick, 6, 50, [80, -80][idx], &mut beat);
                if tick == 1000 { assert_eq!(status, -1); }
                if tick >= 1300 && beat[0] > 0. { pulses[idx].push(tick as f64 * HOP); }
            }
        }
        assert!(pulses[0].len() >= 5 && pulses[1].len() >= 5);
        let delay = (pulses[1][0] - pulses[0][0]).rem_euclid(0.5);
        assert!((delay - 0.16).abs() < 0.045, "observed {delay} seconds");
    }

    #[test]
    fn spectrum_suppression_filters_upper_bands_but_keeps_bass() {
        let hit = |bin: usize, suppression| {
            let mut a = Analyzer::new(2048, 48000);
            a.level = 0.2;
            a.rises.resize(64, (0., 0.));
            for (i, sample) in a.real.iter_mut().enumerate() {
                *sample = 0.2 * (std::f32::consts::TAU * (i * bin) as f32 / 2048.).sin();
            }
            a.attack(0.14, 6, suppression)
        };
        assert!(hit(3, 100).is_some());
        assert!(hit(32, 100).is_none());
        assert!(hit(32, 50).is_some());
        assert!(hit(32, 0).unwrap().0 > hit(32, 50).unwrap().0);
    }

    #[test]
    fn loud_kicks_have_more_motion_than_quiet_kicks() {
        let mut a = Analyzer::new(1024, 48000);
        let mut wave = [128u8; 1024];
        let mut sums = [0.; 2];
        let mut counts = [0; 2];
        for tick in 0..1000 {
            let idx = tick / 500;
            for (i, x) in wave.iter_mut().enumerate() {
                let phase = (tick as f64 * HOP + i as f64 / 48000.) % 0.5;
                let tone = (-28. * phase).exp() * (std::f64::consts::TAU * 65. * phase).sin();
                *x = (128. + [15., 110.][idx] * tone).round() as u8;
            }
            let mut beat = [0.; 2];
            let status = a.push(&wave, tick as u64, 6, 50, 0, &mut beat);
            if tick % 500 >= 250 && beat[0] > 0. {
                assert!((status - 120).abs() <= 2);
                sums[idx] += beat[0];
                counts[idx] += 1;
            }
        }
        assert!(counts.iter().all(|&n| n >= 6));
        assert!(sums[1] / counts[1] as f32 > 1.2 * sums[0] / counts[0] as f32);
    }

    #[test]
    fn visualizer_kicks_and_silence() {
        for (rate, bpm) in [(44100, 100.), (48000, 120.)] {
            let mut a = Analyzer::new(1024, rate);
            let mut wave = [128u8; 1024];
            let mut beats = 0;
            for tick in 0..750 {
                let t = tick as f64 * HOP;
                for (i, x) in wave.iter_mut().enumerate() {
                    let time = t + i as f64 / rate as f64;
                    let phase = time % (60. / bpm);
                    let tone = (-24. * phase).exp() * (std::f64::consts::TAU * 65. * phase).sin();
                    *x = if t < 10. { (128. + 100. * tone).round() as u8 } else { 128 };
                }
                let mut beat = [0.; 2];
                let status = a.push(&wave, tick, 6, 50, 0, &mut beat);
                if t > 11. { assert_eq!(status, 0); assert_eq!(beat[0], 0.); }
                if beat[0] > 0. && t > 5. && t < 10. {
                    assert!((status as f64 - bpm).abs() < 4., "expected {bpm}, got {status}");
                    beats += 1;
                }
            }
            assert!(beats >= 6, "only {beats} beats at {bpm}");
        }
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn reset_analyzer() {
    INPUT.with(|slot| *slot.borrow_mut() = None);
    beatnet::reset();
}
