# Void Linux inside AkeHook

The app starts a small Void Linux with [proot](https://github.com/termux/proot), without root rights, and sends its network through it: requests of the app, the sound, the web view and WebKit. If the container does not start, or cannot reach a place, the app uses the network by itself. It is for phones with 64 bits; the switch is in the settings under «Void Linux».

What goes through the container is not read there: HTTPS stays closed between the app and the site. The port is open only on the phone itself and asks for a word which is new at every start, so other apps cannot use it.

- `server/`: the program in the container, in Rust without any library. `cargo test` tests it, `cargo build --release --target aarch64-unknown-linux-musl` builds it (linker `rust-lld`).
- `image.py`: puts the layers of the official image `ghcr.io/void-linux/void-musl` and the server into `app/src/main/assets/void/arm64-v8a.bin`.
- `kitproxy.c`: tells WebKit the way through the container, and mends two mistakes of WPE 0.3.3: the main thread which never rested, and a picture which could stand still. `clang --target=aarch64-linux-android26 -O2 -shared -fPIC -Wl,-z,max-page-size=16384 -o libkitproxy.so kitproxy.c -ldl -lsync -landroid`
- proot: commit 38186ea of termux/proot with talloc 2.4.2, built by `make proot` in `src` with the compiler of NDK r28c for Android 26, `PROOT_UNBUNDLE_LOADER=.` and `-Wl,-z,max-page-size=16384`. `proot` is `libproot.so` in the app, `loader/loader` is `libprootloader.so`: Android starts programs only from the folder of libraries.
