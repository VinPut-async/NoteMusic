package com.example.audio

enum class AudioFileFormat(val extension: String, val label: String) {
    NBS("nbs", "NBS"),
    MIDI("mid", "MIDI"),
    OGG("ogg", "OGG"),
    OPUS("opus", "OPUS"),
    MP3("mp3", "MP3"),
    FLAC("flac", "FLAC"),
    AAC("aac", "AAC"),
    WAV("wav", "WAV"),
    M4A("m4a", "M4A"),
    OTHER("audio", "AUDIO");

    val isSequence: Boolean get() = this == NBS || this == MIDI
    val isDirectAudio: Boolean get() = !isSequence

    companion object {
        fun fromFileName(name: String, mimeType: String? = null): AudioFileFormat {
            val lower = name.lowercase()
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                lower.endsWith(".nbs") -> NBS
                lower.endsWith(".mid") || lower.endsWith(".midi") -> MIDI
                lower.endsWith(".opus") -> OPUS
                lower.endsWith(".ogg") || lower.endsWith(".oga") -> OGG
                lower.endsWith(".mp3") -> MP3
                lower.endsWith(".flac") -> FLAC
                lower.endsWith(".aac") -> AAC
                lower.endsWith(".wav") || lower.endsWith(".wave") -> WAV
                lower.endsWith(".m4a") || lower.endsWith(".mp4") -> M4A
                mime.contains("midi") -> MIDI
                mime.contains("opus") -> OPUS
                mime.contains("ogg") -> OGG
                mime.contains("flac") -> FLAC
                mime.contains("mpeg") || mime.contains("mp3") -> MP3
                mime.contains("aac") -> AAC
                mime.contains("wav") -> WAV
                mime.contains("mp4") || mime.contains("m4a") -> M4A
                else -> OTHER
            }
        }

        fun isDirectAudioName(formatName: String): Boolean {
            return formatName != NBS.name && formatName != MIDI.name
        }
    }
}

enum class SoundEngineMode(val label: String) {
    MINECRAFT("Note Block"),
    SYNTHESIZED("Synthesized")
}

enum class RepeatMode {
    OFF, ALL, ONE
}

enum class VisualizerStyle(val label: String) {
    BARS("Bars"),
    WAVEFORM("Wave"),
    BLOCKS("Blocks"),
    RADIAL("Pulse")
}

enum class NbsInstrument(
    val id: Int,
    val displayName: String,
    val blockName: String,
    val colorHex: Long
) {
    HARP(0, "Harp / Piano", "Dirt / Air", 0xFF10B981),
    DOUBLE_BASS(1, "Bass", "Wood", 0xFFB45309),
    BASS_DRUM(2, "Bass Drum", "Stone", 0xFF6B7280),
    SNARE(3, "Snare Drum", "Sand", 0xFFF59E0B),
    CLICK(4, "Clicks / Hat", "Glass", 0xFF38BDF8),
    GUITAR(5, "Guitar", "Wool", 0xFFEC4899),
    FLUTE(6, "Flute", "Clay", 0xFF94A3B8),
    BELL(7, "Bell", "Gold Block", 0xFFFACC15),
    CHIME(8, "Chime", "Packed Ice", 0xFF67E8F9),
    XYLOPHONE(9, "Xylophone", "Bone Block", 0xFFE5E7EB),
    IRON_XYLOPHONE(10, "Iron Xylophone", "Iron Block", 0xFFCBD5E1),
    COW_BELL(11, "Cow Bell", "Soul Sand", 0xFF8B5CF6),
    DIDGERIDOO(12, "Didgeridoo", "Pumpkin", 0xFFF97316),
    BIT(13, "Bit", "Emerald Block", 0xFF22C55E),
    BANJO(14, "Banjo", "Hay Bale", 0xFFEAB308),
    PLING(15, "Pling", "Glowstone", 0xFFFDE047),
    // OpenNBS v6 vanilla trumpet expansion
    TRUMPET(16, "Trumpet", "Copper Block", 0xFFEA580C),
    TRUMPET_EXPOSED(17, "Trumpet Exposed", "Exposed Copper", 0xFFD97706),
    TRUMPET_WEATHERED(18, "Trumpet Weathered", "Weathered Copper", 0xFF0D9488),
    TRUMPET_OXIDIZED(19, "Trumpet Oxidized", "Oxidized Copper", 0xFF0891B2);

    companion object {
        fun fromId(id: Int): NbsInstrument {
            return entries.firstOrNull { it.id == id } ?: HARP
        }
    }
}

data class NoteEvent(
    val tick: Int,
    val layer: Int,
    val instrument: Int,
    val key: Int,          // NBS key (0..87, 45 = F#4, 33..57 = standard 2-octave MC range)
    val velocity: Int = 100, // 0..100
    val panning: Int = 100,  // 0..200 (100 = center)
    val pitch: Int = 0       // fine cents (-1200..1200 typical)
)

data class NbsLayerInfo(
    val index: Int,
    val name: String,
    val locked: Boolean = false,
    val volume: Int = 100,
    val stereo: Int = 100
)

data class CustomInstrumentInfo(
    val name: String,
    val fileName: String,
    val key: Int = 45,
    val pressKey: Boolean = false
)

data class ParsedSequence(
    val title: String,
    val author: String,
    val originalAuthor: String,
    val description: String,
    val sourceFormat: AudioFileFormat,
    val nbsVersion: Int, // -1 for MIDI, 0 = Classic, 1..6 = OpenNBS
    val vanillaInstrumentCount: Int,
    val tempoTps: Float, // ticks per second
    val lengthTicks: Int,
    val layerCount: Int,
    val timeSignature: Int,
    val loopEnabled: Boolean,
    val maxLoopCount: Int,
    val loopStartTick: Int,
    val notes: List<NoteEvent>,
    val layers: List<NbsLayerInfo>,
    val customInstruments: List<CustomInstrumentInfo>,
    val usedFallbackRepair: Boolean,
    val repairLog: List<String>
) {
    val baseBpm: Float get() = tempoTps * 15f // 10 TPS = 150 BPM quarter-note convention
    val durationMs: Long
        get() = if (tempoTps <= 0.1f || lengthTicks <= 0) 0L
        else ((lengthTicks / tempoTps) * 1000f).toLong()
}

data class EqPreset(
    val name: String,
    val gainsDb: List<Float> // 5 bands: 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz (-12..+12 dB)
)

object EqPresets {
    val ALL = listOf(
        EqPreset("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
        EqPreset("Bass Boost", listOf(7f, 4.5f, 0f, -1f, 1f)),
        EqPreset("Chiptune", listOf(2f, -1f, 3.5f, 5f, 4f)),
        EqPreset("Crystal", listOf(-1f, 0f, 2f, 4.5f, 6.5f)),
        EqPreset("Warm", listOf(4f, 3f, 0.5f, -2f, -3f)),
        EqPreset("Vocal", listOf(-2f, 1f, 4.5f, 3.5f, 0f)),
        EqPreset("Studio", listOf(1.5f, 0.5f, 0f, 1.5f, 2f))
    )
    val BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
    val BAND_FREQS = floatArrayOf(60f, 230f, 910f, 3600f, 14000f)
}
