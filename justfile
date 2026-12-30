set shell := ["bash", "-euo", "pipefail", "-c"]

_default:
    @just --list --unsorted

# Fetch the engines' source
setup:
    scripts/setup.sh

# Build the Rust engines
native:
    scripts/build-native.sh

# Build the release APK
apk: native
    cd android && ./gradlew :app:assembleRelease
    cp android/app/build/outputs/apk/release/app-release.apk tirgo.apk

# Build and install the debug app on the connected phone
run: native
    cd android && ./gradlew :app:installDebug

# Lint the app and type-check the website
check:
    cd android && ./gradlew :app:lintDebug
    cd website && pnpm install --frozen-lockfile && pnpm build

# Measure every stage on the phone
bench:
    scripts/bench.sh

# Run the website locally
web:
    cd website && pnpm install && pnpm dev
