# Rust Browser

A small Android browser. Pages are drawn by Android's Chromium-based WebView; the address, start page and blocking logic are written in Rust.

## Download

Get `RustBrowser.apk` from the [latest release](https://github.com/MATRIX1121/BROWSERINRUST/releases/latest), open it on your phone and allow the install. Needs Android 8 or newer.

If it won't install over an older copy, uninstall the old one first.

## Features

- Google search from the address bar and start page
- Blocks requests to known ad and tracker domains ([StevenBlack hosts list](https://github.com/StevenBlack/hosts), MIT)
- Site icons in the address bar and tab list
- Tabs: tap to switch, hold to close
- Low memory use: only the visible tab keeps a WebView; others reload when reopened
- Dark theme

## Limits

- Ads served from the same domain as the page, such as YouTube video ads, are not blocked.
- Tabs are not kept after the app is closed.
- No bookmarks or downloads yet.

## Project layout

| Path | Contents |
|---|---|
| `rust/src/core.rs` | Address handling, start page, ad blocking, tests |
| `rust/src/lib.rs` | Bridge between Rust and Kotlin |
| `app/` | Android interface (Kotlin) |
| `.github/workflows/build.yml` | Builds the APK and publishes a release |

## Build it yourself

Every push to `main` builds in GitHub Actions. To build on a computer, install Android Studio with the SDK (API 35) and NDK, install Rust, then:

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
cd rust
cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release
```

Open the project folder in Android Studio and press Run.
