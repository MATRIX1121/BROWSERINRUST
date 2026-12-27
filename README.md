# Rust Browser

A small browser written in Rust. It shows pages in the web view that the
system already has: Android `WebView` on a phone, WebView2 on Windows,
WKWebView on macOS and WebKitGTK on Linux. It does not ship a browser engine.

## Download

Get `RustBrowser.apk` from the [latest release](https://github.com/MATRIX1121/BROWSERINRUST/releases/latest), open it on your phone and allow the install. Needs Android 8 or newer.

If it won't install over an older copy, uninstall the old one first.

## Features

- On Android: one full-screen page. The system back button walks back in the history.
- On the desktop: one window with a small address bar, the page below it, and
  back, forward and reload buttons.
- Keyboard shortcuts on the desktop: `Ctrl+L`, `Ctrl+R` or `F5`, `Alt+Left`, `Alt+Right`.
- A URL without a scheme gets `https://`. A local host gets `http://`. Words go
  to a DuckDuckGo search.
- Small memory use: no Chromium download, no JavaScript runtime, one window.

## Limits

- One page at a time: no tabs.
- No bookmarks, history screen, downloads screen or ad blocker.

## Project layout

| Path | Contents |
|---|---|
| `rust/core/` | URL handling, commands, tests. Plain Rust, no GUI. |
| `rust/app/` | The app: `tao` window and `wry` web views, Android entry point. |
| `app/` | Android project. `MainActivity.kt` extends the `WryActivity` that wry generates. |
| `.github/workflows/build.yml` | Builds the APK and publishes a release. |

## Build the Android app

Every push to `main` builds in GitHub Actions. To build on a computer, install
Android Studio with the SDK (API 35) and NDK, install Rust, then:

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
cd rust
export WRY_ANDROID_PACKAGE=com.example.rustbrowser
export WRY_ANDROID_LIBRARY=browser_app
export WRY_ANDROID_KOTLIN_FILES_OUT_DIR=../app/src/main/java/com/example/rustbrowser
cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release -p browser-app
```

The `cargo ndk` step also writes `WryActivity.kt`, `Rust.kt` and the other
glue files next to `MainActivity.kt`.

Open the project folder in Android Studio and press Run.

The start page is in `rust/app/src/android.rs` (`START_PAGE`).

## Build the desktop app

Linux needs the WebKitGTK development packages:

```sh
sudo apt install libwebkit2gtk-4.1-dev libgtk-3-dev libsoup-3.0-dev build-essential pkg-config
```

Then:

```sh
cd rust
cargo run --release -p browser-app -- example.com
```

Windows needs the WebView2 Runtime. macOS needs nothing.

## Tests

```sh
cd rust
cargo test -p browser-core
```

They cover URL handling, the start URL argument, the command messages and the
JavaScript escaping.

## What was checked here

- `cargo test -p browser-core` and `cargo build -p browser-app` pass on Linux.
- `cargo check --target aarch64-linux-android -p browser-app` passes with the
  `WRY_ANDROID_*` variables set, and wry writes its Kotlin files.
- The Gradle build and the APK were not run in that environment: it has no
  Android SDK. The first push builds the APK in GitHub Actions.
