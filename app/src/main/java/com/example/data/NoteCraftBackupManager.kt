package com.example.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.BuildConfig
import com.example.audio.NativeRustDsp
import com.example.audio.SoundEngineMode
import com.example.audio.VisualizerStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.CheckedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupImportSummary(
    val restoredTracks: Int,
    val restoredAlbums: Int,
    val restoredHistory: Int,
    val restoredAudioFiles: Int,
    val verifiedByRust: Boolean
)

/**
 * Custom `.ncb` (NoteCraft Backup) exporter & importer.
 *
 * Binary envelope (`NCB1`, verified identically by Rust `backup_codec.rs` and Kotlin fallback):
 *   [0..4]   magic "NCB1"
 *   [4..6]   format version (u16 LE = 1)
 *   [6..8]   flags (u16 LE, bit 0 = includes audio files)
 *   [8..12]  IEEE 802.3 CRC-32 of ZIP payload (u32 LE)
 *   [12..16] ZIP payload byte length (u32 LE)
 *   [16..]   ZIP payload (`manifest.json`, `settings.json`, `library.json`, optional `files/` entries)
 */
class NoteCraftBackupManager(
    private val context: Context,
    private val db: NoteCraftDatabase,
    private val settingsRepo: SettingsRepository
) {
    companion object {
        const val NCB_EXTENSION = "ncb"
        private const val NCB_MAGIC = "NCB1"
        private const val NCB_VERSION: Short = 1
        internal const val NCB_HEADER_LEN = 16
        private const val MAX_BACKUP_BYTES = 128 * 1024 * 1024 // 128 MB compressed cap
        private const val MAX_JSON_ENTRY_BYTES = 4 * 1024 * 1024 // 4 MB per JSON entry
        private const val MAX_AUDIO_ENTRY_BYTES = 32 * 1024 * 1024 // 32 MB per audio file
        private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 192L * 1024L * 1024L // zip-bomb guard
        private const val MAX_ZIP_ENTRIES = 2000

        fun suggestedFileName(): String {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
            return "notecraft-backup-$stamp.$NCB_EXTENSION"
        }

        internal fun buildEnvelopeHeader(crc32Value: Long, payloadLength: Int, includesAudio: Boolean): ByteArray {
            val buf = ByteBuffer.allocate(NCB_HEADER_LEN).order(ByteOrder.LITTLE_ENDIAN)
            buf.put(NCB_MAGIC.toByteArray(Charsets.US_ASCII))
            buf.putShort(NCB_VERSION)
            buf.putShort(if (includesAudio) 1 else 0)
            buf.putInt(crc32Value.toInt())
            buf.putInt(payloadLength)
            return buf.array()
        }

        internal fun wrapKotlinEnvelope(payload: ByteArray, includesAudio: Boolean): ByteArray {
            val crc = CRC32().apply { update(payload) }.value
            val header = buildEnvelopeHeader(crc, payload.size, includesAudio)
            val out = ByteArray(NCB_HEADER_LEN + payload.size)
            System.arraycopy(header, 0, out, 0, NCB_HEADER_LEN)
            System.arraycopy(payload, 0, out, NCB_HEADER_LEN, payload.size)
            return out
        }

        internal fun verifyKotlinEnvelope(bytes: ByteArray): Int {
            if (bytes.size < NCB_HEADER_LEN) error(describeEnvelopeError(-1))
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magicBytes = ByteArray(4)
            buf.get(magicBytes)
            if (String(magicBytes, Charsets.US_ASCII) != NCB_MAGIC) error(describeEnvelopeError(-2))
            val version = buf.short
            if (version != NCB_VERSION) error(describeEnvelopeError(-3))
            buf.short // flags
            val expectedCrc = buf.int.toLong() and 0xFFFFFFFFL
            val expectedLen = buf.int.toLong() and 0xFFFFFFFFL
            if (expectedLen > MAX_BACKUP_BYTES) error(describeEnvelopeError(-6))
            if (bytes.size.toLong() != NCB_HEADER_LEN + expectedLen) error(describeEnvelopeError(-4))
            val actualCrc = CRC32().apply { update(bytes, NCB_HEADER_LEN, bytes.size - NCB_HEADER_LEN) }.value
            if (actualCrc != expectedCrc) error(describeEnvelopeError(-5))
            return NCB_HEADER_LEN
        }

        internal fun sanitizeEntryFileName(rawEntryName: String): String? {
            if (!rawEntryName.startsWith("files/")) return null
            if (rawEntryName.contains('\u0000') || rawEntryName.contains('\\')) return null
            val rel = rawEntryName.removePrefix("files/")
            if (rel.isBlank() || rel.startsWith('/') || rel.contains('/')) return null
            if (rel == "." || rel == ".." || rel.contains("..")) return null
            return rel
        }

        internal fun readBoundedBytes(input: InputStream, maxBytes: Int, label: String): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) error("Backup entry '$label' exceeds safety size limit.")
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }

        internal fun copyBoundedToStream(input: InputStream, output: OutputStream, maxBytes: Long, label: String): Long {
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) error("Backup entry '$label' exceeds safety size limit.")
                output.write(buf, 0, read)
            }
            return total
        }

        private fun describeEnvelopeError(code: Int): String = when (code) {
            -1 -> "Backup file is too small or empty."
            -2 -> "Invalid file format: missing NCB1 backup signature."
            -3 -> "Unsupported .ncb backup version."
            -4 -> "Backup file appears truncated or corrupted."
            -5 -> "Checksum mismatch: backup file is damaged."
            -6 -> "Backup payload exceeds 128 MB safety limit."
            else -> "Invalid .ncb backup file."
        }
    }

    suspend fun exportToUri(
        uri: Uri,
        settings: UserSettings,
        includeAudioFiles: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val tracks = db.trackDao().getAllOnce()
            val albums = db.albumDao().getAllOnce()
            val refs = db.trackAlbumDao().getAllOnce()
            val history = db.historyDao().getAllOnce()

            val stagedZip = File(context.cacheDir, "ncb_export_${System.nanoTime()}.tmp")
            try {
                val crc = CRC32()
                val libraryDir = File(context.filesDir, "library").apply { mkdirs() }
                val libraryCanonicalPrefix = libraryDir.canonicalPath + File.separator

                CheckedOutputStream(BufferedOutputStream(stagedZip.outputStream(), 32 * 1024), crc).use { checked ->
                    ZipOutputStream(checked).use { zip ->
                        val manifest = JSONObject().apply {
                            put("format", "NCB1")
                            put("version", 1)
                            put("appVersion", BuildConfig.VERSION_NAME)
                            put("versionCode", BuildConfig.VERSION_CODE)
                            put("createdAt", System.currentTimeMillis())
                            put("trackCount", tracks.size)
                            put("albumCount", albums.size)
                            put("historyCount", history.size)
                            put("includesAudio", includeAudioFiles)
                        }
                        putJsonEntry(zip, "manifest.json", manifest.toString(2))
                        putJsonEntry(zip, "settings.json", encodeSettings(settings).toString(2))
                        putJsonEntry(zip, "library.json", encodeLibrary(tracks, albums, refs, history).toString(2))

                        if (includeAudioFiles) {
                            val addedNames = mutableSetOf<String>()
                            tracks.forEach { track ->
                                val file = File(track.filePath)
                                val safeEntryName = file.name
                                if (file.exists() && file.isFile &&
                                    file.canonicalPath.startsWith(libraryCanonicalPrefix) &&
                                    addedNames.add(safeEntryName) &&
                                    file.length() <= MAX_AUDIO_ENTRY_BYTES.toLong()
                                ) {
                                    zip.putNextEntry(ZipEntry("files/$safeEntryName"))
                                    file.inputStream().use { it.copyTo(zip, bufferSize = 32 * 1024) }
                                    zip.closeEntry()
                                }
                            }
                        }
                    }
                }

                val payloadLen = stagedZip.length()
                if (payloadLen > MAX_BACKUP_BYTES.toLong()) {
                    error("Backup exceeds 128 MB safety limit. Try disabling 'Include audio files'.")
                }
                val header = buildEnvelopeHeader(crc.value, payloadLen.toInt(), includeAudioFiles)
                val totalSize = NCB_HEADER_LEN + payloadLen

                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(header)
                    stagedZip.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                    out.flush()
                } ?: error("Cannot open destination file for writing.")

                val mb = totalSize / (1024f * 1024f)
                val sizeLabel = if (mb >= 1f) String.format(Locale.US, "%.1f MB", mb) else "${totalSize / 1024} KB"
                "Backed up ${tracks.size} tracks & ${albums.size} albums ($sizeLabel)"
            } finally {
                stagedZip.delete()
            }
        }
    }

    suspend fun importFromUri(uri: Uri): Result<BackupImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val stagedZip = File(context.cacheDir, "ncb_import_${System.nanoTime()}.tmp")
            val libraryDir = File(context.filesDir, "library").apply { mkdirs() }
            val libraryCanonicalPrefix = libraryDir.canonicalPath + File.separator
            val stagedFiles = mutableListOf<Pair<File, File>>()
            var manifestJson: String? = null
            var settingsJson: String? = null
            var libraryJson: String? = null
            var totalUncompressed = 0L
            var entryCount = 0
            val verifiedByRust = false

            try {
                // Stream header & payload directly to temp file with incremental IEEE CRC-32 (matches backup_codec.rs)
                context.contentResolver.openInputStream(uri)?.use { rawInput ->
                    val header = ByteArray(NCB_HEADER_LEN)
                    var headerRead = 0
                    while (headerRead < NCB_HEADER_LEN) {
                        val r = rawInput.read(header, headerRead, NCB_HEADER_LEN - headerRead)
                        if (r <= 0) error(describeEnvelopeError(-1))
                        headerRead += r
                    }
                    val hBuf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                    val magicBytes = ByteArray(4)
                    hBuf.get(magicBytes)
                    if (String(magicBytes, Charsets.US_ASCII) != NCB_MAGIC) error(describeEnvelopeError(-2))
                    if (hBuf.short != NCB_VERSION) error(describeEnvelopeError(-3))
                    hBuf.short // flags
                    val expectedCrc = hBuf.int.toLong() and 0xFFFFFFFFL
                    val expectedLen = hBuf.int.toLong() and 0xFFFFFFFFL
                    if (expectedLen > MAX_BACKUP_BYTES.toLong()) error(describeEnvelopeError(-6))

                    val crc = CRC32()
                    var totalPayload = 0L
                    val buf = ByteArray(32 * 1024)
                    BufferedOutputStream(stagedZip.outputStream(), 32 * 1024).use { out ->
                        while (true) {
                            val read = rawInput.read(buf)
                            if (read <= 0) break
                            totalPayload += read
                            if (totalPayload > expectedLen || totalPayload > MAX_BACKUP_BYTES.toLong()) {
                                error(describeEnvelopeError(-4))
                            }
                            crc.update(buf, 0, read)
                            out.write(buf, 0, read)
                        }
                    }
                    if (totalPayload != expectedLen) error(describeEnvelopeError(-4))
                    if (crc.value != expectedCrc) error(describeEnvelopeError(-5))
                } ?: error("Unable to read selected .ncb backup file.")

                ZipInputStream(BufferedInputStream(stagedZip.inputStream(), 32 * 1024)).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        entryCount++
                        if (entryCount > MAX_ZIP_ENTRIES) error("Backup contains too many entries.")
                        val name = entry.name
                        if (name.contains('\u0000') || name.contains("..")) {
                            error("Backup contains unsafe entry path.")
                        }
                        when {
                            name == "manifest.json" -> {
                                val bytes = readBoundedBytes(zis, MAX_JSON_ENTRY_BYTES, name)
                                totalUncompressed += bytes.size
                                manifestJson = bytes.toString(Charsets.UTF_8)
                            }
                            name == "settings.json" -> {
                                val bytes = readBoundedBytes(zis, MAX_JSON_ENTRY_BYTES, name)
                                totalUncompressed += bytes.size
                                settingsJson = bytes.toString(Charsets.UTF_8)
                            }
                            name == "library.json" -> {
                                val bytes = readBoundedBytes(zis, MAX_JSON_ENTRY_BYTES, name)
                                totalUncompressed += bytes.size
                                libraryJson = bytes.toString(Charsets.UTF_8)
                            }
                            name.startsWith("files/") && !entry.isDirectory -> {
                                val safeName = sanitizeEntryFileName(name)
                                    ?: error("Unsafe audio file path inside backup.")
                                val dest = File(libraryDir, safeName)
                                if (!dest.canonicalPath.startsWith(libraryCanonicalPrefix)) {
                                    error("Blocked path traversal entry inside backup.")
                                }
                                val staged = File(libraryDir, "$safeName.ncbpart")
                                val written = staged.outputStream().use { out ->
                                    copyBoundedToStream(zis, out, MAX_AUDIO_ENTRY_BYTES.toLong(), name)
                                }
                                totalUncompressed += written
                                stagedFiles.add(staged to dest)
                            }
                        }
                        if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            error("Backup uncompressed size exceeds 192 MB safety limit.")
                        }
                        zis.closeEntry()
                    }
                }

                // Validate manifest before mutating settings or database
                val manifestRaw = manifestJson ?: error("Backup is missing manifest.json.")
                val manifest = JSONObject(manifestRaw)
                if (manifest.optString("format") != "NCB1" || manifest.optInt("version", 0) != 1) {
                    error("Incompatible .ncb manifest version.")
                }

                var restoredTracks = 0
                var restoredAlbums = 0
                var restoredHistory = 0

                // Commit database restore atomically inside a single Room transaction
                libraryJson?.let { rawLib ->
                    val obj = JSONObject(rawLib)
                    db.withTransaction {
                        val albumArr = obj.optJSONArray("albums") ?: JSONArray()
                        for (i in 0 until albumArr.length()) {
                            val a = albumArr.getJSONObject(i)
                            val name = a.optString("name").trim()
                            if (name.isNotEmpty()) {
                                db.albumDao().insertIfAbsent(
                                    AlbumEntity(
                                        name = name,
                                        description = a.optString("description"),
                                        accentHex = a.optLong("accentHex", 0xFF10B981),
                                        isFavorite = a.optBoolean("isFavorite", false),
                                        createdAt = a.optLong("createdAt", System.currentTimeMillis())
                                    )
                                )
                                restoredAlbums++
                            }
                        }

                        val oldToNewTrackId = mutableMapOf<Long, Long>()
                        val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
                        for (i in 0 until tracksArr.length()) {
                            val t = tracksArr.getJSONObject(i)
                            val oldId = t.optLong("id", 0L)
                            val storedName = t.optString("fileName")
                            val origPath = t.optString("filePath")
                            val safeStored = storedName.takeIf { it.isNotBlank() && !it.contains("..") && !it.contains('/') && !it.contains('\\') }
                            val bundledFile = safeStored?.let { File(libraryDir, it) }
                            val safeOrigFile = origPath.takeIf { it.isNotBlank() }?.let { path ->
                                runCatching {
                                    val f = File(path)
                                    f.takeIf { it.exists() && it.canonicalPath.startsWith(libraryCanonicalPrefix) }
                                }.getOrNull()
                            }
                            val resolvedPath = when {
                                bundledFile != null && (bundledFile.exists() || stagedFiles.any { it.second.name == bundledFile.name }) -> bundledFile.absolutePath
                                safeOrigFile != null -> safeOrigFile.absolutePath
                                else -> bundledFile?.absolutePath ?: ""
                            }
                            val existing = if (resolvedPath.isNotBlank()) db.trackDao().getByPath(resolvedPath) else null
                            if (existing != null) {
                                oldToNewTrackId[oldId] = existing.id
                            } else {
                                val newId = db.trackDao().insert(
                                    TrackEntity(
                                        id = 0L,
                                        title = t.optString("title", "Untitled"),
                                        author = t.optString("author", "Unknown"),
                                        originalAuthor = t.optString("originalAuthor"),
                                        description = t.optString("description"),
                                        album = t.optString("album", "Uncategorized"),
                                        filePath = resolvedPath,
                                        fileName = safeStored ?: storedName,
                                        format = t.optString("format", "NBS"),
                                        nbsVersion = t.optInt("nbsVersion", 5),
                                        durationMs = t.optLong("durationMs", 0L),
                                        bpm = t.optDouble("bpm", 150.0).toFloat(),
                                        layerCount = t.optInt("layerCount", 1),
                                        noteCount = t.optInt("noteCount", 0),
                                        isFavorite = t.optBoolean("isFavorite", false),
                                        usedFallbackRepair = t.optBoolean("usedFallbackRepair", false),
                                        repairSummary = t.optString("repairSummary"),
                                        playCount = t.optInt("playCount", 0),
                                        lastPlayedAt = t.optLong("lastPlayedAt", 0L),
                                        addedAt = t.optLong("addedAt", System.currentTimeMillis()),
                                        sourceUrl = t.optString("sourceUrl")
                                    )
                                )
                                oldToNewTrackId[oldId] = newId
                                restoredTracks++
                            }
                        }

                        val refsArr = obj.optJSONArray("trackAlbums") ?: JSONArray()
                        val newRefs = mutableListOf<TrackAlbumCrossRef>()
                        for (i in 0 until refsArr.length()) {
                            val r = refsArr.getJSONObject(i)
                            val newId = oldToNewTrackId[r.optLong("trackId")] ?: continue
                            val albumName = r.optString("albumName").trim()
                            if (albumName.isNotEmpty()) {
                                db.albumDao().insertIfAbsent(AlbumEntity(albumName))
                                newRefs.add(TrackAlbumCrossRef(newId, albumName))
                            }
                        }
                        if (newRefs.isNotEmpty()) db.trackAlbumDao().insertAll(newRefs)

                        val historyArr = obj.optJSONArray("history") ?: JSONArray()
                        for (i in 0 until historyArr.length()) {
                            val h = historyArr.getJSONObject(i)
                            val mappedId = oldToNewTrackId[h.optLong("trackId")] ?: h.optLong("trackId")
                            db.historyDao().insert(
                                PlayHistoryEntity(
                                    trackId = mappedId,
                                    trackTitle = h.optString("trackTitle"),
                                    trackAuthor = h.optString("trackAuthor"),
                                    format = h.optString("format", "NBS"),
                                    engineMode = h.optString("engineMode", "Note Block"),
                                    playedAt = h.optLong("playedAt", System.currentTimeMillis())
                                )
                            )
                            restoredHistory++
                        }
                    }
                }

                // Promote staged audio files only after manifest & DB transaction succeed (with rollback on error)
                var restoredAudioFiles = 0
                for ((staged, dest) in stagedFiles) {
                    val backup = File(libraryDir, "${dest.name}.ncbbak")
                    val hadExisting = dest.exists()
                    try {
                        if (hadExisting) {
                            if (backup.exists()) backup.delete()
                            if (!dest.renameTo(backup)) {
                                dest.copyTo(backup, overwrite = true)
                                dest.delete()
                            }
                        }
                        if (staged.renameTo(dest)) {
                            restoredAudioFiles++
                        } else {
                            staged.copyTo(dest, overwrite = true)
                            staged.delete()
                            restoredAudioFiles++
                        }
                        if (backup.exists()) backup.delete()
                    } catch (e: Throwable) {
                        runCatching { staged.delete() }
                        if (hadExisting && backup.exists() && !dest.exists()) {
                            runCatching { backup.renameTo(dest) }
                        }
                        throw e
                    }
                }

                // Apply settings last so a broken library payload never overwrites user preferences
                settingsJson?.let { restoreSettings(JSONObject(it)) }

                BackupImportSummary(
                    restoredTracks = restoredTracks,
                    restoredAlbums = restoredAlbums,
                    restoredHistory = restoredHistory,
                    restoredAudioFiles = restoredAudioFiles,
                    verifiedByRust = verifiedByRust
                )
            } finally {
                runCatching { stagedZip.delete() }
                stagedFiles.forEach { (staged, _) -> runCatching { staged.delete() } }
            }
        }
    }



    private fun putJsonEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun encodeSettings(s: UserSettings): JSONObject = JSONObject().apply {
        put("themeStyle", s.themeStyle.name)
        put("themeMode", s.themeMode.name)
        put("motionStyle", s.motionStyle.name)
        put("accent", s.accent.name)
        put("fontChoice", s.fontChoice.name)
        put("wallpaper", s.wallpaper.name)
        put("frostBlurDp", s.frostBlurDp.toDouble())
        put("defaultSoundMode", s.defaultSoundMode.name)
        put("visualizerStyle", s.visualizerStyle.name)
        put("visualizerEnabled", s.visualizerEnabled)
        put("enabledVisualizerStyles", JSONArray(s.enabledVisualizerStyles.map { it.name }))
        put("eqEnabled", s.eqEnabled)
        put("eqPresetName", s.eqPresetName)
        put("eqGainsDb", JSONArray(s.eqGainsDb.map { it.toDouble() }))
        put("autoFallbackRepair", s.autoFallbackRepair)
        put("discordRpcEnabled", s.discordRpcEnabled)
        put("discordBridgeUrl", s.discordBridgeUrl)
    }

    private suspend fun restoreSettings(obj: JSONObject) {
        obj.optString("themeStyle").let { raw ->
            ThemeStyle.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setThemeStyle(it) }
        }
        obj.optString("themeMode").let { raw ->
            ThemeMode.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setThemeMode(it) }
        }
        obj.optString("motionStyle").let { raw ->
            MotionStyle.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setMotionStyle(it) }
        }
        obj.optString("accent").let { raw ->
            AccentPalette.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setAccent(it) }
        }
        obj.optString("fontChoice").let { raw ->
            AppFontChoice.entries.firstOrNull { it.name == raw && it != AppFontChoice.CUSTOM_TTF }
                ?.let { settingsRepo.setFont(it) }
        }
        obj.optString("wallpaper").let { raw ->
            BuiltInWallpaper.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setWallpaper(it) }
        }
        if (obj.has("frostBlurDp")) {
            settingsRepo.setFrostBlur(obj.optDouble("frostBlurDp", 18.0).toFloat())
        }
        obj.optString("defaultSoundMode").let { raw ->
            SoundEngineMode.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setDefaultSoundMode(it) }
        }
        obj.optString("visualizerStyle").let { raw ->
            VisualizerStyle.entries.firstOrNull { it.name == raw }?.let { settingsRepo.setVisualizerStyle(it) }
        }
        if (obj.has("visualizerEnabled")) {
            settingsRepo.setVisualizerEnabled(obj.optBoolean("visualizerEnabled", true))
        }
        obj.optJSONArray("enabledVisualizerStyles")?.let { arr ->
            val enabledNames = (0 until arr.length()).map { arr.optString(it) }.toSet()
            VisualizerStyle.entries.forEach { vs ->
                settingsRepo.setVisualizerStyleEnabled(vs, vs.name in enabledNames)
            }
        }
        if (obj.has("eqEnabled")) {
            settingsRepo.setEqEnabled(obj.optBoolean("eqEnabled", true))
        }
        obj.optJSONArray("eqGainsDb")?.let { arr ->
            if (arr.length() == 5) {
                val gains = List(5) { i -> arr.optDouble(i, 0.0).toFloat() }
                settingsRepo.setEq(obj.optString("eqPresetName", "Flat"), gains)
            }
        }
        if (obj.has("autoFallbackRepair")) {
            settingsRepo.setAutoFallbackRepair(obj.optBoolean("autoFallbackRepair", true))
        }
        if (obj.has("discordRpcEnabled")) {
            settingsRepo.setDiscordRpcEnabled(obj.optBoolean("discordRpcEnabled", false))
        }
        if (obj.has("discordBridgeUrl")) {
            settingsRepo.setDiscordBridgeUrl(obj.optString("discordBridgeUrl"))
        }
    }

    private fun encodeLibrary(
        tracks: List<TrackEntity>,
        albums: List<AlbumEntity>,
        refs: List<TrackAlbumCrossRef>,
        history: List<PlayHistoryEntity>
    ): JSONObject = JSONObject().apply {
        put("albums", JSONArray().apply {
            albums.forEach { a ->
                put(JSONObject().apply {
                    put("name", a.name)
                    put("description", a.description)
                    put("accentHex", a.accentHex)
                    put("isFavorite", a.isFavorite)
                    put("createdAt", a.createdAt)
                })
            }
        })
        put("tracks", JSONArray().apply {
            tracks.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("author", t.author)
                    put("originalAuthor", t.originalAuthor)
                    put("description", t.description)
                    put("album", t.album)
                    put("filePath", t.filePath)
                    put("fileName", t.fileName)
                    put("format", t.format)
                    put("nbsVersion", t.nbsVersion)
                    put("durationMs", t.durationMs)
                    put("bpm", t.bpm.toDouble())
                    put("layerCount", t.layerCount)
                    put("noteCount", t.noteCount)
                    put("isFavorite", t.isFavorite)
                    put("usedFallbackRepair", t.usedFallbackRepair)
                    put("repairSummary", t.repairSummary)
                    put("playCount", t.playCount)
                    put("lastPlayedAt", t.lastPlayedAt)
                    put("addedAt", t.addedAt)
                    put("sourceUrl", t.sourceUrl)
                })
            }
        })
        put("trackAlbums", JSONArray().apply {
            refs.forEach { r ->
                put(JSONObject().apply {
                    put("trackId", r.trackId)
                    put("albumName", r.albumName)
                })
            }
        })
        put("history", JSONArray().apply {
            history.forEach { h ->
                put(JSONObject().apply {
                    put("trackId", h.trackId)
                    put("trackTitle", h.trackTitle)
                    put("trackAuthor", h.trackAuthor)
                    put("format", h.format)
                    put("engineMode", h.engineMode)
                    put("playedAt", h.playedAt)
                })
            }
        })
    }
}
