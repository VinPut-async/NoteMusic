//! JNI bridge exposing NoteCraft's native Rust DSP engine, NBS parser, and NCB1 codec to Kotlin.
//!
//! Safety guarantees across the FFI boundary:
//! - Null checks on every incoming JNI array reference before access.
//! - Array-length bounds checks before every `set_*_array_region` call.
//! - Hard byte-size caps before allocating Rust copies from JVM byte arrays.
//! - Finite/clamped parameter validation on sample rate, voices, frames, EQ, pitch, pan, and ducking.
//! - Explicit protocol version (`2`) so Kotlin verifies ABI compatibility before calling native paths.

mod backup_codec;
mod dsp;
mod nbs_parser;

use dsp::DspEngine;
use jni::objects::{JByteArray, JClass, JFloatArray, JShortArray};
use jni::sys::{jboolean, jbyteArray, jfloat, jint, jlong, JNI_TRUE};
use jni::JNIEnv;

const PROTOCOL_VERSION: jint = 2;
const MAX_RENDER_FRAMES: usize = 16_384;
const MAX_NCB_ENVELOPE_BYTES: usize =
    backup_codec::NCB_HEADER_LEN + backup_codec::MAX_NCB_PAYLOAD_BYTES;

#[inline]
fn sanitize_float(value: jfloat, fallback: f32, min: f32, max: f32) -> f32 {
    if value.is_finite() {
        value.clamp(min, max)
    } else {
        fallback
    }
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeGetProtocolVersion(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    PROTOCOL_VERSION
}

#[no_mangle]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeCreateEngine(
    _env: JNIEnv,
    _class: JClass,
    sample_rate: jint,
    max_voices: jint,
) -> jlong {
    let safe_sr = sample_rate.clamp(8_000, 192_000);
    let safe_voices = max_voices.clamp(8, 128);
    let engine = Box::new(DspEngine::new(safe_sr, safe_voices));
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
        engine.update_eq([
            sanitize_float(b0, 0.0, -12.0, 12.0),
            sanitize_float(b1, 0.0, -12.0, 12.0),
            sanitize_float(b2, 0.0, -12.0, 12.0),
            sanitize_float(b3, 0.0, -12.0, 12.0),
            sanitize_float(b4, 0.0, -12.0, 12.0),
        ]);
    }
}

#[no_mangle]
#[allow(clippy::too_many_arguments)]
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
            instrument_id.clamp(0, 19),
            key.clamp(-1, 87),
            sanitize_float(frequency, 370.0, 20.0, 16_000.0),
            sanitize_float(pan_l, 0.0, 0.0, 2.0),
            sanitize_float(pan_r, 0.0, 0.0, 2.0),
            synth_mode != 0,
            seed as u32,
        );
    }
}

#[no_mangle]
#[allow(unused_mut)]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeRenderChunk(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    out_pcm: JShortArray,
    frames: jint,
    eq_enabled: jboolean,
    duck_gain: jfloat,
) -> jint {
    if handle == 0 || frames <= 0 || out_pcm.is_null() {
        return 0;
    }
    let req_frames = (frames as usize).min(MAX_RENDER_FRAMES);
    let sample_count = match req_frames.checked_mul(2) {
        Some(n) => n,
        None => return 0,
    };
    let out_len = match env.get_array_length(&out_pcm) {
        Ok(len) if len >= sample_count as jint => len as usize,
        _ => return 0,
    };
    let safe_frames = req_frames.min(out_len / 2);
    let safe_count = safe_frames * 2;
    let safe_duck = sanitize_float(duck_gain, 1.0, 0.0, 1.0);

    let mut stack_buf = [0i16; 8192]; // Covers up to 4096 stereo frames (Bluetooth chunk) with zero heap alloc
    let engine = unsafe { &mut *(handle as *mut DspEngine) };

    if safe_count <= stack_buf.len() {
        let slice = &mut stack_buf[..safe_count];
        let alive = engine.render_stereo_i16(slice, safe_frames, eq_enabled == JNI_TRUE, safe_duck);
        let _ = env.set_short_array_region(&out_pcm, 0, slice);
        alive
    } else {
        let mut heap_buf = vec![0i16; safe_count];
        let alive = engine.render_stereo_i16(&mut heap_buf, safe_frames, eq_enabled == JNI_TRUE, safe_duck);
        let _ = env.set_short_array_region(&out_pcm, 0, &heap_buf);
        alive
    }
}

#[no_mangle]
#[allow(unused_mut)]
pub extern "system" fn Java_com_example_audio_NativeRustDsp_nativeGetVisualizerFrame(
    mut env: JNIEnv,
    _class: JClass,
    handle: jlong,
    out_bars: JFloatArray,
    out_wave: JFloatArray,
    out_blocks: JFloatArray,
    out_meta: JFloatArray,
) -> jint {
    if handle == 0
        || out_bars.is_null()
        || out_wave.is_null()
        || out_blocks.is_null()
        || out_meta.is_null()
    {
        return 0;
    }
    let bars_ok = matches!(env.get_array_length(&out_bars), Ok(l) if l >= 24);
    let wave_ok = matches!(env.get_array_length(&out_wave), Ok(l) if l >= 48);
    let blocks_ok = matches!(env.get_array_length(&out_blocks), Ok(l) if l >= 8);
    let meta_ok = matches!(env.get_array_length(&out_meta), Ok(l) if l >= 2);
    if !(bars_ok && wave_ok && blocks_ok && meta_ok) {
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
    if raw_bytes.is_null() {
        return std::ptr::null_mut();
    }
    match env.get_array_length(&raw_bytes) {
        Ok(len) if len >= 6 && (len as usize) <= nbs_parser::MAX_NBS_BYTES => {}
        _ => return std::ptr::null_mut(),
    }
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
    if data.is_null() {
        return -1;
    }
    match env.get_array_length(&data) {
        Ok(len) if len >= 0 && (len as usize) <= backup_codec::MAX_NCB_PAYLOAD_BYTES => {}
        _ => return -1,
    }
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
    if payload.is_null() {
        return std::ptr::null_mut();
    }
    match env.get_array_length(&payload) {
        Ok(len) if len >= 0 && (len as usize) <= backup_codec::MAX_NCB_PAYLOAD_BYTES => {}
        _ => return std::ptr::null_mut(),
    }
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
    if ncb_bytes.is_null() {
        return -1;
    }
    match env.get_array_length(&ncb_bytes) {
        Ok(len) if len >= 0 && (len as usize) <= MAX_NCB_ENVELOPE_BYTES => {}
        Ok(len) if len > 0 && (len as usize) > MAX_NCB_ENVELOPE_BYTES => return -6,
        _ => return -1,
    }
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
