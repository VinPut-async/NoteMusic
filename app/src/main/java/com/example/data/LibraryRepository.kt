package com.example.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.audio.AudioFileFormat
import com.example.audio.MidiParser
import com.example.audio.NativeRustDsp
import com.example.audio.NbsParser
import com.example.audio.NbsWriter
import com.example.audio.ParsedSequence
import com.example.audio.StarterDemoGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class LibraryRepository(
    private val context: Context,
    private val db: NoteCraftDatabase
) {
    val allTracks: Flow<List<TrackEntity>> = db.trackDao().observeAllTracks()
    val favoriteTracks: Flow<List<TrackEntity>> = db.trackDao().observeFavorites()
    val mostPlayedTracks: Flow<List<TrackEntity>> = db.trackDao().observeMostPlayed()
    val playHistory: Flow<List<PlayHistoryEntity>> = db.historyDao().observeHistory()
    val customAlbums: Flow<List<AlbumEntity>> = db.albumDao().observeAlbums()
    val trackAlbums: Flow<List<TrackAlbumCrossRef>> = db.trackAlbumDao().observeAll()

    private val libraryDir: File get() = File(context.filesDir, "library").apply { mkdirs() }
    private val convertedDir: File get() = File(context.filesDir, "converted").apply { mkdirs() }

    suspend fun ensureSeededDemos() = withContext(Dispatchers.IO) {
        if (db.trackDao().countTracks() > 0) return@withContext
        val demos = StarterDemoGenerator.ensureStarterDemos(context)
        demos.forEach { demo ->
            val s = demo.sequence
            db.albumDao().insertIfAbsent(AlbumEntity(demo.album, "Built-in Note Block collection"))
            val id = db.trackDao().insert(
                TrackEntity(
                    title = s.title,
                    author = s.author,
                    originalAuthor = s.originalAuthor,
                    description = s.description,
                    album = demo.album,
                    filePath = demo.filePath,
                    fileName = demo.fileName,
                    format = AudioFileFormat.NBS.name,
                    nbsVersion = s.nbsVersion,
                    durationMs = s.durationMs,
                    bpm = s.baseBpm,
                    layerCount = s.layerCount,
                    noteCount = s.notes.size,
                    usedFallbackRepair = s.usedFallbackRepair,
                    repairSummary = s.repairLog.joinToString("\n")
                )
            )
            if (demo.album.isNotBlank()) {
                db.trackAlbumDao().insert(TrackAlbumCrossRef(id, demo.album))
            }
        }
    }

    suspend fun importFromUri(
        uri: Uri,
        targetAlbum: String = "Imported",
        allowFallbackRepair: Boolean = true
    ): Result<TrackEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val mime = resolver.getType(uri)
                val displayName = resolveDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.nbs"
                val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "track.nbs" }
                val format = AudioFileFormat.fromFileName(safeName, mime)
                val ext = if (safeName.contains('.')) safeName.substringAfterLast('.') else format.extension
                val storedFileName = "${UUID.randomUUID().toString().take(8)}_${safeName.substringBeforeLast('.')}.$ext"
                val destFile = File(libraryDir, storedFileName)
                // Stream-copy straight to disk so large FLAC/WAV files never cause OOM spikes
                resolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output -> input.copyTo(output, bufferSize = 32 * 1024) }
                } ?: error("Unable to read selected file.")
                if (format.isSequence) {
                    val bytes = readFileBounded(destFile, NativeRustDsp.MAX_NBS_BYTES)
                        ?: run {
                            destFile.delete()
                            error("Sequence file exceeds 16 MB safety limit.")
                        }
                    indexFileEntity(destFile, storedFileName, safeName, format, bytes, targetAlbum, sourceUrl = "", allowFallbackRepair = allowFallbackRepair)
                } else {
                    indexDirectAudioEntity(destFile, storedFileName, safeName, format, targetAlbum, sourceUrl = "")
                }
            }
        }

    suspend fun importFromBytes(
        bytes: ByteArray,
        fileName: String,
        album: String = "Note Block World",
        sourceUrl: String = "",
        allowFallbackRepair: Boolean = true
    ): Result<TrackEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "track.nbs" }
            val format = AudioFileFormat.fromFileName(safeName, null)
            val ext = if (safeName.contains('.')) safeName.substringAfterLast('.') else format.extension
            val storedFileName = "${UUID.randomUUID().toString().take(8)}_${safeName.substringBeforeLast('.')}.$ext"
            val destFile = File(libraryDir, storedFileName)
            destFile.writeBytes(bytes)
            if (format.isSequence) {
                indexFileEntity(destFile, storedFileName, safeName, format, bytes, album, sourceUrl, allowFallbackRepair)
            } else {
                indexDirectAudioEntity(destFile, storedFileName, safeName, format, album, sourceUrl)
            }
        }
    }

    private suspend fun indexFileEntity(
        destFile: File,
        storedFileName: String,
        safeName: String,
        format: AudioFileFormat,
        bytes: ByteArray,
        album: String,
        sourceUrl: String,
        allowFallbackRepair: Boolean = true
    ): TrackEntity {
        val entity = when (format) {
            AudioFileFormat.NBS -> {
                val seq = NbsParser.parse(bytes, safeName, allowFallbackRepair = allowFallbackRepair)
                TrackEntity(
                    title = seq.title,
                    author = seq.author,
                    originalAuthor = seq.originalAuthor,
                    description = seq.description,
                    album = album,
                    filePath = destFile.absolutePath,
                    fileName = storedFileName,
                    format = format.name,
                    nbsVersion = seq.nbsVersion,
                    durationMs = seq.durationMs,
                    bpm = seq.baseBpm,
                    layerCount = seq.layerCount,
                    noteCount = seq.notes.size,
                    usedFallbackRepair = seq.usedFallbackRepair,
                    repairSummary = seq.repairLog.joinToString("\n"),
                    sourceUrl = sourceUrl
                )
            }
            AudioFileFormat.MIDI -> {
                val seq = MidiParser.parse(bytes, safeName)
                TrackEntity(
                    title = seq.title,
                    author = seq.author,
                    description = seq.description,
                    album = album,
                    filePath = destFile.absolutePath,
                    fileName = storedFileName,
                    format = format.name,
                    nbsVersion = -1,
                    durationMs = seq.durationMs,
                    bpm = seq.baseBpm,
                    layerCount = seq.layerCount,
                    noteCount = seq.notes.size,
                    usedFallbackRepair = seq.usedFallbackRepair,
                    repairSummary = seq.repairLog.joinToString("\n"),
                    sourceUrl = sourceUrl
                )
            }
            else -> {
                return indexDirectAudioEntity(destFile, storedFileName, safeName, format, album, sourceUrl)
            }
        }

        val id = db.trackDao().insert(entity)
        if (album.isNotBlank()) {
            db.albumDao().insertIfAbsent(AlbumEntity(album))
            db.trackAlbumDao().insert(TrackAlbumCrossRef(id, album))
        }
        return entity.copy(id = id)
    }

    private suspend fun indexDirectAudioEntity(
        destFile: File,
        storedFileName: String,
        safeName: String,
        format: AudioFileFormat,
        album: String,
        sourceUrl: String
    ): TrackEntity {
        val fallbackTitle = safeName.substringBeforeLast('.').replace('_', ' ').ifBlank { "Audio Track" }
        var metaTitle: String? = null
        var metaArtist: String? = null
        var metaAlbum: String? = null
        var metaDuration = 0L

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(destFile.absolutePath)
            metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
            metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
            metaDuration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        }
        runCatching { retriever.release() }

        val resolvedAlbum = metaAlbum ?: album
        val entity = TrackEntity(
            title = metaTitle ?: fallbackTitle,
            author = metaArtist ?: format.label,
            description = "Direct audio file (${format.label})",
            album = resolvedAlbum,
            filePath = destFile.absolutePath,
            fileName = storedFileName,
            format = format.name,
            nbsVersion = -1,
            durationMs = metaDuration,
            bpm = 120f,
            layerCount = 1,
            noteCount = 0,
            sourceUrl = sourceUrl
        )
        val id = db.trackDao().insert(entity)
        if (resolvedAlbum.isNotBlank()) {
            db.albumDao().insertIfAbsent(AlbumEntity(resolvedAlbum))
            db.trackAlbumDao().insert(TrackAlbumCrossRef(id, resolvedAlbum))
        }
        return entity.copy(id = id)
    }

    suspend fun loadSequenceForTrack(
        track: TrackEntity,
        allowFallbackRepair: Boolean = true
    ): ParsedSequence? = withContext(Dispatchers.IO) {
        val file = File(track.filePath)
        if (!file.exists()) return@withContext null
        val bytes = readFileBounded(file, NativeRustDsp.MAX_NBS_BYTES) ?: return@withContext null
        when (AudioFileFormat.valueOf(track.format.takeIf { it in AudioFileFormat.entries.map(Enum<*>::name) } ?: "NBS")) {
            AudioFileFormat.NBS -> NbsParser.parse(bytes, track.title, allowFallbackRepair = allowFallbackRepair)
            AudioFileFormat.MIDI -> MidiParser.parse(bytes, track.title)
            else -> null
        }
    }

    private fun readFileBounded(file: File, maxBytes: Int): ByteArray? {
        if (!file.isFile || file.length() > maxBytes.toLong()) return null
        return file.inputStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return@use null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    suspend fun convertTrackToOpenNbsV5(track: TrackEntity): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val seq = loadSequenceForTrack(track) ?: error("Only NBS and MIDI files can be converted to OpenNBS v5.")
            val outBytes = NbsWriter.toOpenNbsV5(seq)
            val safeTitle = track.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "converted" }
            val outFile = File(convertedDir, "${safeTitle}_v5.nbs")
            outFile.writeBytes(outBytes)

            // Also update the library copy if it was flagged for repair or old version
            if (track.format == AudioFileFormat.NBS.name && (track.usedFallbackRepair || track.nbsVersion != 5)) {
                val upgradedPath = File(libraryDir, "v5_${safeTitle}_${track.id}.nbs")
                upgradedPath.writeBytes(outBytes)
                db.trackDao().markConvertedToV5(
                    id = track.id,
                    newPath = upgradedPath.absolutePath,
                    newName = upgradedPath.name,
                    summary = "Converted & normalized to clean OpenNBS v5 format."
                )
            }
            outFile
        }
    }

    suspend fun recordPlayback(track: TrackEntity, engineMode: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        db.trackDao().recordPlay(track.id, now)
        db.historyDao().insert(
            PlayHistoryEntity(
                trackId = track.id,
                trackTitle = track.title,
                trackAuthor = track.author,
                format = track.format,
                engineMode = engineMode,
                playedAt = now
            )
        )
    }

    suspend fun toggleFavorite(track: TrackEntity) = withContext(Dispatchers.IO) {
        db.trackDao().setFavorite(track.id, !track.isFavorite)
    }

    suspend fun assignAlbum(trackId: Long, albumName: String) = withContext(Dispatchers.IO) {
        val trimmed = albumName.trim()
        if (trimmed.isEmpty()) return@withContext
        db.albumDao().insertIfAbsent(AlbumEntity(trimmed))
        db.trackAlbumDao().insert(TrackAlbumCrossRef(trackId, trimmed))
        db.trackDao().updateAlbum(trackId, trimmed)
    }

    suspend fun setTrackAlbums(trackId: Long, albumNames: Set<String>): String = withContext(Dispatchers.IO) {
        val cleaned = albumNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        db.trackAlbumDao().deleteForTrack(trackId)
        cleaned.forEach { name ->
            db.albumDao().insertIfAbsent(AlbumEntity(name))
        }
        if (cleaned.isNotEmpty()) {
            db.trackAlbumDao().insertAll(cleaned.map { TrackAlbumCrossRef(trackId, it) })
        }
        val primaryAlbum = cleaned.firstOrNull() ?: "Uncategorized"
        db.trackDao().updateAlbum(trackId, primaryAlbum)
        primaryAlbum
    }

    suspend fun createAlbum(name: String, description: String = "") = withContext(Dispatchers.IO) {
        val trimmed = name.trim()
        if (trimmed.isNotEmpty()) {
            db.albumDao().insertIfAbsent(AlbumEntity(trimmed, description))
        }
    }

    suspend fun toggleAlbumFavorite(albumName: String, currentlyFavorite: Boolean) = withContext(Dispatchers.IO) {
        val trimmed = albumName.trim()
        if (trimmed.isEmpty()) return@withContext
        val existing = db.albumDao().getByName(trimmed)
        if (existing == null) {
            db.albumDao().insert(AlbumEntity(name = trimmed, isFavorite = !currentlyFavorite))
        } else {
            db.albumDao().setFavorite(trimmed, !currentlyFavorite)
        }
    }

    suspend fun deleteTrack(track: TrackEntity) = withContext(Dispatchers.IO) {
        runCatching { File(track.filePath).delete() }
        db.historyDao().deleteForTrack(track.id)
        db.trackAlbumDao().deleteForTrack(track.id)
        db.trackDao().deleteById(track.id)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        db.historyDao().clearAll()
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }
}
