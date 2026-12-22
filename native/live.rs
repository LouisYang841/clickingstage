// SPDX-License-Identifier: GPL-3.0-or-later
// Streaming CPU port of CPJKU Beat This! Live (standard, 128 channels).
use super::{dot, fft};
type W = &'static [f32];
static WEIGHTS: [f32; 2101186] = unsafe {
    std::mem::transmute(*include_bytes!("../models/beat-this-live.f32"))
};
fn take(w: &mut W, n: usize) -> W {
    let (x, next) = w.split_at(n);
    *w = next;
    x
}

struct Mel {
    window: Vec<f32>,
    bands: Vec<Vec<(usize,f32)>>,
}
impl Mel {
    fn new() -> Self {
        let window = (0..1024).map(|i| 0.5 - 0.5*(std::f32::consts::TAU*i as f32/1024.).cos()).collect();
        // Slaney mel scale, unnormalized triangles, frame-length normalization.
        let step = 6.4_f32.ln()/27.;
        let top = 15. + 11_f32.ln()/step;
        let hz = |i: usize| {
            let m = 0.45 + (top-0.45)*i as f32/129.;
            if m < 15. { m*1000./15. } else { 1000.*((m-15.)*step).exp() }
        };
        let bands = (0..128).map(|i| {
            let (l,m,r) = (hz(i),hz(i+1),hz(i+2));
            (0..513).filter_map(|j| {
                let f = j as f32*22050./1024.;
                let gain = ((f-l)/(m-l)).min((r-f)/(r-m));
                (gain>0.).then_some((j,gain))
            }).collect()
        }).collect();
        Self { window,bands }
    }
    fn frame(&self, signal: &[f32]) -> Vec<f32> {
        let mut re = [0.;1024];
        let mut im = [0.;1024];
        for (i,x) in signal[signal.len()-1024..].iter().enumerate() { re[i] = x*self.window[i]; }
        fft(&mut re,&mut im);
        for i in 0..513 { re[i] = (re[i]*re[i]+im[i]*im[i]).sqrt(); }
        self.bands.iter().map(|band| {
            (band.iter().map(|&(i,g)| re[i]*g).sum::<f32>() * (1000./32.)).ln_1p()
        }).collect()
    }
}

fn gelu(x:f32) -> f32 {
    0.5*x*(1.+(0.79788456*x*(1.+0.044715*x*x)).tanh())
}
fn sigmoid(x:f32) -> f32 { 1./(1.+(-x).exp()) }
fn linear(w: W, bias: W, x:&[f32], y:&mut [f32]) {
    for (i,(v,row)) in y.iter_mut().zip(w.chunks_exact(x.len())).enumerate() {
        *v = dot(row,x) + bias.get(i).copied().unwrap_or(0.);
    }
}
fn norm(x:&[f32], gamma:W, dest:&mut [f32]) {
    let a = (x.len() as f32 / dot(x,x).max(1e-24)).sqrt();
    for ((v,g),x) in dest.iter_mut().zip(gamma).zip(x) { *v = x*g*a; }
}
struct Batch(Vec<(f32,f32)>);
impl Batch {
    fn new(w:&mut W, n:usize) -> Self {
        let (gain,bias,mean,var) = (take(w,n),take(w,n),take(w,n),take(w,n));
        take(w,2); // num_batches_tracked, i64
        Self((0..n).map(|i| {
            let a = gain[i]/(var[i]+1e-5).sqrt();
            (a,bias[i]-mean[i]*a)
        }).collect())
    }
    fn apply(&self, x:&mut [f32]) {
        for (v,&(a,b)) in x.iter_mut().zip(&self.0) { *v = *v*a+b; }
    }
}

// Causal non-overlapping frequency strides, two cached time slices.
struct Conv { kernel:W, batch:Batch, stride:usize, input:usize, history:Vec<f32> }
impl Conv {
    fn new(w:&mut W, channels:usize, stride:usize, output:usize) -> Self {
        Self { kernel:take(w,channels*stride*3*output), batch:Batch::new(w,output),
            stride, input:channels, history:vec![0.;3 * if channels>1 {1024} else {128}] }
    }
    fn run(&mut self,x:&[f32]) -> Vec<f32> {
        let d = self.input;
        let n = self.stride*d*3;
        let out = self.batch.0.len();
        let mut y = vec![0.;x.len()/d/self.stride*out];
        for (i,&v) in x.iter().enumerate() {
            let index = (i/d/self.stride*n) + (i%d*self.stride + i/d%self.stride)*3;
            let h = &mut self.history[index..index+3];
            h[0]=h[1]; h[1]=h[2]; h[2]=v;
        }
        for (o,h) in y.chunks_exact_mut(out).zip(self.history.chunks_exact(n)) {
            linear(self.kernel,&[],h,o);
            self.batch.apply(o);
            for v in o { *v=gelu(*v); }
        }
        y
    }
}

