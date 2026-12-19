package com.example.audio

import kotlin.math.roundToInt

/**
 * Pure Kotlin Standard MIDI File (SMF Type 0 / Type 1) parser.
 * Converts MIDI note events directly into NoteCraft's NoteEvent stream so .mid/.midi
 * files play through BOTH the Minecraft Note Block engine and the Synthesized engine,
 * support live BPM scaling, visualizer, equalizer, and even export to OpenNBS v5!
 */
object MidiParser {

    fun parse(bytes: ByteArray, fallbackTitle: String): ParsedSequence {
        val cleanTitle = fallbackTitle
            .substringBeforeLast('.')
            .replace('_', ' ')
            .ifBlank { "Untitled MIDI" }

        val repairLog = mutableListOf<String>()
        if (bytes.size < 14 || String(bytes, 0, 4, Charsets.US_ASCII) != "MThd") {
            return ParsedSequence(
                title = cleanTitle,
                author = "MIDI Import",
                originalAuthor = "",
                description = "Invalid MIDI header",
                sourceFormat = AudioFileFormat.MIDI,
                nbsVersion = -1,
                vanillaInstrumentCount = 16,
                tempoTps = 10f,
                lengthTicks = 0,
                layerCount = 0,
                timeSignature = 4,
                loopEnabled = false,
                maxLoopCount = 0,
                loopStartTick = 0,
                notes = emptyList(),
                layers = emptyList(),
                customInstruments = emptyList(),
                usedFallbackRepair = true,
                repairLog = listOf("Missing MThd header; unable to decode MIDI.")
            )
        }

        var pos = 4
        fun readU32(): Int {
            if (pos + 4 > bytes.size) return 0
            val v = ((bytes[pos].toInt() and 0xFF) shl 24) or
                ((bytes[pos + 1].toInt() and 0xFF) shl 16) or
                ((bytes[pos + 2].toInt() and 0xFF) shl 8) or
                (bytes[pos + 3].toInt() and 0xFF)
            pos += 4
            return v
        }

        fun readU16(): Int {
            if (pos + 2 > bytes.size) return 0
            val v = ((bytes[pos].toInt() and 0xFF) shl 8) or
                (bytes[pos + 1].toInt() and 0xFF)
            pos += 2
            return v
        }

        val headerLen = readU32()
        readU16() // format (0/1/2)
        val trackCount = readU16().coerceIn(0, 128)
        val division = readU16().let { if (it <= 0 || (it and 0x8000) != 0) 480 else it }
        pos = 8 + headerLen

        val channelPrograms = IntArray(16) { 0 }
        data class RawMidiNote(val absTicks: Long, val channel: Int, val track: Int, val key: Int, val velocity: Int, val program: Int)
        val rawNotes = mutableListOf<RawMidiNote>()
        var microsecondsPerQuarter = 500_000L // default 120 BPM
        var timeSignature = 4

        for (trackIdx in 0 until trackCount) {
            if (pos + 8 > bytes.size) break
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            pos += 4
            val chunkLen = readU32()
            val trackEnd = (pos + chunkLen).coerceAtMost(bytes.size)
            if (chunkId != "MTrk") {
                pos = trackEnd
                continue
            }

            var absTick = 0L
            var runningStatus = 0
            while (pos < trackEnd && rawNotes.size < 80_000) {
                // Variable-length delta time
                var delta = 0L
                var count = 0
                while (pos < trackEnd && count < 4) {
                    val b = bytes[pos++].toInt() and 0xFF
                    delta = (delta shl 7) or (b and 0x7F).toLong()
                    count++
                    if ((b and 0x80) == 0) break
                }
                absTick += delta
                if (pos >= trackEnd) break

                var status = bytes[pos].toInt() and 0xFF
                if (status < 0x80) {
                    status = runningStatus
                } else {
                    pos++
                    if (status < 0xF0) runningStatus = status
                }

                when {
                    status == 0xFF -> {
                        if (pos >= trackEnd) break
                        val metaType = bytes[pos++].toInt() and 0xFF
                        var metaLen = 0
                        var mc = 0
                        while (pos < trackEnd && mc < 4) {
                            val b = bytes[pos++].toInt() and 0xFF
                            metaLen = (metaLen shl 7) or (b and 0x7F)
                            mc++
                            if ((b and 0x80) == 0) break
                        }
                        if (metaType == 0x51 && metaLen >= 3 && pos + 3 <= trackEnd) {
                            val mpq = ((bytes[pos].toInt() and 0xFF) shl 16) or
                                ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                                (bytes[pos + 2].toInt() and 0xFF)
                            if (mpq in 50_000..4_000_000) microsecondsPerQuarter = mpq.toLong()
                        } else if (metaType == 0x58 && metaLen >= 1 && pos + 1 <= trackEnd) {
                            val num = bytes[pos].toInt() and 0xFF
                            if (num in 2..8) timeSignature = num
                        }
                        pos = (pos + metaLen).coerceAtMost(trackEnd)
                    }
                    status == 0xF0 || status == 0xF7 -> {
                        var sysLen = 0
                        var sc = 0
                        while (pos < trackEnd && sc < 4) {
                            val b = bytes[pos++].toInt() and 0xFF
                            sysLen = (sysLen shl 7) or (b and 0x7F)
                            sc++
                            if ((b and 0x80) == 0) break
                        }
                        pos = (pos + sysLen).coerceAtMost(trackEnd)
                    }
                    (status and 0xF0) == 0x90 -> {
                        if (pos + 2 > trackEnd) break
                        val noteNum = bytes[pos++].toInt() and 0xFF
                        val vel = bytes[pos++].toInt() and 0xFF
                        val ch = status and 0x0F
                        if (vel > 0) {
                            rawNotes.add(RawMidiNote(absTick, ch, trackIdx, noteNum, vel, channelPrograms[ch]))
                        }
                    }
                    (status and 0xF0) == 0x80 || (status and 0xF0) == 0xA0 || (status and 0xF0) == 0xB0 || (status and 0xF0) == 0xE0 -> {
                        pos = (pos + 2).coerceAtMost(trackEnd)
                    }
                    (status and 0xF0) == 0xC0 -> {
                        if (pos >= trackEnd) break
                        val program = bytes[pos++].toInt() and 0xFF
                        channelPrograms[status and 0x0F] = program
                    }
                    (status and 0xF0) == 0xD0 -> {
                        pos = (pos + 1).coerceAtMost(trackEnd)
                    }
                    else -> break
                }
            }
            pos = trackEnd
        }

        // Convert MIDI ticks into 10-TPS quantized NBS ticks (or faster based on BPM)
        val bpm = (60_000_000f / microsecondsPerQuarter).coerceIn(40f, 300f)
        val targetTps = (bpm / 15f).coerceIn(4f, 20f) // 4 NBS ticks per quarter note
        val nbsTickScale = (4.0 / division)

        val nbsNotes = rawNotes.map { raw ->
            val nbsTick = (raw.absTicks * nbsTickScale).roundToInt().coerceAtLeast(0)
            // NBS key 45 = F#4 (MIDI 66) -> offset is -21
            val nbsKey = (raw.key - 21).coerceIn(0, 87)
            val inst = mapMidiToNbsInstrument(raw.channel, raw.program, raw.key)
            val velocity = ((raw.velocity / 127f) * 100f).roundToInt().coerceIn(1, 100)
            NoteEvent(
                tick = nbsTick,
                layer = (raw.track.coerceAtMost(15) * 16 + raw.channel) % 64,
                instrument = inst,
                key = nbsKey,
                velocity = velocity
            )
        }.sortedWith(compareBy({ it.tick }, { it.layer }))

        repairLog.add("Converted MIDI (${rawNotes.size} notes, ${bpm.roundToInt()} BPM) to NoteCraft playable sequence.")

        val maxTick = nbsNotes.maxOfOrNull { it.tick } ?: 0
        val layerSet = nbsNotes.map { it.layer }.distinct().sorted()

        return ParsedSequence(
            title = cleanTitle,
            author = "MIDI Import",
            originalAuthor = "",
            description = "Imported from MIDI (${bpm.roundToInt()} BPM)",
            sourceFormat = AudioFileFormat.MIDI,
            nbsVersion = -1,
            vanillaInstrumentCount = 16,
            tempoTps = targetTps,
            lengthTicks = maxTick,
            layerCount = layerSet.size.coerceAtLeast(1),
            timeSignature = timeSignature,
            loopEnabled = false,
            maxLoopCount = 0,
            loopStartTick = 0,
            notes = nbsNotes,
            layers = layerSet.mapIndexed { idx, layerId -> NbsLayerInfo(layerId, "Channel ${idx + 1}") },
            customInstruments = emptyList(),
            usedFallbackRepair = false,
            repairLog = repairLog
        )
    }

    private fun mapMidiToNbsInstrument(channel: Int, program: Int, midiKey: Int): Int {
        if (channel == 9) { // General MIDI Drums
            return when (midiKey) {
                35, 36 -> NbsInstrument.BASS_DRUM.id
                38, 40 -> NbsInstrument.SNARE.id
                else -> NbsInstrument.CLICK.id
            }
        }
        return when (program) {
            in 0..7 -> NbsInstrument.HARP.id
            in 8..15 -> NbsInstrument.CHIME.id
            in 16..23 -> NbsInstrument.PLING.id
            in 24..31 -> NbsInstrument.GUITAR.id
            in 32..39 -> NbsInstrument.DOUBLE_BASS.id
            in 40..55 -> NbsInstrument.FLUTE.id
            in 56..63 -> NbsInstrument.TRUMPET.id
            in 64..79 -> NbsInstrument.FLUTE.id
            in 80..87 -> NbsInstrument.BIT.id
            in 88..95 -> NbsInstrument.BELL.id
            in 104..111 -> NbsInstrument.BANJO.id
            in 112..119 -> NbsInstrument.XYLOPHONE.id
            else -> NbsInstrument.HARP.id
        }
    }
}
