package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LiquidBurgundy
import com.example.ui.theme.LiquidObsidianFeedBg
import com.example.ui.theme.LiquidPearlFeedBg
import com.example.ui.theme.LocalNoteCraftStyle
import com.example.ui.theme.NoteCraftVisualStyle
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Exact surface types from index.html FRAG_SRC: 0 = Prism, 1 = Hydro, 2 = Velvet */
enum class LiquidGlassVariant {
    /** Type 0 — Clean flat crystal interior, subtle hairline rim, top specular edge. */
    PRISM,

    /** Type 1 — Curved droplet lens with outer/inner meniscus rings, RGB dispersion edge & caustic arc. */
    HYDRO,

    /** Type 2 — Chamfered crystal facet with bright diagonal glint sweep & outer bevel. */
    VELVET
}

data class LiquidDockTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val HtmlToggleEasing = CubicBezierEasing(0.22f, 1.25f, 0.36f, 1f)

/**
 * Exact 1:1 optical surface shader recreation from index.html CSS + FRAG_SRC.
 * Neutral smoky clear glass in Dark mode (rgba(24,24,30,0.56)) and crisp frosted clear glass
 * in Light mode (rgba(255,255,255,0.62)). Never coats buttons in muddy opaque accent fills.
 */
fun Modifier.liquidGlassSurface(
    style: NoteCraftVisualStyle,
    shape: Shape = RoundedCornerShape(24.dp),
    variant: LiquidGlassVariant = LiquidGlassVariant.PRISM,
    cornerRadius: Dp = 24.dp,
    veilColor: Color? = null,
    borderAccent: Color? = null
): Modifier {
    val isDark = style.isDark
    val defaultFill = when (variant) {
        LiquidGlassVariant.PRISM -> if (isDark) Color(0xFF18181E).copy(alpha = 0.56f) else Color.White.copy(alpha = 0.62f)
        LiquidGlassVariant.HYDRO -> if (isDark) Color(0xFF22222A).copy(alpha = 0.32f) else Color.White.copy(alpha = 0.44f)
        LiquidGlassVariant.VELVET -> if (isDark) Color(0xFF1C1C24).copy(alpha = 0.46f) else Color.White.copy(alpha = 0.54f)
    }
    val baseFill = veilColor ?: defaultFill
    val outerShadowColor = if (isDark) Color.Black.copy(alpha = 0.34f) else Color(0xFF0F0F14).copy(alpha = 0.11f)

    return this
        .shadow(
            elevation = when (variant) {
                LiquidGlassVariant.PRISM -> if (isDark) 10.dp else 6.dp
                LiquidGlassVariant.HYDRO -> if (isDark) 7.dp else 4.dp
                LiquidGlassVariant.VELVET -> if (isDark) 12.dp else 7.dp
            },
            shape = shape,
            ambientColor = outerShadowColor,
            spotColor = outerShadowColor
        )
        .clip(shape)
        .background(baseFill, shape)
        .drawWithContent {
            val w = size.width
            val h = size.height
            val maxR = minOf(w, h) * 0.5f
            val rPx = cornerRadius.toPx().coerceAtMost(maxR)
            val cr = CornerRadius(rPx, rPx)

            // Interior optical depth veil (clear refraction sheen, zero milky wash)
            when (variant) {
                LiquidGlassVariant.PRISM -> {
                    // Subtle top specular hairline from CSS: inset 0 1px 0 rgba(255,255,255,0.28)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.10f else 0.38f),
                                Color.Transparent,
                                Color.Black.copy(alpha = if (isDark) 0.16f else 0.03f)
                            ),
                            startY = 0f,
                            endY = h
                        ),
                        cornerRadius = cr
                    )
                }
                LiquidGlassVariant.HYDRO -> {
                    // Curved droplet interior sheen + bottom caustic bounce
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.22f else 0.58f),
                                Color.White.copy(alpha = if (isDark) 0.04f else 0.08f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = h * 0.54f
                        ),
                        topLeft = Offset(1f, 1f),
                        size = Size((w - 2f).coerceAtLeast(1f), (h * 0.54f).coerceAtLeast(1f)),
                        cornerRadius = cr
                    )
                    // Counter-light caustic arc at bottom-right lip (matches FRAG_SRC causticArc)
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.14f else 0.34f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.72f, h * 0.94f),
                            radius = maxOf(w, h) * 0.58f
                        ),
                        cornerRadius = cr
                    )
                }
                LiquidGlassVariant.VELVET -> {
                    // Diagonal crystal chamfer glint sweep (matches FRAG_SRC glintSweep)
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.White.copy(alpha = if (isDark) 0.18f else 0.42f),
                                Color.Transparent
                            ),
                            start = Offset(w * 0.05f, 0f),
                            end = Offset(w * 0.85f, h)
                        ),
                        cornerRadius = cr
                    )
                    // Inner chamfer ridge line
                    val insetPx = 3.dp.toPx().coerceAtMost(maxR * 0.35f)
                    if (w > insetPx * 2.5f && h > insetPx * 2.5f) {
                        val innerR = (rPx - insetPx).coerceAtLeast(2f)
                        drawRoundRect(
                            color = Color.White.copy(alpha = if (isDark) 0.14f else 0.34f),
                            topLeft = Offset(insetPx, insetPx),
                            size = Size(w - insetPx * 2f, h - insetPx * 2f),
                            cornerRadius = CornerRadius(innerR, innerR),
                            style = Stroke(width = 0.8.dp.toPx())
                        )
                    }
                }
            }

            drawContent()

            // Light-mode subtle bevel wall edge shade (FRAG_SRC edgeShade)
            if (!isDark) {
                drawRoundRect(
                    color = Color(0xFF0E0E12).copy(alpha = 0.055f),
                    cornerRadius = cr,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            // Inner curved meniscus ring for Hydro droplets (FRAG_SRC innerMeniscus)
            if (variant == LiquidGlassVariant.HYDRO) {
                val insetPx = 2.2.dp.toPx().coerceAtMost(maxR * 0.25f)
                if (w > insetPx * 2.5f && h > insetPx * 2.5f) {
                    val innerR = (rPx - insetPx).coerceAtLeast(2f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.26f else 0.62f),
                                Color.Transparent,
                                Color.White.copy(alpha = if (isDark) 0.14f else 0.28f)
                            )
                        ),
                        topLeft = Offset(insetPx, insetPx),
                        size = Size(w - insetPx * 2f, h - insetPx * 2f),
                        cornerRadius = CornerRadius(innerR, innerR),
                        style = Stroke(width = 0.9.dp.toPx())
                    )
                }
            }

            // Subtle chromatic RGB dispersion edge hairline (matches FRAG_SRC dispersion)
            if (variant == LiquidGlassVariant.HYDRO || variant == LiquidGlassVariant.VELVET) {
                val dispAlpha = if (isDark) 0.16f else 0.10f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFFFB0C0).copy(alpha = dispAlpha),
                            Color.Transparent,
                            Color(0xFFB0D4FF).copy(alpha = dispAlpha)
                        ),
                        start = Offset(0f, 0f),
                        end = Offset(w, h)
                    ),
                    cornerRadius = cr,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }

            // Crisp top-biased specular hairline rim (exact CSS border: 1px solid rgba(255,255,255,0.14) + inset top 0.28)
            val rimStroke = if (borderAccent != null) 1.35.dp.toPx() else 1.dp.toPx()
            val topAlpha = when (variant) {
                LiquidGlassVariant.PRISM -> if (isDark) 0.28f else 0.85f
                LiquidGlassVariant.HYDRO -> if (isDark) 0.56f else 0.92f
                LiquidGlassVariant.VELVET -> if (isDark) 0.44f else 0.84f
            }
            val sideAlpha = when (variant) {
                LiquidGlassVariant.PRISM -> if (isDark) 0.14f else 0.12f
                LiquidGlassVariant.HYDRO -> if (isDark) 0.24f else 0.24f
                LiquidGlassVariant.VELVET -> if (isDark) 0.20f else 0.20f
            }
            val rimColorMid = borderAccent?.copy(alpha = 0.72f)
                ?: (if (isDark) Color.White else Color(0xFF0F0F14)).copy(alpha = sideAlpha)

            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = topAlpha),
                        rimColorMid,
                        (if (isDark) Color.White else Color(0xFF0E0E12)).copy(alpha = sideAlpha * 0.85f)
                    ),
                    start = Offset(w * 0.18f, 0f),
                    end = Offset(w * 0.82f, h)
                ),
                cornerRadius = cr,
                style = Stroke(width = rimStroke)
            )
        }
}

