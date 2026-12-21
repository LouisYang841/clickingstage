// SPDX-License-Identifier: GPL-3.0-or-later
// Causal adaptation of the BeatsLoudness / SingleBeatLoudness peak-energy
// method. See models/README.md for the mapping to animation gain.
use super::fft;

const RATE: usize = 48000;
const SAMPLES_PER_MS: usize = RATE / 1000;
const HISTORY: usize = (80 + 180) * SAMPLES_PER_MS;

#[derive(Clone, Copy)]
struct Settings {
    duration: usize,
    search: usize,
    bass: f32,
}

thread_local! {
    static SETTINGS: std::cell::Cell<Settings> = const { std::cell::Cell::new(Settings {
        duration: 50 * SAMPLES_PER_MS, search: 100 * SAMPLES_PER_MS, bass: 1.,
    }) };
}

// The Java capture worker owns both this configuration and the detectors.
#[unsafe(no_mangle)]
pub extern "C" fn set_dynamics(duration_ms: i32, search_ms: i32, bass: i32) {
    SETTINGS.set(Settings {
        duration: duration_ms.clamp(20, 80) as usize * SAMPLES_PER_MS,
        search: search_ms.clamp(80, 180) as usize * SAMPLES_PER_MS,
        bass: bass.clamp(0, 100) as f32 / 50.,
    });
}

const FFT: usize = 4096;
const EDGES: [usize; 6] = [200, 400, 800, 1600, 3200, 22000];

pub(super) struct Meter {
    samples: Vec<f32>,
    window: Vec<f32>,
    re: Vec<f32>,
    im: Vec<f32>,
    baseline: Option<f32>,
    pending: bool,
    age: usize,
    target: f32,
    pub(super) gain: f32,
}

impl Meter {
    pub(super) fn new() -> Self {
        let window = Vec::with_capacity(80 * SAMPLES_PER_MS);
        Self {
            samples: vec![0.; HISTORY], window, re: vec![0.; FFT], im: vec![0.; FFT],
            baseline: None, pending: false, age: RATE, target: 1., gain: 1.,
        }
    }

    // Only rebuild the Hann window when the duration changes.
    fn spectrum(&mut self) -> (f32, [f32; 6]) {
        let settings = SETTINGS.get();
        let width = settings.duration;
        if self.window.len() != width {
            self.window.clear();
            self.window.extend((0..width).map(|i| {
                0.5 - 0.5 * (std::f32::consts::TAU * i as f32 / (width - 1) as f32).cos()
            }));
        }
        // Restrict candidate windows to recent audio even after live resizing.
        let samples = &self.samples[HISTORY-width-settings.search..];
        let square = |x:f32| (x as f64) * (x as f64);
        let mut sum: f64 = samples[..width].iter().map(|&x| square(x)).sum();
        let mut best = sum;
        let mut start = 0;
        for i in width..samples.len() {
            sum += square(samples[i]) - square(samples[i-width]);
            if sum >= best {
                best = sum;
                start = i + 1 - width;
            }
        }
        let x = &samples[start..start+width];
        let mean = x.iter().sum::<f32>() / width as f32;
        for i in 0..width { self.re[i] = (x[i] - mean) * self.window[i]; }
        self.re[width..].fill(0.);
        self.im.fill(0.);
        fft(&mut self.re, &mut self.im);
        let mut energy = 0.;
        let mut bands = [0.;6];
        let mut band = 0;
        for k in 1..FFT/2 {
            while band < EDGES.len() && k * RATE >= EDGES[band] * FFT { band += 1; }
            let power = self.re[k].powi(2) + self.im[k].powi(2);
            energy += power;
            if band < bands.len() { bands[band] += power; }
        }
        if energy > 0. {
            for b in &mut bands { *b /= energy; }
        }
        // One-sided FFT, corrected for Hann mean square and zero padding.
        (energy * 2. / (FFT * (width - 1)) as f32 / 0.375, bands)
    }

