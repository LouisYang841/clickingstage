// SPDX-License-Identifier: GPL-3.0-or-later
// Match a beat grid to recent onsets. Both missing beats and unexplained
// onsets lower the score so half/double tempo don't win on a steady kick.
use std::collections::VecDeque;

#[derive(Clone, Copy)]
struct Hit {
    time: f64,
    weight: f64,
    strength: f32,
}

#[derive(Default)]
struct Grid {
    period: f64,
    anchor: f64,
    score: f64,
}

#[derive(Default)]
pub(super) struct Tempo {
    hits: VecDeque<Hit>,
    grid: Grid,
    last_sent: Option<f64>,
    last_fit: Option<f64>,
    recent_gap: f64,
}

impl Tempo {
    fn fit(&self) -> Grid {
        let mut best = Grid::default();
        if self.hits.len() < 4 { return best; }
        let first = self.hits.front().unwrap().time;
        let last = self.hits.back().unwrap().time;
        let total: f64 = self.hits.iter().map(|h| h.weight).sum();
        for bpm in 50..=220 {
            let period = 60. / bpm as f64;
            let tolerance = (0.12 * period).clamp(0.032, 0.06);
            let slots = ((last - first) / period).round() + 1.;
            if slots < 4. { continue; }
            for anchor in self.hits.iter().rev().take(5) {
                let mut count = 0;
                let mut matched = 0.;
                let mut shift = 0.;
                let mut latest = first;
                for h in &self.hits {
                    let delta = h.time - anchor.time;
                    let error = delta - (delta / period).round() * period;
                    if error.abs() > tolerance { continue; }
                    count += 1;
                    let w = h.weight * (1. - 0.55 * (error / tolerance).powi(2));
                    matched += w;
                    shift += w * error;
                    latest = h.time;
                }
                if count < 4 || last - latest > period * 1.25 { continue; }
                let coverage = (count as f64 / slots).min(1.);
                let score = (matched / total * coverage).sqrt();
                if score > best.score {
                    best = Grid { period, anchor: anchor.time + shift / matched, score };
                }
            }
        }
        best
    }

    pub(super) fn silence_limit(&self) -> f64 {
        // Don't switch to "waiting" between sparse kicks on slow tracks.
        (self.grid.period + 0.08).max(0.55)
    }

    pub(super) fn confidence(&self) -> f32 { self.grid.score as f32 }

    pub(super) fn push(&mut self, t: f64, onset: Option<(f64, f32)>, offset: i32,
                       beat: &mut [f32; 2]) -> i32 {
        self.push_filtered(t, onset, offset, beat, false)
    }

