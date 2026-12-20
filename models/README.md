# BeatNet model 1

[BeatNet](https://github.com/mjhydri/BeatNet/tree/81cedd4beeb7235262db80969a0c9ce9a48a0ed4) by Mojtaba Heydari, Frank Cwitkowitz and Zhiyao Duan (ISMIR 2021).
The [original pretrained checkpoint](https://github.com/mjhydri/BeatNet/blob/81cedd4beeb7235262db80969a0c9ce9a48a0ed4/src/BeatNet/models/model_1_weights.pt)
and the converted weights are distributed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
The license text is in LICENSE.txt.

The app runs the converted model on the CPU for playback audio only. The original Android detector can take over when the neural tracker loses lock or returns half speed on a fast track and the original detector has a strong match. The UI percentage describes the beat grid fit. It does not measure neural classification accuracy.

The Android port stores the seven tensor storages in archive order as little-endian FP32 without PyTorch metadata. No rounding or retraining. Run `node scripts/beatnet.cjs` with Node 18+, curl and unzip to regenerate. Regular builds use the checked-in file.

SHA-256 of beatnet-1.f32 is `57c372ef9fcc462445029ff0258a0d514c86dfaa85bb17ed4cdc111cfd5e2665`.
