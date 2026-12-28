package com.example

import com.example.audio.AudioFileFormat
import com.example.audio.AudioSynthesizer
import com.example.audio.CustomInstrumentInfo
import com.example.audio.NbsLayerInfo
import com.example.audio.NbsParser
import com.example.audio.NbsWriter
import com.example.audio.NoteEvent
import com.example.audio.ParsedSequence
import com.example.data.NoteCraftBackupManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

class NoteCraftParityAndSecurityTest {

    private fun writeLenStr32(buf: ByteBuffer, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        buf.putInt(bytes.size)
        buf.put(bytes)
    }

    private fun writeLenStr16(buf: ByteBuffer, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        buf.putShort(bytes.size.toShort())
        buf.put(bytes)
    }

    private fun buildRustNbsPacket(magic: String, includeCustomInstruments: Boolean): ByteArray {
        val buf = ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(magic.toByteArray(Charsets.US_ASCII))
        buf.put(5.toByte()) // nbsVersion
        buf.put(16.toByte()) // vanillaInstrumentCount
        buf.put(4.toByte()) // timeSignature
        buf.put(0b01.toByte()) // flags: loopEnabled = true, usedFallback = false
        buf.put(3.toByte()) // maxLoopCount
        buf.put(0).put(0).put(0) // reserved
        buf.putInt(1250) // tempoX100 -> 12.5 TPS
        buf.putInt(64) // lengthTicks
        buf.putInt(2) // layerCount
        buf.putInt(8) // loopStartTick
        buf.putInt(1) // noteCount

        writeLenStr32(buf, "Starlight")
        writeLenStr32(buf, "NoteCreator")
        writeLenStr32(buf, "") // empty original author
        writeLenStr32(buf, "Test NBS2 packet")
        writeLenStr32(buf, "") // empty repair log

        // Single note event (12 bytes)
        buf.putInt(4) // tick
        buf.putShort(1.toShort()) // layer
        buf.put(2.toByte()) // instrument
        buf.put(45.toByte()) // key (F#4)
        buf.put(95.toByte()) // velocity
        buf.put(120.toByte()) // panning
        buf.putShort(25.toShort()) // pitch cents

        // Single layer
        buf.putInt(1)
        buf.put(0.toByte()) // locked
        buf.put(88.toByte()) // volume
        buf.put(110.toByte()) // stereo
        writeLenStr16(buf, "Lead")

        if (includeCustomInstruments) {
            buf.putInt(1) // custom instrument count
            buf.put(42.toByte()) // key
            buf.put(1.toByte()) // pressKey = true
            writeLenStr16(buf, "Synth Bell")
            writeLenStr16(buf, "custom/synth_bell.ogg")
        }

        return buf.array().copyOfRange(0, buf.position())
    }

    @Test
    fun decodeRustNbsPacket_readsNbs2WithCustomInstruments() {
        val packet = buildRustNbsPacket(magic = "NBS2", includeCustomInstruments = true)
        val parsed = NbsParser.decodeRustNbsPacket(packet, "Fallback Title")

        assertNotNull(parsed)
        parsed!!
        assertEquals("Starlight", parsed.title)
        assertEquals("NoteCreator", parsed.author)
        assertEquals("", parsed.originalAuthor)
        assertEquals("Test NBS2 packet", parsed.description)
        assertEquals(5, parsed.nbsVersion)
        assertEquals(16, parsed.vanillaInstrumentCount)
        assertEquals(12.5f, parsed.tempoTps, 0.001f)
        assertEquals(64, parsed.lengthTicks)
        assertEquals(2, parsed.layerCount)
        assertTrue(parsed.loopEnabled)
        assertEquals(3, parsed.maxLoopCount)
        assertEquals(8, parsed.loopStartTick)

        assertEquals(1, parsed.notes.size)
        val note = parsed.notes[0]
        assertEquals(4, note.tick)
        assertEquals(1, note.layer)
        assertEquals(2, note.instrument)
        assertEquals(45, note.key)
        assertEquals(95, note.velocity)
        assertEquals(120, note.panning)
        assertEquals(25, note.pitch)

        assertEquals(1, parsed.layers.size)
        assertEquals("Lead", parsed.layers[0].name)
        assertEquals(88, parsed.layers[0].volume)
        assertEquals(110, parsed.layers[0].stereo)

        assertEquals(1, parsed.customInstruments.size)
        val ci = parsed.customInstruments[0]
        assertEquals("Synth Bell", ci.name)
        assertEquals("custom/synth_bell.ogg", ci.fileName)
        assertEquals(42, ci.key)
        assertTrue(ci.pressKey)
    }

    @Test
    fun decodeRustNbsPacket_supportsLegacyNbsrAndRejectsUnknownMagic() {
        val legacyPacket = buildRustNbsPacket(magic = "NBSR", includeCustomInstruments = false)
        val legacyParsed = NbsParser.decodeRustNbsPacket(legacyPacket, "Legacy")
        assertNotNull(legacyParsed)
        assertEquals("Starlight", legacyParsed!!.title)
        assertTrue(legacyParsed.customInstruments.isEmpty())

        val badPacket = legacyPacket.copyOf()
        badPacket[0] = 'X'.code.toByte()
        assertNull(NbsParser.decodeRustNbsPacket(badPacket, "Bad"))
    }

