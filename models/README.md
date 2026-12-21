# BeatNet model 1

[BeatNet](https://github.com/mjhydri/BeatNet/tree/81cedd4beeb7235262db80969a0c9ce9a48a0ed4) by Mojtaba Heydari, Frank Cwitkowitz and Zhiyao Duan (ISMIR 2021).
The [original pretrained checkpoint](https://github.com/mjhydri/BeatNet/blob/81cedd4beeb7235262db80969a0c9ce9a48a0ed4/src/BeatNet/models/model_1_weights.pt)
and the converted weights are distributed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
The license text is in LICENSE.txt.

The app runs the converted model on the CPU for playback audio only. The UI percentage describes the beat grid fit. It does not measure neural classification accuracy.

The Android port stores the seven tensor storages in archive order as little-endian FP32 without PyTorch metadata. No rounding or retraining. Run `node scripts/beatnet.cjs` with Node 18+, curl and unzip to regenerate. Regular builds use the checked-in file.

SHA-256 of beatnet-1.f32 is `57c372ef9fcc462445029ff0258a0d514c86dfaa85bb17ed4cdc111cfd5e2665`.

## Playback detectors

The playback selector offers Beat This! Live by default, BeatNet
and the spectral detector. Neural modes share the animation tempo clock and
disable unfiltered amplitude kicks. Only the selected network runs. Detector state
resets on mode changes and long silence. All inference runs locally on CPU.

* BeatNet uses a 64 ms window with a bounded Rust adaptation of
  the two-stage particle decoder (1500 beat and 250 meter particles).
  The decoder requires phase agreement and observed activation before
  updating the animation clock. Stability adjusts the transition penalty
  from 15 to 240 with a default of 60.
* [Beat This! Live](https://github.com/CPJKU/beat_this_live/tree/353065f154b50442b1bddfa5c020a40f0e64c564)
  by the Institute of Computational Perception, JKU Linz (MIT, see
  BeatThisLive-LICENSE.txt). The [standard checkpoint](https://cloud.cp.jku.at/index.php/s/xe57reQoRJzrw9N)
  contributes unmodified tensor storages 0 through 154, including batch
  normalization counters, excluding optimizer state. SHA-256 is
  `affcffa07ec86f62a19691466919e8f7f749090d3711a07fb7c5262ddb030d1e`.
  Uses Slaney mel features, causal convolutions, a 256-frame KV cache,
  approximate GELU and shifted causal local maxima with one frame of lookahead.
  Minimum peak spacing ranges from 20 to 400 ms in 20 ms increments (default 100 ms).
  At 20 ms only the local maximum test limits peak separation. Below 100 ms,
  decoded peaks bypass the extra onset debounce while searching for tempo.
  Locked animation still follows the 50–220 BPM grid.

Sensitivity changes the observation threshold. At 60% the PF threshold is
0.4 and the Live logit threshold is 1.0. These ports are not bit-exact
reproductions of the Python implementations.

## Beat dynamics

The local implementation adapts the peak-energy variant of
[Essentia BeatsLoudness](https://essentia.upf.edu/reference/streaming_BeatsLoudness.html)
to streaming playback. One hop after a detected onset, by default search the last 150 ms
for the strongest 50 ms segment. Use a Hann window, a zero-padded 4096-point
FFT, total spectral power and six band ratios. Compare beat energy to a
smoothed recent baseline and apply bounded gain to motion. This extra gain
does not alter beat timing. The energy window spans 20–80 ms and the search
range spans 80–180 ms. At 50% bass emphasis the original low-band weights
are preserved. At 0% and 100% those weights are zero and doubled respectively. The app keeps only a short in-memory audio window.

Average analysis times include preprocessing, model or spectral analysis,
beat decoding and dynamics. The saved totals and frame counts exclude
skipped silent frames. Time spent reading audio and rendering is excluded.