/**
 * Exact 1:1 port of index.html `drawLiveScrollFeed` / `drawLightScrollFeed` + `drawSwissOptics`.
 * Dark: deep obsidian #030305, burgundy radial glow rgba(158,27,59,0.24), crisp 56dp hairline grid,
 * subtle editorial bands & glossy burgundy/white refraction orbs.
 * Light: Daylight Pearl #F3F3F7, soft burgundy radial glow, crisp hairline grid & pearl orbs.
 */
@Composable
fun LiquidGlassAmbientBackdrop(
    isDark: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "liquidBgDrift")
    val driftPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "driftPhase"
    )

    val bgBase = if (isDark) LiquidObsidianFeedBg else LiquidPearlFeedBg
    val gridColor = if (isDark) Color.White.copy(alpha = 0.055f) else Color(0xFF0E0E12).copy(alpha = 0.065f)
    val bandFillEven = if (isDark) Color.White.copy(alpha = 0.028f) else Color.White.copy(alpha = 0.68f)
    val bandFillOdd = if (isDark) LiquidBurgundy.copy(alpha = 0.065f) else LiquidBurgundy.copy(alpha = 0.055f)
    val bandStroke = if (isDark) Color.White.copy(alpha = 0.08f) else Color(0xFF0E0E12).copy(alpha = 0.09f)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(bgBase)
    ) {
        val w = size.width
        val h = size.height

        // Burgundy radial pool matching drawLiveScrollFeed / drawSwissOptics
        val poolCenter = Offset(
            x = w * 0.54f + sin(driftPhase) * w * 0.08f,
            y = h * 0.24f + cos(driftPhase * 0.8f) * h * 0.05f
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    LiquidBurgundy.copy(alpha = if (isDark) 0.28f else 0.14f),
                    Color.Transparent
                ),
                center = poolCenter,
                radius = maxOf(w, h) * 0.56f
            )
        )

        val secondaryPool = Offset(
            x = w * 0.20f + cos(driftPhase * 0.6f) * w * 0.06f,
            y = h * 0.72f + sin(driftPhase * 0.9f) * h * 0.04f
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = if (isDark) 0.14f else 0.08f),
                    Color.Transparent
                ),
                center = secondaryPool,
                radius = minOf(w, h) * 0.46f
            )
        )

        // Exact 56dp architectural hairline grid
        val stepPx = 56.dp.toPx()
        val xOffset = (w * 0.5f) % stepPx
        var x = xOffset
        while (x < w) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
            x += stepPx
        }
        var y = 0f
        while (y < h) {
            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
            y += stepPx
        }

        // Subtle editorial bands + glossy optical spheres (gives clear glass rich edges to sit over)
        val bandMargin = 20.dp.toPx()
        val bandW = (w - bandMargin * 2f).coerceAtLeast(120f)
        val bandH = 148.dp.toPx()
        val gap = 22.dp.toPx()
        val orbColors = if (isDark) {
            listOf(LiquidBurgundy, Color.White, accentColor, Color(0xFFE4E4EA))
        } else {
            listOf(LiquidBurgundy, Color(0xFF111116), accentColor, Color(0xFF33333D))
        }

        var rowIdx = 0
        var topY = 48.dp.toPx()
        while (topY < h + bandH) {
            val cr = CornerRadius(20.dp.toPx())
            drawRoundRect(
                color = if (rowIdx % 2 == 0) bandFillEven else bandFillOdd,
                topLeft = Offset(bandMargin, topY),
                size = Size(bandW, bandH),
                cornerRadius = cr
            )
            drawRoundRect(
                color = bandStroke,
                topLeft = Offset(bandMargin, topY),
                size = Size(bandW, bandH),
                cornerRadius = cr,
                style = Stroke(width = 1f)
            )
            // Glossy sphere matching orbGrad in index.html drawLiveScrollFeed
            val orbR = 38.dp.toPx()
            val driftY = sin(driftPhase + rowIdx * 1.4f) * 8.dp.toPx()
            val orbCx = bandMargin + bandW - orbR - 22.dp.toPx()
            val orbCy = topY + bandH * 0.5f + driftY
            val orbAccent = orbColors[rowIdx % orbColors.size]
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.90f else 0.95f),
                        orbAccent.copy(alpha = if (isDark) 0.80f else 0.72f),
                        orbAccent.copy(alpha = 0.08f)
                    ),
                    center = Offset(orbCx - orbR * 0.28f, orbCy - orbR * 0.28f),
                    radius = orbR
                ),
                radius = orbR,
                center = Offset(orbCx, orbCy)
            )
            topY += bandH + gap
            rowIdx++
        }
    }
}

