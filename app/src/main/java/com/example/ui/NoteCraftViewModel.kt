package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.provider.OpenableColumns
import com.example.audio.AudioFileFormat
import com.example.audio.DiscordPresenceManager
import com.example.audio.EqPresets
import com.example.audio.MediaNotificationSnapshot
import com.example.audio.NoteCraftPlayerEngine
import com.example.audio.ParsedSequence
import com.example.audio.PlaybackEngineState
import com.example.audio.PlaybackServiceBridge
import com.example.audio.RepeatMode
import com.example.audio.SoundEngineMode
import com.example.audio.TransferNotificationManager
import com.example.audio.VisualizerSnapshot
import com.example.audio.VisualizerStyle
import com.example.data.AccentPalette
import com.example.data.AlbumEntity
import com.example.data.AppFontChoice
import com.example.data.BuiltInWallpaper
import com.example.data.LibraryRepository
import com.example.data.MotionStyle
import com.example.data.NoteBlockWorldRepository
import com.example.data.NoteCraftBackupManager
import com.example.data.NoteCraftDatabase
import com.example.data.PlayHistoryEntity
import com.example.data.SettingsRepository
import com.example.data.ThemeMode
import com.example.data.ThemeStyle
import com.example.data.TrackAlbumCrossRef
import com.example.data.TrackEntity
import com.example.data.UserSettings
import com.example.data.WorldSearchState
import com.example.data.WorldSongResult
import com.example.ui.components.NetworkStatusMonitor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class MainDestination(val route: String) {
    LIBRARY("library"),
    ALBUMS("albums"),
    DISCOVER("discover"),
    HISTORY("history"),
    SETTINGS("settings")
}

data class NoteCraftUiState(
    val currentDestination: MainDestination = MainDestination.LIBRARY,
    val librarySearch: String = "",
    val selectedFormatFilter: String = "ALL", // ALL, NBS, MIDI, AUDIO
    val selectedAlbumFilter: String? = null,
    val currentTrack: TrackEntity? = null,
    val currentSequence: ParsedSequence? = null,
    val isNowPlayingOpen: Boolean = false,
    val isEqualizerOpen: Boolean = false,
    val isDiagnosticsOpen: Boolean = false,
    val isQueueOpen: Boolean = false,
    val openWorldSignInSheet: Boolean = false,
    val queue: List<TrackEntity> = emptyList(),
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val worldQuery: String = "",
    val worldState: WorldSearchState = WorldSearchState.Idle,
    val downloadingIds: Set<String> = emptySet(),
    val statusMessage: String? = null,
    val isDraggingOver: Boolean = false
)

class NoteCraftViewModel(application: Application) : AndroidViewModel(application) {
    private val db = NoteCraftDatabase.getInstance(application)
    val libraryRepo = LibraryRepository(application, db)
    val settingsRepo = SettingsRepository(application)
    private val worldRepo = NoteBlockWorldRepository()
    private val backupManager = NoteCraftBackupManager(application, db, settingsRepo)
    private val discordPresence = DiscordPresenceManager(application)
    private val transferNotifications = TransferNotificationManager(application)
    private val networkMonitor = NetworkStatusMonitor(application)

    private val engine = NoteCraftPlayerEngine(application) {
        viewModelScope.launch { handleTrackCompleted() }
    }

    val tracks: StateFlow<List<TrackEntity>> = libraryRepo.allTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<TrackEntity>> = libraryRepo.favoriteTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mostPlayed: StateFlow<List<TrackEntity>> = libraryRepo.mostPlayedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<PlayHistoryEntity>> = libraryRepo.playHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<AlbumEntity>> = libraryRepo.customAlbums
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trackAlbums: StateFlow<List<TrackAlbumCrossRef>> = libraryRepo.trackAlbums
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<UserSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val playbackState: StateFlow<PlaybackEngineState> = engine.state
    val visualizer: StateFlow<VisualizerSnapshot> = engine.visualizer
    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline
    val discordStatus: StateFlow<String> = discordPresence.statusMessage

    private val _uiState = MutableStateFlow(NoteCraftUiState())
    val uiState: StateFlow<NoteCraftUiState> = _uiState.asStateFlow()