    // Live already applied its own cooldown. A shorter user setting should
    // also reach the tempo estimator and pre-lock motion without extra gates.
    pub(super) fn push_filtered(&mut self, t: f64, onset: Option<(f64, f32)>, offset: i32,
                                beat: &mut [f32; 2], short_gap: bool) -> i32 {
        let last = self.hits.back().copied();
        let gap = last.map_or(10., |h| t - h.time);
        let mut attack = None;
        if let Some((weight, strength)) = onset {
            // Collect more candidate hits than visible nods. Merge a transient's
            // trailing edge without hiding a genuine 220 BPM kick.
            if short_gap || gap >= 0.128 {
                let h = Hit { time: t, weight, strength };
                self.hits.push_back(h);
                attack = Some(h);
                if (0.24..=1.25).contains(&gap) {
                    self.recent_gap = if self.recent_gap == 0. { gap }
                        else { self.recent_gap * 0.65 + gap * 0.35 };
                }
                while self.hits.front().is_some_and(|x| t - x.time > 6.4) {
                    self.hits.pop_front();
                }
            }
        }
        let p = self.grid.period;
        if p > 0. {
            let error = (t - self.grid.anchor + 0.5*p).rem_euclid(p) - 0.5*p;
            if attack.is_some() && error.abs() < (0.13*p).clamp(0.035, 0.07) {
                self.last_fit = Some(t);
            }
            // A gapless track change can leave plenty of sound, but no hits on
            // the old grid. Keep the new attacks for the next estimate.
            let since = self.last_fit.unwrap_or(t);
            if t - since > (p * 2.4).clamp(1., 2.6) {
                self.hits.retain(|h| h.time > since);
                self.grid = Grid::default();
                self.recent_gap = 0.;
            }
        }
        if attack.is_some() {
            // Four consecutive intervals at a different speed are stronger
            // evidence of a cut than an accidental alignment with the old grid.
            if p > 0. && self.hits.len() >= 5 {
                let start = self.hits.len() - 5;
                let span = t - self.hits[start].time;
                let step = span / 4.;
                if (0.268..=1.21).contains(&step) && (step - p).abs() > 0.09*p
                    && (1..4).all(|i| {
                        let expected = self.hits[start].time + i as f64 * step;
                        (self.hits[start+i].time - expected).abs() < 0.032
                    }) {
                    self.hits.drain(..start);
                    self.grid = Grid::default();
                    self.recent_gap = step;
                }
            }
            let next = self.fit();
            let following = self.grid.period > 0.
                && (next.period - self.grid.period).abs() < 0.05 * self.grid.period;
            if next.score >= if following { 0.71 } else { 0.82 } {
                if !following { self.last_fit = Some(t); }
                self.grid = next;
            } else if self.grid.period == 0. {
                self.grid.score = next.score;
            } else {
                self.grid.score *= 0.90;
                if self.grid.score < 0.52 { self.grid = Grid::default(); }
            }
        }
        let since = self.last_sent.map_or(10., |s| t - s);
        let p = self.grid.period;
        if p > 0. {
            let lead = offset as f64 / 1000.;
            let phase = (t + lead - self.grid.anchor + 0.5*p).rem_euclid(p) - 0.5*p;
            if phase >= 0. && phase < 0.065 && since >= 0.62 * p {
                // Positive offsets predict a beat. Prefer a measured attack
                // when available, otherwise use the last on-grid accent.
                let evidence = self.hits.iter().rev().find(|h| {
                    let d = h.time - self.grid.anchor;
                    (d - (d/p).round()*p).abs() < 0.065
                });
                if let Some(h) = evidence {
                    let fade = (1. - 0.45 * ((t - h.time)/p - 1.).max(0.)).max(0.);
                    *beat = [h.strength * fade as f32, p as f32];
                    self.last_sent = Some(t);
                }
            }
            return (60. / p).round() as i32;
        }
        let delay = (self.recent_gap * 0.60).clamp(0.17, 0.46);
        if let Some(h) = attack {
            if short_gap || since >= delay || (since >= 0.24 && h.weight > 0.85) {
                *beat = [h.strength, if since > 1.25 { 0.5 } else { since as f32 }];
                self.last_sent = Some(t);
            }
        }
        -1
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn match_full_range_and_follow_gapless_change() {
        let mut detector = Tempo::default();
        for (i, bpm) in [50., 60., 90., 160., 220., 78.].into_iter().enumerate() {
            let period = 60. / bpm;
            let mut hits = 0;
            let mut status = 0;
            for frame in 0..750 {
                let t = frame as f64 * 0.016;
                let onset = (((t + 1e-9) / period).floor() > ((t - 0.016 + 1e-9) / period).floor()).then_some((1., 0.9));
                let mut beat = [0.; 2];
                status = detector.push(t + i as f64 * 12., onset, 0, &mut beat);
                if t >= 8. && beat[0] > 0. { hits += 1; }
            }
            assert!((status as f64 - bpm).abs() <= 2., "{bpm} got {status}");
            assert!((hits as f64 - 4. / period).abs() < 1.5, "{bpm} got {hits} beats");
        }
    }
}
