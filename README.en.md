# clickingStage

[简体中文](README.md)

Preview BUG Clicker `.cvclk` character packs on Android or keep a pet floating above other apps. This independent community project uses [Clickling 1.1.0](https://github.com/yayameowmeow/clickling/tree/b5808dbd7b0a6a47f95baea1dc8aaa6a146d7e95) as a Git submodule.

[Feature and compatibility checklist in Chinese](COMPATIBILITY.md)

## Getting started

You need an ARM64 device running Android 10 or later with OpenGL ES 3.0. Sproutling appears on first launch.

- Tap the globe to cycle between Simplified Chinese and English. The button shows the next language. The app follows your system language until you switch, then remembers your choice. Switching updates labels in place. Names, dialogue, and instructions from the pack stay in their original language.
- Tap **Import .cvclk** to select a local file up to 32 MiB. You can also open a pack from a file manager and choose clickingStage. Select **Always** if offered. Some file managers hide the extension behind a numeric identifier. Use the in-app picker in that case.
- Open **Characters** to switch pets. Swipe left to reveal **Delete** or right to hide it. Deleting removes the local character and its part settings while keeping the original file. Removing the last character restores Sproutling.
- Tap **Pack details** for credits, character and dialogue counts, and usage notes. Older imports may lack the original filename or character count. Use **Visible parts** to toggle accessories or reset them.
- Tap to interact. Swipe sideways to pet characters that support it. The pack controls expressions and particle effects. Repeated taps use the Clickling press and release actions.
- **Show floating pet** requires permission to display over other apps. Swipe up to lift the pet, drag, and release. Up to half the pet can move beyond any screen edge. The overlay disappears if Android stops the app. On Android versions before 15, transparent edges may intercept touches.
- **Overlay settings** apply to all pets. Size ranges from −50% to +50%, with 0% at the original size. Opacity ranges from 10% to 100%. The control turns red above 80%, or earlier if Android has a lower threshold for blocking touches.

- **Music sync** is off by default. The default **Playback audio** mode needs recording permission and Android sharing consent. The app only analyzes permitted playback audio locally. It never captures screen images, opens the microphone, saves audio or uploads it. Leaving the home screen without a floating pet stops sharing. Enable sync again to request a new session.
- Toggle experimental BeatNet during playback capture to compare it with the original detector. Its bundled model runs on the CPU and estimates beats and downbeats. The original detector cross-checks half-tempo estimates on fast tracks.
- **Visualizer** is also available. Disable sync if playback sounds distorted or the waveform stays flat. Switching inputs turns sync off.
- Purple bars show signal levels and pink dots mark beat events. The pet follows accents until it locks onto a tempo. The match score shows how closely recent accents fit the beat. Adjust sensitivity and motion amplitude. Once locked, positive offsets move earlier and negative offsets later.

The app stores characters and preferences privately and requests no network permission. User imports are excluded from the repository and APK. Compatibility depends on Clickling and the Android port. Multi-character packs, dynamic parts, and three head accessory slots are supported. Standalone `.cvpart` imports, character sound playback, global desktop input, the full editor, and some desktop options are unavailable. Respect each creator’s license.

## Troubleshooting

Error dialogs include the operation and any available error code, original exception, and stack trace. Tap **Copy report** and check for personal information before sharing. Partial imports list missing resources and up to ten skipped characters.

Background errors appear when you return. The app tries to save the most recent uncaught Java exception locally, then reads and removes it on the next launch. Reports are never uploaded automatically. Forced termination, memory exhaustion, or native crashes may leave no report.

## GitHub Actions builds and releases

Use [Actions](https://github.com/LouisYang841/clickingstage/actions/workflows/build.yml) for routine builds. Push to `main` or select **Run workflow** on that branch to get the signed `clickingstage-apk` artifact. Regular builds do not publish releases.

For a release, update the Android and Cargo versions, increment versionCode, and optionally write `.github/releases/vX.Y.Z.md`. Either push a matching `vX.Y.Z` tag or run the workflow on `main` with **publish** checked. Actions checks the signing certificate and SHA-256 before creating the release. Existing releases are preserved. Signing uses Actions secrets in the main repository.

## Build from source

The script defaults to the Linux x86_64 NDK toolchain. Install Git, Node.js 18+, JDK 17+, a recent stable Rust toolchain supporting edition 2024, Android SDK Platform 35, Build Tools 35.0.0, and NDK r27 or later. Set `ANDROID_HOME` and `ANDROID_NDK_HOME` to the SDK and NDK directories.

```sh
git clone --recurse-submodules https://github.com/LouisYang841/clickingstage.git
cd clickingstage
rustup target add aarch64-linux-android
sh scripts/build.sh
adb install -r build/clickingstage-arm64-debug.apk
```

The first build creates a local debug key under `build/`. Keep it for subsequent updates. To initialize an existing checkout, run `git submodule update --init --recursive`.

Building in Termux on ARM64 Android is also possible. Set `CC_ANDROID`, `CARGO`, and `ANDROID_JAR` to the Android compiler, Cargo, and platform JAR. Put Android build tools on your PATH and provide a Rust toolchain targeting aarch64-linux-android. With a local ARM64 JDK, `sh scripts/build.sh smoke` checks JNI, 180 animation frames, and a temporary two-character pack. It does not measure GPU performance.

## Roadmap

These features are planned. They are not implemented and have no schedule. Both keep the current offline stance: no network permission is added and packs and preferences stay in the app's private storage.

### Reacting to music

Use Android's `android.media.audiofx.Visualizer` to read the audio output, extracting low, mid, and high band energy plus beat timing to drive the pet.

- Creating a Visualizer needs the `RECORD_AUDIO` permission, requested only when the user turns on the music feature. If permission is denied, the device does not support it, or nothing is playing, the feature stays off and tap, petting, and dragging behave exactly as they do now.
- The values feed the existing animation and rig: breath and accessory swing amplitude, head and body squash and stretch, sway while lifted, and a bounce or particle burst on beats. The mapping is meant to be configurable per pack, with built-in defaults so existing packs need no changes.
- Callback rate and resolution come from the system, so beat detection has to be smoothed and thresholded in the app. Results can differ across ROMs, Bluetooth output, and muted audio; the docs will state what has been verified on real devices.
- Press, release, idle, and dialogue sound effects remain a separate item. Music reactivity comes first, and shared audio permissions will be documented together.

### Simple physics

Let the floating pet actually be thrown and bounce off the screen edges.

- Releasing the pet gives it the recent finger velocity. Gravity, air drag, and edge bounce then run per frame, and a slow pet settles back into its idle animation.
- Bounces lose energy and change angle. Hitting an edge also triggers a bump animation and any particles the pack provides, so the pet neither sticks to nor jitters along the edge.
- Physics only applies to the overlay. The preview keeps its fixed canvas. Slow pick-ups and slow releases stay as they are; only a clear flick becomes inertia.
- Window position keeps using the current path (`Lab.place` with `updateViewLayout`) and respects each Android version's transparent-edge touch limits. The half of the pet allowed beyond an edge stays cropped by the current rules, and the bounce range matches it.
- A thrown window moves continuously, which can affect touches reaching apps below and power management on some ROMs. The feature gets its own switch and a note in settings.

## Code and licensing

Cargo uses the submodule’s clickling-core directly. The preparation script extracts desktop animation, part, and rendering code from the pinned revision. Review the source ranges and APIs before updating upstream. The Android port covers Rust scene state, touch input, JNI, OpenGL ES, and overlays. Rendering uses Choreographer and a monotonic clock.

Code is licensed under [GPL-3.0-or-later](LICENSE). Sproutling artwork by yayameowmeow is licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). See the [original artwork license](https://github.com/yayameowmeow/clickling/blob/1.1.0/crates/app/assets/sproutling/LICENSE.md).
