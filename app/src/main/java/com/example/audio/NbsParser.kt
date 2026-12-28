package com.example.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import kotlin.math.max
import kotlin.math.min

/**
 * Resilient binary parser for Minecraft Note Block Studio (.nbs) files.
 * Supports Classic NBS (v0) and OpenNBS (v1, v2, v3, v4, v5, and v6 with 20 vanilla instruments).
 * Includes automatic fallback recovery & heuristic scanning when header metadata,
 * string lengths, layer blocks, or EOF bytes are incompatible or truncated.
 */
object NbsParser {

    fun parse(
        bytes: ByteArray,
        fallbackTitle: String,
        allowFallbackRepair: Boolean = true
    ): ParsedSequence {
        val cleanTitle = fallbackTitle
            .substringBeforeLast('.')
            .replace('_', ' ')
            .ifBlank { "Untitled Note Block" }

        if (bytes.size < 6) {
            return emptyFallback(cleanTitle, "File is too small (${bytes.size} bytes) to be a valid NBS file.")
        }
        if (bytes.size > NativeRustDsp.MAX_NBS_BYTES) {
            return emptyFallback(cleanTitle, "File exceeds 16 MB NBS safety limit.")
        }

        // Fast-path: parse binary .nbs natively in Rust when libnotecraft_dsp.so is bundled.
        // Skip when strict mode (allowFallbackRepair == false) is requested since the Rust packet runs fallback internally.
        if (allowFallbackRepair) {
            NativeRustDsp.parseNbsPacket(bytes)?.let { packet ->
                decodeRustNbsPacket(packet, cleanTitle)?.let { return it }
            }
        }

        val repairLog = mutableListOf<String>()
        var usedFallback = false

        val result = runCatching { parseStrictOrLenient(bytes, cleanTitle, repairLog) }
        if (result.isSuccess) {
            val parsed = result.getOrThrow()
            if (parsed.notes.isNotEmpty() || (allowFallbackRepair && parsed.lengthTicks > 0)) {
                return parsed
            }
            if (!allowFallbackRepair) {
                return emptyFallback(
                    cleanTitle,
                    "Strict NBS parse returned 0 notes (auto fallback repair is disabled)."
                )
            }
            usedFallback = true
            repairLog.add("Primary parser returned 0 notes; running fallback heuristic note scanner.")
        } else {
            if (!allowFallbackRepair) {
                val reason = result.exceptionOrNull()?.message ?: "malformed header"
                return emptyFallback(
                    cleanTitle,
                    "Strict NBS parse failed: $reason (auto fallback repair is disabled)."
                )
            }
            usedFallback = true
            repairLog.add("Primary parser encountered: ${result.exceptionOrNull()?.message ?: "malformed header"}. Running fallback recovery.")
        }

        // Heuristic fallback scanner: tries Classic v0 and OpenNBS v1..v6 interpretations,
        // picks whichever yields the highest musical sanity score!
        val candidates = mutableListOf<ParsedSequence>()
        for (forcedVersion in listOf(5, 4, 3, 2, 1, 0, 6)) {
            runCatching {
                val log = mutableListOf("Forced NBS v$forcedVersion compatibility decoder")
                parseWithForcedVersion(bytes, cleanTitle, forcedVersion, log)
            }.getOrNull()?.let { if (it.notes.isNotEmpty()) candidates.add(it) }
        }

        val best = candidates.maxByOrNull { scoreSequence(it) }
        if (best != null && best.notes.isNotEmpty()) {
            val mergedLog = (repairLog + best.repairLog).distinct()
            return best.copy(usedFallbackRepair = true, repairLog = mergedLog)
        }

        // Last-resort raw binary recovery scan: finds plausible note-block jump/instrument/key sequences
        val salvaged = rawSalvageScan(bytes, cleanTitle, repairLog)
        if (salvaged.notes.isNotEmpty()) return salvaged

        return emptyFallback(cleanTitle, repairLog.joinToString(" | ").ifBlank { "No playable note blocks found." })
    }