    fn measure(&mut self) {
        let (power, bands) = self.spectrum();
        if power < 1e-7 { self.target = 1.; return; }
        let db = 10. * power.log10();
        let reference = self.baseline.unwrap_or(db);
        let contrast = (db - reference).clamp(-12., 12.);
        self.baseline = Some(reference + 0.18 * contrast);
        // Keep the overall loudness term small: the animation already tracks
        // smoothed level. Local contrast and bass accents provide extra detail.
        let colour = SETTINGS.get().bass * (0.12 * bands[0] + 0.04 * bands[1]) - 0.08 * bands[5];
        self.target = (1. + 0.028 * contrast + 0.005 * (db + 18.) + colour).clamp(0.55, 1.4);
    }

    pub(super) fn push(&mut self, input: impl ExactSizeIterator<Item=f32>, onset: bool) -> f32 {
        let n = input.len();
        self.samples.copy_within(n.., 0);
        for (out, v) in self.samples[HISTORY-n..].iter_mut().zip(input) { *out = v; }
        self.age = self.age.saturating_add(n);
        // Refine strength one hop after detection so a fresh attack isn't
        // lost at the end of the Hann window. Never hold up the beat clock.
        if self.pending {
            self.measure();
            self.age = 0;
        }
        self.pending = onset && self.age >= RATE / 10;
        if self.age > RATE { self.target = 1.; }
        if self.age > RATE * 3 { self.baseline = None; }
        self.gain += 0.55 * (self.target - self.gain);
        self.gain
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    fn tone(i:usize, hz:f32) -> f32 {
        (std::f32::consts::TAU * hz * i as f32 / RATE as f32).sin()
    }
    #[test]
    fn bands_and_power_follow_the_strongest_segment() {
        for (hz, index) in [(80.,0), (320.,1), (1200.,3), (6000.,5)] {
            let mut meter = Meter::new();
            for i in 0..2400 { meter.samples[HISTORY-5400+i] = tone(i,hz) * 0.5; }
            let (energy, bands) = meter.spectrum();
            assert!((energy - 0.125).abs() < 0.002, "{energy}");
            assert!(bands[index] > 0.97, "{bands:?}");
        }
    }
    #[test]
    fn live_controls_change_window_search_and_bass_without_resetting_audio() {
        let mut meter = Meter::new();
        for i in 0..960 { meter.samples[HISTORY-10080+i] = tone(i, 100.); }
        set_dynamics(20, 80, 0);
        assert_eq!(meter.spectrum().0, 0.);
        set_dynamics(80, 180, 0);
        assert!(meter.spectrum().0 > 0.);
        assert_eq!(meter.window.len(), 3840);
        for i in 0..HISTORY { meter.samples[i] = 0.1 * tone(i, 100.); }
        set_dynamics(20, 80, 0);
        meter.measure();
        let neutral = meter.target;
        assert_eq!(meter.window.len(), 960);
        set_dynamics(20, 80, 100);
        meter.measure();
        assert!(meter.target > neutral + 0.20);
        set_dynamics(50, 100, 50);
    }
    #[test]
    fn changes_gain_only_on_measured_beats_and_returns_to_neutral() {
        let mut meter = Meter::new();
        let play = |meter: &mut Meter, volume:f32, beat:bool| {
            for t in 0..25 {
                meter.push((0..960).map(|i| volume * tone(t*960+i,80.)), beat && t==12);
            }
            meter.gain
        };
        assert_eq!(play(&mut meter, 0.8, false), 1.);
        let mid = play(&mut meter, 0.2, true);
        let soft = play(&mut meter, 0.05, true);
        let loud = play(&mut meter, 0.8, true);
        assert!(soft < mid && mid < loud && loud <= 1.4);
        for _ in 0..4 { play(&mut meter, 0., false); }
        assert!((meter.gain-1.).abs() < 0.001);
    }
}
