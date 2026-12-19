package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.BuiltInWallpaper
import com.example.data.UserSettings
import com.example.ui.theme.LocalNoteCraftStyle

/**
 * Full-bleed atmospheric wallpaper backdrop using off-thread pre-blurred tiny bitmaps
 * so Frost Glass Light & Dark modes run at locked 60/120 FPS with ZERO per-frame blur cost.
 */
@Composable
fun NoteCraftBackdrop(
    settings: UserSettings,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val context = LocalContext.current
    val useWallpaper = style.isFrostGlass && (settings.customWallpaperUri != null || settings.wallpaper != BuiltInWallpaper.NONE)

    var blurredBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(useWallpaper, settings.wallpaper, settings.customWallpaperUri, settings.frostBlurDp) {
        blurredBitmap = if (useWallpaper) {
            WallpaperBlurCache.getBlurredWallpaper(
                context = context,
                wallpaper = settings.wallpaper,
                customUri = settings.customWallpaperUri,
                blurDp = settings.frostBlurDp
            )
        } else {
            null
        }
    }

    val scrimBrush = remember(style.backdropScrim) {
        Brush.verticalGradient(
            colors = listOf(
                style.backdropScrim.copy(alpha = (style.backdropScrim.alpha * 1.1f).coerceAtMost(0.85f)),
                style.backdropScrim,
                style.backdropScrim.copy(alpha = (style.backdropScrim.alpha * 1.25f).coerceAtMost(0.90f))
            )
        )
    }

    val bgColor = MaterialTheme.colorScheme.background
    val m3GlowBrush = remember(style.accentColor, style.isDark, bgColor) {
        val glowColor = style.accentColor.copy(alpha = if (style.isDark) 0.14f else 0.08f)
        Brush.verticalGradient(
            colors = listOf(
                glowColor,
                bgColor,
                bgColor
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val bmp = blurredBitmap
        if (useWallpaper && bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize()
            )
            Box(modifier = Modifier.fillMaxSize().background(scrimBrush))
        } else {
            Box(modifier = Modifier.fillMaxSize().background(m3GlowBrush))
        }
        content()
    }
}

/**
 * Adaptive surface card that renders as luminous frosted glass with specular gradient border
 * in Frost Glass mode, or crisp tonal surface in Material 3 mode.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    strong: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    borderAccent: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val bgColor = if (strong) style.glassSurfaceStrong else style.glassSurface
    val borderBrush = remember(style.glassBorderTop, style.glassBorderBottom, borderAccent) {
        if (borderAccent != null) {
            Brush.linearGradient(listOf(borderAccent.copy(alpha = 0.7f), borderAccent.copy(alpha = 0.25f)))
        } else {
            Brush.linearGradient(listOf(style.glassBorderTop, style.glassBorderBottom))
        }
    }
    val borderWidth: Dp = if (style.isFrostGlass || borderAccent != null) 1.dp else 0.8.dp
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Column(
        modifier = modifier
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, borderBrush, shape)
            .then(clickMod)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun FormatBadge(
    formatLabel: String,
    repaired: Boolean = false,
    modifier: Modifier = Modifier
) {
    val style = LocalNoteCraftStyle.current
    val badgeColor = when {
        repaired -> Color(0xFFF59E0B)
        formatLabel.startsWith("NBS") -> style.accentColor
        formatLabel == "MIDI" -> Color(0xFF38BDF8)
        formatLabel == "OGG" || formatLabel == "OPUS" -> Color(0xFFA855F7)
        formatLabel == "FLAC" || formatLabel == "WAV" -> Color(0xFF14B8A6)
        formatLabel == "MP3" -> Color(0xFFEC4899)
        formatLabel == "AAC" || formatLabel == "M4A" -> Color(0xFF6366F1)
        else -> MaterialTheme.colorScheme.secondary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(badgeColor.copy(alpha = 0.18f))
            .border(0.8.dp, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = if (repaired) "$formatLabel · FX" else formatLabel,
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            maxLines = 1
        )
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