    private fun parseStrictOrLenient(
        bytes: ByteArray,
        cleanTitle: String,
        repairLog: MutableList<String>
    ): ParsedSequence {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var usedFallback = false

        val firstShort = buf.u16()
        val isOpenNbs = firstShort == 0
        val nbsVersion: Int
        val vanillaInstruments: Int
        var songLength: Int

        if (isOpenNbs) {
            nbsVersion = buf.u8()
            vanillaInstruments = buf.u8().let { if (it in 1..64) it else 16 }
            if (nbsVersion > 6) {
                usedFallback = true
                repairLog.add("Future OpenNBS v$nbsVersion detected; decoding with v5/v6 fallback layout.")
            }
            if (nbsVersion == 6 && vanillaInstruments >= 20) {
                repairLog.add("OpenNBS v6 detected (20 vanilla instruments including trumpets).")
            }
            songLength = if (nbsVersion >= 3) buf.u16() else 0
        } else {
            nbsVersion = 0
            vanillaInstruments = 16
            songLength = firstShort
        }

        val songHeight = buf.safeU16(0)
        val songName = buf.safeNbsString(repairLog, "songName") { usedFallback = true }.ifBlank { cleanTitle }
        val songAuthor = buf.safeNbsString(repairLog, "songAuthor") { usedFallback = true }
        val originalAuthor = buf.safeNbsString(repairLog, "originalAuthor") { usedFallback = true }
        val description = buf.safeNbsString(repairLog, "description") { usedFallback = true }

        val rawTempo = buf.safeU16(1000)
        val tempoTps = when {
            rawTempo in 25..10000 -> rawTempo / 100f
            rawTempo in 1..24 -> {
                usedFallback = true
                repairLog.add("Unusual tempo value ($rawTempo); normalized to 10.0 TPS.")
                10f
            }
            else -> {
                usedFallback = true
                repairLog.add("Out-of-range tempo ($rawTempo); fell back to 10.0 TPS.")
                10f
            }
        }

        buf.skipSafe(2) // auto-save + auto-save duration
        val timeSig = buf.safeU8(4).let { if (it in 2..8) it else 4 }
        buf.skipSafe(20) // minutes spent + left/right clicks + added/removed blocks
        buf.safeNbsString(repairLog, "midiFileName") { usedFallback = true }

        var loopEnabled = false
        var maxLoopCount = 0
        var loopStartTick = 0
        if (isOpenNbs && nbsVersion >= 4 && buf.remaining() >= 4) {
            loopEnabled = buf.u8() != 0
            maxLoopCount = buf.u8()
            loopStartTick = buf.u16()
        }

        val notes = mutableListOf<NoteEvent>()
        var currentTick = -1
        var maxTickFound = 0
        var maxLayerFound = 0
        val maxSafeNotes = 120_000

        while (buf.remaining() >= 2 && notes.size < maxSafeNotes) {
            val tickJump = buf.u16()
            if (tickJump == 0) break
            currentTick += tickJump
            if (currentTick < 0) currentTick = 0

            var currentLayer = -1
            while (buf.remaining() >= 2 && notes.size < maxSafeNotes) {
                val layerJump = buf.u16()
                if (layerJump == 0) break
                currentLayer += layerJump
                if (currentLayer < 0) currentLayer = 0

                if (buf.remaining() < 2) {
                    usedFallback = true
                    repairLog.add("Truncated note entry at tick $currentTick; salvaged prior notes.")
                    break
                }

                val instrument = buf.u8()
                val key = buf.u8().coerceIn(0, 87)

                var velocity = 100
                var panning = 100
                var pitch = 0
                if (isOpenNbs && nbsVersion >= 4) {
                    if (buf.remaining() >= 4) {
                        velocity = buf.u8().coerceIn(0, 100)
                        panning = buf.u8().coerceIn(0, 200)
                        pitch = buf.i16().toInt().coerceIn(-2400, 2400)
                    } else {
                        usedFallback = true
                        repairLog.add("Missing v4+ note expression bytes at tick $currentTick; applied defaults.")
                        break
                    }
                }

                val normalizedInst = if (instrument < vanillaInstruments) {
                    instrument.coerceIn(0, 19)
                } else {
                    // Remap custom instrument slot safely into a pleasing melodic fallback index
                    (instrument % 16)
                }

                notes.add(
                    NoteEvent(
                        tick = currentTick,
                        layer = currentLayer,
                        instrument = normalizedInst,
                        key = key,
                        velocity = if (velocity == 0) 0 else velocity,
                        panning = panning,
                        pitch = pitch
                    )
                )
                if (currentTick > maxTickFound) maxTickFound = currentTick
                if (currentLayer > maxLayerFound) maxLayerFound = currentLayer
            }
        }

        if (songLength <= 0 || maxTickFound > songLength) {
            if (maxTickFound > 0) {
                songLength = maxTickFound
                if (nbsVersion >= 3) {
                    usedFallback = true
                    repairLog.add("Recalculated song length from parsed notes ($songLength ticks).")
                }
            }
        }

        val layers = mutableListOf<NbsLayerInfo>()
        val targetLayers = max(songHeight, maxLayerFound + 1).coerceAtMost(256)
        runCatching {
            for (i in 0 until targetLayers) {
                if (buf.remaining() < 4) break
                val nameLen = buf.peekI32()
                if (nameLen < 0 || nameLen > 256 || buf.remaining() < 4 + nameLen) {
                    usedFallback = true
                    repairLog.add("Layer metadata ended early at layer $i; using remaining notes cleanly.")
                    break
                }
                val layerName = buf.readNbsStringExact(nameLen).ifBlank { "Layer ${i + 1}" }
                val locked = if (isOpenNbs && nbsVersion >= 4 && buf.remaining() >= 1) buf.u8() != 0 else false
                val vol = if (buf.remaining() >= 1) buf.u8().coerceIn(0, 100) else 100
                val stereo = if (isOpenNbs && nbsVersion >= 2 && buf.remaining() >= 1) buf.u8().coerceIn(0, 200) else 100
                layers.add(NbsLayerInfo(i, layerName, locked, vol, stereo))
            }
        }.onFailure {
            usedFallback = true
            repairLog.add("Skipped incompatible layer section (${it.message}).")
        }

        val customInstruments = mutableListOf<CustomInstrumentInfo>()
        runCatching {
            if (buf.remaining() >= 1) {
                val customCount = buf.u8()
                if (customCount in 1..240) {
                    for (i in 0 until customCount) {
                        if (buf.remaining() < 8) break
                        val instNameLen = buf.peekI32()
                        if (instNameLen < 0 || instNameLen > 256 || buf.remaining() < 4 + instNameLen) break
                        val instName = buf.readNbsStringExact(instNameLen)
                        if (buf.remaining() < 4) break
                        val fileLen = buf.peekI32()
                        if (fileLen < 0 || fileLen > 512 || buf.remaining() < 4 + fileLen) break
                        val fileName = buf.readNbsStringExact(fileLen)
                        val key = if (buf.remaining() >= 1) buf.u8().coerceIn(0, 87) else 45
                        val pressKey = if (buf.remaining() >= 1) buf.u8() != 0 else false
                        customInstruments.add(CustomInstrumentInfo(instName, fileName, key, pressKey))
                    }
                    if (customInstruments.isNotEmpty()) {
                        repairLog.add("Detected ${customInstruments.size} custom instrument definitions (mapped to built-in fallback synth).")
                    }
                }
            }
        }

        return ParsedSequence(
            title = songName,
            author = songAuthor.ifBlank { "Unknown Creator" },
            originalAuthor = originalAuthor,
            description = description,
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = nbsVersion,
            vanillaInstrumentCount = vanillaInstruments,
            tempoTps = tempoTps,
            lengthTicks = max(songLength, maxTickFound),
            layerCount = max(songHeight, maxLayerFound + 1),
            timeSignature = timeSig,
            loopEnabled = loopEnabled,
            maxLoopCount = maxLoopCount,
            loopStartTick = loopStartTick,
            notes = notes,
            layers = layers,
            customInstruments = customInstruments,
            usedFallbackRepair = usedFallback,
            repairLog = repairLog
        )
    }

