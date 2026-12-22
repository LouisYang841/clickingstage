// SPDX-License-Identifier: GPL-3.0-or-later
// Bounded two-stage particle cascade based on BeatNet's online decoder.
// A particle represents a period (frames or beats) and phase within it.
#[derive(Clone,Copy,Default)]
struct Particle { period:u8, phase:u8 }
struct Bank {
    points:Vec<Particle>, scratch:Vec<Particle>, weights:Vec<f32>, seed:u32,
}
impl Bank {
    fn random(&mut self)->f32 {
        let mut x=self.seed;
        x^=x<<13; x^=x>>17; x^=x<<5;
        self.seed=x;
        (x>>8) as f32/16777216.
    }
    fn new(count:usize,min:u8,max:u8)->Self {
        let mut bank=Self {points:vec![Particle::default();count],scratch:vec![Particle::default();count],
            weights:vec![0.;count],seed:738231};
        for i in 0..count {
            let period=min+(i%(max-min+1) as usize) as u8;
            bank.points[i]=Particle {period,phase:(bank.random()*period as f32) as u8};
        }
        bank
    }
    fn advance(&mut self,transition:&[Vec<f32>],min:u8) {
        for i in 0..self.points.len() {
            let mut p=self.points[i];
            p.phase+=1;
            if p.phase==p.period {
                p.phase=0;
                let r=self.random();
                let cdf=&transition[(p.period-min) as usize];
                p.period=min+cdf.partition_point(|&x| x<r).min(cdf.len()-1) as u8;
            }
            self.points[i]=p;
        }
    }
    fn inject(&mut self,period:u8) {
        let i=(self.random()*self.points.len() as f32) as usize;
        self.points[i]=Particle {period,phase:0};
    }
    fn correct(&mut self,hit:f32,other:f32) {
        let mut total=0.;
        for (p,c) in self.points.iter().zip(&mut self.weights) {
            total+=if p.phase==0 {hit} else {other};
            *c=total;
        }
        if total<1e-9 { return; }
        let step=total/self.points.len() as f32;
        let mut target=self.random()*step;
        let mut i=0;
        for dest in &mut self.scratch {
            while i+1<self.weights.len() && self.weights[i]<target { i+=1; }
            *dest=self.points[i];
            target+=step;
        }
        std::mem::swap(&mut self.points,&mut self.scratch);
    }
}

pub(super) struct Cascade {
    beat:Bank, bar:Bank, motion:Vec<Vec<f32>>, meter:Vec<Vec<f32>>,
    stability:i32, since:u32, last_down:bool,
}
impl Cascade {
    pub(super) fn new()->Self {
        Self { beat:Bank::new(1500,14,55),bar:Bank::new(250,2,4),motion:Vec::new(),
            meter:vec![vec![0.9,0.95,1.],vec![0.05,0.95,1.],vec![0.05,0.1,1.]],
            stability:-1,since:100,last_down:false }
    }
    pub(super) fn process(&mut self,p:[f32;3],sense:f32,stability:i32)->Option<(f32,f32)> {
        let stability=stability.clamp(0,100);
        if self.stability!=stability {
            self.stability=stability;
            let lambda=60.*2f32.powf((stability-50) as f32/25.);
            self.motion=(14..=55).map(|old| {
                let mut sum=0.;
                let mut row:Vec<_>=(14..=55).map(|new| {
                    sum+=(-lambda*(new as f32/old as f32-1.).abs()).exp();
                    sum
                }).collect();
                for c in &mut row { *c/=sum; }
                row
            }).collect();
        }
        self.beat.advance(&self.motion,14);
        self.since=self.since.saturating_add(1).min(100);
        let hit=p[0].max(p[1]);
        if hit<0.4+0.65*(0.6-sense) { return None; }
        if hit>0.8 {
            let start=14+(self.beat.random()*6.) as u8;
            for period in (start..=55).step_by(6) { self.beat.inject(period); }
        }
        self.beat.correct(hit,0.03);
        // Require observed evidence as well as phase agreement. The animation
        // clock handles extrapolation between measured beats.
        let mut count=0;
        let mut period=0;
        for x in &self.beat.points {
            if x.phase.min(x.period-x.phase)<=2 { count+=1; period+=x.period as u32; }
        }
        if count<375 || self.since*5*count<2*period { return None; }
        self.since=0;
        self.bar.advance(&self.meter,2);
        if p[1]>0.7 { for meter in 2..=4 { self.bar.inject(meter); } }
        self.bar.correct(p[1],p[0]);
        let mut votes=[0;16];
        for x in &self.bar.points { votes[(x.period*4-4+x.phase) as usize]+=1; }
        let best=(4..16).max_by_key(|&i| votes[i]).unwrap();
        self.last_down=!self.last_down && best%4==0 && p[1]>0.4;
        Some((hit, if self.last_down { p[1] } else { 0. }))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn stability_tightens_period_transitions_without_resetting_phase() {
        let mut pf = Cascade::new();
        let mut previous = 0.;
        for stability in [0,50,100] {
            assert!(pf.process([0.1,0.,0.9],0.6,stability).is_none());
            let row = &pf.motion[11];
            let stay = row[11] - row[10];
            assert!(stay > previous);
            previous = stay;
        }
    }
}