/**
 * Exact 1:1 port of `.lg-btn` from index.html.
 * 52dp pill (or custom height), clear optical glass (PRISM / HYDRO / VELVET),
 * crisp horizontal icon + label row, touch ripple & spring press feedback.
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    variant: LiquidGlassVariant = LiquidGlassVariant.HYDRO,
    height: Dp = 52.dp,
    tint: Color? = null,
    accentFill: Color? = null,
    enabled: Boolean = true
) {
    val style = LocalNoteCraftStyle.current
    val haptic = LocalHapticFeedback.current
    val ink = tint ?: if (style.isDark) Color.White else Color(0xFF0E0E12)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = tween(110),
        label = "lgBtnScale"
    )
    var rippleCenter by remember { mutableStateOf(Offset.Unspecified) }
    val rippleProgress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(height)
            .widthIn(min = 120.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .liquidGlassSurface(
                style = style,
                shape = CircleShape,
                variant = variant,
                cornerRadius = height / 2,
                veilColor = accentFill
            )
            .drawWithContent {
                drawContent()
                val rp = rippleProgress.value
                if (rp > 0.001f && rp < 1f && rippleCenter != Offset.Unspecified) {
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - rp) * 0.24f),
                        radius = maxOf(size.width, size.height) * rp * 0.85f,
                        center = rippleCenter
                    )
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        rippleCenter = offset
                        scope.launch {
                            rippleProgress.snapTo(0f)
                            rippleProgress.animateTo(1f, tween(340))
                        }
                        tryAwaitRelease()
                    }
                )
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 22.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = text,
                color = ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Exact 1:1 port of `.lg-orb-btn` from index.html.
 * Neutral clear curved optical glass circle (`44dp` visual default, `48dp` min touch target)
 * with interactive press ripple and spring scale.
 */