const CACHE:usize=256;
struct Block {
    d:usize, bands:usize, len:usize, freq:W, gamma:W, qkv:W, gates:W, bias:W, proj:W,
    ff_norm:W, up:W, up_bias:W, down:W, down_bias:W,
    kv:Vec<f32>, queries:Vec<f32>, gate:Vec<f32>,
}
impl Block {
    // bands=0 selects frequency attention. Otherwise each band has its own KV ring.
    fn new(w:&mut W, freq:W, d:usize, bands:usize) -> Self {
        let rows = if bands==0 {1024/d} else {bands};
        Self { d,bands,len:0,freq,gamma:take(w,d),qkv:take(w,3*d*d),gates:take(w,d*d/32),
            bias:take(w,d/32),proj:take(w,d*d),ff_norm:take(w,d),up:take(w,4*d*d),
            up_bias:take(w,4*d),down:take(w,4*d*d),down_bias:take(w,d),
            kv:vec![0.;2*d*rows*if bands==0 {1} else {CACHE}],
            queries:vec![0.;d*rows],gate:vec![0.;d*rows/32] }
    }

    fn run(&mut self,x:&mut [f32],tick:usize) {
        let d=self.d;
        let rows=x.len()/d;
        let spatial=self.bands==0;
        let mut tmp=[0.;512];
        let mut buf=[0.;512];
        for (i,row) in x.chunks_exact(d).enumerate() {
            norm(row,self.gamma,&mut tmp[..d]);
            linear(self.qkv,&[],&tmp[..d],&mut buf[..3*d]);
            linear(self.gates,self.bias,&tmp[..d],&mut self.gate[i*d/32..(i+1)*d/32]);
            let pos=if spatial {i} else {tick};
            for (j,&freq) in self.freq.iter().enumerate() {
                let (s,c)=(pos as f64*freq as f64).sin_cos();
                let (s,c)=(s as f32,c as f32);
                for head in buf[..2*d].chunks_exact_mut(32) {
                    let (a,b)=(head[2*j],head[2*j+1]);
                    head[2*j]=a*c-b*s;
                    head[2*j+1]=a*s+b*c;
                }
            }
            self.queries[i*d..(i+1)*d].copy_from_slice(&buf[..d]);
            let slot=if spatial {i} else {i*CACHE+tick%CACHE};
            self.kv[slot*2*d..(slot+1)*2*d].copy_from_slice(&buf[d..3*d]);
        }
        self.len=if spatial {rows} else {(self.len+1).min(CACHE)};
        let mut scores=[0.;CACHE];
        for (i,row) in x.chunks_exact_mut(d).enumerate() {
            let base=if spatial {0} else {i*CACHE*2*d};
            let kv=&self.kv[base..base+self.len*2*d];
            for h in (0..d).step_by(32) {
                let q=&self.queries[i*d+h..i*d+h+32];
                let mut max=f32::NEG_INFINITY;
                for (a,pair) in scores.iter_mut().zip(kv.chunks_exact(2*d)) {
                    *a=dot(&pair[h..h+32],q)*0.1767767;
                    max=max.max(*a);
                }
                let mut total=0.;
                let dest=&mut tmp[h..h+32];
                dest.fill(0.);
                for (&score,pair) in scores.iter().zip(kv.chunks_exact(2*d)) {
                    let a=(score-max).exp();
                    total+=a;
                    for (v,b) in dest.iter_mut().zip(&pair[d+h..]) { *v+=a*b; }
                }
                let scale=sigmoid(self.gate[(i*d+h)/32])/total;
                for v in dest { *v*=scale; }
            }
            linear(self.proj,&[],&tmp[..d],&mut buf[..d]);
            for (v,a) in row.iter_mut().zip(&buf) { *v+=a; }
            norm(row,self.ff_norm,&mut tmp[..d]);
            linear(self.up,self.up_bias,&tmp[..d],&mut buf[..4*d]);
            for v in &mut buf[..4*d] { *v=gelu(*v); }
            linear(self.down,self.down_bias,&buf[..4*d],&mut tmp[..d]);
            for (v,a) in row.iter_mut().zip(&tmp) { *v+=a; }
        }
    }
}

