package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.PlayHistoryEntity
import com.example.data.TrackEntity
import com.example.ui.components.FormatBadge
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalNoteCraftStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryAndFavoritesScreen(
    history: List<PlayHistoryEntity>,
    favorites: List<TrackEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayHistoryItem: (PlayHistoryEntity) -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onClearHistory: () -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = History, 1 = Favorites
    val dateFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    if (selectedTab == 0) "History" else "Favorites",
                    style = MaterialTheme.typography.displaySmall
                )
                Text(
                    if (selectedTab == 0) "${history.size} played entries" else "${favorites.size} loved tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
            }
            if (selectedTab == 0 && history.isNotEmpty()) {
                IconButton(onClick = onClearHistory, modifier = Modifier.testTag("clear_history_button")) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear history", tint = style.subtleText)
                }
            }
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
        ) {
            SegmentedButton(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("History") },
                modifier = Modifier.testTag("tab_history")
            )
            SegmentedButton(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { Icon(Icons.Rounded.Favorite, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("Favorites") },
                modifier = Modifier.testTag("tab_favorites")
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 4.dp,
                bottom = contentBottomPadding.calculateBottomPadding() + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectedTab == 0) {
                if (history.isEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.History, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("No playback history yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Play any .nbs, .midi, .mp3, .flac, .aac, .wav, .m4a, or .ogg/.opus song to see it logged here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = style.subtleText
                                )
                            }
                        }
                    }
                } else {
                    items(history, key = { it.id }) { item ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onPlayHistoryItem(item) },
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.trackTitle, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text(
                                        "${item.trackAuthor} · ${item.engineMode}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = style.subtleText,
                                        maxLines = 1
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FormatBadge(item.format)
                                    Text(
                                        dateFmt.format(Date(item.playedAt)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = style.subtleText
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (favorites.isEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = accent, modifier = Modifier.size(40.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("No favorites yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Tap the heart icon on any track to save it to Favorites.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = style.subtleText
                                )
                            }
                        }
                    }
                } else {
                    items(favorites, key = { it.id }) { track ->
                        TrackListRow(
                            track = track,
                            isActive = track.id == currentTrackId,
                            isPlaying = track.id == currentTrackId && isPlaying,
                            onClick = { onPlayTrack(track) },
                            onToggleFavorite = { onToggleFavorite(track) }
                        )
                    }
                }
            }
        }
    }
}
