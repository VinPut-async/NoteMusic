package com.example.audio

import android.util.Log

/**
 * JNI bridge to NoteCraft's native Rust DSP, NBS2 parser, and NCB1 codec (`libnotecraft_dsp.so`).
 *
 * Performs strict protocol-version verification, bounds checks, finite-float sanitization,
 * and byte-size caps on the Kotlin side before crossing JNI, matching the Rust guards.
 * Falls back seamlessly to Kotlin implementations when the `.so` is absent or outdated.
 */
object NativeRustDsp {
    private const val TAG = "NativeRustDsp"
    const val EXPECTED_PROTOCOL_VERSION = 2
    const val MAX_NBS_BYTES = 16 * 1024 * 1024
    const val MAX_NCB_PAYLOAD_BYTES = 128 * 1024 * 1024
    const val MAX_NCB_ENVELOPE_BYTES = 16 + MAX_NCB_PAYLOAD_BYTES
    const val MAX_RENDER_FRAMES = 16_384

    val isLibraryLoaded: Boolean = runCatching {
        System.loadLibrary("notecraft_dsp")
        runCatching { Log.i(TAG, "Loaded native Rust library (libnotecraft_dsp.so)") }
        true
    }.getOrElse { err ->
        runCatching { Log.i(TAG, "Rust library not bundled (${err.javaClass.simpleName}); using Kotlin fallback") }
        false
    }

    val protocolVersion: Int = if (isLibraryLoaded) {
        runCatching { nativeGetProtocolVersion() }.getOrDefault(0)
    } else {
        0
    }

    val isAvailable: Boolean = isLibraryLoaded && protocolVersion == EXPECTED_PROTOCOL_VERSION

    init {
        if (isLibraryLoaded && !isAvailable) {
            runCatching {
                Log.w(
                    TAG,
                    "Rust protocol mismatch (got v$protocolVersion, expected v$EXPECTED_PROTOCOL_VERSION); using Kotlin fallback"
                )
            }
        }
    }

    private fun sanitizeFloat(v: Float, fallback: Float, min: Float, max: Float): Float =
        if (v.isFinite()) v.coerceIn(min, max) else fallback

    fun createEngine(sampleRate: Int, maxVoices: Int): Long {
        if (!isAvailable) return 0L
        val safeSr = sampleRate.coerceIn(8_000, 192_000)
        val safeVoices = maxVoices.coerceIn(8, 128)
        return runCatching { nativeCreateEngine(safeSr, safeVoices) }.getOrDefault(0L)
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
        val b0 = sanitizeFloat(gainsDb.getOrElse(0) { 0f }, 0f, -12f, 12f)
        val b1 = sanitizeFloat(gainsDb.getOrElse(1) { 0f }, 0f, -12f, 12f)
        val b2 = sanitizeFloat(gainsDb.getOrElse(2) { 0f }, 0f, -12f, 12f)
        val b3 = sanitizeFloat(gainsDb.getOrElse(3) { 0f }, 0f, -12f, 12f)
        val b4 = sanitizeFloat(gainsDb.getOrElse(4) { 0f }, 0f, -12f, 12f)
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
        val safeInst = instrumentId.coerceIn(0, 19)
        val safeKey = key.coerceIn(-1, 87)
        val safeFreq = sanitizeFloat(frequency, 370f, 20f, 16_000f)
        val safePanL = sanitizeFloat(panL, 0f, 0f, 2f)
        val safePanR = sanitizeFloat(panR, 0f, 0f, 2f)
        runCatching {
            nativeTriggerNote(handle, safeInst, safeKey, safeFreq, safePanL, safePanR, if (synthMode) 1 else 0, seed)
        }
    }

    fun renderChunk(
        handle: Long,
        outPcm: ShortArray,
        frames: Int,
        eqEnabled: Boolean,
        duckGain: Float
    ): Int {
        if (handle == 0L || !isAvailable || frames <= 0) return 0
        val safeFrames = frames.coerceAtMost(MAX_RENDER_FRAMES).coerceAtMost(outPcm.size / 2)
        if (safeFrames <= 0) return 0
        val safeDuck = sanitizeFloat(duckGain, 1f, 0f, 1f)
        return runCatching { nativeRenderChunk(handle, outPcm, safeFrames, eqEnabled, safeDuck) }.getOrDefault(0)
    }

    fun readVisualizerFrame(
        handle: Long,
        outBars: FloatArray,
        outWave: FloatArray,
        outBlocks: FloatArray,
        outMeta: FloatArray
    ): Boolean {
        if (handle == 0L || !isAvailable) return false
        if (outBars.size < 24 || outWave.size < 48 || outBlocks.size < 8 || outMeta.size < 2) return false
        return runCatching { nativeGetVisualizerFrame(handle, outBars, outWave, outBlocks, outMeta) == 1 }
            .getOrDefault(false)
    }

    /** Parses `.nbs` binary bytes inside native Rust, returning packed `NBS2` packet or null. */
    fun parseNbsPacket(bytes: ByteArray): ByteArray? {
        if (!isAvailable || bytes.size < 6 || bytes.size > MAX_NBS_BYTES) return null
        return runCatching { nativeParseNbs(bytes) }.getOrNull()
    }

    /** Computes IEEE 802.3 CRC-32 in native Rust (returns -1 if unavailable or oversized). */
    fun crc32(data: ByteArray): Long {
        if (!isAvailable || data.size > MAX_NCB_PAYLOAD_BYTES) return -1L
        return runCatching { nativeCrc32(data) }.getOrDefault(-1L)
    }

    /** Wraps ZIP payload bytes into a CRC-protected `NCB1` envelope in native Rust. */
    fun wrapNcbEnvelope(payload: ByteArray, includesAudio: Boolean): ByteArray? {
        if (!isAvailable || payload.size > MAX_NCB_PAYLOAD_BYTES) return null
        return runCatching { nativeWrapNcb(payload, includesAudio) }.getOrNull()
    }

    /**
     * Verifies `NCB1` header, length, and CRC-32 in native Rust.
     * Returns positive header offset (bit 30 set if includesAudio), negative error code, or `null` if Rust unavailable.
     */
    fun verifyNcbEnvelope(ncbBytes: ByteArray): Int? {
        if (!isAvailable || ncbBytes.size > MAX_NCB_ENVELOPE_BYTES) return null
        return runCatching { nativeVerifyNcb(ncbBytes) }.getOrNull()
    }

    @JvmStatic private external fun nativeGetProtocolVersion(): Int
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
    @JvmStatic private external fun nativeParseNbs(rawBytes: ByteArray): ByteArray?
    @JvmStatic private external fun nativeCrc32(data: ByteArray): Long
    @JvmStatic private external fun nativeWrapNcb(payload: ByteArray, includesAudio: Boolean): ByteArray?
    @JvmStatic private external fun nativeVerifyNcb(ncbBytes: ByteArray): Int
}
