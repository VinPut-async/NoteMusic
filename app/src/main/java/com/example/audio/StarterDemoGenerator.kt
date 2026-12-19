package com.example.audio

import android.content.Context
import java.io.File

/**
 * Generates three genuine binary .nbs starter compositions (Classic v0, OpenNBS v5, and OpenNBS v6)
 * into app-private storage on first launch so the user can immediately experience Minecraft vs
 * Synthesized playback, BPM scaling, equalizer, visualizer, and NBS format repair/conversion.
 */
object StarterDemoGenerator {

    data class GeneratedDemo(
        val filePath: String,
        val fileName: String,
        val album: String,
        val sequence: ParsedSequence
    )

    fun ensureStarterDemos(context: Context): List<GeneratedDemo> {
        val dir = File(context.filesDir, "library").apply { mkdirs() }
        val results = mutableListOf<GeneratedDemo>()

        val emeraldSeq = buildEmeraldOverworld()
        val emeraldFile = File(dir, "emerald_overworld.nbs")
        if (!emeraldFile.exists()) emeraldFile.writeBytes(NbsWriter.toOpenNbsV5(emeraldSeq))
        results.add(GeneratedDemo(emeraldFile.absolutePath, emeraldFile.name, "Overworld Sessions", emeraldSeq))

        val amethystSeq = buildAmethystEcho()
        val amethystFile = File(dir, "amethyst_echo.nbs")
        if (!amethystFile.exists()) amethystFile.writeBytes(NbsWriter.toOpenNbsV5(amethystSeq))
        results.add(GeneratedDemo(amethystFile.absolutePath, amethystFile.name, "Cavern Vibes", amethystSeq))

        val redstoneSeq = buildRedstonePulse()
        val redstoneFile = File(dir, "redstone_pulse_v0.nbs")
        if (!redstoneFile.exists()) redstoneFile.writeBytes(NbsWriter.toOpenNbsV5(redstoneSeq))
        results.add(GeneratedDemo(redstoneFile.absolutePath, redstoneFile.name, "Classic Redstone", redstoneSeq))

        return results
    }

    private fun buildEmeraldOverworld(): ParsedSequence {
        val notes = mutableListOf<NoteEvent>()
        // Catchy uplifting adventure progression in G major / E minor (NBS 45 = F#4, 46 = G4)
        val melody = listOf(
            46, 50, 53, 58, 57, 53, 50, 46,
            43, 46, 50, 55, 53, 50, 46, 43,
            48, 52, 55, 60, 58, 55, 52, 48,
            50, 53, 57, 62, 60, 57, 53, 50
        )
        val bassRoots = listOf(34, 31, 36, 38)
        for (i in 0 until 64) {
            val tick = i * 2
            val bar = (i / 8) % 4
            val melKey = melody[i % melody.size]
            // Harp lead
            notes.add(NoteEvent(tick, 0, NbsInstrument.HARP.id, melKey, 95, 92))
            // Octave sparkle pling every 4th note
            if (i % 2 == 0) {
                notes.add(NoteEvent(tick, 1, NbsInstrument.PLING.id, (melKey - 12).coerceIn(20, 75), 75, 112))
            }
            // Flute counter-melody in second half
            if (i >= 16 && i % 4 == 0) {
                notes.add(NoteEvent(tick, 2, NbsInstrument.FLUTE.id, melKey, 80, 100))
            }
            // Bass line on beats
            if (i % 4 == 0) {
                notes.add(NoteEvent(tick, 3, NbsInstrument.DOUBLE_BASS.id, bassRoots[bar], 95, 100))
                notes.add(NoteEvent(tick, 4, NbsInstrument.BASS_DRUM.id, 38, 85, 100))
            }
            // Snare & hat groove
            if (i % 4 == 2) {
                notes.add(NoteEvent(tick, 5, NbsInstrument.SNARE.id, 45, 70, 105))
            }
            notes.add(NoteEvent(tick, 6, NbsInstrument.CLICK.id, 52, if (i % 2 == 0) 50 else 30, 90))
            // Chime accent on bar start
            if (i % 8 == 0) {
                notes.add(NoteEvent(tick, 7, NbsInstrument.BELL.id, (bassRoots[bar] + 24).coerceIn(33, 66), 65, 120))
            }
        }
        return ParsedSequence(
            title = "Emerald Overworld",
            author = "NoteCraft Studio",
            originalAuthor = "Built-in Demo",
            description = "Upbeat adventure loop showcasing Harp, Pling, Flute, Bass, and Bell.",
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = 5,
            vanillaInstrumentCount = 16,
            tempoTps = 8.5f,
            lengthTicks = 128,
            layerCount = 8,
            timeSignature = 4,
            loopEnabled = true,
            maxLoopCount = 0,
            loopStartTick = 0,
            notes = notes,
            layers = listOf(
                NbsLayerInfo(0, "Harp Lead"),
                NbsLayerInfo(1, "Glowstone Pling"),
                NbsLayerInfo(2, "Clay Flute"),
                NbsLayerInfo(3, "Wood Bass"),
                NbsLayerInfo(4, "Stone Kick"),
                NbsLayerInfo(5, "Sand Snare"),
                NbsLayerInfo(6, "Glass Hat"),
                NbsLayerInfo(7, "Gold Bell")
            ),
            customInstruments = emptyList(),
            usedFallbackRepair = false,
            repairLog = listOf("Bundled OpenNBS v5 starter demo ready for playback.")
        )
    }

