//! JNI bridge exposing NoteCraft's native Rust DSP engine to Kotlin.

mod backup_codec;
mod dsp;
mod nbs_parser;

use dsp::DspEngine;
use jni::objects::{JByteArray, JClass, JFloatArray, JShortArray};
use jni::sys::{jboolean, jbyteArray, jfloat, jint, jlong, JNI_TRUE};
use jni::JNIEnv;

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeCreateEngine(
    _env: JNIEnv,
    _class: JClass,
    sample_rate: jint,
    max_voices: jint,
) -> jlong {
    let engine = Box::new(DspEngine::new(sample_rate, max_voices));
    Box::into_raw(engine) as jlong
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeDestroyEngine(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        unsafe {
            drop(Box::from_raw(handle as *mut DspEngine));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeReset(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut DspEngine) };
        engine.reset();
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeUpdateEq(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    b0: jfloat,
    b1: jfloat,
    b2: jfloat,
    b3: jfloat,
    b4: jfloat,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut DspEngine) };
        engine.update_eq([b0, b1, b2, b3, b4]);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeTriggerNote(
    _env: JNIEnv,
    _class: JClass,
    handle: jlong,
    instrument_id: jint,
    key: jint,
    frequency: jfloat,
    pan_l: jfloat,
    pan_r: jfloat,
    synth_mode: jint,
    seed: jint,
) {
    if handle != 0 {
        let engine = unsafe { &mut *(handle as *mut DspEngine) };
        engine.trigger_note(
            instrument_id,
            key,
            frequency,
            pan_l,
            pan_r,
            synth_mode != 0,
            seed as u32,
        );
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeRenderChunk(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    out_pcm: JShortArray,
    frames: jint,
    eq_enabled: jboolean,
    duck_gain: jfloat,
) -> jint {
    if handle == 0 || frames <= 0 {
        return 0;
    }
    let sample_count = (frames as usize) * 2;
    let mut stack_buf = [0i16; 8192]; // Covers up to 4096 stereo frames (Bluetooth chunk) with zero heap alloc!
    let engine = unsafe { &mut *(handle as *mut DspEngine) };

    let alive = if sample_count <= stack_buf.len() {
        let slice = &mut stack_buf[..sample_count];
        let a = engine.render_stereo_i16(slice, frames as usize, eq_enabled == JNI_TRUE, duck_gain);
        let _ = env.set_short_array_region(&out_pcm, 0, slice);
        a
    } else {
        let mut heap_buf = vec![0i16; sample_count];
        let a = engine.render_stereo_i16(&mut heap_buf, frames as usize, eq_enabled == JNI_TRUE, duck_gain);
        let _ = env.set_short_array_region(&out_pcm, 0, &heap_buf);
        a
    };

    alive
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeGetVisualizerFrame(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    out_bars: JFloatArray,
    out_wave: JFloatArray,
    out_blocks: JFloatArray,
    out_meta: JFloatArray,
) -> jint {
    if handle == 0 {
        return 0;
    }
    let mut bars = [0.0f32; 24];
    let mut wave = [0.0f32; 48];
    let mut blocks = [0.0f32; 8];
    let mut meta = [0.0f32; 2];

    let engine = unsafe { &mut *(handle as *mut DspEngine) };
    engine.read_visualizer_frame(&mut bars, &mut wave, &mut blocks, &mut meta);

    let _ = env.set_float_array_region(&out_bars, 0, &bars);
    let _ = env.set_float_array_region(&out_wave, 0, &wave);
    let _ = env.set_float_array_region(&out_blocks, 0, &blocks);
    let _ = env.set_float_array_region(&out_meta, 0, &meta);
    1
}

#[no_mangle]
#[allow(unused_mut)]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeParseNbs(
    mut env: JNIEnv,
    _class: JClass,
    raw_bytes: JByteArray,
) -> jbyteArray {
    let bytes = match env.convert_byte_array(&raw_bytes) {
        Ok(b) => b,
        Err(_) => return std::ptr::null_mut(),
    };
    match nbs_parser::parse_nbs_to_packet(&bytes) {
        Some(packet) => match env.byte_array_from_slice(&packet) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
        },
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
#[allow(unused_mut)]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeCrc32(
    mut env: JNIEnv,
    _class: JClass,
    data: JByteArray,
) -> jlong {
    match env.convert_byte_array(&data) {
        Ok(bytes) => backup_codec::crc32_ieee(&bytes) as jlong,
        Err(_) => -1,
    }
}

#[no_mangle]
#[allow(unused_mut)]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeWrapNcb(
    mut env: JNIEnv,
    _class: JClass,
    payload: JByteArray,
    includes_audio: jboolean,
) -> jbyteArray {
    let bytes = match env.convert_byte_array(&payload) {
        Ok(b) => b,
        Err(_) => return std::ptr::null_mut(),
    };
    let wrapped = backup_codec::wrap_ncb_envelope(&bytes, includes_audio == JNI_TRUE);
    match env.byte_array_from_slice(&wrapped) {
        Ok(arr) => arr.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

#[no_mangle]
#[allow(unused_mut)]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeVerifyNcb(
    mut env: JNIEnv,
    _class: JClass,
    ncb_bytes: JByteArray,
) -> jint {
    let bytes = match env.convert_byte_array(&ncb_bytes) {
        Ok(b) => b,
        Err(_) => return -1,
    };
    match backup_codec::verify_ncb_envelope(&bytes) {
        Ok((offset, includes_audio)) => {
            if includes_audio {
                offset as jint | 0x4000_0000
            } else {
                offset as jint
            }
        }
        Err(code) => code,
    }
}
