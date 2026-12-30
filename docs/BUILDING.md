# Building

You need JDK 21, the Android SDK with NDK 28.2, Rust with the `aarch64-linux-android` target, [`cargo-ndk`](https://github.com/bbqsrc/cargo-ndk) and [`just`](https://just.systems).

```bash
just setup   # once: the engines' source
just apk     # tirgo.apk
```

`just run` installs a debug build on the connected phone.

To sign with your own key, create `android/keystore.properties` with `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Without it, the local debug key is used.
