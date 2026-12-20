// SPDX-License-Identifier: GPL-3.0-or-later
use std::cell::RefCell;
include!("../generated/react.rs");

#[path = "tempo.rs"]
mod tempo;

// Both Android inputs supply unsigned mono windows on a 16 ms grid.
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
    rises: VecDeque<f32>,
}

impl Analyzer {
    fn new(n: usize, rate: u32) -> Self {
        let window = (0..n).map(|i| {
            0.5 - 0.5 * (std::f32::consts::TAU * i as f32 / n as f32).cos()
        }).collect();
        Self {
            rate, window, real: vec![0.; n], imag: vec![0.; n], previous: vec![0.; n/2],
            level: 0., last_sound: -10., last_frame: None, tracker: tempo::Tempo::default(),
            rises: VecDeque::with_capacity(64),
        }
    }

    // Bass transients count most. Subtract a broadband noise floor so that
    // loud high hats and changing background levels do not dominate the grid.
    fn attack(&mut self, rms: f32, sense: u8) -> Option<(f64, f32)> {
        let b = self.bands().map(f32::sqrt);
        let bass = (b[0] + 0.75 * b[1] - 0.09 * rms).max(0.);
        let mid = 0.23 * b[2] + 0.12 * b[3];
        let high = 0.05 * (b[4] + b[5]);
        let rise = (bass + mid + high) / self.level;
        let n = self.rises.len().max(1) as f32;
        let mean = self.rises.iter().sum::<f32>() / n;
        let variance = self.rises.iter().map(|x| (x - mean).powi(2)).sum::<f32>() / n;
        let threshold = mean + (3.25 - 0.18 * sense as f32) * variance.sqrt().max(0.007);
        if self.rises.len() == 64 { self.rises.pop_front(); }
        self.rises.push_back(rise);
        if self.rises.len() < 2 { return None; }
        if rms < 0.004 || rise < threshold.max(0.03) { return None; }
        let contrast = (rise / threshold.max(0.03)).min(4.);
        let weight = (rise * 2. + 0.14 * contrast).clamp(0.15, 1.);
        let loudness = (rms / 0.24).min(1.).sqrt();
        let strength = (0.20 + 0.85 * weight) * (0.35 + 0.85 * loudness)
            * (0.80 + 0.035 * sense as f32);
        Some((weight as f64, strength.clamp(0.12, 1.4)))
    }

    fn push(&mut self, wave: &[u8], tick: u64, sense: u8, offset: i32, beat: &mut [f32; 2]) -> i32 {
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
        } else if t - self.last_sound > 0.55 {
            if t - self.last_sound > 1.28 && !self.rises.is_empty() {
                self.tracker = tempo::Tempo::default();
                self.previous.fill(0.);
                self.rises.clear();
                self.level = 0.;
            }
            return 0;
        }
        self.level = rms.max(self.level * 0.985).max(0.004);
        let onset = self.attack(rms, sense);
        self.tracker.push(t, onset, offset, beat)
    }
}

thread_local! {
    static INPUT: RefCell<Option<Analyzer>> = const { RefCell::new(None) };
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn analyze_music(wave: *const u8, n: usize, rate: u32, tick: u64,
                                       sense: i32, offset: i32, result: *mut f32) -> i32 {
    let samples = unsafe { std::slice::from_raw_parts(wave, n) };
    let beat = unsafe { &mut *result.cast::<[f32; 2]>() };
    INPUT.with(|slot| {
        let mut slot = slot.borrow_mut();
        let a = slot.get_or_insert_with(|| Analyzer::new(n, rate));
        if a.rate != rate || a.real.len() != n {
            *a = Analyzer::new(n, rate);
        }
        let status = a.push(samples, tick, ((sense.clamp(0, 100) + 5) / 10) as u8, offset, beat);
        unsafe { *result.add(2) = a.tracker.confidence(); }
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
            let status = a.push(&wave, tick, 6, 0, &mut beat);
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
                let status = a.push(&wave, tick, 6, [80, -80][idx], &mut beat);
                if tick == 1000 { assert_eq!(status, -1); }
                if tick >= 1300 && beat[0] > 0. { pulses[idx].push(tick as f64 * HOP); }
            }
        }
        assert!(pulses[0].len() >= 5 && pulses[1].len() >= 5);
        let delay = (pulses[1][0] - pulses[0][0]).rem_euclid(0.5);
        assert!((delay - 0.16).abs() < 0.045, "observed {delay} seconds");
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
                let status = a.push(&wave, tick, 6, 0, &mut beat);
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