    private fun parseWithForcedVersion(
        bytes: ByteArray,
        cleanTitle: String,
        forcedVersion: Int,
        log: MutableList<String>
    ): ParsedSequence {
        val patched = bytes.copyOf()
        if (forcedVersion > 0 && patched.size >= 4) {
            patched[0] = 0
            patched[1] = 0
            patched[2] = forcedVersion.toByte()
        }
        return parseStrictOrLenient(patched, cleanTitle, log)
    }

    private fun rawSalvageScan(
        bytes: ByteArray,
        cleanTitle: String,
        repairLog: MutableList<String>
    ): ParsedSequence {
        repairLog.add("Applied deep binary note salvage scan.")
        val notes = mutableListOf<NoteEvent>()
        var i = min(64, bytes.size / 4)
        var tick = 0
        while (i + 3 < bytes.size && notes.size < 4000) {
            val inst = bytes[i].toInt() and 0xFF
            val key = bytes[i + 1].toInt() and 0xFF
            if (inst in 0..15 && key in 33..57) {
                notes.add(NoteEvent(tick = tick, layer = notes.size % 4, instrument = inst, key = key))
                tick += 2
                i += 4
            } else {
                i += 1
            }
        }
        return ParsedSequence(
            title = cleanTitle,
            author = "Recovered File",
            originalAuthor = "",
            description = "Salvaged via fallback compatibility decoder",
            sourceFormat = AudioFileFormat.NBS,
            nbsVersion = 5,
            vanillaInstrumentCount = 16,
            tempoTps = 10f,
            lengthTicks = tick,
            layerCount = 4,
            timeSignature = 4,
            loopEnabled = false,
            maxLoopCount = 0,
            loopStartTick = 0,
            notes = notes,
            layers = (0..3).map { NbsLayerInfo(it, "Recovered ${it + 1}") },
            customInstruments = emptyList(),
            usedFallbackRepair = true,
            repairLog = repairLog
        )
    }