    @Test
    fun ncb1Envelope_roundTripAndStandardCrcVector() {
        val payload = "123456789".toByteArray(Charsets.US_ASCII)
        val wrapped = NoteCraftBackupManager.wrapKotlinEnvelope(payload, includesAudio = true)

        assertEquals(NoteCraftBackupManager.NCB_HEADER_LEN + payload.size, wrapped.size)
        val header = ByteBuffer.wrap(wrapped).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { header.get(it) }.toString(Charsets.US_ASCII)
        assertEquals("NCB1", magic)
        assertEquals(1.toShort(), header.short)
        assertEquals(1.toShort(), header.short)
        // Standard IEEE 802.3 CRC-32 for "123456789" is 0xCBF43926
        val crc = header.int.toLong() and 0xFFFFFFFFL
        assertEquals(0xCBF43926L, crc)
        assertEquals(payload.size, header.int)

        val offset = NoteCraftBackupManager.verifyKotlinEnvelope(wrapped)
        assertEquals(NoteCraftBackupManager.NCB_HEADER_LEN, offset)
        assertArrayEquals(payload, wrapped.copyOfRange(offset, wrapped.size))
    }

    @Test
    fun ncb1Envelope_rejectsBadMagicVersionTruncationTamperingAndOversizedHeader() {
        val payload = "NoteCraft".toByteArray(Charsets.UTF_8)
        val valid = NoteCraftBackupManager.wrapKotlinEnvelope(payload, includesAudio = false)

        // Bad magic
        val badMagic = valid.copyOf().also { it[0] = 'Z'.code.toByte() }
        assertThrowsIllegalState("NCB1") { NoteCraftBackupManager.verifyKotlinEnvelope(badMagic) }

        // Bad version
        val badVersion = valid.copyOf().also { it[4] = 9.toByte() }
        assertThrowsIllegalState("version") { NoteCraftBackupManager.verifyKotlinEnvelope(badVersion) }

        // Truncated
        val truncated = valid.copyOf(valid.size - 1)
        assertThrowsIllegalState("truncated") { NoteCraftBackupManager.verifyKotlinEnvelope(truncated) }

        // Bit-flipped payload (CRC mismatch)
        val tampered = valid.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        assertThrowsIllegalState("Checksum") { NoteCraftBackupManager.verifyKotlinEnvelope(tampered) }

        // Oversized header length (> 128 MB)
        val oversized = ByteArray(NoteCraftBackupManager.NCB_HEADER_LEN)
        ByteBuffer.wrap(oversized).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("NCB1".toByteArray(Charsets.US_ASCII))
            putShort(1)
            putShort(0)
            putInt(CRC32().value.toInt())
            putInt(129 * 1024 * 1024)
        }
        assertThrowsIllegalState("128 MB") { NoteCraftBackupManager.verifyKotlinEnvelope(oversized) }
    }

    @Test
    fun backupHelpers_blockPathTraversalAndEnforceReadLimits() {
        assertEquals("song.nbs", NoteCraftBackupManager.sanitizeEntryFileName("files/song.nbs"))
        assertNull(NoteCraftBackupManager.sanitizeEntryFileName("files/../evil.nbs"))
        assertNull(NoteCraftBackupManager.sanitizeEntryFileName("files/a\\b.nbs"))
        assertNull(NoteCraftBackupManager.sanitizeEntryFileName("files/sub/dir.nbs"))
        assertNull(NoteCraftBackupManager.sanitizeEntryFileName("files/\u0000song.nbs"))
        assertNull(NoteCraftBackupManager.sanitizeEntryFileName("other/song.nbs"))

        val data = ByteArray(64) { 7 }
        val ok = NoteCraftBackupManager.readBoundedBytes(ByteArrayInputStream(data), 64, "test.json")
        assertEquals(64, ok.size)
        assertThrowsIllegalState("safety size limit") {
            NoteCraftBackupManager.readBoundedBytes(ByteArrayInputStream(data), 32, "bomb.json")
        }
    }

    @Test
    fun dspHelpers_maintainTwsHeadroomAndRecoverFromNonFiniteInputs() {
        // softLimit linear below knee, bounded below 0.84, zero for non-finite
        assertEquals(0.4f, AudioSynthesizer.softLimit(0.4f), 0.0001f)
        val high = AudioSynthesizer.softLimit(10f)
        val low = AudioSynthesizer.softLimit(-10f)
        assertTrue(high > 0.56f && high < 0.84f)
        assertTrue(low < -0.56f && low > -0.84f)
        assertEquals(0f, AudioSynthesizer.softLimit(Float.NaN), 0f)
        assertEquals(0f, AudioSynthesizer.softLimit(Float.POSITIVE_INFINITY), 0f)

        // DcBlocker removes constant DC offset
        val dc = AudioSynthesizer.DcBlocker(44100)
        var last = 0f
        repeat(4000) {
            last = dc.processL(0.5f)
        }
        assertTrue("Expected DC output < 0.01f, got $last", kotlin.math.abs(last) < 0.01f)

        // FiveBandEqualizer sanitizes NaN gains and NaN samples safely
        val eq = AudioSynthesizer.FiveBandEqualizer(48000.0)
        eq.updateGains(listOf(Float.NaN, Float.POSITIVE_INFINITY, 3f, -20f, 50f))
        eq.applyPendingIfDirty()
        val out = eq.processLeft(Float.NaN)
        assertTrue(out.isFinite())
        assertEquals(0f, out, 0.0001f)
    }

    @Test
    fun nbsWriter_preservesV6InstrumentsSparseLayersAndCustomInstruments() {
        val original = ParsedSequence(
            title = "Trumpet Test",
            author = "Tester",
            originalAuthor = "",
            description = "Checks v6 + sparse layers + custom instruments",
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = 6,
            vanillaInstrumentCount = 20,
            tempoTps = 10f,
            lengthTicks = 12,
            layerCount = 3,
            timeSignature = 4,
            loopEnabled = true,
            maxLoopCount = 2,
            loopStartTick = 4,
            notes = listOf(
                NoteEvent(tick = 2, layer = 2, instrument = 17, key = 48, velocity = 90, panning = 120, pitch = 1500)
            ),
            layers = listOf(
                NbsLayerInfo(index = 2, name = "Brass Lead", locked = true, volume = 85, stereo = 130)
            ),
            customInstruments = listOf(
                CustomInstrumentInfo(name = "Chime", fileName = "chime.ogg", key = 50, pressKey = true)
            ),
            usedFallbackRepair = false,
            repairLog = emptyList()
        )

        val encoded = NbsWriter.toOpenNbsV5(original)
        val decoded = NbsParser.parse(encoded, "Fallback")

        assertEquals(6, decoded.nbsVersion)
        assertEquals(20, decoded.vanillaInstrumentCount)
        assertEquals(1, decoded.notes.size)
        assertEquals(17, decoded.notes[0].instrument)
        assertEquals(1500, decoded.notes[0].pitch)
        assertEquals(2, decoded.notes[0].layer)
        assertEquals("Brass Lead", decoded.layers[2].name)
        assertTrue(decoded.layers[2].locked)
        assertEquals(85, decoded.layers[2].volume)
        assertEquals(130, decoded.layers[2].stereo)
        assertEquals(1, decoded.customInstruments.size)
        assertEquals("Chime", decoded.customInstruments[0].name)
        assertEquals("chime.ogg", decoded.customInstruments[0].fileName)
        assertEquals(50, decoded.customInstruments[0].key)
        assertTrue(decoded.customInstruments[0].pressKey)
    }

    @Test
    fun nbsParser_respectsAllowFallbackRepairFalse() {
        val malformed = ByteArray(18) { idx -> (idx * 37 + 13).toByte() }
        val strictResult = NbsParser.parse(malformed, "Broken", allowFallbackRepair = false)
        assertEquals(0, strictResult.notes.size)
        assertTrue(
            "Expected repairLog to mention disabled fallback, got ${strictResult.repairLog}",
            strictResult.repairLog.any { it.contains("auto fallback repair is disabled", ignoreCase = true) }
        )

        val validSeq = ParsedSequence(
            title = "Strict Valid",
            author = "Tester",
            originalAuthor = "",
            description = "Should decode cleanly even without fallback repair",
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = 6,
            vanillaInstrumentCount = 20,
            tempoTps = 10f,
            lengthTicks = 4,
            layerCount = 1,
            timeSignature = 4,
            loopEnabled = false,
            maxLoopCount = 0,
            loopStartTick = 0,
            notes = listOf(
                NoteEvent(tick = 1, layer = 0, instrument = 0, key = 45, velocity = 100, panning = 100, pitch = 0)
            ),
            layers = listOf(
                NbsLayerInfo(index = 0, name = "Piano", locked = false, volume = 100, stereo = 100)
            ),
            customInstruments = emptyList(),
            usedFallbackRepair = false,
            repairLog = emptyList()
        )
        val encoded = NbsWriter.toOpenNbsV5(validSeq)
        val decodedStrict = NbsParser.parse(encoded, "Fallback", allowFallbackRepair = false)
        assertEquals("Strict Valid", decodedStrict.title)
        assertEquals(1, decodedStrict.notes.size)
        assertEquals(5, decodedStrict.nbsVersion)
    }

    private fun assertThrowsIllegalState(expectedSubstring: String, block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected IllegalStateException containing '$expectedSubstring'")
        } catch (ex: IllegalStateException) {
            assertTrue(
                "Expected message containing '$expectedSubstring' but got '${ex.message}'",
                ex.message?.contains(expectedSubstring, ignoreCase = true) == true
            )
        }
    }
}
