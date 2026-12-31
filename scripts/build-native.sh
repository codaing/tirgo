#!/bin/bash
# Builds the Rust engines into the app.
set -euo pipefail
cd "$(dirname "$0")/../native"
OUT=../android/app/src/main/jniLibs
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/28.2.13676358}"
# no paths of the building computer inside the library
export RUSTFLAGS="--remap-path-prefix=$(cd .. && pwd)=/tirgo --remap-path-prefix=${CARGO_HOME:-$HOME/.cargo}=/cargo --remap-path-prefix=$HOME=/home"
rm -rf $OUT # nothing left over from an earlier build
cargo ndk -t arm64-v8a -P 31 -o $OUT build --release
rm -f $OUT/arm64-v8a/libtinytranslate.so # already linked into libtirgo.so

cd ..
bash scripts/build-quality.sh
