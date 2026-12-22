// SPDX-License-Identifier: GPL-3.0-or-later
// The capture thread publishes one clock. Both GLES surfaces sample it at
// their own display rate, without queueing per-hop messages on the UI thread.
use std::sync::{Mutex, OnceLock};
use std::time::Instant;

#[derive(Clone, Copy, Default)]
pub(crate) struct Signal {
    updated: f64,
    sound: f64,
    pulse: f64,
    sequence: u64,
    pub period: f64,
    locked: bool,
    level: f32,
    transient: f32,
    accent: f32,
    pub strength: f32,
    pub amplitude: f32,
}

static CLOCK: OnceLock<Instant> = OnceLock::new();
static MUSIC: Mutex<Option<Signal>> = Mutex::new(None);

fn clock() -> f64 { CLOCK.get_or_init(Instant::now).elapsed().as_secs_f64() }

impl Signal {
    fn update(&mut self, now: f64, strength: f32, interval: f32, amplitude: f32,
              bpm: i32, rms: f32, downbeat: f32) {
        let dt = (now - self.updated).clamp(0., 0.25) as f32;
        if now - self.updated > 0.20 || amplitude <= 0. || bpm == 0 {
            *self = Self { sequence: self.sequence, ..Self::default() };
        }
        self.updated = now;
        if amplitude <= 0. || bpm == 0 { return; }
        self.amplitude = amplitude;
        if rms > 0.001 { self.sound = now; }
        // Capture sudden attacks even between predicted beats. Fast attack and
        // slower release let quiet passages settle without following every sample.
        let level = (rms / 0.24).clamp(0., 1.).sqrt();
        let rise = (level - self.level - 0.09).max(0.);
        self.transient = (self.transient * (-dt/0.085).exp()).max(rise);
        self.accent = (self.accent * (-dt/0.145).exp()).max(level * downbeat.clamp(0.,1.));
        let tau = if level > self.level { 0.030 } else { 0.145 };
        self.level += (level - self.level) * (1. - (-dt/tau).exp());
        if bpm < 0 { self.locked = false; }
        if strength > 0. && interval > 0. {
            self.pulse = now;
            self.sequence += 1;
            self.strength = strength;
            self.period = interval as f64;
            self.locked = bpm > 0;
        }
    }
}

#[unsafe(no_mangle)]
pub extern "C" fn scene_beat(strength: f32, interval: f32, amplitude: f32,
                             bpm: i32, rms: f32, downbeat: f32, filtered: i32) {
    if let Ok(mut slot) = MUSIC.lock() {
        let signal = slot.get_or_insert_with(Signal::default);
        signal.update(clock(), strength, interval, amplitude, bpm, rms, downbeat);
        // Filtered modes only trigger head motion from decoded events.
        if filtered != 0 { signal.transient = 0.; }
    }
}

pub(crate) fn current() -> (f64, Signal) {
    let signal = MUSIC.lock().ok().and_then(|s| *s).unwrap_or_default();
    (clock(), signal)
}

#[derive(Default)]
pub(crate) struct Drive {
    pub pose: [f32;2],
    velocity: [f32;2],
    phase: f64,
    last: Option<f64>,
    seen: u64,
    mix: f32,
    tracking: bool,
}

#[derive(Default)]
pub(crate) struct Shape {
    pub keys: Vec<crate::anim::Key<2>>,
    pub alternate: bool,
}

impl Drive {
    pub fn take_pulse(&mut self, now: f64, s: Signal) -> bool {
        if self.seen == s.sequence { return false; }
        self.seen = s.sequence;
        s.strength > 0. && now-s.pulse < 0.12 && now-s.updated < 0.12
    }

