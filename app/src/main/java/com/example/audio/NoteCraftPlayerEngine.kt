package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class ActiveNoteBlockVisual(
    val instrumentId: Int,
    val colorHex: Long,
    val key: Int,
    val energy: Float
)

data class VisualizerSnapshot(
    val bars: FloatArray = FloatArray(24) { 0.06f },
    val waveform: FloatArray = FloatArray(48) { 0f },
    val blocks: FloatArray = FloatArray(8) { 0.06f },
    val activeColors: LongArray = LongArray(8) { 0xFF10B981L },
    val activeColorCount: Int = 0,
    val peakEnergy: Float = 0f,
    val pulse: Float = 0f,
    val fromRust: Boolean = false,
    val frameId: Long = 0L
)

data class PlaybackEngineState(
    val isPlaying: Boolean = false,
    val isPreparing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val currentTick: Int = 0,
    val totalTicks: Int = 0,
    val speedMultiplier: Float = 1.0f,
    val baseBpm: Float = 150f,
    val soundMode: SoundEngineMode = SoundEngineMode.MINECRAFT,
    val eqEnabled: Boolean = true,
    val eqGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val activeVoiceCount: Int = 0,
    val errorMessage: String? = null
)

/**
 * High-precision playback engine:
 *  - .nbs / .mid / .midi run on a dedicated real-time java.lang.Thread (THREAD_PRIORITY_AUDIO)
 *    isolated from Dispatchers.IO contention, with a 64-voice zero-allocation pool, O(1) tick lookup,
 *    Double-precision 5-band biquad EQ, and soft-knee limiter.
 *  - .ogg / .opus run on Android MediaPlayer with PlaybackParams tempo & system Equalizer.
 *  - Throttles progress/visualizer updates strictly when visible to keep UI locked at 60/120 FPS.
 */
