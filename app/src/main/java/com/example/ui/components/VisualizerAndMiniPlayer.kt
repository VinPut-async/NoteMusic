package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AudioFileFormat
import com.example.audio.PlaybackEngineState
import com.example.audio.SoundEngineMode
import com.example.audio.VisualizerSnapshot
import com.example.audio.VisualizerStyle
import com.example.data.TrackEntity
import com.example.ui.theme.LocalNoteCraftStyle
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val UNIT_COS_24 = FloatArray(24) { idx ->
    cos((idx.toDouble() / 24.0) * 2.0 * PI - PI / 2.0).toFloat()
}
private val UNIT_SIN_24 = FloatArray(24) { idx ->
    sin((idx.toDouble() / 24.0) * 2.0 * PI - PI / 2.0).toFloat()
}

/**
 * Self-contained leaf composable that reads the Visualizer StateFlow so high-frequency
 * visualizer redraws NEVER recompose parent screens, NavigationBar, or Library lists!
 */
@Composable
fun InteractiveAudioVisualizerHost(
    visualizerFlow: StateFlow<VisualizerSnapshot>,
    visualizerStyle: VisualizerStyle,
    isPlaying: Boolean,
    soundMode: SoundEngineMode,
    onCycleStyle: () -> Unit,
    onDoubleTapPlayPause: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val snapshot by visualizerFlow.collectAsStateWithLifecycle()
    InteractiveAudioVisualizer(
        snapshot = snapshot,
        visualizerStyle = visualizerStyle,
        isPlaying = isPlaying,
        soundMode = soundMode,
        onCycleStyle = onCycleStyle,
        onDoubleTapPlayPause = onDoubleTapPlayPause,
        modifier = modifier
    )
}

