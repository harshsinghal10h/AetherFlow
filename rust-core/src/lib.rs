pub mod backup_codec;
pub mod color_oklch;
pub mod icon_packer;
pub mod layout_solver;
pub mod micro_results;
pub mod search_engine;
pub mod slash_commands;
pub mod triage_wellbeing;
pub mod wire;

use jni::{
    JNIEnv,
    objects::{JByteArray, JClass},
    sys::jbyteArray,
};

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_aetherflow_bridge_AetherNative_exchange(
    env: JNIEnv,
    _: JClass,
    input: JByteArray,
) -> jbyteArray {
    let result = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let bytes = env
            .convert_byte_array(&input)
            .map_err(|_| "Invalid JNI input".to_owned())?;
        wire::call(&bytes)
    }))
    .unwrap_or_else(|_| Err("Native operation failed".into()));
    let envelope = match result {
        Ok(v) => serde_json::json!({"ok":v}),
        Err(msg) => serde_json::json!({"error":{"code":"REQUEST","message":msg}}),
    };
    env.byte_array_from_slice(envelope.to_string().as_bytes())
        .map(|b| b.into_raw())
        .unwrap_or(std::ptr::null_mut())
}
