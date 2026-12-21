package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * Ultra-fast, zero-allocation dual-mode PCM synthesizer for Note Block Studio (.nbs) & MIDI.
 *
 * Optimizations:
 *  - Precomputed 2048-entry sine wavetable (eliminates per-sample sin() calls)
 *  - Multiplicative exponential envelope recurrence (eliminates per-sample exp()/pow())
 *  - Inline Xorshift32 noise generator (eliminates Random allocations)
 *  - Primitive Float DSP & reusable Voice pool slots (zero GC pressure in audio loop)
 *  - Soft-knee master limiter + headroom scaling (eliminates digital clipping distortion)
 *  - Thread-safe dirty-flagged 5-band biquad EQ (zero Pair allocations, zero zipper pops)
 */
object AudioSynthesizer {
    const val SAMPLE_RATE = 44100
    private const val INV_SR = 1f / SAMPLE_RATE
    private const val TABLE_SIZE = 2048
    private const val TABLE_MASK = TABLE_SIZE - 1
    private val SIN_TABLE = FloatArray(TABLE_SIZE) { i ->
        sin((i.toDouble() / TABLE_SIZE) * 2.0 * PI).toFloat()
    }

    /** Fast lookup where [phase01] is normalized cycle position (wraps automatically). */
    fun fastSin(phase01: Float): Float {
        val idx = ((phase01 * TABLE_SIZE).toInt()) and TABLE_MASK
        return SIN_TABLE[idx]
    }

    /**
     * Smooth, strictly monotonic C1 soft-knee limiter tuned with TWS/Bluetooth headroom.
     * Linear up to 0.56 and saturates asymptotically toward ±0.84 (-1.5 dBFS) so lossy
     * Bluetooth SBC/AAC encoders never distort on inter-sample peaks.
     */
    fun softLimit(x: Float): Float {
        if (!x.isFinite()) return 0f
        val ax = abs(x)
        if (ax <= 0.56f) return x
        val d = ax - 0.56f
        val mag = 0.56f + 0.28f * (d / (d + 0.28f))
        return if (x >= 0f) mag else -mag
    }

    /** First-order stereo DC blocker (~15 Hz high-pass) preventing TWS driver buzz/distortion. */
    class DcBlocker(sampleRate: Int = SAMPLE_RATE) {
        private val r = (1.0 - (2.0 * PI * 15.0 / sampleRate.coerceAtLeast(8000))).toFloat().coerceIn(0.95f, 0.999f)
        private var prevInL = 0f
        private var prevOutL = 0f
        private var prevInR = 0f
        private var prevOutR = 0f

        fun processL(x: Float): Float {
            val y = x - prevInL + r * prevOutL
            prevInL = x
            prevOutL = if (y.isFinite()) y else 0f
            return prevOutL
        }

        fun processR(x: Float): Float {
            val y = x - prevInR + r * prevOutR
            prevInR = x
            prevOutR = if (y.isFinite()) y else 0f
            return prevOutR
        }

        fun reset() {
            prevInL = 0f; prevOutL = 0f; prevInR = 0f; prevOutR = 0f
        }
    }

    /**
     * Exact pitch frequency for an NBS key (key 45 = F#4 = 369.99 Hz) plus fine cents offset.
     */
    fun nbsKeyToFrequency(key: Int, pitchCents: Int = 0): Float {
        val semiOffset = (key - 45) + (pitchCents / 100.0)
        return (369.9944227116344 * 2.0.pow(semiOffset / 12.0)).toFloat()
    }

    /**
     * Reusable voice slot stored in a fixed pool so zero objects are allocated during playback.
     */
    class VoiceSlot {
        var active = false
        var instrument = NbsInstrument.HARP
        var mode = SoundEngineMode.MINECRAFT
        var samplePos = 0
        var maxSamples = 1
        var attackSamples = 1
        var attackStep = 1f
        var env = 0f
        var decayMul = 0.999f
        var pitchEnv = 0f
        var pitchDecayMul = 0.999f
        var fadeOutGain = 1f
        var fadingOut = false

        var phase1 = 0f
        var phase2 = 0f
        var phaseInc1 = 0f
        var phaseInc2 = 0f
        var vibPhase = 0f
        var baseGain = 0.25f
        var gainL = 0.2f
        var gainR = 0.2f
        var noiseState = 0x12345678
        var brightness = 1f
        var subEnabled = false
        var harmDecayEnv = 1f
        var harmDecayMul = 0.9995f
        var fadeOutStart = 1