@Composable
fun LiquidGlassOrbButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    variant: LiquidGlassVariant = LiquidGlassVariant.HYDRO,
    tint: Color? = null,
    accentFill: Color? = null,
    badgeCount: Int = 0,
    enabled: Boolean = true
) {
    val style = LocalNoteCraftStyle.current
    val haptic = LocalHapticFeedback.current
    val resolvedTint = tint ?: if (style.isDark) Color.White else Color(0xFF0E0E12)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = tween(100),
        label = "orbScale"
    )
    val rippleProgress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val iconSize = (size * 0.44f).coerceIn(18.dp, 30.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .liquidGlassSurface(
                style = style,
                shape = CircleShape,
                variant = variant,
                cornerRadius = size / 2,
                veilColor = accentFill
            )
            .drawWithContent {
                drawContent()
                val rp = rippleProgress.value
                if (rp > 0.001f && rp < 1f) {
                    drawCircle(
                        color = Color.White.copy(alpha = (1f - rp) * 0.28f),
                        radius = this.size.maxDimension * 0.65f * rp,
                        center = Offset(this.size.width / 2f, this.size.height / 2f)
                    )
                }
            }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                scope.launch {
                    rippleProgress.snapTo(0f)
                    rippleProgress.animateTo(1f, tween(300))
                }
                onClick()
            }
    ) {
        if (badgeCount > 0) {
            BadgedBox(
                badge = {
                    Badge(containerColor = style.accentColor, contentColor = Color.White) {
                        Text(if (badgeCount > 99) "99+" else badgeCount.toString())
                    }
                }
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = resolvedTint,
                    modifier = Modifier.size(iconSize)
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/** Exact 1:1 port of `.lg-cluster` (50dp height, 25dp radius, 4dp padding, neutral PRISM glass). */
@Composable
fun LiquidGlassCluster(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val style = LocalNoteCraftStyle.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .height(50.dp)
            .liquidGlassSurface(
                style = style,
                shape = RoundedCornerShape(25.dp),
                variant = LiquidGlassVariant.PRISM,
                cornerRadius = 25.dp
            )
            .padding(4.dp),
        content = content
    )
}

/** Exact 1:1 port of `.app-bar-pill` search field (44dp–48dp pill, borderless glass input). */
@Composable
fun LiquidGlassSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null
) {
    val style = LocalNoteCraftStyle.current
    val ink = if (style.isDark) Color.White else Color(0xFF0E0E12)
    val dim = style.subtleText

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .height(48.dp)
            .liquidGlassSurface(
                style = style,
                shape = RoundedCornerShape(24.dp),
                variant = LiquidGlassVariant.PRISM,
                cornerRadius = 24.dp
            )
            .padding(start = 14.dp, end = if (value.isNotEmpty()) 2.dp else 14.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = dim,
            modifier = Modifier.size(18.dp)
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = dim,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                cursorBrush = SolidColor(style.accentColor),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            IconButton(
                onClick = {
                    if (onClear != null) onClear() else onValueChange("")
                }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Clear,
                    contentDescription = "Clear",
                    tint = dim,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private class BubbleClipShape(
    private val leftPx: Float,
    private val widthPx: Float,
    private val heightPx: Float,
    private val topOffsetPx: Float
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = (heightPx * 0.5f).coerceAtLeast(0f)
        return Outline.Rounded(
            RoundRect(
                rect = Rect(
                    left = leftPx,
                    top = topOffsetPx,
                    right = leftPx + widthPx,
                    bottom = topOffsetPx + heightPx
                ),
                cornerRadius = CornerRadius(r, r)
            )
        )
    }
}

/**
 * Exact 1:1 port of `.lg-dock` + `SpringBubbleController` from index.html:
 * - Height 64dp, padding 5dp, neutral clear PRISM glass container.
 * - Real damped spring physics (k = 340, c = 26) with velocity stretch/squash:
 *   stretchX = 1 + clamp(|vx| * 0.00038, 0, 0.28), stretchY = 1 / sqrt(stretchX).
 * - Neutral clear HYDRO sliding droplet bubble (no opaque crimson fill!).
 * - Dual-layer masked magnification lens: icons/labels inside the bubble are magnified
 *   1.115x and rendered at full crisp ink (#FFFFFF dark / #0E0E12 light), while base icons
 *   outside are dimmed (0.64 dark / 0.56 light).
 * - Detached 56dp clear HYDRO action orb (.dock-aux-orb).
 */
@Composable
fun LiquidGlassDock(
    tabs: List<LiquidDockTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    auxIcon: ImageVector? = null,
    auxContentDescription: String? = null,
    onAuxClick: (() -> Unit)? = null
) {
    if (tabs.isEmpty()) return
    val style = LocalNoteCraftStyle.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val safeSelected = selectedIndex.coerceIn(0, tabs.lastIndex)

    val inkBright = if (style.isDark) Color.White else Color(0xFF0E0E12)
    val inkDim = if (style.isDark) Color.White.copy(alpha = 0.64f) else Color(0xFF0E0E12).copy(alpha = 0.56f)

    // Spring state matching index.html DEFAULT_STATE: stiffness = 340, damping = 26
    var posX by remember { mutableFloatStateOf(safeSelected.toFloat()) }
    var velX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragTarget by remember { mutableFloatStateOf(safeSelected.toFloat()) }
    var stretchX by remember { mutableFloatStateOf(1f) }
    var stretchY by remember { mutableFloatStateOf(1f) }

    val targetSlot = if (isDragging) dragTarget else safeSelected.toFloat()

    // Physics integration loop matching SpringBubbleController.step(dt)
    LaunchedEffect(targetSlot, isDragging) {
        var lastNs = 0L
        while (true) {
            val done = withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = ns
                val k = if (isDragging) 340f * 1.45f else 340f
                val c = 26f
                val ax = (targetSlot - posX) * k - velX * c
                velX += ax * dt
                posX += velX * dt

                val speedPxApprox = abs(velX) * 78f
                val stretchGain = (speedPxApprox * 0.00038f).coerceIn(0f, 0.28f)
                val sx = 1f + stretchGain
                val sy = 1f / sqrt(sx)
                stretchX = sx
                stretchY = sy

                val settled = !isDragging && abs(targetSlot - posX) < 0.0015f && abs(velX) < 0.006f
                if (settled) {
                    posX = targetSlot
                    velX = 0f
                    stretchX = 1f
                    stretchY = 1f
                }
                settled
            }
            if (done) break
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .height(64.dp)
                .liquidGlassSurface(
                    style = style,
                    shape = RoundedCornerShape(32.dp),
                    variant = LiquidGlassVariant.PRISM,
                    cornerRadius = 32.dp,
                    veilColor = style.glassSurface
                )
                .padding(5.dp)
                .pointerInput(tabs.size) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val slotW = (size.width / tabs.size.toFloat()).coerceAtLeast(1f)
                            dragTarget = ((offset.x / slotW) - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val slotW = (size.width / tabs.size.toFloat()).coerceAtLeast(1f)
                            val next = ((change.position.x / slotW) - 0.5f).coerceIn(0f, tabs.lastIndex.toFloat())
                            dragTarget = next
                        },
                        onDragEnd = {
                            val target = dragTarget.roundToInt().coerceIn(0, tabs.lastIndex)
                            isDragging = false
                            if (target != safeSelected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(target)
                            }
                        },
                        onDragCancel = { isDragging = false }
                    )
                }
        ) {
            val innerW = maxWidth
            val innerH = maxHeight
            val slotW = innerW / tabs.size
            val slotWPx = with(density) { slotW.toPx() }
            val innerHPx = with(density) { innerH.toPx() }

            val bubbleW = slotWPx * stretchX
            val bubbleH = innerHPx * stretchY
            val rawCenterX = (posX + 0.5f) * slotWPx
            val bubbleLeftPx = (rawCenterX - bubbleW * 0.5f).coerceIn(0f, (slotWPx * tabs.size - bubbleW).coerceAtLeast(0f))
            val bubbleTopPx = (innerHPx - bubbleH) * 0.5f
            val bubbleWDp = with(density) { bubbleW.toDp() }
            val bubbleHDp = with(density) { bubbleH.toDp() }

            // Layer 1: Base dimmed tab row (matches .dock-tabs-base)
            Row(modifier = Modifier.fillMaxSize()) {
                tabs.forEachIndexed { idx, tab ->
                    val selected = idx == safeSelected
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab
                            ) {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            }
                            .testTag("nav_${tab.route}")
                    ) {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tab.label,
                            tint = inkDim,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            color = inkDim,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Layer 2: Neutral clear HYDRO sliding droplet bubble (matches .dock-bubble-surface)
            Box(
                modifier = Modifier
                    .offset { IntOffset(bubbleLeftPx.roundToInt(), bubbleTopPx.roundToInt()) }
                    .width(bubbleWDp)
                    .height(bubbleHDp)
                    .liquidGlassSurface(
                        style = style,
                        shape = CircleShape,
                        variant = LiquidGlassVariant.HYDRO,
                        cornerRadius = bubbleHDp / 2,
                        veilColor = if (style.isDark) {
                            Color.White.copy(alpha = 0.08f)
                        } else {
                            Color.White.copy(alpha = 0.56f)
                        }
                    )
            )

            // Layer 3: Optical magnification lens layer clipped strictly inside the bubble
            // (matches .lg-bubble-lens + .lg-bubble-lens-track with zoom = 1 + (1.24 - 1) * 0.48 = 1.115x)
            val lensScale = 1.115f
            val clipShape = BubbleClipShape(
                leftPx = bubbleLeftPx,
                widthPx = bubbleW,
                heightPx = bubbleH,
                topOffsetPx = bubbleTopPx
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(clipShape)
                    .clipToBounds()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // Scale around the moving bubble center so text magnifies inside the droplet
                            val originX = if (slotWPx * tabs.size > 0f) rawCenterX / (slotWPx * tabs.size) else 0.5f
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(originX.coerceIn(0f, 1f), 0.5f)
                            scaleX = lensScale
                            scaleY = lensScale
                        }
                ) {
                    tabs.forEachIndexed { idx, tab ->
                        val selected = idx == safeSelected
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = null,
                                tint = inkBright,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = tab.label,
                                color = inkBright,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Detached 56dp clear HYDRO glass orb (matches .dock-aux-orb)
        if (auxIcon != null && onAuxClick != null) {
            LiquidGlassOrbButton(
                onClick = onAuxClick,
                icon = auxIcon,
                contentDescription = auxContentDescription ?: "Action",
                size = 56.dp,
                variant = LiquidGlassVariant.HYDRO,
                tint = inkBright,
                modifier = Modifier.testTag("liquid_dock_aux_button")
            )
        }
    }
}

/**
 * Exact 1:1 port of `.lg-toggle-box` from index.html:
 * - Outer pill: 82dp x 44dp neutral clear PRISM glass shell.
 * - Inner active glow: inset 3dp, accentColor at 0.24 alpha when ON.
 * - Indicator: 9dp dot on LEFT when ON (glowing accent), moving to RIGHT when OFF (0.28 alpha).
 * - Knob: 38dp x 36dp TRANSLUCENT CLEAR HYDRO GLASS pill droplet (travel = 36dp, 220ms elastic ease).
 */
@Composable
fun LiquidGlassToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val style = LocalNoteCraftStyle.current
    val haptic = LocalHapticFeedback.current
    val toggleW = 82.dp
    val toggleH = 44.dp
    val knobW = 38.dp
    val knobH = 36.dp
    val knobStart = 4.dp
    val knobTravel = 36.dp

    val knobOffset by animateDpAsState(
        targetValue = if (checked) knobStart + knobTravel else knobStart,
        animationSpec = tween(durationMillis = 220, easing = HtmlToggleEasing),
        label = "lgToggleKnobOffset"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (checked) 0.24f else 0f,
        animationSpec = tween(durationMillis = 200),
        label = "lgToggleGlowAlpha"
    )
    val dotColor by animateColorAsState(
        targetValue = if (checked) style.accentColor else (if (style.isDark) Color.White.copy(alpha = 0.28f) else Color(0xFF0E0E12).copy(alpha = 0.26f)),
        animationSpec = tween(durationMillis = 180),
        label = "lgToggleDotColor"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Switch
                stateDescription = if (checked) "On" else "Off"
            }
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(!checked)
            }
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .width(toggleW)
                .height(toggleH)
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                .liquidGlassSurface(
                    style = style,
                    shape = CircleShape,
                    variant = LiquidGlassVariant.PRISM,
                    cornerRadius = toggleH / 2
                )
        ) {
            // Inner active glow (matches .lg-toggle-glow)
            if (glowAlpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(style.accentColor.copy(alpha = glowAlpha))
                )
            }

            // Indicator dot (left when ON, right when OFF — matches .lg-toggle-ind + .lg-toggle-dot)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = if (checked) Arrangement.Start else Arrangement.End
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .drawWithContent {
                            if (checked) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            style.accentColor.copy(alpha = 0.72f),
                                            Color.Transparent
                                        ),
                                        radius = size.maxDimension * 1.45f
                                    ),
                                    radius = size.maxDimension * 1.45f
                                )
                            }
                            drawContent()
                        }
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }

            // Translucent clear HYDRO pill droplet knob (matches .lg-toggle-knob)
            Box(
                modifier = Modifier
                    .offset(x = knobOffset)
                    .width(knobW)
                    .height(knobH)
                    .liquidGlassSurface(
                        style = style,
                        shape = CircleShape,
                        variant = LiquidGlassVariant.HYDRO,
                        cornerRadius = knobH / 2,
                        veilColor = if (style.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.42f),
                        borderAccent = if (style.isDark) Color.White.copy(alpha = 0.58f) else Color(0xFF0E0E12).copy(alpha = 0.28f)
                    )
            )
        }
    }
}

