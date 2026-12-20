// SPDX-License-Identifier: GPL-3.0-or-later
// Streaming inference for Mojtaba Heydari's BeatNet model 1. See models/README.md.
use super::{fft, tempo::Tempo};

const MODEL: &[u8; 804650] = include_bytes!("../models/beatnet-1.f16");

fn unpack(bits: u16) -> f32 {
    let sign = ((bits as u32) & 0x8000) << 16;
    let x = (bits & 0x7fff) as u32;
    if x < 1024 {
        return f32::from_bits(sign | (127 << 23)) * x as f32 / 16777216.;
    }
    f32::from_bits(sign | ((x + (112 << 10)) << 13))
}

fn dot(a: &[f32], b: &[f32]) -> f32 {
    // Independent accumulators allow vectorization without fast-math.
    let mut sums = [0.; 4];
    for (x, y) in a.chunks_exact(4).zip(b.chunks_exact(4)) {
        for i in 0..4 { sums[i] += x[i] * y[i]; }
    }
    let mut sum = sums.iter().sum::<f32>();
    for i in (b.len() & !3)..b.len() { sum += a[i] * b[i]; }
    sum
}

struct Network {
    weights: Vec<f32>,
    hidden: [[f32; 150]; 2],
    cell: [[f32; 150]; 2],
}

impl Network {
    fn new() -> Self {
        let weights = MODEL.chunks_exact(2)
            .map(|v| unpack(u16::from_le_bytes([v[0], v[1]]))).collect();
        Self { weights, hidden: [[0.; 150]; 2], cell: [[0.; 150]; 2] }
    }

    fn predict(&mut self, features: &[f32; 272]) -> [f32; 3] {
        let w = &self.weights;
        let mut pooled = [0f32; 262];
        for channel in 0..2 {
            let kernel = &w[channel*10..channel*10+10];
            for i in 0..262 {
                let x = dot(kernel, &features[i..i+10]) + w[20+channel];
                let slot = &mut pooled[channel*131 + i/2];
                *slot = slot.max(x);
            }
        }
        let mut input = [0.; 150];
        for i in 0..150 {
            input[i] = dot(&w[22+i*262..], &pooled) + w[39322+i];
        }
        for layer in 0..2 {
            // This checkpoint packs BOTH layers' matrices before the biases.
            let p = &w[39472+layer*180000..];
            let bias = &w[39472+360000+layer*1200..];
            let mut gates = [0.; 600];
            for (i, g) in gates.iter_mut().enumerate() {
                *g = dot(&p[i*150..], &input) + dot(&p[90000+i*150..], &self.hidden[layer])
                    + bias[i] + bias[600+i];
            }
            let sigmoid = |v: f32| 1. / (1. + (-v).exp());
            for i in 0..150 {
                let cell = &mut self.cell[layer][i];
                *cell = sigmoid(gates[150+i]) * *cell + sigmoid(gates[i]) * gates[300+i].tanh();
                input[i] = sigmoid(gates[450+i]) * cell.tanh();
            }
            self.hidden[layer] = input;
        }
        let logits = [0,1,2].map(|i| dot(&w[401872+150*i..], &input) + w[402322+i]);
        let max = logits.into_iter().fold(f32::NEG_INFINITY, f32::max);
        let prob = logits.map(|x| (x-max).exp());
        let sum = prob.iter().sum::<f32>();
        prob.map(|x| x/sum)
    }
}

const N: usize = 1411;
const PAD: usize = 4096;
const TAPS: usize = 32;
const HOP: usize = 441;

struct Features {
    taps: Vec<[f32; TAPS]>,
    pcm: [f32; 960+TAPS],
    signal: Vec<f32>,
    window: Vec<f32>,
    chirp: Vec<(f32, f32)>,
    kernel: (Vec<f32>, Vec<f32>),
    re: Vec<f32>,
    im: Vec<f32>,
    bins: Vec<usize>,
    previous: [f32; 136],
}

impl Features {
    fn new() -> Self {
        use std::f64::consts::PI;
        // 48 kHz -> 22.05 kHz, 147 fractional phases, windowed sinc.
        let taps = (0..147).map(|i| {
            let mut taps = [0.; TAPS];
            for (k, v) in taps.iter_mut().enumerate() {
                let x = PI * (k as f64 - 15. - i as f64 / 147.);
                let sinc = if x == 0. { 0.44 } else { (0.44*x).sin()/x };
                *v = (sinc * (0.5 + 0.5*(x/16.).cos())) as f32;
            }
            let sum = taps.iter().sum::<f32>();
            taps.map(|x| x/sum)
        }).collect();
        // Bluestein convolution preserves the training FFT's odd length.
        let mut kernel = (vec![0.; PAD], vec![0.; PAD]);
        let mut chirp = Vec::with_capacity(N);
        let mut window = Vec::with_capacity(N);
        for i in 0..N {
            let (s,c) = (PI * (i*i) as f64 / N as f64).sin_cos();
            chirp.push((c as f32, s as f32));
            for j in [i, (PAD-i)%PAD] {
                kernel.0[j] = c as f32;
                kernel.1[j] = s as f32;
            }
            window.push((0.5 - 0.5*(2.*PI*i as f64/(N-1) as f64).cos()) as f32);
        }
        fft(&mut kernel.0, &mut kernel.1);
        let mut bins: Vec<_> = (-150..140).map(|k| 440. * 2f64.powf(k as f64 / 24.))
            .filter(|hz| (30.0..=17000.0).contains(hz))
            .map(|hz| ((hz*1410./22050.).round() as usize).min(704)).collect();
        bins.dedup();
        assert_eq!(bins.len(), 138);
        Self { taps, pcm: [0.; 960+TAPS], signal: vec![0.; N], window, chirp,
            kernel, re: vec![0.; PAD], im: vec![0.; PAD], bins, previous: [0.; 136] }
    }

