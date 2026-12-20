//! JNI bridge exposing NoteCraft's native Rust DSP engine to Kotlin.

mod dsp;

use dsp::DspEngine;
use jni::objects::{JClass, JFloatArray, JShortArray};
use jni::sys::{jboolean, jfloat, jint, jlong, JNI_TRUE};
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
    let mut stack_buf = [0i16; 4096]; // Covers default 2048 stereo frames on stack (zero heap alloc!)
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
