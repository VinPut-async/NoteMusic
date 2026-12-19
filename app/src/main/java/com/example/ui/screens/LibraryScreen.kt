package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioFileFormat
import com.example.data.AlbumEntity
import com.example.data.TrackEntity
import com.example.ui.components.FormatBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.formatDuration
import com.example.ui.theme.LocalNoteCraftStyle
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    tracks: List<TrackEntity>,
    albums: List<AlbumEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    searchQuery: String,
    formatFilter: String,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onToggleTrackPlayback: (TrackEntity) -> Unit = onPlayTrack,
    onNextTrack: () -> Unit = {},
    onToggleFavorite: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    onMoveToAlbum: (TrackEntity, String) -> Unit,
    onConvertExport: (TrackEntity) -> Unit,
    onImportClick: () -> Unit,
    onOpenEqualizer: () -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var trackForAlbumPicker by remember { mutableStateOf<TrackEntity?>(null) }

    val filteredTracks = remember(tracks, searchQuery, formatFilter) {
        tracks.filter { t ->
            val matchQuery = searchQuery.isBlank() ||
                t.title.contains(searchQuery, ignoreCase = true) ||
                t.author.contains(searchQuery, ignoreCase = true) ||
                t.album.contains(searchQuery, ignoreCase = true)
            val matchFmt = when (formatFilter) {
                "NBS" -> t.format == AudioFileFormat.NBS.name
                "MIDI" -> t.format == AudioFileFormat.MIDI.name
                "AUDIO" -> AudioFileFormat.isDirectAudioName(t.format)
                else -> true
            }
            matchQuery && matchFmt
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = contentBottomPadding.calculateBottomPadding() + 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "NoteCraft",
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${tracks.size} tracks · Swipe → Play/Pause · ← Next",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onOpenEqualizer, modifier = Modifier.testTag("library_eq_button")) {
                        Icon(
                            Icons.Rounded.Equalizer,
                            contentDescription = stringResource(R.string.cd_equalizer),
                            tint = accent
                        )
                    }
                    IconButton(onClick = onImportClick, modifier = Modifier.testTag("library_import_button")) {
                        Icon(
                            Icons.Rounded.FileUpload,
                            contentDescription = stringResource(R.string.cd_import),
                            tint = accent
                        )
                    }
                }
            }
        }

        // Hero Quick-Import & Drag-and-Drop Banner
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onImportClick,
                borderAccent = accent.copy(alpha = 0.55f),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(accent, MaterialTheme.colorScheme.secondary))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Import or Drag & Drop Files",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "NBS (v0–v6), MIDI, MP3, FLAC, AAC, WAV, M4A, OGG & OPUS",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                    Icon(
                        Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Search input
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Search songs, authors, albums...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.cd_search)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = stringResource(R.string.cd_clear))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = style.glassSurface,
                    unfocusedContainerColor = style.glassSurface,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = style.glassBorderTop
                ),
                modifier = Modifier.fillMaxWidth().testTag("library_search_input")
            )
        }

        // Format filter chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val filters = listOf("ALL" to "All", "NBS" to "NBS", "MIDI" to "MIDI", "AUDIO" to "Audio (MP3/FLAC/etc)")
                items(filters) { (key, label) ->
                    FilterChip(
                        selected = formatFilter == key,
                        onClick = { onFilterChange(key) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("filter_chip_${key.lowercase()}")
                    )
                }
            }
        }

        if (filteredTracks.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(44.dp)
                        )
                        Text("No matching tracks", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Tap Import or drag & drop .nbs, .midi, .mp3, .flac, .aac, .wav, .m4a, .ogg, or .opus files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                }
            }
        } else {
            items(filteredTracks, key = { it.id }) { track ->
                TrackListRow(
                    track = track,
                    isActive = track.id == currentTrackId,
                    isPlaying = track.id == currentTrackId && isPlaying,
                    onClick = { onPlayTrack(track) },
                    onSwipeTogglePlay = { onToggleTrackPlayback(track) },
                    onSwipeNext = onNextTrack,
                    onToggleFavorite = { onToggleFavorite(track) },
                    onMoveToAlbum = { trackForAlbumPicker = track },
                    onConvertExport = { onConvertExport(track) },
                    onDelete = { onDeleteTrack(track) }
                )
            }
        }
    }

    trackForAlbumPicker?.let { selected ->
        val albumNames = (albums.map { it.name } + listOf("Favorites", "Imported", "Note Block World")).distinct().sorted()
        AlertDialog(
            onDismissRequest = { trackForAlbumPicker = null },
            title = { Text("Move to Album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    albumNames.forEach { name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onMoveToAlbum(selected, name)
                                    trackForAlbumPicker = null
                                }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { trackForAlbumPicker = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun TrackListRow(
    track: TrackEntity,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSwipeTogglePlay: (() -> Unit)? = null,
    onSwipeNext: (() -> Unit)? = null,
    onMoveToAlbum: (() -> Unit)? = null,
    onConvertExport: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    val haptic = LocalHapticFeedback.current
    val thresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var menuExpanded by remember { mutableStateOf(false) }

    val rowSwipeModifier = if (onSwipeTogglePlay != null || onSwipeNext != null) {
        Modifier.pointerInput(track.id, onSwipeTogglePlay, onSwipeNext, thresholdPx) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    if (dragOffsetX >= thresholdPx && onSwipeTogglePlay != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSwipeTogglePlay()
                    } else if (dragOffsetX <= -thresholdPx && onSwipeNext != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSwipeNext()
                    }
                    dragOffsetX = 0f
                },
                onDragCancel = { dragOffsetX = 0f },
                onHorizontalDrag = { _, dragAmount ->
                    dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-160f, 160f)
                }
            )
        }
    } else Modifier

    Box(modifier = Modifier.fillMaxWidth()) {
        if (dragOffsetX > 10f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(accent.copy(alpha = 0.18f))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Icon(
                    imageVector = if (isActive && isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = accent
                )
            }
        } else if (dragOffsetX < -10f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }

        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = dragOffsetX * 0.55f }
                .then(rowSwipeModifier)
                .testTag("track_card_${track.id}"),
            onClick = onClick,
            borderAccent = if (isActive) accent else null,
            contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 2.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))) {
                com.example.ui.components.CachedAlbumThumb(
                    modifier = Modifier.fillMaxSize()
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isActive) accent else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${track.author} · ${track.album}",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FormatBadge(
                        formatLabel = if (track.format == "NBS") "NBS v${track.nbsVersion}" else track.format,
                        repaired = track.usedFallbackRepair
                    )
                    if (track.durationMs > 0L) {
                        Text(
                            text = formatDuration(track.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = style.subtleText
                        )
                    }
                    if (track.bpm > 0f && (track.format == "NBS" || track.format == "MIDI")) {
                        Text(
                            text = "${track.bpm.roundToInt()} BPM",
                            style = MaterialTheme.typography.labelSmall,
                            color = style.subtleText
                        )
                    }
                }
            }
            IconButton(onClick = onToggleFavorite, modifier = Modifier.testTag("fav_button_${track.id}")) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (track.isFavorite) Color(0xFFF43F5E) else style.subtleText,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (onMoveToAlbum != null || onConvertExport != null || onDelete != null) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = style.subtleText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        if (onMoveToAlbum != null) {
                            DropdownMenuItem(
                                text = { Text("Move to Album") },
                                leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToAlbum()
                                }
                            )
                        }
                        if (onConvertExport != null && (track.format == "NBS" || track.format == "MIDI")) {
                            DropdownMenuItem(
                                text = { Text("Convert & Export v5") },
                                leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onConvertExport()
                                }
                            )
                        }
                        if (onDelete != null) {
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                }
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