    pub fn advance(&mut self, now: f64, s: Signal, shape: &Shape,
                   one_shot: [f32;2], busy: bool) {
        if s.amplitude == 0. && self.pose == [0.;2] && self.velocity == [0.;2] {
            self.tracking = false;
            self.last = None;
            self.mix = 0.;
            return;
        }
        let dt = self.last.map_or(0.016, |t| (now-t).clamp(0., 0.08));
        self.last = Some(now);
        let age = now - s.pulse;
        let live = !busy && s.amplitude > 0. && now-s.updated < 0.12;
        let locked = live && s.locked && !shape.keys.is_empty()
            && age < s.period * 1.35 && s.period > 0.;
        if locked {
            // The pulse is the intended crest, not the beginning of a nod.
            // Correct clock error gradually instead of resetting on every beat.
            let measured = age / s.period;
            if self.tracking {
                self.phase += dt / s.period;
                let error = (measured - self.phase + 0.5).rem_euclid(1.) - 0.5;
                self.phase += error * (1. - (-dt / 0.070).exp());
            } else {
                self.phase = measured + (s.sequence.saturating_sub(1) % 2) as f64;
            }
        }
        self.tracking = locked;
        let blend = if locked { 1. } else { 0. };
        self.mix += (blend-self.mix) * (1. - (-dt/0.045).exp() as f32);
        let mut target = [0.;2];
        if live {
            let silence = (now - s.sound - 0.09).max(0.);
            let gain = (0.28 + 0.82*s.level + 0.36*s.accent).min(1.46)
                * (-silence/0.085).exp() as f32;
            for i in 0..2 { target[i] = one_shot[i] * gain * (1.-self.mix); }
            if self.mix > 0.001 && !shape.keys.is_empty() {
                // Clickling's first non-rest key is at 30% of the curve.
                // Lead by the approximate lag of the critically damped follower.
                let cycle = self.phase + shape.keys[1].at as f64 + 0.032/s.period;
                let mut key = crate::anim::sample_keys(&shape.keys, cycle.rem_euclid(1.) as f32);
                if shape.alternate && cycle.floor().rem_euclid(2.) >= 1. { key[1] = -key[1]; }
                let weight = gain * (0.48 + 0.52*s.strength.min(1.4));
                for i in 0..2 {
                    // A real off-beat accent can move the head without changing
                    // the clock or replaying a blink / accessory event.
                    let kick = if i == 0 { 0.35*s.transient*shape.keys[1].v[i] } else { 0. };
                    target[i] += self.mix*s.amplitude*(weight*key[i]+kick);
                }
            }
        }
        // Exact critically damped spring step for a constant target. The
        // velocity survives phase corrections, touch interruption and stopping.
        let dt = dt as f32;
        let omega = if live { 62. } else { 36. };
        let decay = (-omega*dt).exp();
        for i in 0..2 {
            let delta = self.pose[i]-target[i];
            let v = self.velocity[i]+omega*delta;
            self.pose[i] = target[i]+(delta+v*dt)*decay;
            self.velocity[i] = (self.velocity[i]-omega*v*dt)*decay;
            if !live && self.pose[i].abs() < 0.0001 && self.velocity[i].abs() < 0.001 {
                self.pose[i] = 0.;
                self.velocity[i] = 0.;
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::anim::{Ease, key};

    fn nod() -> Shape {
        Shape { alternate: true, keys: vec![
            key(0., [0.,0.], Ease(0.2,0.6,0.4,1.)),
            key(0.3, [4.48,3.6], Ease(0.4,0.,0.4,1.)),
            key(1., [0.,0.], Ease(0.4,0.,0.4,1.)),
        ]}
    }

    #[test]
    fn crest_follows_grid_at_different_frame_rates() {
        for hz in [30,60,120] {
            for bpm in [60,120,180,220] {
                let shape = nod();
                let mut signal = Signal::default();
                let mut drive = Drive::default();
                let period = 60. / bpm as f64;
                let mut best = (0.,0.);
                let mut next = 0.;
                let mut pulse = 0;
                for frame in 0..=hz*6 {
                    let t = frame as f64 / hz as f64;
                    while next <= t + 1e-8 {
                        let hit = next + 1e-8 >= pulse as f64 * period;
                        signal.update(next, if hit {1.} else {0.}, period as f32, 1., bpm, 0.18, 0.);
                        if hit { pulse += 1; }
                        next += 0.020;
                    }
                    drive.advance(t,signal,&shape,[0.;2],false);
                    let error = t-5.*period;
                    if error.abs() < 0.42*period && drive.pose[0] > best.0 {
                        best = (drive.pose[0], error);
                    }
                }
                println!("{hz} fps {bpm} bpm crest error {:.1} ms", best.1*1000.);
                assert!(best.0 > 2. && best.1.abs() < 0.055, "{hz} {bpm}: {best:?}");
            }
        }
    }

    #[test]
    fn two_scenes_share_pulses_and_respond_to_live_energy() {
        let shape = nod();
        let mut s = Signal::default();
        let mut a = Drive::default();
        let mut b = Drive::default();
        let mut quiet = 0.;
        let mut loud = 0.;
        for i in 0..=150 {
            let t = i as f64 * 0.02;
            let hit = i % 25 == 0;
            s.update(t, if hit {1.} else {0.}, 0.5, 1., 120, if i < 80 {0.012} else {0.2}, 0.);
            assert_eq!(a.take_pulse(t,s),hit);
            assert!(!a.take_pulse(t,s));
            a.advance(t,s,&shape,[0.;2],false);
            if i >= 38 {
                b.take_pulse(t,s);
                b.advance(t,s,&shape,[0.;2],false);
            }
            if i==50 { quiet = a.pose[0]; }
            if i==100 { loud = a.pose[0]; }
        }
        assert!(loud > 1.6 * quiet);
        assert!((a.pose[1]-b.pose[1]).abs() < 0.02);
        for i in 151..180 {
            a.advance(i as f64*0.02,s,&shape,[0.;2],false);
            b.advance(i as f64*0.02,s,&shape,[0.;2],true);
        }
        assert!(a.pose[0].abs() < 0.01 && b.pose[0].abs() < 0.01);
    }

    #[test]
    fn emphasis_tracks_audio_and_setting_without_changing_pulse() {
        let accent = |rms, boost| {
            let mut s = Signal::default();
            s.update(1., 1., 0.5, 1., 120, rms, boost);
            assert_eq!(s.strength, 1.);
            assert_eq!(s.period, 0.5);
            s.accent
        };
        assert_eq!(accent(0., 1.), 0.);
        assert_eq!(accent(0.24, 0.), 0.);
        assert!(accent(0.01, 1.) < accent(0.24, 1.));
        assert_eq!(accent(0.24, 0.5) * 2., accent(0.24, 1.));
    }

    #[test]
    fn unlocked_and_fixed_duration_follow_authored_track() {
        let mut drive = Drive::default();
        let mut s = Signal::default();
        for i in 0..50 {
            let t = i as f64*0.02;
            s.update(t,1.,0.5,1.,-1,0.20,0.);
            drive.advance(t,s,&Shape::default(),[2.,-1.],false);
        }
        assert!(drive.pose[0] > 1. && drive.pose[1] < 0.);
        for i in 50..80 {
            let t = i as f64*0.02;
            s.update(t,1.,0.5,0.,120,0.20,0.);
            drive.advance(t,s,&nod(),[2.,-1.],false);
        }
        assert_eq!(drive.pose,[0.,0.]);
    }
}