    init {
        PlaybackServiceBridge.onPlayPause = { togglePlayPause() }
        PlaybackServiceBridge.onNext = { skipNext() }
        PlaybackServiceBridge.onPrevious = { skipPrevious() }
        PlaybackServiceBridge.onStop = {
            engine.pause()
            PlaybackServiceBridge.stopService(getApplication())
        }
        PlaybackServiceBridge.onSeekTo = { pos -> seekToMs(pos) }

        viewModelScope.launch {
            libraryRepo.ensureSeededDemos()
            val saved = settingsRepo.settings.first()
            engine.setSoundMode(saved.defaultSoundMode)
            engine.setEqEnabled(saved.eqEnabled)
            engine.setEqGains(saved.eqGainsDb)
            // Keep first track loaded (paused) so mini-player feels ready immediately
            val firstTrack = libraryRepo.allTracks.first().firstOrNull()
            if (firstTrack != null) {
                loadTrack(firstTrack, autoPlay = false, recordToHistory = false)
            }
        }

        // Stop visualizer thread pushes whenever visualizer is disabled or Now Playing is closed
        viewModelScope.launch {
            combine(
                _uiState.map { it.isNowPlayingOpen }.distinctUntilChanged(),
                settings.map { it.visualizerEnabled && it.enabledVisualizerStyles.isNotEmpty() }.distinctUntilChanged()
            ) { nowPlayingOpen, visAllowed ->
                nowPlayingOpen && visAllowed
            }.distinctUntilChanged().collect { shouldEmit ->
                engine.setVisualizerVisible(shouldEmit)
            }
        }

        // Sync foreground notification ONLY when track, play state, or engine mode changes (zero overhead!)
        viewModelScope.launch {
            var hasEverPlayed = false
            data class NotifKey(
                val playing: Boolean,
                val dur: Long,
                val mode: SoundEngineMode,
                val speed: Float
            )
            combine(
                _uiState.map { it.currentTrack }.distinctUntilChanged(),
                engine.state.map {
                    NotifKey(it.isPlaying, it.durationMs, it.soundMode, it.speedMultiplier)
                }.distinctUntilChanged()
            ) { track, key ->
                if (key.playing) hasEverPlayed = true
                if (track == null || (!hasEverPlayed && !key.playing)) {
                    null
                } else {
                    val fmtTag = if (track.format == AudioFileFormat.NBS.name || track.format == AudioFileFormat.MIDI.name) {
                        key.mode.label
                    } else {
                        track.format
                    }
                    MediaNotificationSnapshot(
                        title = track.title,
                        subtitle = "${track.author} · $fmtTag",
                        isPlaying = key.playing,
                        positionMs = engine.state.value.positionMs,
                        durationMs = if (key.dur > 0L) key.dur else track.durationMs,
                        speedMultiplier = key.speed
                    )
                }
            }.distinctUntilChanged().collect { snap ->
                if (snap != null) {
                    PlaybackServiceBridge.syncAndShow(getApplication(), snap)
                }
            }
        }

        // Sync Discord Rich Presence broadcasts + optional custom RPC HTTP bridge
        viewModelScope.launch {
            combine(
                settings.map { it.discordRpcEnabled to it.discordBridgeUrl }.distinctUntilChanged(),
                _uiState.map { it.currentTrack }.distinctUntilChanged(),
                engine.state.map { Triple(it.isPlaying, it.durationMs, it.soundMode) }.distinctUntilChanged()
            ) { (rpcEnabled, bridgeUrl), track, (playing, dur, mode) ->
                Triple(rpcEnabled to bridgeUrl, track, Triple(playing, dur, mode))
            }.collect { (rpcCfg, track, playTuple) ->
                val (rpcEnabled, bridgeUrl) = rpcCfg
                val (playing, dur, mode) = playTuple
                val engineLabel = if (track != null && (track.format == AudioFileFormat.NBS.name || track.format == AudioFileFormat.MIDI.name)) {
                    mode.label
                } else {
                    track?.format ?: "Audio"
                }
                discordPresence.publishPresence(
                    enabled = rpcEnabled,
                    bridgeUrl = bridgeUrl,
                    title = track?.title,
                    author = track?.author,
                    format = track?.format,
                    durationMs = if (dur > 0L) dur else (track?.durationMs ?: 0L),
                    positionMs = engine.state.value.positionMs,
                    isPlaying = playing,
                    engineLabel = engineLabel
                )
            }
        }
    }

    fun navigate(dest: MainDestination) {
        _uiState.update { it.copy(currentDestination = dest) }
    }

    fun setLibrarySearch(query: String) {
        _uiState.update { it.copy(librarySearch = query) }
    }

    fun setFormatFilter(filter: String) {
        _uiState.update { it.copy(selectedFormatFilter = filter) }
    }

    fun openAlbum(albumName: String?) {
        _uiState.update { it.copy(selectedAlbumFilter = albumName) }
    }