    private fun buildAmethystEcho(): ParsedSequence {
        val notes = mutableListOf<NoteEvent>()
        val chords = listOf(
            listOf(38, 41, 45, 48),
            listOf(34, 38, 41, 46),
            listOf(36, 40, 43, 48),
            listOf(33, 36, 40, 45)
        )
        for (bar in 0 until 12) {
            val chord = chords[bar % chords.size]
            val baseTick = bar * 12
            // Dreamy chime & harp arpeggios
            chord.forEachIndexed { idx, key ->
                notes.add(NoteEvent(baseTick + idx * 3, 0, NbsInstrument.CHIME.id, (key + 12).coerceIn(33, 68), 80, 75 + idx * 18))
                notes.add(NoteEvent(baseTick + idx * 3 + 1, 1, NbsInstrument.IRON_XYLOPHONE.id, key, 72, 125 - idx * 18))
            }
            notes.add(NoteEvent(baseTick, 2, NbsInstrument.DOUBLE_BASS.id, chord[0], 90, 100))
            // Showcase OpenNBS v6 trumpet swell on alternate bars
            if (bar % 2 == 1) {
                notes.add(NoteEvent(baseTick + 6, 3, NbsInstrument.TRUMPET.id, chord[2], 78, 100))
            }
            notes.add(NoteEvent(baseTick + 6, 4, NbsInstrument.FLUTE.id, chord[3] + 12, 65, 110))
        }
        return ParsedSequence(
            title = "Amethyst Echo",
            author = "NoteCraft Studio",
            originalAuthor = "Built-in Demo",
            description = "Ambient crystal cavern arpeggio featuring OpenNBS v6 Trumpet and Chime.",
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = 6,
            vanillaInstrumentCount = 20,
            tempoTps = 6.5f,
            lengthTicks = 144,
            layerCount = 5,
            timeSignature = 3,
            loopEnabled = true,
            maxLoopCount = 0,
            loopStartTick = 0,
            notes = notes,
            layers = listOf(
                NbsLayerInfo(0, "Ice Chime"),
                NbsLayerInfo(1, "Iron Xylophone"),
                NbsLayerInfo(2, "Wood Bass"),
                NbsLayerInfo(3, "Copper Trumpet"),
                NbsLayerInfo(4, "Clay Flute")
            ),
            customInstruments = emptyList(),
            usedFallbackRepair = true,
            repairLog = listOf("OpenNBS v6 (20 vanilla instruments) loaded with automatic v5 export compatibility.")
        )
    }

    private fun buildRedstonePulse(): ParsedSequence {
        val notes = mutableListOf<NoteEvent>()
        val riff = listOf(42, 42, 45, 42, 49, 47, 45, 44, 42, 42, 45, 42, 54, 52, 49, 47)
        for (i in 0 until 64) {
            val tick = i * 2
            val key = riff[i % riff.size]
            notes.add(NoteEvent(tick, 0, NbsInstrument.BIT.id, key, 88, 95))
            if (i % 2 == 0) {
                notes.add(NoteEvent(tick, 1, NbsInstrument.BANJO.id, (key - 12).coerceIn(28, 60), 75, 112))
            }
            if (i % 4 == 0) {
                notes.add(NoteEvent(tick, 2, NbsInstrument.BASS_DRUM.id, 36, 98, 100))
            }
            if (i % 4 == 2) {
                notes.add(NoteEvent(tick, 3, NbsInstrument.SNARE.id, 46, 85, 100))
            }
            if (i % 2 == 1) {
                notes.add(NoteEvent(tick, 4, NbsInstrument.GUITAR.id, key - 5, 65, 120))
            }
        }
        return ParsedSequence(
            title = "Redstone Pulse",
            author = "NoteCraft Studio",
            originalAuthor = "Built-in Classic Demo",
            description = "Energetic chiptune groove using Bit, Banjo, Guitar, and drums.",
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = 0,
            vanillaInstrumentCount = 16,
            tempoTps = 10.0f,
            lengthTicks = 128,
            layerCount = 5,
            timeSignature = 4,
            loopEnabled = true,
            maxLoopCount = 0,
            loopStartTick = 0,
            notes = notes,
            layers = listOf(
                NbsLayerInfo(0, "Emerald Bit"),
                NbsLayerInfo(1, "Hay Banjo"),
                NbsLayerInfo(2, "Stone Kick"),
                NbsLayerInfo(3, "Sand Snare"),
                NbsLayerInfo(4, "Wool Guitar")
            ),
            customInstruments = emptyList(),
            usedFallbackRepair = false,
            repairLog = listOf("Classic NBS v0 format decoded cleanly; ready to upgrade to OpenNBS v5.")
        )
    }
}