@Composable
fun InteractiveAudioVisualizer(
    snapshot: VisualizerSnapshot,
    visualizerStyle: VisualizerStyle,
    isPlaying: Boolean,
    soundMode: SoundEngineMode,
    onCycleStyle: () -> Unit,
    onDoubleTapPlayPause: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    val secondary = MaterialTheme.colorScheme.secondary

    // Reuse Path & Brush instances across draw passes (zero allocations inside Canvas!)
    val wavePath = remember { Path() }
    val echoPath = remember { Path() }
    val bgBrush = remember(style.glassSurfaceStrong, accent, style.isDark) {
        Brush.linearGradient(
            listOf(
                style.glassSurfaceStrong,
                accent.copy(alpha = if (style.isDark) 0.14f else 0.08f)
            )
        )
    }
    val waveBrush = remember(accent, secondary) {
        Brush.horizontalGradient(listOf(accent, secondary, accent))
    }

    // Preallocated UI smoothing buffers interpolated at 60/120 FPS from Rust/Kotlin snapshots
    val dispBars = remember { FloatArray(24) { 0.06f } }
    val dispWave = remember { FloatArray(48) { 0f } }
    val dispBlocks = remember { FloatArray(8) { 0.06f } }
    val dispPulse = remember { floatArrayOf(0f) }
    var renderTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPlaying, snapshot.frameId) {
        var lastNs = 0L
        var settledFrames = 0
        while (settledFrames < 4) {
            withFrameNanos { nowNs ->
                val dt = if (lastNs == 0L) 0.016f else ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastNs = nowNs
                val kFast = (1f - kotlin.math.exp(-dt * 18f)).coerceIn(0.08f, 0.85f)
                val kSlow = (1f - kotlin.math.exp(-dt * 9f)).coerceIn(0.05f, 0.65f)
                var maxDelta = 0f

                val srcBars = snapshot.bars
                for (i in 0 until 24) {
                    val target = if (isPlaying && i < srcBars.size) srcBars[i] else 0.05f
                    val k = if (target > dispBars[i]) kFast else kSlow
                    val diff = target - dispBars[i]
                    dispBars[i] += diff * k
                    val ad = kotlin.math.abs(diff)
                    if (ad > maxDelta) maxDelta = ad
                }

                val srcWave = snapshot.waveform
                for (i in 0 until 48) {
                    val target = if (isPlaying && i < srcWave.size) srcWave[i] else 0f
                    val diff = target - dispWave[i]
                    dispWave[i] += diff * kFast
                    val ad = kotlin.math.abs(diff)
                    if (ad > maxDelta) maxDelta = ad
                }

                val srcBlocks = snapshot.blocks
                for (i in 0 until 8) {
                    val target = if (isPlaying && i < srcBlocks.size) srcBlocks[i] else 0.05f
                    val k = if (target > dispBlocks[i]) kFast else kSlow
                    val diff = target - dispBlocks[i]
                    dispBlocks[i] += diff * k
                    val ad = kotlin.math.abs(diff)
                    if (ad > maxDelta) maxDelta = ad
                }

                val targetPulse = if (isPlaying) snapshot.pulse else 0f
                val pDiff = targetPulse - dispPulse[0]
                dispPulse[0] += pDiff * (if (targetPulse > dispPulse[0]) kFast else kSlow)
                val ap = kotlin.math.abs(pDiff)
                if (ap > maxDelta) maxDelta = ap

                renderTick++
                if (!isPlaying && maxDelta < 0.004f) {
                    settledFrames++
                } else {
                    settledFrames = 0
                }
            }
            if (isPlaying && settledFrames > 2) break
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bgBrush)
            .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.45f)
            .border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, RoundedCornerShape(24.dp))
            .pointerInput(onCycleStyle, onDoubleTapPlayPause) {
                detectTapGestures(
                    onTap = { onCycleStyle() },
                    onDoubleTap = onDoubleTapPlayPause?.let { cb -> { cb() } }
                )
            }
            .testTag("audio_visualizer")
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
            // Read renderTick so Canvas redraws smoothly on interpolated display frames
            @Suppress("UNUSED_VARIABLE")
            val tickRead = renderTick
            when (visualizerStyle) {
                VisualizerStyle.BARS -> {
                    val count = dispBars.size
                    val gap = 6.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val midY = size.height * 0.5f
                    val minH = 6.dp.toPx()
                    val radius = CornerRadius(barW * 0.5f, barW * 0.5f)
                    val colorCount = snapshot.activeColorCount
                    for (idx in 0 until count) {
                        val energy = dispBars[idx]
                        val h = (energy * size.height * 0.88f).coerceAtLeast(minH)
                        val x = idx * (barW + gap)
                        val barColor = if (soundMode == SoundEngineMode.MINECRAFT && colorCount > 0) {
                            Color(snapshot.activeColors[idx % colorCount])
                        } else {
                            if ((idx and 1) == 0) accent else secondary
                        }
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, midY - h * 0.5f),
                            size = Size(barW, h),
                            cornerRadius = radius
                        )
                    }
                }
                VisualizerStyle.WAVEFORM -> {
                    val n = dispWave.size
                    if (n >= 2) {
                        wavePath.reset()
                        echoPath.reset()
                        val midY = size.height * 0.5f
                        val amp1 = size.height * 0.44f
                        val amp2 = size.height * 0.25f
                        val stepX = size.width / (n - 1)
                        wavePath.moveTo(0f, midY + dispWave[0] * amp1)
                        echoPath.moveTo(0f, midY - dispWave[0] * amp2)
                        for (idx in 1 until n) {
                            val x = idx * stepX
                            wavePath.lineTo(x, midY + dispWave[idx] * amp1)
                            echoPath.lineTo(x, midY - dispWave[idx] * amp2)
                        }
                        drawPath(
                            path = wavePath,
                            brush = waveBrush,
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawPath(
                            path = echoPath,
                            color = accent.copy(alpha = 0.28f),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
                VisualizerStyle.BLOCKS -> {
                    val cols = 8
                    val rows = 4
                    val gap = 6.dp.toPx()
                    val cellW = (size.width - gap * (cols - 1)) / cols
                    val cellH = (size.height - gap * (rows - 1)) / rows
                    val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    val colorCount = snapshot.activeColorCount
                    val offColor = Color.White.copy(alpha = if (style.isDark) 0.06f else 0.22f)
                    for (c in 0 until cols) {
                        val energy = dispBlocks[c]
                        val scaled = (energy * rows).coerceIn(0f, rows.toFloat())
                        val colorHint = if (colorCount > 0) Color(snapshot.activeColors[c % colorCount]) else accent
                        for (r in 0 until rows) {
                            val fromBottom = rows - 1 - r
                            val fillFrac = (scaled - fromBottom).coerceIn(0f, 1f)
                            val activeAlpha = if (fromBottom == 0 && isPlaying) maxOf(fillFrac, 0.55f) else fillFrac
                            val drawColor = if (activeAlpha > 0.08f) {
                                colorHint.copy(alpha = (0.28f + activeAlpha * 0.68f).coerceIn(0f, 1f))
                            } else offColor
                            drawRoundRect(
                                color = drawColor,
                                topLeft = Offset(c * (cellW + gap), r * (cellH + gap)),
                                size = Size(cellW, cellH),
                                cornerRadius = radius
                            )
                        }
                    }
                }
                VisualizerStyle.RADIAL -> {
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val minDim = if (size.width < size.height) size.width else size.height
                    val pulseVal = dispPulse[0]
                    val pulseScale = if (isPlaying) 0.94f + pulseVal * 0.26f else 0.90f
                    val baseR = minDim * 0.26f * pulseScale
                    val inner = baseR + 6.dp.toPx()
                    val maxRay = minDim * 0.22f
                    val strokeW = 3.dp.toPx()
                    drawCircle(
                        color = accent.copy(alpha = (0.14f + pulseVal * 0.14f).coerceIn(0f, 0.34f)),
                        radius = baseR * 1.42f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = accent.copy(alpha = 0.45f),
                        radius = baseR,
                        center = Offset(cx, cy)
                    )
                    for (idx in 0 until 24) {
                        val cosA = UNIT_COS_24[idx]
                        val sinA = UNIT_SIN_24[idx]
                        val outer = inner + dispBars[idx] * maxRay
                        drawLine(
                            color = if ((idx and 1) == 0) accent else secondary,
                            start = Offset(cx + cosA * inner, cy + sinA * inner),
                            end = Offset(cx + cosA * outer, cy + sinA * outer),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        // Top-right mode badge
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(style.glassSurfaceStrong)
                .border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "${visualizerStyle.label} · Tap",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(style.glassSurfaceStrong)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(
                text = if (soundMode == SoundEngineMode.MINECRAFT) "Note Block Timbre" else "Synthesized Engine",
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
    }
}

/**
 * Self-contained MiniPlayerBar host isolating high-frequency playbackState reads from NoteCraftApp.
 */
@Composable
fun MiniPlayerHost(
    track: TrackEntity,
    playbackFlow: StateFlow<PlaybackEngineState>,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback by playbackFlow.collectAsStateWithLifecycle()
    MiniPlayerBar(
        track = track,
        playback = playback,
        onExpand = onExpand,
        onTogglePlay = onTogglePlay,
        onPrev = onPrev,
        onNext = onNext,
        modifier = modifier
    )
}

@Composable
fun CachedAlbumThumb(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(Unit) {
        thumb = WallpaperBlurCache.getAlbumThumb(context)
    }
    val bmp = thumb
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = stringResource(R.string.cd_album_art),
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(LocalNoteCraftStyle.current.accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = stringResource(R.string.cd_album_art),
                tint = LocalNoteCraftStyle.current.accentColor.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun MiniPlayerBar(
    track: TrackEntity,
    playback: PlaybackEngineState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalNoteCraftStyle.current
    val haptic = LocalHapticFeedback.current
    val swipeThresholdPx = with(LocalDensity.current) { 58.dp.toPx() }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    val progress = if (playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = dragOffsetX * 0.45f }
            .then(
                if (style.isLiquidGlass) {
                    Modifier.liquidGlassSurface(
                        style = style,
                        shape = RoundedCornerShape(24.dp),
                        variant = LiquidGlassVariant.PRISM,
                        cornerRadius = 24.dp,
                        veilColor = style.glassSurfaceStrong
                    )
                } else {
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(style.glassSurfaceStrong)
                        .expressiveGlossSheen(enabled = style.isExpressive, isDark = style.isDark, intensity = 0.50f)
                        .border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, RoundedCornerShape(20.dp))
                }
            )
            .pointerInput(onExpand, onTogglePlay) {
                detectTapGestures(
                    onTap = { onExpand() },
                    onDoubleTap = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlay()
                    }
                )
            }
            .pointerInput(onPrev, onNext, swipeThresholdPx) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragOffsetX <= -swipeThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onNext()
                        } else if (dragOffsetX >= swipeThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onPrev()
                        }
                        dragOffsetX = 0f
                    },
                    onDragCancel = { dragOffsetX = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-180f, 180f)
                    }
                )
            }
            .testTag("mini_player")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CachedAlbumThumb(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (track.format == AudioFileFormat.NBS.name || track.format == AudioFileFormat.MIDI.name) {
                        "${track.author} · ${playback.soundMode.label}"
                    } else {
                        "${track.author} · ${track.format}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.testTag("mini_play_pause_button")
            ) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playback.isPlaying) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                    tint = style.accentColor,
                    modifier = Modifier.size(28.dp)
                )
            }
            IconButton(
                onClick = onNext,
                modifier = Modifier.testTag("mini_next_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = stringResource(R.string.cd_next),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .padding(horizontal = 12.dp)
                .clip(CircleShape),
            color = style.accentColor,
            trackColor = style.accentColor.copy(alpha = 0.16f)
        )
        Spacer(modifier = Modifier.height(4.dp))
    }
}
