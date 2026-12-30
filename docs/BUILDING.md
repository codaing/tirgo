# Building

You need JDK 21, the Android SDK with NDK 28.2, Rust with the `aarch64-linux-android` target, [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) and [`just`](https://just.systems).

```bash
just setup   # once: the engines' source
just apk     # tirgo.apk
```

`just run` installs a debug build on the connected phone.

To sign with your own key, create `android/keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it, the local debug key is used.

## Languages and models

The app downloads its models from the addresses in `android/app/src/main/assets/models.json`. To change them, edit `scripts/make-manifest.py` (and the same list in `Lang.kt`) and run `scripts/fetch-models.sh`, which downloads about 2 GB. The voices are made smaller first, with `scripts/shrink-voice.py`.