    private fun scoreSequence(seq: ParsedSequence): Int {
        if (seq.notes.isEmpty()) return 0
        val validRange = seq.notes.count { it.key in 15..75 && it.instrument in 0..19 }
        val ratio = validRange.toFloat() / seq.notes.size
        return (seq.notes.size * ratio).toInt()
    }

    private fun emptyFallback(title: String, reason: String) = ParsedSequence(
        title = title,
        author = "Unknown",
        originalAuthor = "",
        description = reason,
        sourceFormat = AudioFileFormat.NBS,
        nbsVersion = 5,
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
        repairLog = listOf(reason)
    )

    private fun ByteBuffer.u8(): Int = if (remaining() >= 1) get().toInt() and 0xFF else 0
    private fun ByteBuffer.u16(): Int = if (remaining() >= 2) short.toInt() and 0xFFFF else 0
    private fun ByteBuffer.i16(): Short = if (remaining() >= 2) short else 0
    private fun ByteBuffer.peekI32(): Int = if (remaining() >= 4) getInt(position()) else -1
    private fun ByteBuffer.safeU8(default: Int): Int = if (remaining() >= 1) u8() else default
    private fun ByteBuffer.safeU16(default: Int): Int = if (remaining() >= 2) u16() else default
    private fun ByteBuffer.skipSafe(count: Int) {
        val next = (position() + count).coerceAtMost(limit())
        position(next)
    }

    private fun ByteBuffer.readNbsStringExact(len: Int): String {
        if (remaining() < 4 + len || len < 0) return ""
        int // consume length
        val strBytes = ByteArray(len)
        get(strBytes)
        return String(strBytes, Charset.forName("UTF-8")).replace("\u0000", "").trim()
    }

