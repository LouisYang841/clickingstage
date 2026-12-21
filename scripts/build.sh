#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
set -eu
cd "$(dirname "$0")/.."
target=aarch64-linux-android
: "${CARGO:=cargo}"
: "${CARGO_TARGET_DIR:=$PWD/target}"
if [ -z "${CC_ANDROID:-}" ]; then
    : "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME or CC_ANDROID}"
    CC_ANDROID="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/${NDK_HOST:-linux-x86_64}/bin/aarch64-linux-android29-clang"
fi
export CARGO_TARGET_DIR CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_ANDROID"
node scripts/prepare.cjs
# Keep class files, test stores and signing material out of the package.
mkdir -p build
work=$(mktemp -d "$PWD/build/run.XXXXXX")
mkdir -p "$work/lib/arm64-v8a" "$work/classes"
mode=${1:-apk}
case "$mode" in
    apk) set -- ;;
    smoke) set -- --features verify ;;
    *) echo "Usage: sh scripts/build.sh [apk|smoke]" >&2; exit 2 ;;
esac
"$CARGO" build --locked --release --target "$target" "$@"
if [ "$mode" = smoke ]; then set -- -DSTAGE_VERIFY; else set --; fi
"$CC_ANDROID" "$@" -shared -fPIC -Wl,-z,max-page-size=16384,--gc-sections,-z,defs,-s \
    native/jni.c "$CARGO_TARGET_DIR/$target/release/libclickingstage.a" -lm -ldl \
    -o "$work/lib/arm64-v8a/libmotion.so"
if [ "$mode" = smoke ]; then
    # Runs on ARM64 Android with a local JDK (Termux), without a device shell.
    javac --release 8 -d "$work/classes" android/java/Motion.java android/java/Gesture.java android/java/OverlayBounds.java tests/Test.java
    TMPDIR="$work" java -Djava.library.path="$work/lib/arm64-v8a" -cp "$work/classes" local.whalelab.Test "$work/store"
    exit
fi
if [ -n "${ANDROID_HOME:-}" ]; then
    PATH="$ANDROID_HOME/build-tools/${BUILD_TOOLS:-35.0.0}:$PATH"
    : "${ANDROID_JAR:=$ANDROID_HOME/platforms/android-35/android.jar}"
fi
: "${ANDROID_JAR:?Set ANDROID_HOME or ANDROID_JAR}"
mkdir -p "$work/assets"
cp LICENSE "$work/assets/GPL.txt"
cp models/BeatThisLive-LICENSE.txt models/README.md "$work/assets/"
cp models/LICENSE.txt "$work/assets/BeatNet-LICENSE.txt"
cp upstream/clickling/crates/app/assets/sproutling/LICENSE.md "$work/assets/Sproutling.md"
aapt package -f -S android/res -A "$work/assets" -M android/AndroidManifest.xml -I "$ANDROID_JAR" -F "$work/base.apk" -J "$work" -m
javac --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d "$work/classes" "$work/local/whalelab/R.java" android/java/*.java
d8 --min-api 29 --lib "$ANDROID_JAR" --output "$work" "$work"/classes/local/whalelab/*.class
(cd "$work" && aapt add base.apk classes.dex lib/arm64-v8a/libmotion.so)
zipalign -f 4 "$work/base.apk" "$work/aligned.apk"
# Development signing only. Each checkout gets its own private test key.
# A release key supplied through build/debug.jks may use another password or alias:
# set KS_PASS (default android) and optionally KS_ALIAS.
key=build/debug.jks
if [ ! -f "$key" ]; then
    keytool -genkeypair -alias androiddebugkey -keystore "$key" -storepass android \
        -keypass android -keyalg RSA -validity 10000 -dname "CN=Android Debug"
fi
apk=build/clickingstage-arm64-debug.apk
set -- --ks "$key" --ks-pass "pass:${KS_PASS:-android}"
if [ -n "${KS_ALIAS:-}" ]; then set -- "$@" --ks-key-alias "$KS_ALIAS"; fi
apksigner sign "$@" --out "$apk" "$work/aligned.apk"
apksigner verify "$apk"
printf 'Verified %s\n' "$apk"