class NoteCraftPlayerEngine(
    private val context: Context,
    private val onTrackCompleted: () -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(PlaybackEngineState())
    val state: StateFlow<PlaybackEngineState> = _state.asStateFlow()

    private val _visualizer = MutableStateFlow(VisualizerSnapshot())
    val visualizer: StateFlow<VisualizerSnapshot> = _visualizer.asStateFlow()

    private var currentSequence: ParsedSequence? = null
    private var currentFormat: AudioFileFormat = AudioFileFormat.NBS
    private var tickArray: Array<Array<NoteEvent>?>? = null
    private var notesByTickMap: Map<Int, List<NoteEvent>> = emptyMap()
    private var layerVolumes: IntArray = IntArray(0)
    private var layerStereos: IntArray = IntArray(0)
    private var layerLocked: BooleanArray = BooleanArray(0)

    private val audioThreadLock = Any()
    private var audioThread: Thread? = null
    private var mediaProgressJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var mediaEqualizer: Equalizer? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                duckGainVolatile = 1f
                runCatching { mediaPlayer?.setVolume(1f, 1f) }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                duckGainVolatile = 0.28f
                runCatching { mediaPlayer?.setVolume(0.28f, 0.28f) }
            }
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                pause()
            }
        }
    }

    @Volatile private var seekTargetTick: Int = -1
    @Volatile private var playingFlag = false
    private val stopToken = AtomicInteger(0)
    @Volatile private var currentTickVolatile = 0
    @Volatile private var speedMultiplierVolatile = 1.0f
    @Volatile private var soundModeVolatile = SoundEngineMode.MINECRAFT
    @Volatile private var eqEnabledVolatile = true
    @Volatile private var eqGainsVolatile = listOf(0f, 0f, 0f, 0f, 0f)
    @Volatile private var eqVersionVolatile = 0
    @Volatile private var duckGainVolatile = 1.0f
    @Volatile private var visualizerVisible = false
    @Volatile private var appForeground = true

    private var lastBtState = false
    private val audioDeviceCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                handleAudioRouteChanged()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                handleAudioRouteChanged()
            }
        }
    } else null

    init {
        lastBtState = isBluetoothAudioOutput()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioDeviceCallback != null) {
            runCatching { audioManager?.registerAudioDeviceCallback(audioDeviceCallback, null) }
        }
    }

    private fun isBluetoothAudioOutput(): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { dev ->
                    dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                        dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            (dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                dev.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                                dev.type == AudioDeviceInfo.TYPE_BLE_BROADCAST))
                }
            } else {
                @Suppress("DEPRECATION")
                am.isBluetoothA2dpOn || am.isBluetoothScoOn
            }
        }.getOrDefault(false)
    }

    private fun preferredOutputSampleRate(btActive: Boolean): Int {
        if (!btActive) return AudioSynthesizer.SAMPLE_RATE
        val raw = runCatching {
            audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
        }.getOrNull()
        return if (raw == 48000 || raw == 44100) raw else AudioSynthesizer.SAMPLE_RATE
    }

    private fun handleAudioRouteChanged() {
        val btNow = isBluetoothAudioOutput()
        if (btNow == lastBtState) return
        lastBtState = btNow
        applyMediaEqualizer()
        // Smoothly rebuild AudioTrack with TWS-safe rate & buffer if playing a sequence when earbuds connect
        if (playingFlag && currentFormat.isSequence) {
            val seq = currentSequence ?: return
            val newToken = stopToken.incrementAndGet()
            stopAudioThread(joinTimeoutMs = 120L)
            if (playingFlag && currentFormat.isSequence && stopToken.get() == newToken) {
                startDedicatedAudioThread(seq, newToken)
            }
        }
    }

    fun setVisualizerVisible(visible: Boolean) {
        visualizerVisible = visible
    }

    fun setAppForeground(foreground: Boolean) {
        appForeground = foreground
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusListener)
            }
        }
    }

    fun loadSequence(sequence: ParsedSequence, autoPlay: Boolean = true) {
        stopInternal()
        currentFormat = sequence.sourceFormat
        currentSequence = sequence

        // Precompute fast O(1) layer metadata arrays
        val maxLayer = max(
            sequence.layers.maxOfOrNull { it.index } ?: 0,
            sequence.notes.maxOfOrNull { it.layer } ?: 0
        ).coerceIn(0, 512)
        val vols = IntArray(maxLayer + 1) { 100 }
        val stereos = IntArray(maxLayer + 1) { 100 }
        val locked = BooleanArray(maxLayer + 1) { false }
        for (layer in sequence.layers) {
            if (layer.index in vols.indices) {
                vols[layer.index] = layer.volume.coerceIn(0, 100)
                stereos[layer.index] = layer.stereo.coerceIn(0, 200)
                locked[layer.index] = layer.locked
            }
        }
        layerVolumes = vols
        layerStereos = stereos
        layerLocked = locked

        // Build O(1) tick array for normal song lengths so audio loop performs ZERO map hashing
        val grouped = sequence.notes.groupBy { it.tick }
        if (sequence.lengthTicks in 0..24000) {
            val arr = arrayOfNulls<Array<NoteEvent>>(sequence.lengthTicks + 1)
            for ((tick, list) in grouped) {
                if (tick in arr.indices) arr[tick] = list.toTypedArray()
            }
            tickArray = arr
            notesByTickMap = emptyMap()
        } else {
            tickArray = null
            notesByTickMap = grouped
        }

        currentTickVolatile = 0
        seekTargetTick = -1

        _state.update {
            it.copy(
                isPlaying = false,
                isPreparing = false,
                positionMs = 0L,
                durationMs = sequence.durationMs,
                currentTick = 0,
                totalTicks = sequence.lengthTicks,
                baseBpm = sequence.baseBpm,
                activeVoiceCount = 0,
                errorMessage = if (sequence.notes.isEmpty()) "No playable notes found in this file." else null
            )
        }
        if (autoPlay && sequence.notes.isNotEmpty()) {
            play()
        }
    }

    fun loadAudioFile(filePath: String, format: AudioFileFormat, autoPlay: Boolean = true) {
        stopInternal()
        currentSequence = null
        currentFormat = format
        _state.update { it.copy(isPreparing = true, errorMessage = null, positionMs = 0L, currentTick = 0, totalTicks = 0) }

        val file = File(filePath)
        if (!file.exists()) {
            _state.update { it.copy(isPreparing = false, errorMessage = "Audio file not found.") }
            return
        }

        var createdMp: MediaPlayer? = null
        runCatching {
            val mp = MediaPlayer().also { createdMp = it }.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(context, Uri.fromFile(file))
                prepare()
                setOnCompletionListener {
                    playingFlag = false
                    abandonAudioFocus()
                    _state.update { s -> s.copy(isPlaying = false, positionMs = s.durationMs) }
                    onTrackCompleted()
                }
                setOnErrorListener { _, what, extra ->
                    playingFlag = false
                    _state.update { s ->
                        s.copy(isPlaying = false, isPreparing = false, errorMessage = "Playback error ($what/$extra)")
                    }
                    true
                }
            }
            mediaPlayer = mp
            attachMediaEqualizer(mp.audioSessionId)
            applyMediaPlaybackSpeed(speedMultiplierVolatile)

            _state.update {
                it.copy(
                    isPreparing = false,
                    durationMs = mp.duration.toLong().coerceAtLeast(0L),
                    baseBpm = 120f
                )
            }
            if (autoPlay) play()
        }.onFailure { err ->
            if (mediaPlayer !== createdMp) {
                runCatching { createdMp?.release() }
            }
            _state.update {
                it.copy(isPreparing = false, errorMessage = "Cannot play ${format.label}: ${err.message}")
            }
        }
    }

    fun play() {
        if (playingFlag) return
        requestAudioFocus()
        duckGainVolatile = 1f
        if (currentFormat.isSequence) {
            val seq = currentSequence ?: return
            if (seq.notes.isEmpty()) return
            playingFlag = true
            val myToken = stopToken.incrementAndGet()
            stopAudioThread(joinTimeoutMs = 120L)
            _state.update { it.copy(isPlaying = true, errorMessage = null) }
            startDedicatedAudioThread(seq, myToken)
        } else {
            val mp = mediaPlayer ?: return
            runCatching {
                mp.setVolume(1f, 1f)
                applyMediaPlaybackSpeed(speedMultiplierVolatile)
                mp.start()
                playingFlag = true
                _state.update { it.copy(isPlaying = true, errorMessage = null) }
                startMediaProgressLoop()
            }.onFailure { err ->
                abandonAudioFocus()
                _state.update { it.copy(errorMessage = "Playback start failed: ${err.message}") }
            }
        }
    }

    fun pause() {
        playingFlag = false
        stopToken.incrementAndGet()
        stopAudioThread(joinTimeoutMs = 120L)
        mediaProgressJob?.cancel()
        mediaProgressJob = null
        runCatching { mediaPlayer?.takeIf { it.isPlaying }?.pause() }
        abandonAudioFocus()
        _state.update { it.copy(isPlaying = false, activeVoiceCount = 0) }
        decayVisualizer()
    }

    fun togglePlayPause() {
        if (playingFlag) pause() else play()
    }

    fun seekToMs(ms: Long) {
        if (currentFormat.isSequence) {
            val seq = currentSequence ?: return
            val targetTick = ((ms / 1000f) * seq.tempoTps).toInt().coerceIn(0, max(seq.lengthTicks, 0))
            currentTickVolatile = targetTick
            seekTargetTick = targetTick
            _state.update { it.copy(positionMs = ms.coerceIn(0L, seq.durationMs), currentTick = targetTick) }
        } else {
            val mp = mediaPlayer ?: return
            val clamped = ms.toInt().coerceIn(0, max(mp.duration, 0))
            runCatching { mp.seekTo(clamped) }
            _state.update { it.copy(positionMs = clamped.toLong()) }
        }
    }

    fun setSoundMode(mode: SoundEngineMode) {
        soundModeVolatile = mode
        _state.update { it.copy(soundMode = mode) }
    }

    fun toggleSoundMode() {
        setSoundMode(
            if (soundModeVolatile == SoundEngineMode.MINECRAFT) SoundEngineMode.SYNTHESIZED
            else SoundEngineMode.MINECRAFT
        )
    }

    fun setSpeedMultiplier(multiplier: Float) {
        val clamped = multiplier.coerceIn(0.25f, 3.0f)
        speedMultiplierVolatile = clamped
        _state.update { it.copy(speedMultiplier = clamped) }
        applyMediaPlaybackSpeed(clamped)
    }

    fun setEqEnabled(enabled: Boolean) {
        eqEnabledVolatile = enabled
        _state.update { it.copy(eqEnabled = enabled) }
        applyMediaEqualizer()
    }

    fun setEqGains(gainsDb: List<Float>) {
        val normalized = List(5) { idx -> gainsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        eqGainsVolatile = normalized
        eqVersionVolatile++
        _state.update { it.copy(eqGainsDb = normalized) }
        applyMediaEqualizer()
    }

    /** Stops current playback without tearing down the Bluetooth/audio route callback. */
    fun stopPlayback() {
        stopInternal()
        _state.update { it.copy(isPlaying = false, isPreparing = false, activeVoiceCount = 0) }
    }

    /** Full teardown for ViewModel destruction; permanently unregisters route callbacks. */
    fun stopAndRelease() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioDeviceCallback != null) {
            runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
        }
        stopInternal()
        scope.coroutineContext[Job]?.cancel()
    }

    private fun stopAudioThread(joinTimeoutMs: Long) {
        val threadToStop = synchronized(audioThreadLock) {
            val t = audioThread
            audioThread = null
            t
        } ?: return
        threadToStop.interrupt()
        if (Thread.currentThread() !== threadToStop) {
            runCatching { threadToStop.join(joinTimeoutMs) }
        }
    }

    private fun stopInternal() {
        playingFlag = false
        stopToken.incrementAndGet()
        stopAudioThread(joinTimeoutMs = 120L)
        mediaProgressJob?.cancel()
        mediaProgressJob = null
        runCatching {
            mediaEqualizer?.release()
            mediaEqualizer = null
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
        }
        abandonAudioFocus()
        decayVisualizer()
    }

    private fun startDedicatedAudioThread(seq: ParsedSequence, myToken: Int) {
        val t = Thread({
            // Maximum safe OS audio thread priority so background throttling cannot starve synthesis
            runCatching {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            }.onFailure {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }
            }

            val btActive = isBluetoothAudioOutput()
            val sr = preferredOutputSampleRate(btActive)
            // Larger 85ms chunk on Bluetooth TWS eliminates A2DP packet starvation & crackling
            val chunkFrames = if (btActive) 4096 else 2048
            val minSysBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(chunkFrames * 4)
            // Generous jitter-proof ring buffer (~680ms on TWS, ~371ms on speaker)
            val bufferBytes = if (btActive) {
                max(minSysBuf * 4, chunkFrames * 2 * 2 * 8)
            } else {
                max(minSysBuf * 3, chunkFrames * 2 * 2 * 8)
            }

            val track = runCatching {
                val builder = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(
                        if (btActive) AudioTrack.PERFORMANCE_MODE_POWER_SAVING
                        else AudioTrack.PERFORMANCE_MODE_NONE
                    )
                }
                builder.build()
            }.getOrNull()

            if (track == null) {
                if (myToken == stopToken.get()) {
                    playingFlag = false
                    _state.update { it.copy(isPlaying = false, errorMessage = "Audio output device unavailable.") }
                }
                return@Thread
            }

            val localEq = AudioSynthesizer.FiveBandEqualizer(sr.toDouble())
            val dcBlocker = AudioSynthesizer.DcBlocker(sr)
            localEq.reset()
            localEq.updateGains(eqGainsVolatile)
            localEq.applyPendingIfDirty()

            // 64-slot zero-allocation voice pool (prefer native Rust DSP when bundled!)
            val maxVoices = 64
            var rustHandle = NativeRustDsp.createEngine(sr, maxVoices)
            val useRust = rustHandle != 0L
            var lastEqVersion = eqVersionVolatile
            if (useRust) {
                NativeRustDsp.updateEq(rustHandle, eqGainsVolatile)
            }
            val voicePool = if (useRust) emptyArray() else Array(maxVoices) { AudioSynthesizer.VoiceSlot() }
            val instruments = NbsInstrument.entries
            val localTickArray = tickArray
            val localTickMap = notesByTickMap
            val localVols = layerVolumes
            val localStereos = layerStereos
            val localLocked = layerLocked

            val pcmOut = ShortArray(chunkFrames * 2)
            val rustScratchBuf = if (useRust) ShortArray(chunkFrames * 2) else ShortArray(0)
            val barEnergy = FloatArray(24)
            val smoothBars = FloatArray(24) { 0.06f }
            val smoothBlocks = FloatArray(8) { 0.06f }
            val wavePreview = FloatArray(48)
            val smoothWave = FloatArray(48)
            val rustBarsOut = FloatArray(24)
            val rustWaveOut = FloatArray(48)
            val rustBlocksOut = FloatArray(8)
            val rustMetaOut = FloatArray(2)
            var smoothPulse = 0f
            val waveStep = (chunkFrames / 48).coerceAtLeast(1)
            val recentColors = LongArray(8) { 0xFF10B981L }
            var colorWriteIdx = 0
            var colorCount = 0

            var seedCounter = 246353424
            var currentTick = currentTickVolatile
            var samplesUntilNextTick = 0.0
            var lastProgressPush = 0L
            var lastVisPush = 0L
            var frameCounter = 0L
            var highestActiveSlot = 0

            fun acquireSlotIdx(): Int {
                var quietestIdx = 0
                var lowestScore = Float.MAX_VALUE
                for (i in 0 until maxVoices) {
                    val slot = voicePool[i]
                    if (!slot.active) {
                        if (i > highestActiveSlot) highestActiveSlot = i
                        return i
                    }
                    val score = slot.env * slot.baseGain
                    if (score < lowestScore) {
                        lowestScore = score
                        quietestIdx = i
                    }
                }
                if (quietestIdx > highestActiveSlot) highestActiveSlot = quietestIdx
                return quietestIdx
            }

            fun triggerNote(note: NoteEvent, mode: SoundEngineMode) {
                val layerIdx = note.layer
                if (layerIdx in localLocked.indices && localLocked[layerIdx]) return
                val layerVol = if (layerIdx in localVols.indices) localVols[layerIdx] else 100
                if (layerVol <= 0 || note.velocity <= 0) return

                val layerStereo = if (layerIdx in localStereos.indices) localStereos[layerIdx] else 100
                val combinedPan = if (layerStereo == 100) note.panning else ((note.panning + layerStereo) shr 1)
                val inst = if (note.instrument in instruments.indices) instruments[note.instrument] else NbsInstrument.HARP
                val pL = AudioSynthesizer.panLeft(combinedPan, note.velocity, layerVol)
                val pR = AudioSynthesizer.panRight(combinedPan, note.velocity, layerVol)
                val freq = AudioSynthesizer.nbsKeyToFrequency(note.key, note.pitch)

                seedCounter = seedCounter * 1664525 + 1013904223
                if (useRust) {
                    NativeRustDsp.triggerNote(
                        handle = rustHandle,
                        instrumentId = inst.id,
                        key = note.key,
                        frequency = freq,
                        panL = pL,
                        panR = pR,
                        synthMode = mode == SoundEngineMode.SYNTHESIZED,
                        seed = seedCounter
                    )
                } else {
                    voicePool[acquireSlotIdx()].trigger(
                        inst = inst,
                        key = note.key,
                        frequency = freq,
                        panL = pL,
                        panR = pR,
                        engineMode = mode,
                        seed = seedCounter,
                        sampleRate = sr
                    )
                }

                if (visualizerVisible && appForeground) {
                    if (!useRust) {
                        val bandIdx = ((note.key.coerceIn(15, 75) - 15) * 23 / 60).coerceIn(0, 23)
                        val e = barEnergy[bandIdx] + 0.52f * (note.velocity * 0.01f)
                        barEnergy[bandIdx] = if (e > 1f) 1f else e
                    }
                    recentColors[colorWriteIdx] = inst.colorHex
                    colorWriteIdx = (colorWriteIdx + 1) and 7
                    if (colorCount < 8) colorCount++
                }
            }

            var completedNaturally = false
            try {
                track.play()
                var activeVoicesCount = 0

                while (playingFlag && myToken == stopToken.get()) {
                    val seek = seekTargetTick
                    if (seek >= 0) {
                        currentTick = seek
                        if (useRust) {
                            NativeRustDsp.reset(rustHandle)
                        } else {
                            for (i in 0 until maxVoices) voicePool[i].active = false
                            highestActiveSlot = 0
                            localEq.reset()
                            dcBlocker.reset()
                        }
                        activeVoicesCount = 0
                        samplesUntilNextTick = 0.0
                        barEnergy.fill(0f)
                        seekTargetTick = -1
                    }

                    val ver = eqVersionVolatile
                    if (ver != lastEqVersion) {
                        lastEqVersion = ver
                        if (useRust) {
                            NativeRustDsp.updateEq(rustHandle, eqGainsVolatile)
                        } else {
                            localEq.updateGains(eqGainsVolatile)
                            localEq.applyPendingIfDirty()
                        }
                    }

                    val effectiveTps = (seq.tempoTps * speedMultiplierVolatile).coerceIn(0.5f, 90f)
                    val samplesPerTick = sr.toDouble() / effectiveTps
                    val eqOn = eqEnabledVolatile
                    val mode = soundModeVolatile
                    val duck = duckGainVolatile
                    val captureVis = visualizerVisible && appForeground

                    var chunkPeak = 0f

                    if (useRust) {
                        // Rust fast-path: trigger notes for this chunk's ticks, then render entire chunk in native Rust!
                        var subRendered = 0
                        while (subRendered < chunkFrames) {
                            while (samplesUntilNextTick <= 0.0) {
                                if (currentTick <= seq.lengthTicks) {
                                    if (localTickArray != null) {
                                        if (currentTick in localTickArray.indices) {
                                            val notes = localTickArray[currentTick]
                                            if (notes != null) {
                                                for (nIdx in notes.indices) triggerNote(notes[nIdx], mode)
                                            }
                                        }
                                    } else {
                                        val notes = localTickMap[currentTick]
                                        if (notes != null) {
                                            for (nIdx in notes.indices) triggerNote(notes[nIdx], mode)
                                        }
                                    }
                                    currentTick++
                                    currentTickVolatile = currentTick
                                    samplesUntilNextTick += samplesPerTick
                                } else if (activeVoicesCount == 0) {
                                    if (myToken == stopToken.get()) {
                                        val tailSamples = subRendered * 2
                                        if (tailSamples > 0) {
                                            var tailOff = 0
                                            while (tailOff < tailSamples && myToken == stopToken.get()) {
                                                val w = track.write(pcmOut, tailOff, tailSamples - tailOff)
                                                if (w < 0) break
                                                if (w == 0) Thread.sleep(4L) else tailOff += w
                                            }
                                        }
                                        completedNaturally = true
                                        playingFlag = false
                                        abandonAudioFocus()
                                        _state.update {
                                            it.copy(
                                                isPlaying = false,
                                                positionMs = seq.durationMs,
                                                currentTick = seq.lengthTicks,
                                                activeVoiceCount = 0
                                            )
                                        }
                                        decayVisualizer()
                                        onTrackCompleted()
                                    }
                                    return@Thread
                                } else {
                                    samplesUntilNextTick = 1024.0
                                    break
                                }
                            }
                            val remain = chunkFrames - subRendered
                            val step = samplesUntilNextTick.toInt().coerceIn(1, remain)
                            val targetBuf = if (subRendered == 0) pcmOut else rustScratchBuf
                            activeVoicesCount = NativeRustDsp.renderChunk(rustHandle, targetBuf, step, eqOn, duck)
                            if (targetBuf !== pcmOut) {
                                System.arraycopy(targetBuf, 0, pcmOut, subRendered * 2, step * 2)
                            }
                            samplesUntilNextTick -= step.toDouble()
                            subRendered += step
                        }
                        // Rust computes wave, bars, blocks, and pulse smoothing natively inside DSP loop
                        // so we skip duplicate Kotlin PCM waveform scanning on the audio thread!
                    } else {
                        for (frame in 0 until chunkFrames) {
                            // Use while loop so high BPM never drifts or lags behind!
                            while (samplesUntilNextTick <= 0.0) {
                                if (currentTick <= seq.lengthTicks) {
                                    if (localTickArray != null) {
                                        if (currentTick in localTickArray.indices) {
                                            val notes = localTickArray[currentTick]
                                            if (notes != null) {
                                                for (nIdx in notes.indices) {
                                                    triggerNote(notes[nIdx], mode)
                                                }
                                            }
                                        }
                                    } else {
                                        val notes = localTickMap[currentTick]
                                        if (notes != null) {
                                            for (nIdx in notes.indices) {
                                                triggerNote(notes[nIdx], mode)
                                            }
                                        }
                                    }
                                    currentTick++
                                    currentTickVolatile = currentTick
                                    samplesUntilNextTick += samplesPerTick
                                } else if (activeVoicesCount == 0) {
                                    if (myToken == stopToken.get()) {
                                        val tailSamples = frame * 2
                                        if (tailSamples > 0) {
                                            var tailOff = 0
                                            while (tailOff < tailSamples && myToken == stopToken.get()) {
                                                val w = track.write(pcmOut, tailOff, tailSamples - tailOff)
                                                if (w < 0) break
                                                if (w == 0) Thread.sleep(4L) else tailOff += w
                                            }
                                        }
                                        completedNaturally = true
                                        playingFlag = false
                                        abandonAudioFocus()
                                        _state.update {
                                            it.copy(
                                                isPlaying = false,
                                                positionMs = seq.durationMs,
                                                currentTick = seq.lengthTicks,
                                                activeVoiceCount = 0
                                            )
                                        }
                                        decayVisualizer()
                                        onTrackCompleted()
                                    }
                                    return@Thread
                                } else {
                                    samplesUntilNextTick = 1024.0
                                    break
                                }
                            }
                            samplesUntilNextTick -= 1.0

                            var sumL = 0f
                            var sumR = 0f
                            var alive = 0
                            var newMaxIdx = 0
                            val scanEnd = highestActiveSlot
                            for (i in 0..scanEnd) {
                                val slot = voicePool[i]
                                if (slot.active) {
                                    val s = slot.renderSample()
                                    sumL += s * slot.gainL
                                    sumR += s * slot.gainR
                                    if (slot.active) {
                                        alive++
                                        newMaxIdx = i
                                    }
                                }
                            }
                            activeVoicesCount = alive
                            highestActiveSlot = newMaxIdx

                            // Balanced polyphonic headroom + DC blocker + EQ + TWS-safe -1.5 dBFS limiter
                            val gainScale = 0.88f * duck.coerceIn(0f, 1f)
                            var outL = dcBlocker.processL(sumL * gainScale)
                            var outR = dcBlocker.processR(sumR * gainScale)

                            if (eqOn) {
                                outL = localEq.processLeft(outL)
                                outR = localEq.processRight(outR)
                            }
                            outL = AudioSynthesizer.softLimit(outL)
                            outR = AudioSynthesizer.softLimit(outR)

                            if (captureVis) {
                                val mono = (outL + outR) * 0.5f
                                val am = abs(mono)
                                if (am > chunkPeak) chunkPeak = am
                                if (frame % waveStep == 0) {
                                    val wIdx = frame / waveStep
                                    if (wIdx < 48) wavePreview[wIdx] = mono
                                }
                            }

                            val idx = frame shl 1
                            pcmOut[idx] = (outL * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                            pcmOut[idx + 1] = (outR * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                        }
                    }

                    // Write entire PCM chunk reliably (handles partial writes under Bluetooth A2DP congestion!)
                    var writeOffset = 0
                    var writeFailed = false
                    while (writeOffset < pcmOut.size && playingFlag && myToken == stopToken.get()) {
                        val written = track.write(pcmOut, writeOffset, pcmOut.size - writeOffset)
                        if (written < 0) {
                            writeFailed = true
                            break
                        }
                        if (written == 0) {
                            Thread.sleep(4L)
                        } else {
                            writeOffset += written
                        }
                    }
                    if (writeFailed) break

                    // Only push UI updates while app is visible so background playback uses near-zero CPU!
                    if (appForeground && myToken == stopToken.get()) {
                        val now = System.currentTimeMillis()
                        if (now - lastProgressPush >= 120L) {
                            lastProgressPush = now
                            val clampedTick = min(currentTick, seq.lengthTicks)
                            val posMs = ((clampedTick / seq.tempoTps) * 1000f).toLong()
                            _state.update {
                                it.copy(
                                    positionMs = posMs,
                                    currentTick = clampedTick,
                                    activeVoiceCount = activeVoicesCount
                                )
                            }
                        }
                        if (captureVis && now - lastVisPush >= 66L) {
                            lastVisPush = now
                            frameCounter++
                            if (useRust && NativeRustDsp.readVisualizerFrame(
                                    rustHandle,
                                    rustBarsOut,
                                    rustWaveOut,
                                    rustBlocksOut,
                                    rustMetaOut
                                )
                            ) {
                                _visualizer.value = VisualizerSnapshot(
                                    bars = rustBarsOut.copyOf(),
                                    waveform = rustWaveOut.copyOf(),
                                    blocks = rustBlocksOut.copyOf(),
                                    activeColors = recentColors.copyOf(),
                                    activeColorCount = colorCount,
                                    peakEnergy = rustMetaOut[1].coerceIn(0f, 1f),
                                    pulse = rustMetaOut[0].coerceIn(0f, 1f),
                                    fromRust = true,
                                    frameId = frameCounter
                                )
                            } else {
                                // Mirrored Kotlin asymmetric attack/release smoother matching Rust VisualizerState
                                val shimmerPhase = (now % 100_000L) * 0.0028f
                                var barSum = 0f
                                for (b in 0 until 24) {
                                    val shimmer = chunkPeak * (0.36f + 0.64f * abs(AudioSynthesizer.fastSin(shimmerPhase + b * 0.031f)))
                                    val target = if (barEnergy[b] > shimmer) barEnergy[b] else shimmer
                                    val coeff = if (target > smoothBars[b]) 0.42f else 0.14f
                                    smoothBars[b] = (smoothBars[b] + (target - smoothBars[b]) * coeff).coerceIn(0.05f, 1f)
                                    barEnergy[b] *= 0.45f
                                    barSum += smoothBars[b]
                                }
                                for (c in 0 until 8) {
                                    val avg = (smoothBars[c * 3] + smoothBars[c * 3 + 1] + smoothBars[c * 3 + 2]) / 3f
                                    val coeff = if (avg > smoothBlocks[c]) 0.45f else 0.16f
                                    smoothBlocks[c] = (smoothBlocks[c] + (avg - smoothBlocks[c]) * coeff).coerceIn(0.05f, 1f)
                                }
                                for (w in 0 until 48) {
                                    smoothWave[w] = smoothWave[w] * 0.55f + wavePreview[w] * 0.45f
                                }
                                val pulseTarget = (chunkPeak * 0.72f + (barSum / 24f) * 0.52f).coerceIn(0f, 1f)
                                val pulseCoeff = if (pulseTarget > smoothPulse) 0.48f else 0.13f
                                smoothPulse = (smoothPulse + (pulseTarget - smoothPulse) * pulseCoeff).coerceIn(0f, 1f)
                                _visualizer.value = VisualizerSnapshot(
                                    bars = smoothBars.copyOf(),
                                    waveform = smoothWave.copyOf(),
                                    blocks = smoothBlocks.copyOf(),
                                    activeColors = recentColors.copyOf(),
                                    activeColorCount = colorCount,
                                    peakEnergy = chunkPeak.coerceIn(0f, 1f),
                                    pulse = smoothPulse,
                                    fromRust = false,
                                    frameId = frameCounter
                                )
                            }
                        }
                    }
                }
            } catch (_: InterruptedException) {
                // Normal pause/stop
            } finally {
                val handleToFree = rustHandle
                rustHandle = 0L
                if (handleToFree != 0L) NativeRustDsp.destroyEngine(handleToFree)
                runCatching {
                    if (completedNaturally) {
                        track.stop()
                    } else {
                        track.pause()
                        track.flush()
                    }
                    track.release()
                }
            }
        }, "NoteCraftAudioThread")
        t.isDaemon = true
        t.priority = Thread.MAX_PRIORITY
        synchronized(audioThreadLock) {
            audioThread = t
        }
        t.start()
    }

    private fun startMediaProgressLoop() {
        mediaProgressJob?.cancel()
        mediaProgressJob = scope.launch {
            var tick = 0
            while (isActive && playingFlag) {
                val mp = mediaPlayer ?: break
                if (appForeground) {
                    val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                    _state.update { it.copy(positionMs = pos) }
                    if (visualizerVisible) {
                        tick++
                        val bars = FloatArray(24) { idx ->
                            (0.18f + 0.62f * abs(sin(tick * 0.24 + idx * 0.52)).toFloat() *
                                (0.65f + 0.35f * abs(sin(tick * 0.11 - idx)).toFloat()))
                                .coerceIn(0.08f, 0.96f)
                        }
                        val wave = FloatArray(48) { idx ->
                            (sin(tick * 0.3 + idx * 0.45) * 0.48 * sin(idx / 47.0 * Math.PI)).toFloat()
                        }
                        val blocks = FloatArray(8) { c ->
                            (bars[c * 3] + bars[c * 3 + 1] + bars[c * 3 + 2]) / 3f
                        }
                        val peak = bars.average().toFloat()
                        _visualizer.value = VisualizerSnapshot(
                            bars = bars,
                            waveform = wave,
                            blocks = blocks,
                            activeColors = LongArray(8) { NbsInstrument.fromId(it % 16).colorHex },
                            activeColorCount = 8,
                            peakEnergy = peak,
                            pulse = peak.coerceIn(0f, 1f),
                            fromRust = false,
                            frameId = tick.toLong()
                        )
                    }
                }
                delay(110L)
            }
        }
    }

    private fun applyMediaPlaybackSpeed(multiplier: Float) {
        val mp = mediaPlayer ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = mp.isPlaying
                val params = mp.playbackParams
                params.speed = multiplier.coerceIn(0.25f, 3.0f)
                mp.playbackParams = params
                if (!wasPlaying && !playingFlag) mp.pause()
            }
        }
    }

    private fun attachMediaEqualizer(audioSessionId: Int) {
        runCatching {
            mediaEqualizer?.release()
            mediaEqualizer = Equalizer(0, audioSessionId).apply {
                enabled = eqEnabledVolatile
            }
            applyMediaEqualizer()
        }
    }

    private fun applyMediaEqualizer() {
        val eq = mediaEqualizer ?: return
        val btActive = isBluetoothAudioOutput()
        runCatching {
            eq.enabled = eqEnabledVolatile
            val bandCount = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val minMb = range[0].toFloat()
            // Cap positive EQ boost gently on Bluetooth/TWS to prevent system SBC/AAC encoder distortion
            val maxMb = if (btActive) min(range[1].toFloat(), 600f) else range[1].toFloat()
            for (b in 0 until bandCount) {
                val srcIdx = ((b.toFloat() / max(bandCount - 1, 1)) * 4f).toInt().coerceIn(0, 4)
                val db = eqGainsVolatile.getOrElse(srcIdx) { 0f }
                val mb = ((db / 12f) * maxMb).coerceIn(minMb, maxMb).toInt().toShort()
                eq.setBandLevel(b.toShort(), mb)
            }
        }
    }

    private fun decayVisualizer() {
        _visualizer.value = VisualizerSnapshot()
    }
}
