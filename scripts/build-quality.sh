#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
bash scripts/setup-quality.sh
ndk="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/28.2.13676358}"
cmake -S native/quality -B third_party/quality-android-build -G Ninja \
    -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-31 -DANDROID_STL=c++_static
cmake --build third_party/quality-android-build --target tirgo_quality --parallel 2
cp third_party/quality-android-build/libtirgo_quality.so android/app/src/main/jniLibs/arm64-v8a/
