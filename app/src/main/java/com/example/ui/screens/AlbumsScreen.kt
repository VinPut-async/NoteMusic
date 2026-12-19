package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AlbumEntity
import com.example.data.TrackEntity
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalNoteCraftStyle

@Composable
fun AlbumsScreen(
    tracks: List<TrackEntity>,
    albums: List<AlbumEntity>,
    selectedAlbum: String?,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onSelectAlbum: (String?) -> Unit,
    onCreateAlbum: (String, String) -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onConvertExport: (TrackEntity) -> Unit,
    onDeleteTrack: (TrackEntity) -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var showCreateDialog by remember { mutableStateOf(false) }

    val grouped = remember(tracks, albums) {
        val names = (albums.map { it.name } + tracks.map { it.album }).distinct().sorted()
        names.map { name -> name to tracks.filter { it.album == name } }
    }

    if (selectedAlbum != null) {
        BackHandler { onSelectAlbum(null) }
        val albumTracks = tracks.filter { it.album == selectedAlbum }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 12.dp,
                bottom = contentBottomPadding.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSelectAlbum(null) }, modifier = Modifier.testTag("album_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Column {
                        Text(selectedAlbum, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "${albumTracks.size} track(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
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
                                "Move tracks here from your Library menu.",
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
                        onToggleFavorite = { onToggleFavorite(track) },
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
                        "${grouped.size} NBS collections",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                }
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
                items(grouped, key = { it.first }) { (name, list) ->
                    GlassCard(
                        onClick = { onSelectAlbum(name) },
                        contentPadding = PaddingValues(12.dp),
                        modifier = Modifier.testTag("album_card_${name.lowercase().replace(' ', '_')}")
                    ) {
                        com.example.ui.components.CachedAlbumThumb(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${list.size} track(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var newName by remember { mutableStateOf("") }
        var newDesc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create NBS Album") },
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
