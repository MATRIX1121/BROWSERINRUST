mod core;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jstring};
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_example_rustbrowser_Core_resolve<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    input: JString<'l>,
) -> jstring {
    let input: String = env.get_string(&input).map(Into::into).unwrap_or_default();
    env.new_string(core::resolve(&input))
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustbrowser_Core_isBlocked<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    url: JString<'l>,
) -> jboolean {
    let url: String = env.get_string(&url).map(Into::into).unwrap_or_default();
    core::is_blocked(&url) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustbrowser_Core_homePage<'l>(
    env: JNIEnv<'l>,
    _class: JClass<'l>,
) -> jstring {
    env.new_string(core::home_page())
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}
