//! Rust Browser app library.
//!
//! The desktop binary (`src/main.rs`) calls [`run`]. On Android the library
//! is the app itself: the generated `WryActivity` loads it.

#[cfg(not(target_os = "android"))]
mod desktop;

#[cfg(not(target_os = "android"))]
pub use desktop::run;

#[cfg(target_os = "android")]
mod android;
