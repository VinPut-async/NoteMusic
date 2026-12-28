package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioFileFormat
import com.example.audio.EqPresets
import com.example.audio.ParsedSequence
import com.example.audio.PlaybackEngineState
import com.example.audio.RepeatMode
import com.example.audio.SoundEngineMode
import com.example.audio.VisualizerSnapshot
import com.example.audio.VisualizerStyle
import com.example.data.TrackEntity
import com.example.ui.components.CachedAlbumThumb
import com.example.ui.components.ExpressiveShapesTokens
import com.example.ui.components.FormatBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.InteractiveAudioVisualizerHost
import com.example.ui.components.LiquidGlassOrbButton
import com.example.ui.components.LiquidGlassSlider
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.components.LiquidGlassVariant
import com.example.ui.components.UNIFIED_GLASS_BORDER_WIDTH
import com.example.ui.components.expressiveGlossSheen
import com.example.ui.components.formatDuration
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.LocalNoteCraftStyle
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun NowPlayingOverlay(
    track: TrackEntity,
    sequence: ParsedSequence?,
    playback: PlaybackEngineState,
    visualizerFlow: StateFlow<VisualizerSnapshot>,
    visualizerStyle: VisualizerStyle,
    visualizerEnabled: Boolean,
    enabledVisualizerStyles: Set<VisualizerStyle>,
    queueCount: Int,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetSoundMode: (SoundEngineMode) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onAdjustBpm: (Float) -> Unit,
    onCycleVisualizer: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    BackHandler(onBack = onClose)
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    val haptic = LocalHapticFeedback.current
    val swipeThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    var visDragX by remember { mutableFloatStateOf(0f) }
    val isSequenceTrack = !AudioFileFormat.isDirectAudioName(track.format)
    val effectiveBpm = (playback.baseBpm * playback.speedMultiplier).roundToInt()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                when {
                    style.isLiquidGlass -> style.glassSurfaceStrong.copy(alpha = if (style.isDark) 0.92f else 0.90f)
                    style.isFrostGlass -> style.glassSurfaceStrong.copy(alpha = if (style.isDark) 0.90f else 0.88f)
                    else -> MaterialTheme.colorScheme.background
                }
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 580.dp)
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("close_now_playing_button")) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_close),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = track.album.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            track.format == AudioFileFormat.NBS.name && track.nbsVersion == 0 -> "Classic NBS v0"
                            track.format == AudioFileFormat.NBS.name -> "OpenNBS v${track.nbsVersion}"
                            else -> track.format
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                }
                Row {
                    IconButton(onClick = onOpenQueue, modifier = Modifier.testTag("open_queue_button")) {
                        BadgedBox(
                            badge = {
                                if (queueCount > 0) {
                                    Badge(containerColor = accent, contentColor = MaterialTheme.colorScheme.onPrimary) {
                                        Text(if (queueCount > 99) "99+" else queueCount.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = stringResource(R.string.cd_queue),
                                tint = if (queueCount > 0) accent else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    IconButton(onClick = onOpenDiagnostics, modifier = Modifier.testTag("open_diagnostics_button")) {
                        Icon(
                            if (track.usedFallbackRepair) Icons.Rounded.AutoFixHigh else Icons.Rounded.Info,
                            contentDescription = stringResource(R.string.cd_info),
                            tint = if (track.usedFallbackRepair) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onOpenEqualizer, modifier = Modifier.testTag("open_equalizer_button")) {
                        Icon(
                            Icons.Rounded.Equalizer,
                            contentDescription = stringResource(R.string.cd_equalizer),
                            tint = if (playback.eqEnabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val showVisualizer = visualizerEnabled && enabledVisualizerStyles.isNotEmpty()
            val swipeGesturesModifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .graphicsLayer { translationX = visDragX * 0.35f }
                .pointerInput(onPrev, onNext, swipeThresholdPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (visDragX <= -swipeThresholdPx) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onNext()
                            } else if (visDragX >= swipeThresholdPx) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPrev()
                            }
                            visDragX = 0f
                        },
                        onDragCancel = { visDragX = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            visDragX = (visDragX + dragAmount).coerceIn(-200f, 200f)
                        }
                    )
                }

            if (showVisualizer) {
                val safeStyle = if (visualizerStyle in enabledVisualizerStyles) {
                    visualizerStyle
                } else {
                    VisualizerStyle.entries.firstOrNull { it in enabledVisualizerStyles } ?: visualizerStyle
                }
                InteractiveAudioVisualizerHost(
                    visualizerFlow = visualizerFlow,
                    visualizerStyle = safeStyle,
                    isPlaying = playback.isPlaying,
                    soundMode = playback.soundMode,
                    onCycleStyle = onCycleVisualizer,
                    onDoubleTapPlayPause = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlay()
                    },
                    modifier = swipeGesturesModifier
                )
            } else {
                // Static low-overhead album art card when visualizer is turned OFF in Settings
                Box(
                    modifier = swipeGesturesModifier
                        .clip(RoundedCornerShape(24.dp))
                        .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.55f)
                        .border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, RoundedCornerShape(24.dp))
                        .pointerInput(onTogglePlay) {
                            detectTapGestures(
                                onDoubleTap = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTogglePlay()
                                }
                            )
                        }
                        .testTag("static_album_cover"),
                    contentAlignment = Alignment.Center
                ) {
                    CachedAlbumThumb(modifier = Modifier.fillMaxSize())
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.55f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Visualizer Off",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (showVisualizer) {
                    "Tap style · Swipe ←/→ change track · Double-tap play/pause"
                } else {
                    "Swipe ←/→ change track · Double-tap play/pause"
                },
                style = MaterialTheme.typography.labelSmall,
                color = style.subtleText.copy(alpha = 0.78f)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Track title + favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = track.author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = style.subtleText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        FormatBadge(
                            formatLabel = if (track.format == "NBS") "NBS v${track.nbsVersion}" else track.format,
                            repaired = track.usedFallbackRepair
                        )
                    }
                }
                IconButton(onClick = onToggleFavorite, modifier = Modifier.testTag("player_favorite_button")) {
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(R.string.cd_favorite),
                        tint = if (track.isFavorite) Color(0xFFF43F5E) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            playback.errorMessage?.let { err ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Seek Slider
            val dur = playback.durationMs.coerceAtLeast(1L)
            val seekFraction = (playback.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            if (style.isLiquidGlass) {
                LiquidGlassSlider(
                    value = seekFraction,
                    onValueChange = { frac -> onSeek((frac * dur).toLong()) },
                    showValue = false,
                    modifier = Modifier.fillMaxWidth().testTag("player_seek_slider")
                )
            } else {
                Slider(
                    value = seekFraction,
                    onValueChange = { frac -> onSeek((frac * dur).toLong()) },
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = accent.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("player_seek_slider")
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDuration(playback.positionMs), style = MaterialTheme.typography.labelSmall, color = style.subtleText)
                if (sequence != null) {
                    Text(
                        "${playback.activeVoiceCount} voices · ${playback.currentTick}/${playback.totalTicks} ticks",
                        style = MaterialTheme.typography.labelSmall,
                        color = style.subtleText
                    )
                }
                Text(formatDuration(playback.durationMs), style = MaterialTheme.typography.labelSmall, color = style.subtleText)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Transport Controls (Liquid Glass orbs / M3 Expressive shapes / classic icons)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (style.isLiquidGlass) {
                    val lgInk = if (style.isDark) Color.White else Color(0xFF0E0E12)
                    LiquidGlassOrbButton(
                        onClick = onToggleShuffle,
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = stringResource(R.string.cd_shuffle),
                        size = 48.dp,
                        variant = if (shuffleEnabled) LiquidGlassVariant.HYDRO else LiquidGlassVariant.PRISM,
                        tint = if (shuffleEnabled) accent else style.subtleText,
                        accentFill = if (shuffleEnabled) accent.copy(alpha = 0.14f) else null,
                        modifier = Modifier.testTag("shuffle_button")
                    )
                    LiquidGlassOrbButton(
                        onClick = onPrev,
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.cd_previous),
                        size = 52.dp,
                        variant = LiquidGlassVariant.HYDRO,
                        tint = lgInk,
                        modifier = Modifier.testTag("prev_button")
                    )
                    LiquidGlassOrbButton(
                        onClick = onTogglePlay,
                        icon = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playback.isPlaying) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                        size = 68.dp,
                        variant = LiquidGlassVariant.VELVET,
                        tint = lgInk,
                        modifier = Modifier.testTag("player_play_pause_button")
                    )
                    LiquidGlassOrbButton(
                        onClick = onNext,
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.cd_next),
                        size = 52.dp,
                        variant = LiquidGlassVariant.HYDRO,
                        tint = lgInk,
                        modifier = Modifier.testTag("next_button")
                    )
                    LiquidGlassOrbButton(
                        onClick = onCycleRepeat,
                        icon = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = stringResource(R.string.cd_loop),
                        size = 48.dp,
                        variant = if (repeatMode != RepeatMode.OFF) LiquidGlassVariant.HYDRO else LiquidGlassVariant.PRISM,
                        tint = if (repeatMode != RepeatMode.OFF) accent else style.subtleText,
                        accentFill = if (repeatMode != RepeatMode.OFF) accent.copy(alpha = 0.14f) else null,
                        modifier = Modifier.testTag("repeat_button")
                    )
                } else {
                    val shuffleShape = ExpressiveShapesTokens.squareButtonShape(0, style.isExpressive)
                    val prevShape = ExpressiveShapesTokens.squareButtonShape(1, style.isExpressive)
                    val playShape = ExpressiveShapesTokens.squareButtonShape(2, style.isExpressive)
                    val nextShape = ExpressiveShapesTokens.squareButtonShape(3, style.isExpressive)
                    val repeatShape = ExpressiveShapesTokens.squareButtonShape(4, style.isExpressive)

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(shuffleShape)
                            .background(
                                if (style.isExpressive) {
                                    if (shuffleEnabled) accent.copy(alpha = 0.26f) else MaterialTheme.colorScheme.surfaceVariant
                                } else Color.Transparent
                            )
                            .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.85f)
                            .then(
                                if (style.isExpressive) Modifier.border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, shuffleShape)
                                else Modifier
                            )
                            .clickable(onClick = onToggleShuffle)
                            .testTag("shuffle_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.cd_shuffle),
                            tint = if (shuffleEnabled) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(prevShape)
                            .background(
                                if (style.isExpressive) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                            )
                            .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.95f)
                            .then(
                                if (style.isExpressive) Modifier.border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, prevShape)
                                else Modifier
                            )
                            .clickable(onClick = onPrev)
                            .testTag("prev_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_previous),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(playShape)
                            .background(
                                Brush.linearGradient(listOf(accent, MaterialTheme.colorScheme.secondary))
                            )
                            .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 1.25f)
                            .clickable(onClick = onTogglePlay)
                            .testTag("player_play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playback.isPlaying) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(nextShape)
                            .background(
                                if (style.isExpressive) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
                            )
                            .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.95f)
                            .then(
                                if (style.isExpressive) Modifier.border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, nextShape)
                                else Modifier
                            )
                            .clickable(onClick = onNext)
                            .testTag("next_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.cd_next),
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(repeatShape)
                            .background(
                                if (style.isExpressive) {
                                    if (repeatMode != RepeatMode.OFF) accent.copy(alpha = 0.26f) else MaterialTheme.colorScheme.surfaceVariant
                                } else Color.Transparent
                            )
                            .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.85f)
                            .then(
                                if (style.isExpressive) Modifier.border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, repeatShape)
                                else Modifier
                            )
                            .clickable(onClick = onCycleRepeat)
                            .testTag("repeat_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = stringResource(R.string.cd_loop),
                            tint = if (repeatMode != RepeatMode.OFF) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Dual Engine Toggle Card: Minecraft Note Block vs Synthesized
            if (isSequenceTrack) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
                        text = "Playback Engine",
                        style = MaterialTheme.typography.labelMedium,
                        color = style.subtleText,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (style.isLiquidGlass) {
                                    Modifier.liquidGlassSurface(
                                        style = style,
                                        shape = RoundedCornerShape(25.dp),
                                        variant = LiquidGlassVariant.PRISM,
                                        cornerRadius = 25.dp
                                    )
                                } else {
                                    Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                }
                            )
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SoundEngineMode.entries.forEach { mode ->
                            val selected = playback.soundMode == mode
                            val bg by animateColorAsState(
                                if (selected) accent else Color.Transparent,
                                label = "engineBg"
                            )
                            val fg by animateColorAsState(
                                if (selected) {
                                    if (style.isLiquidGlass) {
                                        if (style.isDark) Color.White else accent
                                    } else {
                                        MaterialTheme.colorScheme.onPrimary
                                    }
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                label = "engineFg"
                            )
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .then(
                                        if (style.isLiquidGlass && selected) {
                                            Modifier.liquidGlassSurface(
                                                style = style,
                                                shape = RoundedCornerShape(21.dp),
                                                variant = LiquidGlassVariant.HYDRO,
                                                cornerRadius = 21.dp,
                                                veilColor = if (style.isDark) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.72f),
                                                borderAccent = accent.copy(alpha = if (style.isDark) 0.65f else 0.45f)
                                            )
                                        } else {
                                            Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (style.isLiquidGlass) Color.Transparent else bg)
                                        }
                                    )
                                    .clickable { onSetSoundMode(mode) }
                                    .testTag("engine_toggle_${mode.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (mode == SoundEngineMode.MINECRAFT) Icons.Rounded.MusicNote else Icons.Rounded.Piano,
                                    contentDescription = null,
                                    tint = fg,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = fg,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // BPM Speed Accelerator Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                        Column {
                            Text("BPM & Tempo", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${effectiveBpm} BPM (${String.format(Locale.US, "%.2fx", playback.speedMultiplier)})",
                                style = MaterialTheme.typography.bodySmall,
                                color = accent
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onAdjustBpm(-10f) }, modifier = Modifier.testTag("bpm_minus_button")) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease BPM")
                        }
                        IconButton(onClick = { onAdjustBpm(10f) }, modifier = Modifier.testTag("bpm_plus_button")) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase BPM")
                        }
                    }
                }
                if (style.isLiquidGlass) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LiquidGlassSlider(
                        value = playback.speedMultiplier,
                        onValueChange = onSetSpeed,
                        valueRange = 0.25f..3.0f,
                        valueFormatter = { String.format(Locale.US, "%.2fx", it) },
                        modifier = Modifier.fillMaxWidth().testTag("bpm_slider")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                } else {
                    Slider(
                        value = playback.speedMultiplier,
                        onValueChange = onSetSpeed,
                        valueRange = 0.25f..3.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = accent.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("bpm_slider")
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { mult ->
                        val active = kotlin.math.abs(playback.speedMultiplier - mult) < 0.04f
                        FilterChip(
                            selected = active,
                            onClick = { onSetSpeed(mult) },
                            label = { Text("${mult}x") },
                            modifier = Modifier.testTag("speed_chip_$mult")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerBottomSheet(
    enabled: Boolean,
    presetName: String,
    gainsDb: List<Float>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onUpdateBand: (Int, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (style.isFrostGlass) style.glassSurfaceStrong else MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = accent)
                    Text("Custom 5-Band Equalizer", style = MaterialTheme.typography.titleLarge)
                }
                if (style.isLiquidGlass) {
                    LiquidGlassToggle(
                        checked = enabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("eq_enable_switch")
                    )
                } else {
                    Switch(
                        checked = enabled,
                        onCheckedChange = onToggleEnabled,
                        modifier = Modifier.testTag("eq_enable_switch")
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqPresets.ALL) { preset ->
                    FilterChip(
                        selected = presetName == preset.name,
                        onClick = { onSelectPreset(preset.name) },
                        label = { Text(preset.name) },
                        modifier = Modifier.testTag("eq_preset_${preset.name.lowercase()}")
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            EqPresets.BAND_LABELS.forEachIndexed { idx, label ->
                val valDb = gainsDb.getOrElse(idx) { 0f }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = style.subtleText,
                        modifier = Modifier.width(54.dp)
                    )
                    if (style.isLiquidGlass) {
                        LiquidGlassSlider(
                            value = valDb,
                            onValueChange = { onUpdateBand(idx, it) },
                            valueRange = -12f..12f,
                            enabled = enabled,
                            showValue = false,
                            modifier = Modifier.weight(1f).padding(vertical = 4.dp).testTag("eq_slider_$idx")
                        )
                    } else {
                        Slider(
                            value = valDb,
                            onValueChange = { onUpdateBand(idx, it) },
                            valueRange = -12f..12f,
                            enabled = enabled,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                            modifier = Modifier.weight(1f).testTag("eq_slider_$idx")
                        )
                    }
                    Text(
                        text = "${if (valDb >= 0) "+" else ""}${valDb.roundToInt()}dB",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (enabled) accent else style.subtleText,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(44.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TrackDiagnosticsDialog(
    track: TrackEntity,
    sequence: ParsedSequence?,
    onConvertAndShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val canConvert = track.format == AudioFileFormat.NBS.name || track.format == AudioFileFormat.MIDI.name

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (track.usedFallbackRepair) Icons.Rounded.Build else Icons.Rounded.Info,
                contentDescription = null,
                tint = if (track.usedFallbackRepair) Color(0xFFF59E0B) else style.accentColor
            )
        },
        title = { Text("Format Info & Converter") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium)
                Text("Format: ${track.format}" + if (track.nbsVersion >= 0) " (NBS v${track.nbsVersion})" else "", style = MaterialTheme.typography.bodyMedium)
                if (sequence != null) {
                    Text(
                        "Vanilla Instruments: ${sequence.vanillaInstrumentCount}  ·  Layers: ${sequence.layerCount}\n" +
                            "Notes: ${sequence.notes.size}  ·  Time Sig: ${sequence.timeSignature}/4\n" +
                            "Base Tempo: ${String.format(Locale.US, "%.2f", sequence.tempoTps)} TPS (${sequence.baseBpm.roundToInt()} BPM)",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                }
                if (track.repairSummary.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.14f))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = track.repairSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (canConvert) {
                    Text(
                        "Convert & repair this file internally to universal OpenNBS v5 for full compatibility with Note Block Studio.",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                }
            }
        },
        confirmButton = {
            if (canConvert) {
                Button(
                    onClick = onConvertAndShare,
                    colors = ButtonDefaults.buttonColors(containerColor = style.accentColor),
                    modifier = Modifier.testTag("convert_nbs_v5_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Convert & Export v5")
                }
            } else {
                TextButton(onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Close")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    queue: List<TrackEntity>,
    onPlayAt: (Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (style.isFrostGlass) style.glassSurfaceStrong else MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = accent)
                    Text("Up Next Queue (${queue.size})", style = MaterialTheme.typography.titleLarge)
                }
                if (queue.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("clear_queue_button")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            if (queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = null,
                            tint = accent.copy(alpha = 0.65f),
                            modifier = Modifier.size(36.dp)
                        )
                        Text("Queue is empty", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Swipe right on any track in Library to queue it next.",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(queue, key = { idx, t -> "${t.id}_$idx" }) { idx, track ->
                        GlassCard(
                            onClick = { onPlayAt(idx) },
                            contentPadding = PaddingValues(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            modifier = Modifier.fillMaxWidth().testTag("queue_item_$idx")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent,
                                    modifier = Modifier.width(24.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${track.author} · ${track.format}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = style.subtleText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveAt(idx) },
                                    modifier = Modifier.testTag("remove_queue_item_$idx")
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_remove_queue),
                                        tint = style.subtleText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