    fun setNowPlayingOpen(open: Boolean) {
        val s = settings.value
        engine.setVisualizerVisible(open && s.visualizerEnabled && s.enabledVisualizerStyles.isNotEmpty())
        _uiState.update { it.copy(isNowPlayingOpen = open) }
    }

    fun setAppForeground(foreground: Boolean) {
        engine.setAppForeground(foreground)
    }

    fun setEqualizerOpen(open: Boolean) {
        _uiState.update { it.copy(isEqualizerOpen = open) }
    }

    fun setDiagnosticsOpen(open: Boolean) {
        _uiState.update { it.copy(isDiagnosticsOpen = open) }
    }

    fun setQueueOpen(open: Boolean) {
        _uiState.update { it.copy(isQueueOpen = open) }
    }

    fun openSettingsForWorldSignIn() {
        _uiState.update { it.copy(currentDestination = MainDestination.SETTINGS, openWorldSignInSheet = true) }
    }

    fun consumeOpenWorldSignInSheet() {
        _uiState.update { it.copy(openWorldSignInSheet = false) }
    }

    fun setDraggingOver(dragging: Boolean) {
        _uiState.update { it.copy(isDraggingOver = dragging) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun playTrack(track: TrackEntity) {
        viewModelScope.launch {
            loadTrack(track, autoPlay = true, recordToHistory = true)
        }
    }

    fun playHistoryItem(entry: PlayHistoryEntity) {
        val found = tracks.value.firstOrNull { it.id == entry.trackId }
        if (found != null) {
            playTrack(found)
        } else {
            _uiState.update { it.copy(statusMessage = "Track is no longer in your library.") }
        }
    }

    private suspend fun loadTrack(track: TrackEntity, autoPlay: Boolean, recordToHistory: Boolean) {
        _uiState.update { it.copy(currentTrack = track, currentSequence = null) }
        val fmt = runCatching { AudioFileFormat.valueOf(track.format) }.getOrDefault(AudioFileFormat.NBS)
        if (fmt == AudioFileFormat.NBS || fmt == AudioFileFormat.MIDI) {
            val seq = libraryRepo.loadSequenceForTrack(track, allowFallbackRepair = settings.value.autoFallbackRepair)
            if (seq != null) {
                _uiState.update { it.copy(currentSequence = seq) }
                engine.loadSequence(seq, autoPlay = autoPlay)
            } else {
                _uiState.update { it.copy(statusMessage = "File missing or unreadable: ${track.title}") }
            }
        } else {
            engine.loadAudioFile(track.filePath, fmt, autoPlay = autoPlay)
        }
        if (recordToHistory) {
            libraryRepo.recordPlayback(track, engine.state.value.soundMode.label)
        }
    }

    fun togglePlayPause() {
        val current = _uiState.value.currentTrack
        if (current == null) {
            tracks.value.firstOrNull()?.let { playTrack(it) }
            return
        }
        engine.togglePlayPause()
    }

    fun toggleTrackPlayback(track: TrackEntity) {
        if (_uiState.value.currentTrack?.id == track.id) {
            engine.togglePlayPause()
        } else {
            playTrack(track)
        }
    }

    fun seekToMs(ms: Long) = engine.seekToMs(ms)

    // --- Playback Queue ---
    fun addToQueue(track: TrackEntity) {
        _uiState.update { state ->
            state.copy(
                queue = state.queue + track,
                statusMessage = "Added \"${track.title}\" to queue (${state.queue.size + 1})"
            )
        }
    }

    fun removeFromQueue(index: Int) {
        _uiState.update { state ->
            if (index !in state.queue.indices) state
            else state.copy(queue = state.queue.toMutableList().apply { removeAt(index) })
        }
    }

    fun playFromQueue(index: Int) {
        val currentQueue = _uiState.value.queue
        if (index !in currentQueue.indices) return
        val target = currentQueue[index]
        _uiState.update { state ->
            val updated = state.queue.toMutableList().apply { removeAt(index) }
            state.copy(queue = updated)
        }
        playTrack(target)
    }

    fun clearQueue() {
        _uiState.update { it.copy(queue = emptyList(), statusMessage = "Queue cleared.") }
    }

    private fun popNextQueued(): TrackEntity? {
        var popped: TrackEntity? = null
        _uiState.update { state ->
            if (state.queue.isNotEmpty()) {
                popped = state.queue.first()
                state.copy(queue = state.queue.drop(1))
            } else {
                state
            }
        }
        return popped
    }

    fun skipNext() {
        popNextQueued()?.let { queued ->
            playTrack(queued)
            return
        }
        val list = tracks.value
        if (list.isEmpty()) return
        val current = _uiState.value.currentTrack
        val next = if (_uiState.value.shuffleEnabled && list.size > 1) {
            list.filter { it.id != current?.id }.random()
        } else {
            val idx = list.indexOfFirst { it.id == current?.id }
            list[(idx + 1) % list.size]
        }
        playTrack(next)
    }

    fun skipPrevious() {
        if (playbackState.value.positionMs > 3000L) {
            engine.seekToMs(0L)
            return
        }
        val list = tracks.value
        if (list.isEmpty()) return
        val current = _uiState.value.currentTrack
        val idx = list.indexOfFirst { it.id == current?.id }
        val prev = if (idx <= 0) list.last() else list[idx - 1]
        playTrack(prev)
    }

    private suspend fun handleTrackCompleted() {
        val current = _uiState.value.currentTrack ?: return
        if (_uiState.value.repeatMode == RepeatMode.ONE) {
            loadTrack(current, autoPlay = true, recordToHistory = true)
            return
        }
        popNextQueued()?.let { queued ->
            loadTrack(queued, autoPlay = true, recordToHistory = true)
            return
        }
        when (_uiState.value.repeatMode) {
            RepeatMode.ONE -> Unit
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                val list = tracks.value
                val idx = list.indexOfFirst { it.id == current.id }
                if (idx >= 0 && idx < list.lastIndex) {
                    loadTrack(list[idx + 1], autoPlay = true, recordToHistory = true)
                }
            }
        }
    }

    fun toggleShuffle() {
        _uiState.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun setSoundMode(mode: SoundEngineMode) {
        engine.setSoundMode(mode)
        viewModelScope.launch { settingsRepo.setDefaultSoundMode(mode) }
    }

    fun toggleSoundMode() {
        val next = if (playbackState.value.soundMode == SoundEngineMode.MINECRAFT) {
            SoundEngineMode.SYNTHESIZED
        } else {
            SoundEngineMode.MINECRAFT
        }
        setSoundMode(next)
    }

    fun setSpeedMultiplier(mult: Float) {
        engine.setSpeedMultiplier(mult)
    }

    fun adjustBpmBy(deltaBpm: Float) {
        val base = playbackState.value.baseBpm.coerceAtLeast(10f)
        val currentBpm = base * playbackState.value.speedMultiplier
        val targetBpm = (currentBpm + deltaBpm).coerceIn(base * 0.25f, base * 3.0f)
        engine.setSpeedMultiplier(targetBpm / base)
    }

    fun cycleVisualizerStyle() {
        val s = settings.value
        if (!s.visualizerEnabled) return
        val enabled = VisualizerStyle.entries.filter { it in s.enabledVisualizerStyles }
        if (enabled.isEmpty()) return
        val currentIdx = enabled.indexOf(s.visualizerStyle)
        val next = enabled[(currentIdx + 1) % enabled.size]
        viewModelScope.launch { settingsRepo.setVisualizerStyle(next) }
    }

    fun setEqEnabled(enabled: Boolean) {
        engine.setEqEnabled(enabled)
        viewModelScope.launch { settingsRepo.setEqEnabled(enabled) }
    }

    fun applyEqPreset(presetName: String) {
        val preset = EqPresets.ALL.firstOrNull { it.name == presetName } ?: return
        engine.setEqGains(preset.gainsDb)
        viewModelScope.launch { settingsRepo.setEq(preset.name, preset.gainsDb) }
    }

    fun updateEqBand(index: Int, gainDb: Float) {
        val updated = playbackState.value.eqGainsDb.toMutableList()
        if (index in updated.indices) {
            updated[index] = gainDb.coerceIn(-12f, 12f)
            engine.setEqGains(updated)
            viewModelScope.launch { settingsRepo.setEq("Custom", updated) }
        }
    }

    fun toggleFavorite(track: TrackEntity) {
        viewModelScope.launch {
            libraryRepo.toggleFavorite(track)
            _uiState.update { state ->
                if (state.currentTrack?.id == track.id) {
                    state.copy(currentTrack = state.currentTrack.copy(isFavorite = !track.isFavorite))
                } else state
            }
        }
    }

    fun createAlbum(name: String, description: String = "") {
        viewModelScope.launch {
            libraryRepo.createAlbum(name, description)
            _uiState.update { it.copy(statusMessage = "Album \"$name\" created.") }
        }
    }

    fun assignAlbum(track: TrackEntity, albumName: String) {
        viewModelScope.launch {
            libraryRepo.assignAlbum(track.id, albumName)
            _uiState.update { state ->
                val updated = if (state.currentTrack?.id == track.id) {
                    state.currentTrack.copy(album = albumName)
                } else state.currentTrack
                state.copy(currentTrack = updated, statusMessage = "Added to \"$albumName\".")
            }
        }
    }

    fun setTrackAlbums(track: TrackEntity, albumNames: Set<String>) {
        viewModelScope.launch {
            val primary = libraryRepo.setTrackAlbums(track.id, albumNames)
            val msg = if (albumNames.isEmpty()) {
                "Removed \"${track.title}\" from albums."
            } else {
                "Saved \"${track.title}\" to ${albumNames.size} album(s)."
            }
            _uiState.update { state ->
                val updated = if (state.currentTrack?.id == track.id) {
                    state.currentTrack.copy(album = primary)
                } else state.currentTrack
                state.copy(currentTrack = updated, statusMessage = msg)
            }
        }
    }

    fun toggleAlbumFavorite(albumName: String, currentlyFavorite: Boolean) {
        viewModelScope.launch {
            libraryRepo.toggleAlbumFavorite(albumName, currentlyFavorite)
        }
    }

    fun deleteTrack(track: TrackEntity) {
        viewModelScope.launch {
            if (_uiState.value.currentTrack?.id == track.id) {
                engine.stopPlayback()
                _uiState.update { it.copy(currentTrack = null, currentSequence = null, isNowPlayingOpen = false) }
            }
            _uiState.update { state -> state.copy(queue = state.queue.filterNot { it.id == track.id }) }
            libraryRepo.deleteTrack(track)
            _uiState.update { it.copy(statusMessage = "Removed \"${track.title}\".") }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryRepo.clearHistory()
            _uiState.update { it.copy(statusMessage = "Playback history cleared.") }
        }
    }

    fun importUri(uri: Uri, playImmediately: Boolean = true) {
        viewModelScope.launch {
            val fileLabel = queryDisplayName(uri) ?: "audio file"
            transferNotifications.showProgress(
                notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                title = "Importing into NoteCraft",
                detail = fileLabel,
                indeterminate = true,
                isUpload = true
            )
            val result = libraryRepo.importFromUri(uri, allowFallbackRepair = settings.value.autoFallbackRepair)
            result.onSuccess { track ->
                val note = if (track.usedFallbackRepair) " (fallback repaired)" else ""
                _uiState.update { it.copy(statusMessage = "Imported \"${track.title}\"$note") }
                transferNotifications.showComplete(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Import Complete",
                    detail = track.title
                )
                if (playImmediately) loadTrack(track, autoPlay = true, recordToHistory = true)
            }.onFailure { err ->
                _uiState.update { it.copy(statusMessage = "Import failed: ${err.message}") }
                transferNotifications.showError(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Import Failed",
                    detail = err.message ?: fileLabel
                )
            }
        }
    }

    fun importMultipleUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var importedCount = 0
            var lastTrack: TrackEntity? = null
            val total = uris.size
            for ((idx, uri) in uris.withIndex()) {
                val label = queryDisplayName(uri) ?: "file ${idx + 1}"
                transferNotifications.showProgress(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Importing ${idx + 1}/$total",
                    detail = label,
                    progress = idx,
                    max = total,
                    indeterminate = false,
                    isUpload = true
                )
                libraryRepo.importFromUri(uri, allowFallbackRepair = settings.value.autoFallbackRepair).onSuccess {
                    importedCount++
                    lastTrack = it
                }
            }
            if (importedCount > 0) {
                _uiState.update { it.copy(statusMessage = "Imported $importedCount file(s).") }
                transferNotifications.showComplete(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Import Complete",
                    detail = "Added $importedCount track(s) to NoteCraft"
                )
                lastTrack?.let { loadTrack(it, autoPlay = true, recordToHistory = true) }
            } else {
                _uiState.update { it.copy(statusMessage = "No compatible .nbs, .mid, .ogg, or .opus files found.") }
                transferNotifications.showError(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Import Failed",
                    detail = "No compatible audio files found"
                )
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    fun convertAndShareCurrentTrack(track: TrackEntity) {
        viewModelScope.launch {
            libraryRepo.convertTrackToOpenNbsV5(track)
                .onSuccess { file ->
                    _uiState.update { it.copy(statusMessage = "Converted to OpenNBS v5: ${file.name}") }
                    shareConvertedFile(file)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Conversion failed: ${err.message}") }
                }
        }
    }

    private fun shareConvertedFile(file: File) {
        runCatching {
            val ctx = getApplication<Application>()
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(intent, "Export OpenNBS v5").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(chooser)
        }
    }

    // --- Note Block World integration ---
    fun setWorldQuery(q: String) {
        _uiState.update { it.copy(worldQuery = q) }
    }

    fun searchNoteBlockWorld(query: String = _uiState.value.worldQuery) {
        viewModelScope.launch {
            _uiState.update { it.copy(worldState = WorldSearchState.Loading) }
            val result = worldRepo.searchSongs(
                query = query,
                requireSignInHint = !settings.value.worldSignedIn
            )
            _uiState.update { it.copy(worldState = result) }
        }
    }

    fun refreshWorldSessionFromCookies(labelHint: String = "Signed in via Web", retrySearch: Boolean = true) {
        viewModelScope.launch {
            val hasCookie = worldRepo.hasSessionCookie()
            if (hasCookie) {
                settingsRepo.setWorldSession(true, labelHint)
                if (retrySearch) {
                    val result = worldRepo.searchSongs(_uiState.value.worldQuery, requireSignInHint = false)
                    _uiState.update {
                        it.copy(
                            worldState = result,
                            statusMessage = "noteblock.world session synced!"
                        )
                    }
                }
            }
        }
    }

    fun signOutWorld() {
        viewModelScope.launch {
            worldRepo.clearSessionCookies()
            settingsRepo.setWorldSession(false, "")
            _uiState.update {
                it.copy(
                    worldState = WorldSearchState.AuthRequired(
                        "Signed out from noteblock.world. Sign in again in Settings to browse directly."
                    ),
                    statusMessage = "Signed out of noteblock.world."
                )
            }
        }
    }

    fun downloadWorldSong(song: WorldSongResult) {
        if (song.id in _uiState.value.downloadingIds) return
        viewModelScope.launch {
            _uiState.update { it.copy(downloadingIds = it.downloadingIds + song.id) }
            transferNotifications.showProgress(
                notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                title = "Downloading from noteblock.world",
                detail = song.title,
                indeterminate = true,
                isUpload = false
            )
            worldRepo.downloadFile(song.downloadUrl)
                .onSuccess { (fileName, bytes) ->
                    libraryRepo.importFromBytes(
                        bytes = bytes,
                        fileName = if (fileName.endsWith(".nbs", true)) fileName else "${song.title}.nbs",
                        album = "Note Block World",
                        sourceUrl = song.webUrl,
                        allowFallbackRepair = settings.value.autoFallbackRepair
                    ).onSuccess { track ->
                        _uiState.update { it.copy(statusMessage = "Downloaded \"${track.title}\" from noteblock.world") }
                        transferNotifications.showComplete(
                            notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                            title = "Download Complete",
                            detail = track.title
                        )
                    }.onFailure { err ->
                        _uiState.update { it.copy(statusMessage = "Saved download failed: ${err.message}") }
                        transferNotifications.showError(
                            notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                            title = "Download Save Failed",
                            detail = err.message ?: song.title
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Download failed: ${err.message}") }
                    transferNotifications.showError(
                        notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                        title = "Download Failed",
                        detail = err.message ?: song.title
                    )
                }
            _uiState.update { it.copy(downloadingIds = it.downloadingIds - song.id) }
        }
    }

    fun downloadDirectUrl(url: String, suggestedName: String? = null) {
        if (url.isBlank()) return
        viewModelScope.launch {
            val label = suggestedName?.takeIf { it.isNotBlank() } ?: "Audio link"
            _uiState.update { it.copy(statusMessage = "Downloading from link...") }
            transferNotifications.showProgress(
                notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                title = "Downloading Media",
                detail = label,
                indeterminate = true,
                isUpload = false
            )
            worldRepo.downloadFile(url)
                .onSuccess { (fileName, bytes) ->
                    val name = suggestedName?.takeIf { it.isNotBlank() } ?: fileName
                    libraryRepo.importFromBytes(
                        bytes = bytes,
                        fileName = name,
                        album = "Note Block World",
                        sourceUrl = url,
                        allowFallbackRepair = settings.value.autoFallbackRepair
                    ).onSuccess { track ->
                        _uiState.update { it.copy(statusMessage = "Added \"${track.title}\" to library!") }
                        transferNotifications.showComplete(
                            notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                            title = "Download Complete",
                            detail = track.title
                        )
                        loadTrack(track, autoPlay = true, recordToHistory = true)
                    }.onFailure { err ->
                        _uiState.update { it.copy(statusMessage = "Import error: ${err.message}") }
                        transferNotifications.showError(
                            notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                            title = "Download Import Failed",
                            detail = err.message ?: name
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(statusMessage = "Download failed: ${err.message}") }
                    transferNotifications.showError(
                        notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                        title = "Download Failed",
                        detail = err.message ?: label
                    )
                }
        }
    }

    // --- Settings mutators ---
    fun setThemeStyle(style: ThemeStyle) = viewModelScope.launch { settingsRepo.setThemeStyle(style) }
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepo.setThemeMode(mode) }
    fun setMotionStyle(style: MotionStyle) = viewModelScope.launch { settingsRepo.setMotionStyle(style) }
    fun setAccent(accent: AccentPalette) = viewModelScope.launch { settingsRepo.setAccent(accent) }
    fun setFont(font: AppFontChoice) = viewModelScope.launch { settingsRepo.setFont(font) }

    fun importCustomTtfFont(uri: Uri) = viewModelScope.launch {
        val ctx = getApplication<Application>()
        val displayName = queryDisplayName(uri) ?: "custom_font.ttf"
        transferNotifications.showProgress(
            notificationId = TransferNotificationManager.NOTIF_UPLOAD,
            title = "Importing Font",
            detail = displayName,
            indeterminate = true,
            isUpload = true
        )
        runCatching {
            val maxFontBytes = 16 * 1024 * 1024
            val bytes = ctx.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxFontBytes) {
                        error("Font file size must be between 16 bytes and 16 MB.")
                    }
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            } ?: error("Cannot read font file.")
            if (bytes.size < 16) {
                error("Font file size must be between 16 bytes and 16 MB.")
            }
            // Validate OpenType / TrueType magic header bytes
            val magic = ((bytes[0].toInt() and 0xFF) shl 24) or
                ((bytes[1].toInt() and 0xFF) shl 16) or
                ((bytes[2].toInt() and 0xFF) shl 8) or
                (bytes[3].toInt() and 0xFF)
            val isValidFont = magic == 0x00010000 || // TrueType
                magic == 0x4F54544F || // OTTO (OpenType CFF)
                magic == 0x74727565 || // 'true'
                magic == 0x74746366    // 'ttcf' (TrueType Collection)
            if (!isValidFont) {
                error("File is not a valid .ttf or .otf font.")
            }
            val dest = File(ctx.filesDir, "custom_font.ttf")
            dest.writeBytes(bytes)
            val cleanName = displayName.substringBeforeLast('.').ifBlank { "Custom Font" }
            settingsRepo.setCustomFont(dest.absolutePath, cleanName)
            _uiState.update { it.copy(statusMessage = "Applied font \"$cleanName\"") }
            transferNotifications.showComplete(
                notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                title = "Font Imported",
                detail = cleanName
            )
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = "Font import failed: ${err.message}") }
            transferNotifications.showError(
                notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                title = "Font Import Failed",
                detail = err.message ?: displayName
            )
        }
    }

    fun clearCustomFont() = viewModelScope.launch {
        runCatching {
            val ctx = getApplication<Application>()
            File(ctx.filesDir, "custom_font.ttf").delete()
        }
        settingsRepo.clearCustomFont()
        _uiState.update { it.copy(statusMessage = "Custom font removed.") }
    }

    fun setDiscordRpcEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.setDiscordRpcEnabled(enabled)
    }

