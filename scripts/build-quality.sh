#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
bash scripts/setup-quality.sh
ndk="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/28.2.13676358}"
variant="${TIRGO_QUALITY_VARIANT:-generic}"
case "$variant" in generic) kai=OFF;; kleidiai) kai=ON;; *) echo "Unknown variant $variant" >&2; exit 2;; esac
build="third_party/quality-android-$variant"
cmake -S native/quality -B "$build" -G Ninja -DTIRGO_KLEIDIAI="$kai" \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 -DANDROID_STL=c++_static
cmake --build "$build" --target tirgo_quality --parallel 2
cp "$build/libtirgo_quality.so" android/app/src/main/jniLibs/arm64-v8a/
