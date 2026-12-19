package com.example

import android.Manifest
import android.content.ClipDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainDestination
import com.example.ui.NoteCraftViewModel
import com.example.ui.components.MiniPlayerHost
import com.example.ui.components.NoteCraftBackdrop
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.example.ui.screens.AlbumsScreen
import com.example.ui.screens.DiscoverWorldScreen
import com.example.ui.screens.EqualizerBottomSheet
import com.example.ui.screens.HistoryAndFavoritesScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingOverlay
import com.example.ui.screens.QueueBottomSheet
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TrackDiagnosticsDialog
import com.example.ui.theme.LocalNoteCraftStyle
import com.example.ui.theme.NoteCraftTheme

private data class NavItem(
    val dest: MainDestination,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_ITEMS = listOf(
    NavItem(MainDestination.LIBRARY, R.string.nav_library, Icons.Rounded.LibraryMusic, Icons.Outlined.LibraryMusic),
    NavItem(MainDestination.ALBUMS, R.string.nav_albums, Icons.Rounded.Album, Icons.Outlined.Album),
    NavItem(MainDestination.DISCOVER, R.string.nav_discover, Icons.Rounded.Explore, Icons.Outlined.Explore),
    NavItem(MainDestination.HISTORY, R.string.nav_history, Icons.Rounded.History, Icons.Outlined.History),
    NavItem(MainDestination.SETTINGS, R.string.nav_settings, Icons.Rounded.Tune, Icons.Outlined.Tune)
)

class MainActivity : ComponentActivity() {
    private val viewModel: NoteCraftViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            NoteCraftTheme(settings = settings) {
                NoteCraftApp(
                    viewModel = viewModel,
                    onGrantDropPermissions = { event ->
                        runCatching {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                requestDragAndDropPermissions(event.toAndroidDragEvent())
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { uri -> viewModel.importUri(uri, playImmediately = true) }
            }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                uri?.let { viewModel.importUri(it, playImmediately = true) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCraftApp(
    viewModel: NoteCraftViewModel,
    onGrantDropPermissions: (DragAndDropEvent) -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val trackAlbums by viewModel.trackAlbums.collectAsStateWithLifecycle()
    val isPlaying by remember(viewModel) {
        viewModel.playbackState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setAppForeground(true)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.setAppForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val style = LocalNoteCraftStyle.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(ui.statusMessage) {
        ui.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Request POST_NOTIFICATIONS cleanly on Android 13+ so playback notification can appear
    val context = LocalContext.current
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully; service still runs audio even if notification denied */ }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Use */* so Android SAF never grays out custom .nbs Note Block Studio files!
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importMultipleUris(uris)
    }

    // Cross-app & split-screen Drag-and-Drop target accepting audio/binary URIs
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                viewModel.setDraggingOver(true)
            }

            override fun onExited(event: DragAndDropEvent) {
                viewModel.setDraggingOver(false)
            }

            override fun onEnded(event: DragAndDropEvent) {
                viewModel.setDraggingOver(false)
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                viewModel.setDraggingOver(false)
                onGrantDropPermissions(event)
                val clipData = event.toAndroidDragEvent().clipData ?: return false
                val uris = mutableListOf<Uri>()
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i).uri?.let { uris.add(it) }
                }
                if (uris.isNotEmpty()) {
                    viewModel.importMultipleUris(uris)
                    return true
                }
                return false
            }
        }
    }

    NoteCraftBackdrop(
        settings = settings,
        modifier = Modifier.dragAndDropTarget(
            shouldStartDragAndDrop = { event ->
                val desc = event.toAndroidDragEvent().clipDescription
                desc != null && (
                    desc.hasMimeType("audio/*") ||
                        desc.hasMimeType("application/octet-stream") ||
                        desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST) ||
                        desc.mimeTypeCount > 0
                    )
            },
            target = dropTarget
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                floatingActionButton = {
                    if (ui.currentDestination == MainDestination.LIBRARY && !ui.isNowPlayingOpen) {
                        FloatingActionButton(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            containerColor = style.accentColor,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .padding(bottom = if (ui.currentTrack != null && !useRail) 68.dp else 0.dp)
                                .testTag("fab_import_file")
                        ) {
                            Icon(
                                Icons.Rounded.FileUpload,
                                contentDescription = stringResource(R.string.cd_import)
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!useRail && !ui.isNowPlayingOpen) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                        ) {
                            ui.currentTrack?.let { current ->
                                MiniPlayerHost(
                                    track = current,
                                    playbackFlow = viewModel.playbackState,
                                    onExpand = { viewModel.setNowPlayingOpen(true) },
                                    onTogglePlay = { viewModel.togglePlayPause() },
                                    onPrev = { viewModel.skipPrevious() },
                                    onNext = { viewModel.skipNext() },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                            NavigationBar(
                                containerColor = if (style.isFrostGlass) style.glassSurfaceStrong else MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets(0, 0, 0, 0)
                            ) {
                                NAV_ITEMS.forEach { item ->
                                    val selected = ui.currentDestination == item.dest
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { viewModel.navigate(item.dest) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = stringResource(item.labelRes)
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = stringResource(item.labelRes),
                                                maxLines = 1
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = style.accentColor,
                                            selectedTextColor = style.accentColor,
                                            indicatorColor = style.accentSoft,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        ),
                                        modifier = Modifier.testTag("nav_${item.dest.route}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = if (style.isFrostGlass) style.glassSurfaceStrong else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets.safeDrawing)
                        ) {
                            Spacer(modifier = Modifier.height(12.dp))
                            NAV_ITEMS.forEach { item ->
                                val selected = ui.currentDestination == item.dest
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.navigate(item.dest) },
                                    icon = {
                                        Icon(
                                            if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(item.labelRes)) },
                                    modifier = Modifier.testTag("rail_${item.dest.route}")
                                )
                            }
                        }
                    }

                    val bodyBottomPad = PaddingValues(
                        bottom = innerPadding.calculateBottomPadding() + if (useRail && ui.currentTrack != null && !ui.isNowPlayingOpen) 76.dp else 0.dp
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (ui.currentDestination) {
                            MainDestination.LIBRARY -> LibraryScreen(
                                tracks = tracks,
                                albums = albums,
                                trackAlbums = trackAlbums,
                                queueCount = ui.queue.size,
                                currentTrackId = ui.currentTrack?.id,
                                isPlaying = isPlaying,
                                searchQuery = ui.librarySearch,
                                formatFilter = ui.selectedFormatFilter,
                                onSearchChange = viewModel::setLibrarySearch,
                                onFilterChange = viewModel::setFormatFilter,
                                onPlayTrack = viewModel::playTrack,
                                onAddToQueue = viewModel::addToQueue,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onDeleteTrack = viewModel::deleteTrack,
                                onSetTrackAlbums = viewModel::setTrackAlbums,
                                onConvertExport = viewModel::convertAndShareCurrentTrack,
                                onImportClick = { filePicker.launch(arrayOf("*/*")) },
                                onOpenEqualizer = { viewModel.setEqualizerOpen(true) },
                                onOpenQueue = { viewModel.setQueueOpen(true) },
                                contentBottomPadding = bodyBottomPad
                            )
                            MainDestination.ALBUMS -> AlbumsScreen(
                                tracks = tracks,
                                albums = albums,
                                trackAlbums = trackAlbums,
                                selectedAlbum = ui.selectedAlbumFilter,
                                currentTrackId = ui.currentTrack?.id,
                                isPlaying = isPlaying,
                                onSelectAlbum = viewModel::openAlbum,
                                onCreateAlbum = viewModel::createAlbum,
                                onToggleAlbumFavorite = viewModel::toggleAlbumFavorite,
                                onPlayTrack = viewModel::playTrack,
                                onAddToQueue = viewModel::addToQueue,
                                onSetTrackAlbums = viewModel::setTrackAlbums,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onConvertExport = viewModel::convertAndShareCurrentTrack,
                                onDeleteTrack = viewModel::deleteTrack,
                                contentBottomPadding = bodyBottomPad
                            )
                            MainDestination.DISCOVER -> DiscoverWorldScreen(
                                query = ui.worldQuery,
                                worldState = ui.worldState,
                                downloadingIds = ui.downloadingIds,
                                isSignedIn = settings.worldSignedIn,
                                onQueryChange = viewModel::setWorldQuery,
                                onSearch = viewModel::searchNoteBlockWorld,
                                onDownloadSong = viewModel::downloadWorldSong,
                                onDownloadUrl = viewModel::downloadDirectUrl,
                                onNavigateToSettingsSignIn = viewModel::openSettingsForWorldSignIn,
                                onSessionCookiesUpdated = { viewModel.refreshWorldSessionFromCookies(retrySearch = false) },
                                contentBottomPadding = bodyBottomPad
                            )
                            MainDestination.HISTORY -> HistoryAndFavoritesScreen(
                                history = history,
                                favorites = favorites,
                                mostPlayed = mostPlayed,
                                allTracks = tracks,
                                currentTrackId = ui.currentTrack?.id,
                                isPlaying = isPlaying,
                                onPlayHistoryItem = viewModel::playHistoryItem,
                                onPlayTrack = viewModel::playTrack,
                                onAddToQueue = viewModel::addToQueue,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onClearHistory = viewModel::clearHistory,
                                contentBottomPadding = bodyBottomPad
                            )
                            MainDestination.SETTINGS -> SettingsScreen(
                                settings = settings,
                                openWorldSignInInitially = ui.openWorldSignInSheet,
                                onConsumeWorldSignInTrigger = viewModel::consumeOpenWorldSignInSheet,
                                onSetThemeStyle = viewModel::setThemeStyle,
                                onSetThemeMode = viewModel::setThemeMode,
                                onSetAccent = viewModel::setAccent,
                                onSetFont = viewModel::setFont,
                                onSetWallpaper = viewModel::setWallpaper,
                                onPickCustomWallpaper = viewModel::setCustomWallpaper,
                                onSetFrostBlur = viewModel::setFrostBlur,
                                onSetAutoFallback = viewModel::setAutoFallbackRepair,
                                onSetVisualizerEnabled = viewModel::setVisualizerEnabled,
                                onSetVisualizerStyleEnabled = viewModel::setVisualizerStyleEnabled,
                                onWorldSessionSynced = { label -> viewModel.refreshWorldSessionFromCookies(label, retrySearch = true) },
                                onWorldSignOut = viewModel::signOutWorld,
                                onOpenEqualizer = { viewModel.setEqualizerOpen(true) },
                                contentBottomPadding = bodyBottomPad
                            )
                        }

                        if (useRail && !ui.isNowPlayingOpen) {
                            ui.currentTrack?.let { current ->
                                MiniPlayerHost(
                                    track = current,
                                    playbackFlow = viewModel.playbackState,
                                    onExpand = { viewModel.setNowPlayingOpen(true) },
                                    onTogglePlay = { viewModel.togglePlayPause() },
                                    onPrev = { viewModel.skipPrevious() },
                                    onNext = { viewModel.skipNext() },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .navigationBarsPadding()
                                )
                            }
                        }
                    }
                }
            }

            // Full-screen Now Playing Overlay
            AnimatedVisibility(
                visible = ui.isNowPlayingOpen && ui.currentTrack != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                ui.currentTrack?.let { current ->
                    val playback by viewModel.playbackState.collectAsStateWithLifecycle()
                    NowPlayingOverlay(
                        track = current,
                        sequence = ui.currentSequence,
                        playback = playback,
                        visualizerFlow = viewModel.visualizer,
                        visualizerStyle = settings.visualizerStyle,
                        visualizerEnabled = settings.visualizerEnabled,
                        enabledVisualizerStyles = settings.enabledVisualizerStyles,
                        queueCount = ui.queue.size,
                        shuffleEnabled = ui.shuffleEnabled,
                        repeatMode = ui.repeatMode,
                        onClose = { viewModel.setNowPlayingOpen(false) },
                        onTogglePlay = viewModel::togglePlayPause,
                        onPrev = viewModel::skipPrevious,
                        onNext = viewModel::skipNext,
                        onSeek = viewModel::seekToMs,
                        onToggleShuffle = viewModel::toggleShuffle,
                        onCycleRepeat = viewModel::cycleRepeatMode,
                        onToggleFavorite = { viewModel.toggleFavorite(current) },
                        onSetSoundMode = viewModel::setSoundMode,
                        onSetSpeed = viewModel::setSpeedMultiplier,
                        onAdjustBpm = viewModel::adjustBpmBy,
                        onCycleVisualizer = viewModel::cycleVisualizerStyle,
                        onOpenQueue = { viewModel.setQueueOpen(true) },
                        onOpenEqualizer = { viewModel.setEqualizerOpen(true) },
                        onOpenDiagnostics = { viewModel.setDiagnosticsOpen(true) }
                    )
                }
            }

            // Visual Drag & Drop overlay when dragging files over NoteCraft
            AnimatedVisibility(
                visible = ui.isDraggingOver,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(style.accentColor.copy(alpha = 0.25f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(28.dp))
                            .background(style.glassSurfaceStrong)
                            .border(2.dp, style.accentColor, RoundedCornerShape(28.dp))
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.FileUpload,
                            contentDescription = null,
                            tint = style.accentColor,
                            modifier = Modifier.size(48.dp)
                        )
                        Text("Drop to Import", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            ".nbs, .mid, .mp3, .flac, .aac, .wav, .m4a, .ogg, .opus",
                            style = MaterialTheme.typography.bodyMedium,
                            color = style.subtleText
                        )
                    }
                }
            }
        }
    }

    if (ui.isEqualizerOpen) {
        val playback by viewModel.playbackState.collectAsStateWithLifecycle()
        EqualizerBottomSheet(
            enabled = playback.eqEnabled,
            presetName = settings.eqPresetName,
            gainsDb = playback.eqGainsDb,
            onToggleEnabled = viewModel::setEqEnabled,
            onSelectPreset = viewModel::applyEqPreset,
            onUpdateBand = viewModel::updateEqBand,
            onDismiss = { viewModel.setEqualizerOpen(false) }
        )
    }

    if (ui.isDiagnosticsOpen && ui.currentTrack != null) {
        TrackDiagnosticsDialog(
            track = ui.currentTrack!!,
            sequence = ui.currentSequence,
            onConvertAndShare = {
                viewModel.convertAndShareCurrentTrack(ui.currentTrack!!)
                viewModel.setDiagnosticsOpen(false)
            },
            onDismiss = { viewModel.setDiagnosticsOpen(false) }
        )
    }

    if (ui.isQueueOpen) {
        QueueBottomSheet(
            queue = ui.queue,
            onPlayAt = { idx ->
                viewModel.playFromQueue(idx)
                viewModel.setQueueOpen(false)
            },
            onRemoveAt = viewModel::removeFromQueue,
            onClearAll = viewModel::clearQueue,
            onDismiss = { viewModel.setQueueOpen(false) }
        )
    }
}
