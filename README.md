# Rust Browser (starter)

1. Install Android Studio, then the SDK (API 35) and NDK from its SDK Manager.
2. Install Rust, then run:

       rustup target add aarch64-linux-android x86_64-linux-android
       cargo install cargo-ndk

3. Build the Rust library (repeat after changing Rust code):

       cd rust
       cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release

4. Open the project folder in Android Studio and press Run.