/**
 * Exact 1:1 port of `.lg-slider-box` from index.html:
 * - Outer 48dp PRISM glass pill container (paddingHorizontal = 16dp, gap = 12dp).
 * - Track: 8dp height, rgba(255,255,255,0.24) bg + 1dp rgba(255,255,255,0.16) border.
 * - Active fill: accentColor with glowing aura ending cleanly at thumb center.
 * - Thumb: 36dp x 24dp TRANSLUCENT CLEAR HYDRO GLASS bubble (see-through meniscus rim!).
 * - Right-aligned monospace percentage readout when [showValue] is true.
 */
@Composable
fun LiquidGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    showValue: Boolean = true,
    valueFormatter: ((Float) -> String)? = null
) {
    val style = LocalNoteCraftStyle.current
    var isDragging by remember { mutableStateOf(false) }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val thumbW = 36.dp
    val thumbH = 24.dp
    val trackH = 8.dp
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.08f else 1f,
        animationSpec = tween(120),
        label = "sliderThumbScale"
    )

    val trackBg = if (style.isDark) Color.White.copy(alpha = 0.24f) else Color(0xFF0E0E12).copy(alpha = 0.18f)
    val trackBorder = if (style.isDark) Color.White.copy(alpha = 0.16f) else Color(0xFF0E0E12).copy(alpha = 0.12f)
    val ink = if (style.isDark) Color.White else Color(0xFF0E0E12)
    val displayText = valueFormatter?.invoke(value) ?: "${(fraction * 100f).roundToInt()}%"

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .height(48.dp)
            .minimumInteractiveComponentSize()
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .liquidGlassSurface(
                style = style,
                shape = RoundedCornerShape(24.dp),
                variant = LiquidGlassVariant.PRISM,
                cornerRadius = 24.dp
            )
            .padding(horizontal = 16.dp)
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(enabled, valueRange) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val thumbPx = thumbW.toPx()
                        val usable = (size.width - thumbPx).coerceAtLeast(1f)
                        val frac = ((offset.x - thumbPx * 0.5f) / usable).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + frac * span)
                    }
                }
                .pointerInput(enabled, valueRange) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            val thumbPx = thumbW.toPx()
                            val usable = (size.width - thumbPx).coerceAtLeast(1f)
                            val frac = ((offset.x - thumbPx * 0.5f) / usable).coerceIn(0f, 1f)
                            onValueChange(valueRange.start + frac * span)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val thumbPx = thumbW.toPx()
                            val usable = (size.width - thumbPx).coerceAtLeast(1f)
                            val frac = ((change.position.x - thumbPx * 0.5f) / usable).coerceIn(0f, 1f)
                            onValueChange(valueRange.start + frac * span)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false }
                    )
                }
                .semantics { contentDescription = "Slider" }
        ) {
            val usableW = (maxWidth - thumbW).coerceAtLeast(0.dp)
            val thumbCenterOffset = thumbW * 0.5f + usableW * fraction
            val thumbLeftOffset = usableW * fraction

            // Track background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackH)
                    .clip(CircleShape)
                    .background(trackBg)
                    .border(1.dp, trackBorder, CircleShape)
            )

            // Active accent fill extending cleanly to thumb center with soft glow
            Box(
                modifier = Modifier
                    .width(thumbCenterOffset)
                    .height(trackH)
                    .shadow(
                        elevation = 6.dp,
                        shape = CircleShape,
                        ambientColor = style.accentColor.copy(alpha = 0.55f),
                        spotColor = style.accentColor.copy(alpha = 0.55f)
                    )
                    .clip(CircleShape)
                    .background(style.accentColor)
            )

            // Translucent clear HYDRO glass droplet thumb (36dp x 24dp — matches .lg-slider-thumb!)
            Box(
                modifier = Modifier
                    .offset(x = thumbLeftOffset)
                    .width(thumbW)
                    .height(thumbH)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .liquidGlassSurface(
                        style = style,
                        shape = CircleShape,
                        variant = LiquidGlassVariant.HYDRO,
                        cornerRadius = thumbH / 2,
                        veilColor = if (style.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.36f),
                        borderAccent = if (style.isDark) Color.White.copy(alpha = 0.58f) else Color(0xFF0E0E12).copy(alpha = 0.28f)
                    )
            )
        }

        if (showValue) {
            Text(
                text = displayText,
                color = ink,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 34.dp)
            )
        }
    }
}
