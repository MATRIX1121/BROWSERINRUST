//! Desktop entry point: `browser [URL]`.
//!
//! Android has no binary: the library itself is the app, and the Kotlin
//! activity starts it.

#[cfg(not(target_os = "android"))]
fn main() {
    let args: Vec<String> = std::env::args().collect();
    let url = browser_core::start_url(&args);
    if let Err(err) = browser_app::run(url) {
        eprintln!("browser: {err}");
        std::process::exit(1);
    }
}

#[cfg(target_os = "android")]
fn main() {}