    fn frame(&mut self, samples: &[i16]) -> [f32; 272] {
        self.pcm.copy_within(960.., 0);
        for (x, &v) in self.pcm[TAPS..].iter_mut().zip(samples) { *x = v as f32 / 32768.; }
        self.signal.copy_within(HOP.., 0);
        for j in 0..HOP {
            let pos = j*320;
            let k = pos/147;
            self.signal[N-HOP+j] = dot(&self.taps[pos%147], &self.pcm[k..k+TAPS]);
        }
        self.re.fill(0.);
        self.im.fill(0.);
        for i in 0..N {
            let x = self.signal[i]*self.window[i];
            self.re[i] = self.chirp[i].0*x;
            self.im[i] = -self.chirp[i].1*x;
        }
        fft(&mut self.re, &mut self.im);
        for i in 0..PAD {
            let (a,b) = (self.re[i],self.im[i]);
            let (c,d) = (self.kernel.0[i],self.kernel.1[i]);
            self.re[i] = a*c-b*d;
            self.im[i] = -(a*d+b*c);
        }
        fft(&mut self.re, &mut self.im);
        for i in 0..705 {
            self.re[i] = (self.re[i]*self.re[i]+self.im[i]*self.im[i]).sqrt()/PAD as f32;
        }
        let mut out = [0.; 272];
        for (i, band) in self.bins.windows(3).enumerate() {
            let (l,m,r) = (band[0],band[1],band[2]);
            let mut sum = 0.;
            for k in l..m { sum += self.re[k]*(k-l) as f32/(m-l) as f32; }
            for k in m..r { sum += self.re[k]*(r-k) as f32/(r-m) as f32; }
            out[i] = (1. + 2.*sum/(r-l) as f32).log10();
            out[136+i] = (out[i]-self.previous[i]).max(0.);
            self.previous[i] = out[i];
        }
        out
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn recurrent_outputs_match_independent_reference() {
        let mut net = Network::new();
        let mut prob = [0.; 3];
        for k in 0..4 {
            let input = std::array::from_fn(|i| ((i+k*3)%13) as f32 / 16.);
            prob = net.predict(&input);
        }
        for (a,b) in prob.into_iter().zip([0.17971272, 0.43433989, 0.38594739]) {
            assert!((a-b).abs() < 0.0001, "{a} vs {b}");
        }
    }
    #[test]
    fn model_separates_beats_from_between_beat_frames() {
        let mut listener = Listener::new();
        let mut peak = 0f32;
        let mut trough = 1f32;
        let mut pulses = 0;
        for tick in 0..400 {
            let pcm: [i16;960] = std::array::from_fn(|i| {
                let t = (tick*960+i) as f64/48000.;
                let phase = t % 0.5;
                let v = 0.08*(std::f64::consts::TAU*220.*t).sin()
                    + 0.55*(-26.*phase).exp()*(std::f64::consts::TAU*65.*phase).sin();
                (v*32000.) as i16
            });
            let mut result = [0.;5];
            listener.process(&pcm, 60, 0, &mut result);
            if tick > 200 {
                peak = peak.max(result[3]);
                trough = trough.min(result[3]);
                if result[0] > 0. { pulses += 1; }
            }
        }
        assert!(peak > 0.8 && trough < 0.1, "activation range {trough}..{peak}");
        assert!((6..=10).contains(&pulses), "{pulses} motions");
    }

    #[test]
    fn frontend_centers_a_tone_and_preserves_silence() {
        let mut f = Features::new();
        assert_eq!(f.frame(&[0;960]), [0.;272]);
        for frame in 0..6 {
            let pcm: [i16;960] = std::array::from_fn(|i|
                (16000.*(std::f64::consts::TAU*440.*(frame*960+i) as f64/48000.).sin()) as i16);
            let x = f.frame(&pcm);
            if frame == 5 {
                let peak = (0..136).max_by(|&i,&j| x[i].total_cmp(&x[j])).unwrap();
                assert!((f.bins[peak+1] as i32 - 28).abs() <= 1);
            }
        }
    }
}

// Independent 16 ms windows check for half-time estimates on fast tracks.
struct Guide {
    detector: super::Analyzer,
    window: [u8; 1024],
    filled: usize,
    tick: u64,
    bpm: i32,
}

impl Guide {
    fn new() -> Self {
        Self { detector: super::Analyzer::new(1024,48000), window: [128;1024],
            filled: 256, tick: 0, bpm: 0 }
    }