    internal fun decodeRustNbsPacket(packet: ByteArray, fallbackTitle: String): ParsedSequence? {
        if (packet.size < 32) return null
        return runCatching {
            val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
            val m0 = buf.get().toInt().toChar()
            val m1 = buf.get().toInt().toChar()
            val m2 = buf.get().toInt().toChar()
            val m3 = buf.get().toInt().toChar()
            val isV2 = (m0 == 'N' && m1 == 'B' && m2 == 'S' && m3 == '2')
            val isLegacyV1 = (m0 == 'N' && m1 == 'B' && m2 == 'S' && m3 == 'R')
            if (!isV2 && !isLegacyV1) return null

            val nbsVersion = buf.u8()
            val vanillaIc = buf.u8()
            val timeSig = buf.u8().coerceIn(2, 8)
            val flags = buf.u8()
            val loopEnabled = (flags and 1) != 0
            val usedFallback = (flags and 2) != 0
            val maxLoopCount = buf.u8()
            buf.skipSafe(3)

            val tempoX100 = buf.int.toLong() and 0xFFFFFFFFL
            val lengthTicks = (buf.int.toLong() and 0xFFFFFFFFL).toInt().coerceAtLeast(0)
            val layerCount = (buf.int.toLong() and 0xFFFFFFFFL).toInt().coerceAtLeast(1)
            val loopStartTick = (buf.int.toLong() and 0xFFFFFFFFL).toInt().coerceAtLeast(0)
            val noteCount = (buf.int.toLong() and 0xFFFFFFFFL).toInt().coerceIn(0, 120_000)

            fun readLenStr(): String {
                if (buf.remaining() < 4) return ""
                val len = buf.int
                if (len <= 0 || len > buf.remaining()) return ""
                val arr = ByteArray(len)
                buf.get(arr)
                return String(arr, Charset.forName("UTF-8"))
            }

            val title = readLenStr().ifBlank { fallbackTitle }
            val author = readLenStr().ifBlank { "Unknown Creator" }
            val origAuthor = readLenStr()
            val desc = readLenStr()
            val repairLogRaw = readLenStr()

            val notes = ArrayList<NoteEvent>(noteCount)
            for (i in 0 until noteCount) {
                if (buf.remaining() < 12) break
                val tick = buf.int.coerceAtLeast(0)
                val layer = buf.short.toInt() and 0xFFFF
                val inst = buf.u8().coerceIn(0, 19)
                val key = buf.u8().coerceIn(0, 87)
                val vel = buf.u8().coerceIn(0, 100)
                val pan = buf.u8().coerceIn(0, 200)
                val pitch = buf.short.toInt().coerceIn(-2400, 2400)
                notes.add(NoteEvent(tick = tick, layer = layer, instrument = inst, key = key, velocity = vel, panning = pan, pitch = pitch))
            }

            val layerOutCount = if (buf.remaining() >= 4) (buf.int.coerceIn(0, 256)) else 0
            val layers = ArrayList<NbsLayerInfo>(layerOutCount)
            for (i in 0 until layerOutCount) {
                if (buf.remaining() < 5) break
                val locked = buf.u8() != 0
                val vol = buf.u8().coerceIn(0, 100)
                val stereo = buf.u8().coerceIn(0, 200)
                val nlen = buf.short.toInt() and 0xFFFF
                val lname = if (nlen in 1..buf.remaining()) {
                    val nb = ByteArray(nlen)
                    buf.get(nb)
                    String(nb, Charset.forName("UTF-8"))
                } else {
                    "Layer ${i + 1}"
                }
                layers.add(NbsLayerInfo(i, lname, locked, vol, stereo))
            }

            val customInstruments = mutableListOf<CustomInstrumentInfo>()
            if (isV2 && buf.remaining() >= 4) {
                val customCount = buf.int.coerceIn(0, 240)
                for (i in 0 until customCount) {
                    if (buf.remaining() < 6) break
                    val ciKey = buf.u8().coerceIn(0, 87)
                    val ciPressKey = buf.u8() != 0
                    val nlen = buf.short.toInt() and 0xFFFF
                    if (nlen > buf.remaining()) break
                    val ciName = if (nlen > 0) {
                        val nb = ByteArray(nlen)
                        buf.get(nb)
                        String(nb, Charset.forName("UTF-8"))
                    } else ""
                    if (buf.remaining() < 2) break
                    val flen = buf.short.toInt() and 0xFFFF
                    if (flen > buf.remaining()) break
                    val ciFile = if (flen > 0) {
                        val fb = ByteArray(flen)
                        buf.get(fb)
                        String(fb, Charset.forName("UTF-8"))
                    } else ""
                    customInstruments.add(CustomInstrumentInfo(ciName, ciFile, ciKey, ciPressKey))
                }
            }

            val logList = if (repairLogRaw.isNotBlank()) repairLogRaw.lines() else emptyList()
            ParsedSequence(
                title = title,
                author = author,
                originalAuthor = origAuthor,
                description = desc,
                sourceFormat = AudioFileFormat.NBS,
                nbsVersion = nbsVersion,
                vanillaInstrumentCount = vanillaIc,
                tempoTps = (tempoX100 / 100f).coerceIn(0.25f, 100f),
                lengthTicks = lengthTicks,
                layerCount = layerCount,
                timeSignature = timeSig,
                loopEnabled = loopEnabled,
                maxLoopCount = maxLoopCount,
                loopStartTick = loopStartTick,
                notes = notes,
                layers = layers,
                customInstruments = customInstruments,
                usedFallbackRepair = usedFallback,
                repairLog = logList
            )
        }.getOrNull()
    }

    private fun ByteBuffer.safeNbsString(
        log: MutableList<String>,
        field: String,
        onRepair: () -> Unit
    ): String {
        if (remaining() < 4) {
            onRepair()
            log.add("EOF before reading $field.")
            return ""
        }
        val len = peekI32()
        if (len < 0 || len > 4096 || remaining() < 4 + len) {
            onRepair()
            log.add("Invalid string length ($len) in $field; skipped safely.")
            return ""
        }
        return readNbsStringExact(len)
    }
}
