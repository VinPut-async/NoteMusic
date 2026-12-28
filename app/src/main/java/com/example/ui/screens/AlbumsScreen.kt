package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AlbumEntity
import com.example.data.TrackAlbumCrossRef
import com.example.data.TrackEntity
import com.example.ui.components.GlassCard
import com.example.ui.components.LiquidGlassOrbButton
import com.example.ui.components.LiquidGlassVariant
import com.example.ui.theme.LocalNoteCraftStyle

private data class AlbumSummary(
    val name: String,
    val isFavorite: Boolean,
    val tracks: List<TrackEntity>
)

@Composable
fun AlbumsScreen(
    tracks: List<TrackEntity>,
    albums: List<AlbumEntity>,
    trackAlbums: List<TrackAlbumCrossRef>,
    selectedAlbum: String?,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onSelectAlbum: (String?) -> Unit,
    onCreateAlbum: (String, String) -> Unit,
    onToggleAlbumFavorite: (String, Boolean) -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onSetTrackAlbums: (TrackEntity, Set<String>) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onConvertExport: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var showCreateDialog by remember { mutableStateOf(false) }
    var showLikedOnly by remember { mutableStateOf(false) }
    var trackForAlbumPicker by remember { mutableStateOf<TrackEntity?>(null) }

    val trackAlbumMap = remember(trackAlbums) {
        trackAlbums.groupBy({ it.trackId }, { it.albumName }).mapValues { it.value.toSet() }
    }

    val grouped = remember(tracks, albums, trackAlbumMap) {
        val favoriteMap = albums.associate { it.name to it.isFavorite }
        val names = (
            albums.map { it.name } +
                tracks.map { it.album }.filter { it.isNotBlank() } +
                trackAlbumMap.values.flatten()
            ).distinct().sorted()

        names.map { name ->
            val albumTracks = tracks.filter { track ->
                val refs = trackAlbumMap[track.id]
                if (!refs.isNullOrEmpty()) name in refs else track.album == name
            }
            AlbumSummary(
                name = name,
                isFavorite = favoriteMap[name] == true,
                tracks = albumTracks
            )
        }
    }

    val likedCount = remember(grouped) { grouped.count { it.isFavorite } }
    val visibleAlbums = remember(grouped, showLikedOnly) {
        if (showLikedOnly) grouped.filter { it.isFavorite } else grouped
    }

    if (selectedAlbum != null) {
        BackHandler { onSelectAlbum(null) }
        val currentSummary = grouped.firstOrNull { it.name == selectedAlbum }
        val albumTracks = currentSummary?.tracks.orEmpty()
        val isAlbumFav = currentSummary?.isFavorite == true

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 12.dp,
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
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (style.isLiquidGlass) {
                            LiquidGlassOrbButton(
                                onClick = { onSelectAlbum(null) },
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                                variant = LiquidGlassVariant.HYDRO,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("album_back_button")
                            )
                        } else {
                            IconButton(onClick = { onSelectAlbum(null) }, modifier = Modifier.testTag("album_back_button")) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(selectedAlbum, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${albumTracks.size} track(s) · Swipe → Queue · ← Albums",
                                style = MaterialTheme.typography.bodySmall,
                                color = style.subtleText
                            )
                        }
                    }
                    if (style.isLiquidGlass) {
                        LiquidGlassOrbButton(
                            onClick = { onToggleAlbumFavorite(selectedAlbum, isAlbumFav) },
                            icon = if (isAlbumFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite_album),
                            variant = if (isAlbumFav) LiquidGlassVariant.HYDRO else LiquidGlassVariant.PRISM,
                            tint = if (isAlbumFav) Color(0xFFF43F5E) else style.subtleText,
                            modifier = Modifier.testTag("album_detail_favorite_button")
                        )
                    } else {
                        IconButton(
                            onClick = { onToggleAlbumFavorite(selectedAlbum, isAlbumFav) },
                            modifier = Modifier.testTag("album_detail_favorite_button")
                        ) {
                            Icon(
                                imageVector = if (isAlbumFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = stringResource(R.string.cd_favorite_album),
                                tint = if (isAlbumFav) Color(0xFFF43F5E) else style.subtleText
                            )
                        }
                    }
                }
            }
            if (albumTracks.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.Album, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Album is empty", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Swipe left on any track in Library to check this album.",
                                style = MaterialTheme.typography.bodySmall,
                                color = style.subtleText
                            )
                        }
                    }
                }
            } else {
                items(albumTracks, key = { it.id }) { track ->
                    TrackListRow(
                        track = track,
                        isActive = track.id == currentTrackId,
                        isPlaying = track.id == currentTrackId && isPlaying,
                        onClick = { onPlayTrack(track) },
                        onSwipeAddToQueue = { onAddToQueue(track) },
                        onSwipeAddToAlbums = { trackForAlbumPicker = track },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onMoveToAlbum = { trackForAlbumPicker = track },
                        onConvertExport = { onConvertExport(track) },
                        onDelete = { onDeleteTrack(track) }
                    )
                }
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Albums", style = MaterialTheme.typography.displaySmall)
                    Text(
                        "${grouped.size} collections · $likedCount liked",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                }
                if (style.isLiquidGlass) {
                    LiquidGlassOrbButton(
                        onClick = { showCreateDialog = true },
                        icon = Icons.Rounded.CreateNewFolder,
                        contentDescription = stringResource(R.string.cd_add_album),
                        variant = LiquidGlassVariant.HYDRO,
                        tint = accent,
                        modifier = Modifier.testTag("create_album_button")
                    )
                } else {
                    IconButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.testTag("create_album_button")
                    ) {
                        Icon(
                            Icons.Rounded.CreateNewFolder,
                            contentDescription = stringResource(R.string.cd_add_album),
                            tint = accent
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !showLikedOnly,
                    onClick = { showLikedOnly = false },
                    label = { Text("All (${grouped.size})") },
                    modifier = Modifier.testTag("albums_filter_all")
                )
                FilterChip(
                    selected = showLikedOnly,
                    onClick = { showLikedOnly = true },
                    leadingIcon = {
                        Icon(
                            imageVector = if (showLikedOnly) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (showLikedOnly) Color(0xFFF43F5E) else style.subtleText,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Liked ($likedCount)") },
                    modifier = Modifier.testTag("albums_filter_liked")
                )
            }

            if (visibleAlbums.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (showLikedOnly) Icons.Rounded.FavoriteBorder else Icons.Rounded.Album,
                                contentDescription = null,
                                tint = if (showLikedOnly) Color(0xFFF43F5E) else accent,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = if (showLikedOnly) "No liked albums yet" else "No albums yet",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (showLikedOnly) {
                                    "Tap the heart button on any album card to pin it to Liked Albums."
                                } else {
                                    "Tap the folder icon above or swipe left on any track in Library to create an album."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = style.subtleText
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 152.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp,
                        bottom = contentBottomPadding.calculateBottomPadding() + 16.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleAlbums, key = { it.name }) { summary ->
                        val tagSuffix = summary.name.lowercase().replace(' ', '_')
                        GlassCard(
                            onClick = { onSelectAlbum(summary.name) },
                            contentPadding = PaddingValues(12.dp),
                            borderAccent = if (summary.isFavorite) Color(0xFFF43F5E).copy(alpha = 0.55f) else null,
                            modifier = Modifier.testTag("album_card_$tagSuffix")
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                com.example.ui.components.CachedAlbumThumb(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                )
                                Surface(
                                    color = Color.Black.copy(alpha = 0.48f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                ) {
                                    IconButton(
                                        onClick = { onToggleAlbumFavorite(summary.name, summary.isFavorite) },
                                        modifier = Modifier.testTag("album_like_button_$tagSuffix")
                                    ) {
                                        Icon(
                                            imageVector = if (summary.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                            contentDescription = stringResource(R.string.cd_favorite_album),
                                            tint = if (summary.isFavorite) Color(0xFFF43F5E) else Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = summary.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${summary.tracks.size} track(s)",
                                style = MaterialTheme.typography.bodySmall,
                                color = style.subtleText
                            )
                        }
                    }
                }
            }
        }
    }

    trackForAlbumPicker?.let { selected ->
        val initialAlbums = remember(selected.id, trackAlbumMap) {
            val mapped = trackAlbumMap[selected.id].orEmpty()
            if (mapped.isNotEmpty()) mapped
            else if (selected.album.isNotBlank() && selected.album != "Uncategorized") setOf(selected.album)
            else emptySet()
        }
        val availableNames = remember(grouped) {
            (grouped.map { it.name } + listOf("Favorites", "Imported", "Note Block World")).distinct().sorted()
        }
        MultiAlbumPickerDialog(
            trackTitle = selected.title,
            availableAlbums = availableNames,
            initialSelected = initialAlbums,
            onConfirm = { chosen ->
                onSetTrackAlbums(selected, chosen)
                trackForAlbumPicker = null
            },
            onDismiss = { trackForAlbumPicker = null }
        )
    }

    if (showCreateDialog) {
        var newName by remember { mutableStateOf("") }
        var newDesc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Album") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Album name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_album_name_input")
                    )
                    OutlinedTextField(
                        value = newDesc,
                        onValueChange = { newDesc = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateAlbum(newName.trim(), newDesc.trim())
                            showCreateDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_create_album_button")
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}
