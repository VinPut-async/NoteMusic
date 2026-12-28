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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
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
        } else if (style.isLiquidGlass) {
            LiquidGlassAmbientBackdrop(
                isDark = style.isDark,
                accentColor = style.accentColor
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(m3GlowBrush))
        }
        content()
    }
}

/** Uniform structural border width shared across every Frost Glass & M3 card, dock, rail, and badge. */
val UNIFIED_GLASS_BORDER_WIDTH: Dp = 1.dp

/** Varied playful geometric shapes for equal-size square controls in Material Design 3 Expressive mode. */
object ExpressiveShapesTokens {
    val Squircle: Shape = RoundedCornerShape(18.dp)
    val LeafPillow: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 10.dp, bottomStart = 10.dp, bottomEnd = 24.dp)
    val SoftPetal: Shape = RoundedCornerShape(topStart = 10.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 10.dp)
    val Chamfer: Shape = CutCornerShape(14.dp)
    val Pill: Shape = CircleShape

    fun squareButtonShape(variantIndex: Int, isExpressive: Boolean, fallback: Shape = CircleShape): Shape {
        if (!isExpressive) return fallback
        return when (variantIndex % 5) {
            0 -> LeafPillow
            1 -> Squircle
            2 -> Pill
            3 -> SoftPetal
            else -> Chamfer
        }
    }
}

/**
 * Adds a delicate, glossy 3D-ish specular light shade slightly above and to the right
 * plus a soft bottom-left bevel shade when Material Design 3 Expressive is active.
 */
fun Modifier.expressiveGlossSheen(
    enabled: Boolean,
    isDark: Boolean,
    intensity: Float = 1f
): Modifier {
    if (!enabled) return this
    return this.drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        val radius = maxOf(w, h) * 0.92f
        val topRightLight = Offset(w * 0.78f, h * 0.14f)
        val highlightAlpha = (if (isDark) 0.22f else 0.34f) * intensity.coerceIn(0.3f, 1.5f)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = highlightAlpha),
                    Color.White.copy(alpha = highlightAlpha * 0.28f),
                    Color.Transparent
                ),
                center = topRightLight,
                radius = radius
            )
        )
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.Black.copy(alpha = (if (isDark) 0.16f else 0.06f) * intensity)
                ),
                start = Offset(w * 0.75f, h * 0.15f),
                end = Offset(w * 0.12f, h * 0.95f)
            )
        )
    }
}

/**
 * Adaptive surface card that renders with a uniform 1.dp frosted glass border in Frost Glass mode,
 * subtle top-right glossy 3D sheen in M3 Expressive mode, or crisp tonal surface in Material 3 mode.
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
    val borderColor = remember(style.glassBorderTop, borderAccent, style.isFrostGlass) {
        borderAccent?.copy(alpha = 0.65f) ?: style.glassBorderTop
    }
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    val resolvedShape = if (style.isLiquidGlass && shape == RoundedCornerShape(22.dp)) RoundedCornerShape(24.dp) else shape
    val resolvedCorner = if (style.isLiquidGlass) 24.dp else 22.dp
    Column(
        modifier = modifier
            .then(
                if (style.isLiquidGlass) {
                    Modifier.liquidGlassSurface(
                        style = style,
                        shape = resolvedShape,
                        variant = LiquidGlassVariant.PRISM,
                        cornerRadius = resolvedCorner,
                        veilColor = bgColor,
                        borderAccent = borderAccent
                    )
                } else {
                    Modifier
                        .clip(shape)
                        .background(bgColor, shape)
                        .expressiveGlossSheen(
                            enabled = style.isExpressive,
                            isDark = style.isDark,
                            intensity = if (strong) 0.62f else 0.42f
                        )
                        .border(UNIFIED_GLASS_BORDER_WIDTH, borderColor, shape)
                }
            )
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
            .border(UNIFIED_GLASS_BORDER_WIDTH, badgeColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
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