pub(super) struct Live {
    mel:Mel, norm:Batch, stem:Conv, front:Vec<(Block,Block,Conv)>,
    embed:W, bias:W, layers:Vec<Block>, gamma:W, head:W, head_bias:W,
    tick:usize, recent:[[f32;2];3], beat:usize, downbeat:usize,
}
impl Live {
    pub(super) fn new() -> Self {
        let mut w:W=&WEIGHTS;
        let norm=Batch::new(&mut w,128);
        let stem=Conv::new(&mut w,1,4,32);
        let freq=take(&mut w,16);
        let front=[32,64,128].into_iter().map(|d| (
            Block::new(&mut w,freq,d,0),
            Block::new(&mut w,freq,d,1024/d),
            Conv::new(&mut w,d,2,2*d)
        )).collect();
        let (embed,bias)=(take(&mut w,128*1024),take(&mut w,128));
        let layers=(0..6).map(|_| Block::new(&mut w,freq,128,1)).collect();
        let (gamma,head,head_bias)=(take(&mut w,128),take(&mut w,256),take(&mut w,2));
        assert!(w.is_empty());
        Self { mel:Mel::new(),norm,stem,front,embed,bias,layers,gamma,head,head_bias,
            tick:0,recent:[[0.;2];3],beat:0,downbeat:0 }
    }
    pub(super) fn process(&mut self,signal:&[f32],sense:f32,cooldown:i32, inference_ms:&mut f32) -> ([f32;3],Option<(f32,f32)>) {
        let mut x=self.mel.frame(signal);
        let start = std::time::Instant::now();
        self.norm.apply(&mut x);
        x=self.stem.run(&x);
        for (freq,time,conv) in &mut self.front {
            freq.run(&mut x,self.tick);
            time.run(&mut x,self.tick);
            x=conv.run(&x);
        }
        let flat:[f32;1024]=std::array::from_fn(|i| x[(i%4)*256+i/4]);
        let mut state=[0.;128];
        linear(self.embed,self.bias,&flat,&mut state);
        for layer in &mut self.layers { layer.run(&mut state,self.tick); }
        let mut result=[0.;128];
        norm(&state,self.gamma,&mut result);
        let mut logits=[0.;2];
        linear(self.head,self.head_bias,&result,&mut logits);
        logits[0]+=logits[1];
        self.tick+=1;
        let p=sigmoid(logits[0]);
        let db=sigmoid(logits[1]).min(p);
        *inference_ms = start.elapsed().as_secs_f32() * 1000.;
        ([p-db,db,1.-p],self.peaks(logits,sense,(cooldown.clamp(20,400) as usize+10)/20))
    }
    // Shifted causal local maximum. Standard checkpoint predicts one frame ahead.
    fn peaks(&mut self,logits:[f32;2],sense:f32,cooldown:usize)->Option<(f32,f32)> {
        self.recent.rotate_left(1);
        self.recent[2]=logits;
        let peak=self.recent[1][0];
        let threshold=1.+2.*(0.6-sense);
        if self.tick<3 || (self.beat!=0 && self.tick-self.beat<cooldown) || peak<threshold || peak<=self.recent[0][0] || peak<logits[0] {
            return None;
        }
        self.beat=self.tick;
        // The downbeat prediction can lead or trail the beat peak by one frame.
        let db = self.recent.iter().map(|x| x[1]).fold(f32::NEG_INFINITY, f32::max);
        let score = sigmoid(peak);
        let down = if db >= threshold && (self.downbeat == 0 || self.tick-self.downbeat >= 2*cooldown) {
            self.downbeat = self.tick;
            sigmoid(db).min(score)
        } else { 0. };
        Some((score,down))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn downbeat_uses_matched_confidence_and_respects_cooldown() {
        let mut live = Live::new();
        let mut hits = Vec::new();
        for t in 1..=16 {
            live.tick = t;
            let beat = if matches!(t, 4 | 7 | 10 | 13) { 5. } else { -5. };
            let db = match t { 3 | 7 => 1.5, 11 => 3., _ => -5. };
            if let Some((_, down)) = live.peaks([beat, db], 0.6, 2) { hits.push(down); }
        }
        assert_eq!(hits, [sigmoid(1.5), 0., sigmoid(3.), 0.]);
    }

    #[test]
    fn short_cooldown_preserves_separate_peaks_but_merges_plateaus() {
        for (gap, expected) in [(1, 3), (2, 3), (3, 2), (5, 1)] {
            let mut live = Live::new();
            let mut tempo = super::super::Tempo::default();
            let mut hits = 0;
            for t in 1..=12 {
                live.tick = t;
                let value = if matches!(t, 6 | 8 | 10 | 11) { 2. } else { 0. };
                let hit = live.peaks([value,0.], 0.6, gap);
                let mut beat = [0.;2];
                tempo.push_filtered(t as f64*0.02, hit.map(|_| (1.,1.)), 0, &mut beat, gap < 5);
                if beat[0] > 0. { hits += 1; }
            }
            assert_eq!(hits, expected);
        }
    }

    #[test]
    fn cooldown_rejects_dense_peaks() {
        for (gap, expected) in [(5, 3), (10, 2), (20, 1)] {
            let mut live = Live::new();
            let mut hits = 0;
            for t in 1..=24 {
                live.tick = t;
                let value = if t % 6 == 0 { 2. } else { 0. };
                if live.peaks([value,0.], 0.6, gap).is_some() { hits += 1; }
            }
            assert_eq!(hits, expected);
        }
    }
}