    fn feed(&mut self, pcm: &[i16], sensitivity: i32, offset: i32) -> [f32; 2] {
        let mut pulse = [0.;2];
        for &sample in pcm {
            self.window[self.filled] = (128 + ((sample as i32+128)>>8)).min(255) as u8;
            self.filled += 1;
            if self.filled != self.window.len() { continue; }
            let mut beat = [0.;2];
            self.tick += 1;
            self.bpm = self.detector.push(&self.window, self.tick,
                ((sensitivity.clamp(0,100)+5)/10) as u8, offset, &mut beat);
            if beat[0] > 0. { pulse = beat; }
            self.window.copy_within(768..,0);
            self.filled = 256;
        }
        pulse
    }
}

struct Listener {
    guide: Guide,
    last_motion: u64,
    features: Features,
    net: Network,
    tempo: Tempo,
    prev: [f32; 3],
    before: f32,
    frames: u64,
    silent: usize,
    level: f32,
    average: f32,
}

impl Listener {
    fn new() -> Self {
        Self { guide: Guide::new(), last_motion: 0, features: Features::new(), net: Network::new(), tempo: Tempo::default(),
            prev: [0.;3], before: 0., frames: 0, silent: 0, level: 0., average: 0. }
    }

    fn process(&mut self, pcm: &[i16], sensitivity: i32, offset: i32, result: &mut [f32; 5]) -> i32 {
        result.fill(0.);
        let rms = (pcm.iter().map(|&v| (v as f32 / 32768.).powi(2)).sum::<f32>() / 960.).sqrt();
        if rms < 0.0005 {
            self.silent += 1;
            if self.silent >= 65 {
                if self.silent == 65 {
                    self.net.hidden = [[0.;150];2];
                    self.net.cell = [[0.;150];2];
                    self.tempo = Tempo::default();
                    self.frames = 0;
                    self.guide = Guide::new();
                    self.last_motion = 0;
                    self.level = 0.;
                    self.prev = [0.;3];
                    self.before = 0.;
                    self.average = 0.;
                }
                return 0;
            }
        } else { self.silent = 0; }
        self.frames += 1;
        self.level = rms.max(self.level * 0.92);
        let features = self.features.frame(pcm);
        let prob = self.net.predict(&features);
        let p = prob[0]+prob[1];
        result[3] = p;
        result[4] = prob[1];
        let last = self.prev[0]+self.prev[1];
        let sense = sensitivity.clamp(0,100) as f32 / 100.;
        let threshold = (0.34 - 0.30*sense).max(self.average*1.35);
        self.average += 0.035*(p-self.average);
        let peak = self.frames >= 6 && self.silent < 6 && last > threshold
            && last >= self.before && last > p;
        let accent = if self.prev[1] > self.prev[0] { 1.20 } else { 1. };
        let strength = accent * (0.45 + 0.65*last) *
            (0.45 + 0.65*(self.level/0.20).min(1.).sqrt());
        self.before = last;
        self.prev = prob;
        let mut beat = [0.; 2];
        // Account for the centered 64 ms window and one frame of peak lookahead.
        let status = self.tempo.push(self.frames as f64 * 0.020,
            peak.then_some((last as f64, strength)), offset + 52, &mut beat);
        let guide_beat = self.guide.feed(pcm, sensitivity, offset);
        if self.silent as f64 * 0.020 > self.tempo.silence_limit() || self.level < 0.0005 {
            return 0;
        }
        let guide_score = self.guide.detector.tracker.confidence();
        let double = status > 0 && self.guide.bpm >= 150
            && (self.guide.bpm - 2*status).abs() <= 5;
        let use_guide = self.guide.bpm > 0 && guide_score >= 0.90 && (double || status < 0);
        let bpm = if use_guide {
            beat = guide_beat;
            if self.prev[1] > 0.5 { beat[0] *= 1.2; }
            result[2] = guide_score;
            self.guide.bpm
        } else {
            result[2] = self.tempo.confidence();
            status
        };
        if beat[0] > 0. && self.frames - self.last_motion >= 8 {
            self.last_motion = self.frames;
            result[..2].copy_from_slice(&beat);
        }
        bpm
    }
}

thread_local! {
    static LISTENER: std::cell::RefCell<Option<Listener>> = const { std::cell::RefCell::new(None) };
}

// One listener per capture worker. Its recurrent state dies with the thread.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn analyze_neural(pcm: *const i16, sensitivity: i32, offset: i32,
                                        out: *mut f32) -> i32 {
    let samples = unsafe { std::slice::from_raw_parts(pcm, 960) };
    let result = unsafe { &mut *out.cast::<[f32;5]>() };
    LISTENER.with(|slot| slot.borrow_mut().get_or_insert_with(Listener::new).process(samples, sensitivity, offset, result))
}

pub(super) fn reset() {
    LISTENER.with(|slot| *slot.borrow_mut() = None);
}
