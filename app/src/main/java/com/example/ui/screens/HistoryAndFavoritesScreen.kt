package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.PlayHistoryEntity
import com.example.data.TrackEntity
import com.example.ui.components.FormatBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.LiquidGlassOrbButton
import com.example.ui.components.LiquidGlassVariant
import com.example.ui.theme.LocalNoteCraftStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryAndFavoritesScreen(
    history: List<PlayHistoryEntity>,
    favorites: List<TrackEntity>,
    mostPlayed: List<TrackEntity>,
    allTracks: List<TrackEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayHistoryItem: (PlayHistoryEntity) -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onClearHistory: () -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = History, 1 = Favorites
    val dateFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }

    val totalPlays = remember(allTracks) { allTracks.sumOf { it.playCount } }
    val topAlbum = remember(allTracks) {
        allTracks.filter { it.playCount > 0 && it.album.isNotBlank() }
            .groupBy { it.album }
            .mapValues { (_, list) -> list.sumOf { it.playCount } }
            .maxByOrNull { it.value }
            ?.key
    }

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
                    if (selectedTab == 0) "${history.size} played entries · $totalPlays total plays" else "${favorites.size} loved tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
            }
            if (selectedTab == 0 && history.isNotEmpty()) {
                if (style.isLiquidGlass) {
                    LiquidGlassOrbButton(
                        onClick = onClearHistory,
                        icon = Icons.Rounded.DeleteSweep,
                        contentDescription = "Clear history",
                        variant = LiquidGlassVariant.PRISM,
                        tint = style.subtleText,
                        modifier = Modifier.testTag("clear_history_button")
                    )
                } else {
                    IconButton(onClick = onClearHistory, modifier = Modifier.testTag("clear_history_button")) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear history", tint = style.subtleText)
                    }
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
                item(key = "most_played_card") {
                    MostPlayedCard(
                        mostPlayed = mostPlayed.take(5),
                        totalPlays = totalPlays,
                        topAlbum = topAlbum,
                        onPlayTrack = onPlayTrack
                    )
                }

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
                            onSwipeAddToQueue = { onAddToQueue(track) },
                            onToggleFavorite = { onToggleFavorite(track) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MostPlayedCard(
    mostPlayed: List<TrackEntity>,
    totalPlays: Int,
    topAlbum: String?,
    onPlayTrack: (TrackEntity) -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    val maxCount = mostPlayed.maxOfOrNull { it.playCount }?.coerceAtLeast(1) ?: 1

    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("most_played_card"),
        borderAccent = accent.copy(alpha = 0.5f),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text("Most Played · On Repeat", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = buildString {
                            append("$totalPlays total play(s)")
                            if (!topAlbum.isNullOrBlank()) append(" · Top: $topAlbum")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (mostPlayed.isEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                "Songs you replay most often will be ranked here automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = style.subtleText
            )
        } else {
            Spacer(modifier = Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                mostPlayed.forEachIndexed { idx, track ->
                    val fraction = (track.playCount.toFloat() / maxCount.toFloat()).coerceIn(0.08f, 1f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPlayTrack(track) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("most_played_row_${track.id}"),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "#${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accent
                            )
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${track.playCount}x",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(accent, MaterialTheme.colorScheme.secondary)
                                        )
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}
