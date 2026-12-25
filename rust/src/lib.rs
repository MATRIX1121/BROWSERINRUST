mod core;
mod scripts;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jstring};
use jni::JNIEnv;

fn to_java(env: &mut JNIEnv, text: String) -> jstring {
    env.new_string(text)
        .map(|s| s.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustbrowser_Core_resolve<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    input: JString<'l>,
    engine: jint,
) -> jstring {
    let input: String = env.get_string(&input).map(Into::into).unwrap_or_default();
    to_java(&mut env, core::resolve(&input, engine))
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
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    dark: jboolean,
    engine: jint,
) -> jstring {
    to_java(&mut env, core::home_page(dark != 0, engine))
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustbrowser_Core_scriptName<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    source: JString<'l>,
) -> jstring {
    let source: String = env.get_string(&source).map(Into::into).unwrap_or_default();
    to_java(&mut env, scripts::name(&source).to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_example_rustbrowser_Core_scriptApplies<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    source: JString<'l>,
    url: JString<'l>,
) -> jboolean {
    let source: String = env.get_string(&source).map(Into::into).unwrap_or_default();
    let url: String = env.get_string(&url).map(Into::into).unwrap_or_default();
    scripts::applies(&source, &url) as jboolean
}