    fun setDiscordBridgeUrl(url: String) = viewModelScope.launch {
        settingsRepo.setDiscordBridgeUrl(url)
        _uiState.update {
            it.copy(
                statusMessage = if (url.isBlank()) "Discord RPC bridge URL cleared." else "Saved Discord RPC bridge URL."
            )
        }
    }

    fun shareNowPlayingToDiscord() {
        val track = _uiState.value.currentTrack
        if (track == null) {
            _uiState.update { it.copy(statusMessage = "Play a track first to share on Discord.") }
            return
        }
        val playState = engine.state.value
        val engineLabel = if (track.format == AudioFileFormat.NBS.name || track.format == AudioFileFormat.MIDI.name) {
            playState.soundMode.label
        } else {
            track.format
        }
        discordPresence.shareNowPlayingToDiscord(
            title = track.title,
            author = track.author,
            format = track.format,
            isPlaying = playState.isPlaying,
            engineLabel = engineLabel
        )
    }

    // --- Custom .ncb Backup Export & Import ---
    fun exportBackupToUri(uri: Uri, includeAudioFiles: Boolean) = viewModelScope.launch {
        transferNotifications.showProgress(
            notificationId = TransferNotificationManager.NOTIF_UPLOAD,
            title = "Exporting .ncb Backup",
            detail = if (includeAudioFiles) "Packing library, settings & audio..." else "Packing library & settings...",
            indeterminate = true,
            isUpload = true
        )
        backupManager.exportToUri(uri, settings.value, includeAudioFiles)
            .onSuccess { summary ->
                _uiState.update { it.copy(statusMessage = "Export complete: $summary") }
                transferNotifications.showComplete(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Backup Exported (.ncb)",
                    detail = summary
                )
            }
            .onFailure { err ->
                val msg = err.message ?: "Export error"
                _uiState.update { it.copy(statusMessage = "Backup export failed: $msg") }
                transferNotifications.showError(
                    notificationId = TransferNotificationManager.NOTIF_UPLOAD,
                    title = "Backup Export Failed",
                    detail = msg
                )
            }
    }