        private var slotSampleRate: Int = SAMPLE_RATE
        private var slotInvSr: Float = INV_SR

        fun trigger(
            inst: NbsInstrument,
            key: Int,
            frequency: Float,
            panL: Float,
            panR: Float,
            engineMode: SoundEngineMode,
            seed: Int,
            sampleRate: Int = SAMPLE_RATE
        ) {
            slotSampleRate = sampleRate.coerceAtLeast(8000)
            slotInvSr = 1f / slotSampleRate
            val INV_SR = slotInvSr
            val SAMPLE_RATE = slotSampleRate
            active = true
            fadingOut = false
            fadeOutGain = 1f
            instrument = inst
            mode = engineMode
            samplePos = 0
            phase1 = 0f
            phase2 = 0f
            vibPhase = 0f
            noiseState = if (seed == 0) 0x6D2B79F5 else seed
            harmDecayEnv = 1f

            val durSec: Float
            val attackSec: Float
            val decayRate: Float

            if (engineMode == SoundEngineMode.MINECRAFT) {
                when (inst) {
                    NbsInstrument.HARP -> {
                        phaseInc1 = frequency * INV_SR
                        durSec = 0.62f; attackSec = 0.004f; decayRate = 6.2f; baseGain = 0.34f
                    }
                    NbsInstrument.DOUBLE_BASS -> {
                        phaseInc1 = (frequency * 0.25f) * INV_SR
                        durSec = 0.62f; attackSec = 0.005f; decayRate = 5.4f; baseGain = 0.44f
                    }
                    NbsInstrument.BASS_DRUM -> {
                        phaseInc1 = (48f * (frequency / 370f).coerceIn(0.6f, 1.5f)) * INV_SR
                        pitchEnv = 140f * INV_SR
                        pitchDecayMul = exp(-28.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.28f; attackSec = 0.002f; decayRate = 13.0f; baseGain = 0.52f
                    }
                    NbsInstrument.SNARE -> {
                        phaseInc1 = (190f * (frequency / 370f).coerceIn(0.7f, 1.6f)) * INV_SR
                        durSec = 0.24f; attackSec = 0.001f; decayRate = 22.0f; baseGain = 0.38f
                        harmDecayMul = exp(-14.0 / SAMPLE_RATE).toFloat()
                    }
                    NbsInstrument.CLICK -> {
                        phaseInc1 = 2800f * INV_SR
                        durSec = 0.09f; attackSec = 0.001f; decayRate = 80.0f; baseGain = 0.24f
                    }
                    NbsInstrument.GUITAR -> {
                        phaseInc1 = (frequency * 0.5f) * INV_SR
                        durSec = 0.62f; attackSec = 0.004f; decayRate = 5.8f; baseGain = 0.32f
                    }
                    NbsInstrument.FLUTE -> {
                        phaseInc1 = (frequency * 2f) * INV_SR
                        durSec = 0.80f; attackSec = 0.022f; decayRate = 3.8f; baseGain = 0.24f
                    }
                    NbsInstrument.BELL -> {
                        val f = frequency * 2f
                        phaseInc1 = f * INV_SR
                        phaseInc2 = (f * 2.756f) * INV_SR
                        harmDecayMul = exp(-6.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.82f; attackSec = 0.002f; decayRate = 4.5f; baseGain = 0.22f
                    }
                    NbsInstrument.CHIME -> {
                        val f = frequency * 4f
                        phaseInc1 = f * INV_SR
                        phaseInc2 = (f * 2.01f) * INV_SR
                        harmDecayMul = exp(-8.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.78f; attackSec = 0.002f; decayRate = 4.8f; baseGain = 0.16f
                    }
                    NbsInstrument.XYLOPHONE -> {
                        phaseInc1 = (frequency * 2f) * INV_SR
                        harmDecayMul = exp(-18.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.42f; attackSec = 0.001f; decayRate = 13.5f; baseGain = 0.28f
                    }
                    NbsInstrument.IRON_XYLOPHONE -> {
                        phaseInc1 = frequency * INV_SR
                        phaseInc2 = (frequency * 3.98f) * INV_SR
                        harmDecayMul = exp(-12.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.65f; attackSec = 0.002f; decayRate = 6.2f; baseGain = 0.26f
                    }
                    NbsInstrument.COW_BELL -> {
                        phaseInc1 = (frequency * 1.44f) * INV_SR
                        phaseInc2 = (frequency * 2.10f) * INV_SR
                        durSec = 0.36f; attackSec = 0.002f; decayRate = 12.0f; baseGain = 0.18f
                    }
                    NbsInstrument.DIDGERIDOO -> {
                        phaseInc1 = (frequency * 0.25f) * INV_SR
                        durSec = 0.72f; attackSec = 0.015f; decayRate = 4.0f; baseGain = 0.32f
                    }
                    NbsInstrument.BIT -> {
                        phaseInc1 = frequency * INV_SR
                        durSec = 0.54f; attackSec = 0.002f; decayRate = 6.8f; baseGain = 0.17f
                    }
                    NbsInstrument.BANJO -> {
                        phaseInc1 = frequency * INV_SR
                        durSec = 0.50f; attackSec = 0.002f; decayRate = 8.2f; baseGain = 0.28f
                    }
                    NbsInstrument.PLING -> {
                        phaseInc1 = frequency * INV_SR
                        harmDecayMul = exp(-4.5 / SAMPLE_RATE).toFloat()
                        durSec = 0.70f; attackSec = 0.002f; decayRate = 4.8f; baseGain = 0.32f
                    }
                    NbsInstrument.TRUMPET,
                    NbsInstrument.TRUMPET_EXPOSED,
                    NbsInstrument.TRUMPET_WEATHERED,
                    NbsInstrument.TRUMPET_OXIDIZED -> {
                        phaseInc1 = frequency * INV_SR
                        brightness = when (inst) {
                            NbsInstrument.TRUMPET -> 0.85f
                            NbsInstrument.TRUMPET_EXPOSED -> 0.72f
                            NbsInstrument.TRUMPET_WEATHERED -> 0.56f
                            else -> 0.42f
                        }
                        durSec = 0.80f; attackSec = 0.020f; decayRate = 3.5f; baseGain = 0.24f
                    }
                }
            } else {
                // Synthesized mode: warm detuned polyphonic stereo synth
                when (inst) {
                    NbsInstrument.BASS_DRUM -> {
                        phaseInc1 = 42f * INV_SR
                        pitchEnv = 180f * INV_SR
                        pitchDecayMul = exp(-30.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.30f; attackSec = 0.001f; decayRate = 10.5f; baseGain = 0.54f
                    }
                    NbsInstrument.SNARE -> {
                        phaseInc1 = 220f * INV_SR
                        harmDecayMul = exp(-10.0 / SAMPLE_RATE).toFloat()
                        durSec = 0.26f; attackSec = 0.001f; decayRate = 17.0f; baseGain = 0.36f
                    }
                    NbsInstrument.CLICK -> {
                        phaseInc1 = 4200f * INV_SR
                        durSec = 0.09f; attackSec = 0.001f; decayRate = 65.0f; baseGain = 0.22f
                    }
                    else -> {
                        val oct = when (inst) {
                            NbsInstrument.DOUBLE_BASS, NbsInstrument.DIDGERIDOO -> 0.5f
                            NbsInstrument.CHIME -> 2.0f
                            else -> 1.0f
                        }
                        val f = (frequency * oct).coerceIn(32f, 4800f)
                        val detune = when (inst) {
                            NbsInstrument.BIT -> 1.008f
                            else -> 1.0045f
                        }
                        phaseInc1 = f * INV_SR
                        phaseInc2 = (f * detune) * INV_SR
                        subEnabled = f >= 160f
                        harmDecayMul = exp(-3.0 / SAMPLE_RATE).toFloat()
                        attackSec = when (inst) {
                            NbsInstrument.FLUTE -> 0.028f
                            NbsInstrument.BELL, NbsInstrument.CHIME -> 0.004f
                            else -> 0.010f
                        }
                        decayRate = when (inst) {
                            NbsInstrument.DOUBLE_BASS, NbsInstrument.GUITAR -> 3.2f
                            NbsInstrument.XYLOPHONE, NbsInstrument.BANJO -> 5.8f
                            else -> 2.8f
                        }
                        durSec = 0.92f
                        baseGain = 0.24f
                    }
                }
            }

            maxSamples = (durSec * SAMPLE_RATE).toInt().coerceAtLeast(64)
            attackSamples = (attackSec * SAMPLE_RATE).toInt().coerceAtLeast(1)
            attackStep = 1f / attackSamples
            env = 0f
            decayMul = exp(-decayRate.toDouble() / SAMPLE_RATE).toFloat()
            fadeOutStart = (maxSamples * 0.85f).toInt().coerceAtLeast(1)
            gainL = panL * baseGain
            gainR = panR * baseGain
            // Ensure key parameter is used safely for debug clarity
            if (key < 0) active = false
        }

        fun requestSoftSteal() {
            fadingOut = true
        }

        @Suppress("NOTHING_TO_INLINE")
        private inline fun nextNoise(): Float {
            var x = noiseState
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            noiseState = x
            return (x and 0xFFFF) * (2f / 65535f) - 1f
        }

        fun renderSample(): Float {
            if (!active) return 0f
            if (samplePos >= maxSamples) {
                active = false
                return 0f
            }

            // Fast linear attack + exponential decay recurrence
            if (samplePos < attackSamples) {
                env += attackStep
                if (env > 1f) env = 1f
            } else {
                env *= decayMul
            }

            // Smooth tail / voice-steal fade-out (eliminates clicks/pops)
            var outEnv = env
            if (samplePos >= fadeOutStart) {
                val tail = (maxSamples - samplePos).toFloat() / (maxSamples - fadeOutStart).coerceAtLeast(1)
                outEnv *= tail
            }
            if (fadingOut) {
                fadeOutGain -= 0.008f // ~2.8ms smooth release
                if (fadeOutGain <= 0f) {
                    active = false
                    return 0f
                }
                outEnv *= fadeOutGain
            }
            samplePos++
            harmDecayEnv *= harmDecayMul

            val raw = if (mode == SoundEngineMode.MINECRAFT) {
                renderMc()
            } else {
                renderSynth()
            }

            // Auto-retire inaudible voices early to save CPU
            if (samplePos > attackSamples && env < 0.002f) {
                active = false
            }
            return raw * outEnv
        }

        private fun renderMc(): Float {
            val p1 = phase1
            return when (instrument) {
                NbsInstrument.HARP -> {
                    phase1 = p1 + phaseInc1
                    fastSin(p1) * 0.72f + fastSin(p1 * 2f) * 0.22f + fastSin(p1 * 3f) * 0.07f
                }
                NbsInstrument.DOUBLE_BASS -> {
                    phase1 = p1 + phaseInc1
                    fastSin(p1) * 0.78f + fastSin(p1 * 2f) * 0.22f + fastSin(p1 * 3f) * 0.08f
                }
                NbsInstrument.BASS_DRUM -> {
                    phase1 = p1 + phaseInc1 + pitchEnv
                    pitchEnv *= pitchDecayMul
                    fastSin(p1) + nextNoise() * 0.16f * pitchEnv * 200f
                }
                NbsInstrument.SNARE -> {
                    phase1 = p1 + phaseInc1
                    nextNoise() * 0.72f + fastSin(p1) * 0.34f * harmDecayEnv
                }
                NbsInstrument.CLICK -> {
                    phase1 = p1 + phaseInc1
                    nextNoise() * 0.75f + fastSin(p1) * 0.25f
                }
                NbsInstrument.GUITAR -> {
                    phase1 = p1 + phaseInc1
                    fastSin(p1) * 0.58f + fastSin(p1 * 2f) * 0.26f + fastSin(p1 * 3f) * 0.12f
                }
                NbsInstrument.FLUTE -> {
                    vibPhase += 5.2f * slotInvSr
                    phase1 = p1 + phaseInc1 * (1f + fastSin(vibPhase) * 0.004f)
                    fastSin(p1) * 0.86f + fastSin(p1 * 2f) * 0.11f + nextNoise() * 0.03f
                }
                NbsInstrument.BELL -> {
                    val p2 = phase2
                    phase1 = p1 + phaseInc1
                    phase2 = p2 + phaseInc2
                    fastSin(p1) * 0.68f + fastSin(p2) * 0.26f * harmDecayEnv
                }
                NbsInstrument.CHIME -> {
                    val p2 = phase2
                    phase1 = p1 + phaseInc1
                    phase2 = p2 + phaseInc2
                    fastSin(p1) * 0.72f + fastSin(p2) * 0.28f * harmDecayEnv
                }
                NbsInstrument.XYLOPHONE -> {
                    phase1 = p1 + phaseInc1
                    fastSin(p1) * 0.76f + fastSin(p1 * 3f) * 0.24f * harmDecayEnv
                }
                NbsInstrument.IRON_XYLOPHONE -> {
                    val p2 = phase2
                    phase1 = p1 + phaseInc1
                    phase2 = p2 + phaseInc2
                    fastSin(p1) * 0.70f + fastSin(p1 * 2f) * 0.22f + fastSin(p2) * 0.10f * harmDecayEnv
                }
                NbsInstrument.COW_BELL -> {
                    val p2 = phase2
                    phase1 = p1 + phaseInc1
                    phase2 = p2 + phaseInc2
                    val sq1 = if (fastSin(p1) >= 0f) 0.45f else -0.45f
                    val sq2 = if (fastSin(p2) >= 0f) 0.30f else -0.30f
                    sq1 + sq2
                }
                NbsInstrument.DIDGERIDOO -> {
                    vibPhase += 7.0f * slotInvSr
                    phase1 = p1 + phaseInc1
                    val mod = 0.5f + 0.5f * fastSin(vibPhase)
                    fastSin(p1) * 0.65f + fastSin(p1 * 2f) * 0.28f * mod + fastSin(p1 * 3f) * 0.12f
                }
                NbsInstrument.BIT -> {
                    phase1 = p1 + phaseInc1
                    val sq = if (fastSin(p1) >= 0f) 0.55f else -0.55f
                    val frac = p1 - p1.toInt()
                    val tri = if (frac < 0.5f) (frac * 4f - 1f) else (3f - frac * 4f)
                    sq * 0.65f + tri * 0.35f
                }
                NbsInstrument.BANJO -> {
                    phase1 = p1 + phaseInc1
                    fastSin(p1) * 0.52f + fastSin(p1 * 2f) * 0.28f + fastSin(p1 * 3f) * 0.18f + fastSin(p1 * 4f) * 0.08f
                }
                NbsInstrument.PLING -> {
                    phase1 = p1 + phaseInc1
                    fastSin(p1) * 0.68f + fastSin(p1 * 2f) * 0.26f * harmDecayEnv + fastSin(p1 * 4f) * 0.10f * harmDecayEnv * harmDecayEnv
                }
                NbsInstrument.TRUMPET,
                NbsInstrument.TRUMPET_EXPOSED,
                NbsInstrument.TRUMPET_WEATHERED,
                NbsInstrument.TRUMPET_OXIDIZED -> {
                    phase1 = p1 + phaseInc1
                    val b = brightness
                    val b2 = b * b
                    fastSin(p1) * 0.52f +
                        fastSin(p1 * 2f) * (0.28f * b) +
                        fastSin(p1 * 3f) * (0.18f * b2) +
                        fastSin(p1 * 4f) * (0.12f * b2 * b)
                }
            }
        }

        private fun renderSynth(): Float {
            val p1 = phase1
            if (instrument == NbsInstrument.BASS_DRUM) {
                phase1 = p1 + phaseInc1 + pitchEnv
                pitchEnv *= pitchDecayMul
                return fastSin(p1)
            }
            if (instrument == NbsInstrument.SNARE) {
                phase1 = p1 + phaseInc1
                return nextNoise() * 0.74f + fastSin(p1) * 0.35f * harmDecayEnv
            }
            if (instrument == NbsInstrument.CLICK) {
                phase1 = p1 + phaseInc1
                return nextNoise() * 0.68f + fastSin(p1) * 0.28f
            }

            val p2 = phase2
            vibPhase += 4.8f * slotInvSr
            val vib = 1f + fastSin(vibPhase) * 0.0022f
            phase1 = p1 + phaseInc1 * vib
            phase2 = p2 + phaseInc2 * vib

            val osc1 = fastSin(p1) * 0.46f + fastSin(p1 * 2f) * 0.20f + fastSin(p1 * 3f) * 0.09f * harmDecayEnv
            val osc2 = fastSin(p2) * 0.34f + fastSin(p2 * 2f) * 0.14f
            val sub = if (subEnabled) fastSin(p1 * 0.5f) * 0.16f else 0f
            return osc1 + osc2 + sub
        }
    }

    /**
     * Zero-allocation, primitive Float 5-band biquad peaking EQ filter.
     * Parameter updates are buffered and applied safely inside the audio thread.
     */
    class FiveBandEqualizer(private val sampleRate: Double = SAMPLE_RATE.toDouble()) {
        private class Biquad {
            var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
            var z1L = 0.0; var z2L = 0.0
            var z1R = 0.0; var z2R = 0.0

            fun setPeaking(freq: Double, q: Double, gainDb: Double, sr: Double) {
                if (abs(gainDb) < 0.05) {
                    b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
                    return
                }
                val a = 10.0.pow(gainDb / 40.0)
                val w0 = 2.0 * PI * freq.coerceIn(20.0, sr * 0.45) / sr
                val alpha = sin(w0) / (2.0 * q)
                val cosw0 = cos(w0)

                val nb0 = 1.0 + alpha * a
                val nb1 = -2.0 * cosw0
                val nb2 = 1.0 - alpha * a
                val na0 = 1.0 + alpha / a
                val na1 = -2.0 * cosw0
                val na2 = 1.0 - alpha / a

                b0 = nb0 / na0
                b1 = nb1 / na0
                b2 = nb2 / na0
                a1 = na1 / na0
                a2 = na2 / na0
            }

            fun processL(x: Double): Double {
                val input = if (x.isFinite()) x else 0.0
                val y = b0 * input + z1L
                if (!y.isFinite()) {
                    z1L = 0.0; z2L = 0.0
                    return 0.0
                }
                z1L = b1 * input - a1 * y + z2L
                z2L = b2 * input - a2 * y
                return y
            }

            fun processR(x: Double): Double {
                val input = if (x.isFinite()) x else 0.0
                val y = b0 * input + z1R
                if (!y.isFinite()) {
                    z1R = 0.0; z2R = 0.0
                    return 0.0
                }
                z1R = b1 * input - a1 * y + z2R
                z2R = b2 * input - a2 * y
                return y
            }

            fun reset() {
                z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
            }
        }

        private val bands = Array(5) { Biquad() }
        private val pendingGains = FloatArray(5)
        @Volatile private var dirty = false

        fun updateGains(gainsDb: List<Float>) {
            for (i in 0 until 5) {
                val raw = gainsDb.getOrElse(i) { 0f }
                pendingGains[i] = if (raw.isFinite()) raw.coerceIn(-12f, 12f) else 0f
            }
            dirty = true
        }

        fun applyPendingIfDirty() {
            if (!dirty) return
            dirty = false
            val qs = doubleArrayOf(0.9, 1.2, 1.2, 1.2, 0.9)
            for (i in 0 until 5) {
                bands[i].setPeaking(EqPresets.BAND_FREQS[i].toDouble(), qs[i], pendingGains[i].toDouble(), sampleRate)
            }
        }

        fun processLeft(sample: Float): Float {
            var s = sample.toDouble()
            for (i in 0 until 5) s = bands[i].processL(s)
            return s.toFloat()
        }

        fun processRight(sample: Float): Float {
            var s = sample.toDouble()
            for (i in 0 until 5) s = bands[i].processR(s)
            return s.toFloat()
        }

        fun reset() = bands.forEach { it.reset() }
    }

    fun panLeft(panning: Int, velocity: Int, layerVolume: Int): Float {
        val vol = (velocity * 0.01f).coerceIn(0f, 1f) * (layerVolume * 0.01f).coerceIn(0f, 1f)
        val p = ((panning - 100) * 0.01f).coerceIn(-1f, 1f)
        val angle01 = (p + 1f) * 0.125f + 0.25f // cos(x) == sin(x + pi/2)
        return fastSin(angle01) * vol
    }

    fun panRight(panning: Int, velocity: Int, layerVolume: Int): Float {
        val vol = (velocity * 0.01f).coerceIn(0f, 1f) * (layerVolume * 0.01f).coerceIn(0f, 1f)
        val p = ((panning - 100) * 0.01f).coerceIn(-1f, 1f)
        val angle01 = (p + 1f) * 0.125f
        return fastSin(angle01) * vol
    }
}
