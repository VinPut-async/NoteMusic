package com.example.audio

import android.util.Log

/**
 * JNI bridge to NoteCraft's native Rust DSP engine (`libnotecraft_dsp.so`).
 *
 * When built with GitHub Actions / cargo-ndk, all 44.1kHz stereo synthesis,
 * 5-band Double-precision biquad EQ, and soft-knee limiting execute in native Rust
 * with zero GC pauses. When running in environments without the compiled `.so`
 * (e.g. preview builds without NDK), [isAvailable] is `false` and the engine
 * falls back seamlessly to [AudioSynthesizer].
 */
object NativeRustDsp {
    private const val TAG = "NativeRustDsp"

    val isAvailable: Boolean = runCatching {
        System.loadLibrary("notecraft_dsp")
        Log.i(TAG, "Loaded native Rust DSP library (libnotecraft_dsp.so)")
        true
    }.getOrElse { err ->
        Log.i(TAG, "Rust DSP library not bundled (${err.javaClass.simpleName}); using Kotlin DSP fallback")
        false
    }

    fun createEngine(sampleRate: Int, maxVoices: Int): Long {
        if (!isAvailable) return 0L
        return runCatching { nativeCreateEngine(sampleRate, maxVoices) }.getOrDefault(0L)
    }

    fun destroyEngine(handle: Long) {
        if (handle == 0L || !isAvailable) return
        runCatching { nativeDestroyEngine(handle) }
    }

    fun reset(handle: Long) {
        if (handle == 0L || !isAvailable) return
        runCatching { nativeReset(handle) }
    }

    fun updateEq(handle: Long, gainsDb: List<Float>) {
        if (handle == 0L || !isAvailable) return
        val b0 = gainsDb.getOrElse(0) { 0f }
        val b1 = gainsDb.getOrElse(1) { 0f }
        val b2 = gainsDb.getOrElse(2) { 0f }
        val b3 = gainsDb.getOrElse(3) { 0f }
        val b4 = gainsDb.getOrElse(4) { 0f }
        runCatching { nativeUpdateEq(handle, b0, b1, b2, b3, b4) }
    }

    fun triggerNote(
        handle: Long,
        instrumentId: Int,
        key: Int,
        frequency: Float,
        panL: Float,
        panR: Float,
        synthMode: Boolean,
        seed: Int
    ) {
        if (handle == 0L || !isAvailable) return
        nativeTriggerNote(handle, instrumentId, key, frequency, panL, panR, if (synthMode) 1 else 0, seed)
    }

    fun renderChunk(
        handle: Long,
        outPcm: ShortArray,
        frames: Int,
        eqEnabled: Boolean,
        duckGain: Float
    ): Int {
        if (handle == 0L || !isAvailable) return 0
        return nativeRenderChunk(handle, outPcm, frames, eqEnabled, duckGain)
    }

    fun readVisualizerFrame(
        handle: Long,
        outBars: FloatArray,
        outWave: FloatArray,
        outBlocks: FloatArray,
        outMeta: FloatArray
    ): Boolean {
        if (handle == 0L || !isAvailable) return false
        return nativeGetVisualizerFrame(handle, outBars, outWave, outBlocks, outMeta) == 1
    }

    @JvmStatic private external fun nativeCreateEngine(sampleRate: Int, maxVoices: Int): Long
    @JvmStatic private external fun nativeDestroyEngine(handle: Long)
    @JvmStatic private external fun nativeReset(handle: Long)
    @JvmStatic private external fun nativeUpdateEq(handle: Long, b0: Float, b1: Float, b2: Float, b3: Float, b4: Float)
    @JvmStatic private external fun nativeTriggerNote(
        handle: Long,
        instrumentId: Int,
        key: Int,
        frequency: Float,
        panL: Float,
        panR: Float,
        synthMode: Int,
        seed: Int
    )
    @JvmStatic private external fun nativeRenderChunk(
        handle: Long,
        outPcm: ShortArray,
        frames: Int,
        eqEnabled: Boolean,
        duckGain: Float
    ): Int
    @JvmStatic private external fun nativeGetVisualizerFrame(
        handle: Long,
        outBars: FloatArray,
        outWave: FloatArray,
        outBlocks: FloatArray,
        outMeta: FloatArray
    ): Int
}
