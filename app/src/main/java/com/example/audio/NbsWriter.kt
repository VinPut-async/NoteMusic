package com.example.audio

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Serializes any ParsedSequence (Classic v0, v1-v6, repaired/salvaged NBS, or converted MIDI!)
 * into a clean, standards-compliant OpenNBS v5 binary file.
 */
object NbsWriter {

    fun toOpenNbsV5(sequence: ParsedSequence): ByteArray {
        val out = ByteArrayOutputStream()

        fun writeU8(v: Int) = out.write(v and 0xFF)
        fun writeU16(v: Int) {
            val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort((v and 0xFFFF).toShort())
            out.write(b.array())
        }
        fun writeI16(v: Int) {
            val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(v.coerceIn(-32768, 32767).toShort())
            out.write(b.array())
        }
        fun writeI32(v: Int) {
            val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            b.putInt(v)
            out.write(b.array())
        }
        fun writeString(s: String) {
            val bytes = s.toByteArray(Charsets.UTF_8)
            writeI32(bytes.size)
            out.write(bytes)
        }

        val maxLayer = sequence.notes.maxOfOrNull { it.layer }?.plus(1) ?: 1
        val maxLayerInfo = sequence.layers.maxOfOrNull { it.index }?.plus(1) ?: 1
        val height = maxOf(sequence.layerCount, maxLayer, maxLayerInfo).coerceAtLeast(1)
        val length = maxOf(sequence.lengthTicks, sequence.notes.maxOfOrNull { it.tick } ?: 0)
        val tempoInt = (sequence.tempoTps * 100f).toInt().coerceIn(25, 10000)
        val usesV6Instruments = sequence.notes.any { it.instrument >= 16 }
        val outputVersion = if (usesV6Instruments) 6 else 5
        val vanillaInstCount = if (usesV6Instruments) 20 else 16

        // Header (OpenNBS v5 by default; v6 automatically when trumpet/v6 instruments are present)
        writeU16(0) // new format marker
        writeU8(outputVersion)
        writeU8(vanillaInstCount)
        writeU16(length)
        writeU16(height)
        writeString(sequence.title)
        writeString(sequence.author)
        writeString(sequence.originalAuthor)
        writeString(sequence.description)
        writeU16(tempoInt)
        writeU8(0) // auto-saving
        writeU8(10) // auto-save minutes
        writeU8(sequence.timeSignature.coerceIn(2, 8))
        writeI32(0) // minutes spent
        writeI32(0) // left clicks
        writeI32(0) // right clicks
        writeI32(sequence.notes.size) // blocks added
        writeI32(0) // blocks removed
        writeString(if (sequence.sourceFormat == AudioFileFormat.MIDI) "${sequence.title}.mid" else "")
        writeU8(if (sequence.loopEnabled) 1 else 0)
        writeU8(sequence.maxLoopCount.coerceIn(0, 255))
        writeU16(sequence.loopStartTick.coerceIn(0, 65535))

        // Note Blocks section
        val groupedByTick = sequence.notes
            .sortedWith(compareBy({ it.tick }, { it.layer }))
            .groupBy { it.tick }
            .toSortedMap()

        var prevTick = -1
        for ((tick, tickNotes) in groupedByTick) {
            val tickJump = (tick - prevTick).coerceAtLeast(1)
            writeU16(tickJump)
            prevTick = tick

            var prevLayer = -1
            for (note in tickNotes) {
                val layerJump = (note.layer - prevLayer).coerceAtLeast(1)
                writeU16(layerJump)
                prevLayer += layerJump
                writeU8(note.instrument.coerceIn(0, vanillaInstCount - 1))
                writeU8(note.key.coerceIn(0, 87))
                writeU8(note.velocity.coerceIn(0, 100))
                writeU8(note.panning.coerceIn(0, 200))
                writeI16(note.pitch.coerceIn(-2400, 2400))
            }
            writeU16(0) // end of tick
        }
        writeU16(0) // end of notes

        // Layers section (indexed by explicit layer.index so sparse MIDI layers stay aligned)
        val layersByIndex = sequence.layers.associateBy { it.index }
        for (i in 0 until height) {
            val layer = layersByIndex[i]
            writeString(layer?.name ?: "Layer ${i + 1}")
            writeU8(if (layer?.locked == true) 1 else 0)
            writeU8((layer?.volume ?: 100).coerceIn(0, 100))
            writeU8((layer?.stereo ?: 100).coerceIn(0, 200))
        }

        // Custom instruments section (capped at 240 per OpenNBS spec)
        val customInsts = sequence.customInstruments.take(240)
        writeU8(customInsts.size)
        for (ci in customInsts) {
            writeString(ci.name)
            writeString(ci.fileName)
            writeU8(ci.key.coerceIn(0, 87))
            writeU8(if (ci.pressKey) 1 else 0)
        }
        return out.toByteArray()
    }
}