    fun importBackupFromUri(uri: Uri) = viewModelScope.launch {
        transferNotifications.showProgress(
            notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
            title = "Restoring .ncb Backup",
            detail = "Verifying NCB1 checksum...",
            indeterminate = true,
            isUpload = false
        )
        backupManager.importFromUri(uri)
            .onSuccess { res ->
                val engineTag = if (res.verifiedByRust) "Rust CRC-32 verified" else "CRC-32 verified"
                val detail = "Restored ${res.restoredTracks} tracks, ${res.restoredAlbums} albums (${res.restoredAudioFiles} audio files) · $engineTag"
                _uiState.update { it.copy(statusMessage = detail) }
                transferNotifications.showComplete(
                    notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                    title = "Backup Restored (.ncb)",
                    detail = detail
                )
            }
            .onFailure { err ->
                val msg = err.message ?: "Invalid backup file"
                _uiState.update { it.copy(statusMessage = "Backup import failed: $msg") }
                transferNotifications.showError(
                    notificationId = TransferNotificationManager.NOTIF_DOWNLOAD,
                    title = "Backup Import Failed",
                    detail = msg
                )
            }
    }

    fun setWallpaper(wp: BuiltInWallpaper) = viewModelScope.launch { settingsRepo.setWallpaper(wp) }
    fun setCustomWallpaper(uri: Uri) = viewModelScope.launch {
        // Copy photo safely into app-private files so URI always remains readable without broad storage perms
        runCatching {
            val ctx = getApplication<Application>()
            val maxWallpaperBytes = 24L * 1024L * 1024L
            val dest = File(ctx.filesDir, "custom_wallpaper.jpg")
            val temp = File(ctx.filesDir, "custom_wallpaper.tmp")
            try {
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output ->
                        val buf = ByteArray(32 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > maxWallpaperBytes) {
                                error("Wallpaper exceeds 24 MB safety limit.")
                            }
                            output.write(buf, 0, read)
                        }
                    }
                } ?: error("Cannot read selected image.")
                if (temp.length() == 0L) error("Selected image is empty.")
                if (!temp.renameTo(dest)) {
                    temp.copyTo(dest, overwrite = true)
                    temp.delete()
                }
                settingsRepo.setCustomWallpaperUri(Uri.fromFile(dest).toString())
            } catch (e: Throwable) {
                temp.delete()
                throw e
            }
        }.onFailure { err ->
            _uiState.update { it.copy(statusMessage = err.message ?: "Could not load wallpaper image.") }
        }
    }
    fun setFrostBlur(dp: Float) = viewModelScope.launch { settingsRepo.setFrostBlur(dp) }
    fun setAutoFallbackRepair(enabled: Boolean) = viewModelScope.launch { settingsRepo.setAutoFallbackRepair(enabled) }
    fun setVisualizerEnabled(enabled: Boolean) = viewModelScope.launch { settingsRepo.setVisualizerEnabled(enabled) }
    fun setVisualizerStyleEnabled(style: VisualizerStyle, enabled: Boolean) =
        viewModelScope.launch { settingsRepo.setVisualizerStyleEnabled(style, enabled) }

    override fun onCleared() {
        networkMonitor.release()
        discordPresence.release()
        worldRepo.release()
        PlaybackServiceBridge.onPlayPause = null
        PlaybackServiceBridge.onNext = null
        PlaybackServiceBridge.onPrevious = null
        PlaybackServiceBridge.onStop = null
        PlaybackServiceBridge.onSeekTo = null
        PlaybackServiceBridge.stopService(getApplication())
        engine.stopAndRelease()
        super.onCleared()
    }
}
