package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.AccentPalette
import com.example.data.ThemeMode
import com.example.data.ThemeStyle
import com.example.data.UserSettings

@Immutable
data class NoteCraftVisualStyle(
    val themeStyle: ThemeStyle,
    val isDark: Boolean,
    val isFrostGlass: Boolean,
    val isExpressive: Boolean,
    val isLiquidGlass: Boolean = false,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val accentColor: Color,
    val accentSoft: Color,
    val backdropScrim: Color,
    val subtleText: Color
)

val LocalNoteCraftStyle = staticCompositionLocalOf {
    NoteCraftVisualStyle(
        themeStyle = ThemeStyle.FROST_GLASS,
        isDark = true,
        isFrostGlass = true,
        isExpressive = false,
        isLiquidGlass = false,
        glassSurface = Color(0x99111920),
        glassSurfaceStrong = Color(0xCC111920),
        glassBorderTop = Color.White.copy(alpha = 0.24f),
        glassBorderBottom = Color.White.copy(alpha = 0.24f),
        accentColor = Color(0xFF10B981),
        accentSoft = Color(0xFF10B981).copy(alpha = 0.20f),
        backdropScrim = Color.Black.copy(alpha = 0.42f),
        subtleText = Color(0xFFB5C4C0)
    )
}

private val NoteCraftShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

private val ExpressiveShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

private val LiquidGlassShapes = Shapes(
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun NoteCraftTheme(
    settings: UserSettings,
    content: @Composable () -> Unit
) {
    val isDark = settings.themeMode == ThemeMode.DARK
    val isLiquid = settings.themeStyle == ThemeStyle.LIQUID_GLASS
    val isFrost = settings.themeStyle == ThemeStyle.FROST_GLASS || isLiquid
    val isExpressive = settings.themeStyle == ThemeStyle.MATERIAL3_EXPRESSIVE
    val accent = Color(settings.accent.primaryHex)
    val accentSecondary = Color(settings.accent.secondaryHex)

    val expressiveTintDark = lerpColor(Color(0xFF101318), accent, 0.08f)
    val expressiveSurfaceDark = lerpColor(Color(0xFF171C22), accent, 0.11f)
    val expressiveContainerDark = lerpColor(Color(0xFF212830), accent, 0.15f)
    val expressiveTintLight = lerpColor(Color(0xFFF6F7FB), accent, 0.055f)
    val expressiveSurfaceLight = lerpColor(Color(0xFFFFFFFF), accent, 0.02f)
    val expressiveContainerLight = lerpColor(Color(0xFFECEFF4), accent, 0.10f)

    val colorScheme = if (isDark) {
        when {
            isLiquid -> darkColorScheme(
                primary = accent,
                onPrimary = Color.White,
                primaryContainer = accent.copy(alpha = 0.24f),
                onPrimaryContainer = accentSecondary,
                secondary = accentSecondary,
                onSecondary = LiquidObsidianRoot,
                secondaryContainer = LiquidObsidianElevated,
                onSecondaryContainer = LiquidObsidianInk,
                tertiary = LiquidCrimsonGlow,
                background = LiquidObsidianRoot,
                onBackground = LiquidObsidianInk,
                surface = LiquidObsidianChrome,
                onSurface = LiquidObsidianInk,
                surfaceVariant = LiquidObsidianElevated,
                onSurfaceVariant = LiquidObsidianInkSecondary,
                outline = Color.White.copy(alpha = 0.18f),
                outlineVariant = Color.White.copy(alpha = 0.08f)
            )
            isExpressive -> darkColorScheme(
                primary = lerpColor(accent, Color.White, 0.16f),
                onPrimary = Color(0xFF041610),
                primaryContainer = accent.copy(alpha = 0.28f),
                onPrimaryContainer = lerpColor(accentSecondary, Color.White, 0.35f),
                secondary = lerpColor(accentSecondary, Color.White, 0.12f),
                onSecondary = Color(0xFF081A14),
                secondaryContainer = expressiveContainerDark,
                onSecondaryContainer = Color(0xFFE7EEF2),
                tertiary = Color(0xFFD0BCFF),
                background = expressiveTintDark,
                onBackground = Color(0xFFEFF3F6),
                surface = expressiveSurfaceDark,
                onSurface = Color(0xFFEFF3F6),
                surfaceVariant = expressiveContainerDark,
                onSurfaceVariant = Color(0xFFB6C2CA),
                outline = lerpColor(Color(0xFF435059), accent, 0.18f),
                outlineVariant = Color(0xFF2B343C)
            )
            else -> darkColorScheme(
                primary = accent,
                onPrimary = Color(0xFF04140E),
                primaryContainer = accent.copy(alpha = 0.22f),
                onPrimaryContainer = accentSecondary,
                secondary = accentSecondary,
                onSecondary = Color(0xFF061611),
                secondaryContainer = Color(0xFF1F2A30),
                onSecondaryContainer = Color(0xFFE1ECEA),
                background = if (isFrost) Color(0xFF0B1115) else Color(0xFF0E1418),
                onBackground = Color(0xFFF1F6F5),
                surface = if (isFrost) Color(0xFF10181F) else Color(0xFF141C21),
                onSurface = Color(0xFFF1F6F5),
                surfaceVariant = Color(0xFF1D2830),
                onSurfaceVariant = Color(0xFFAAB9B5),
                outline = Color(0xFF33444D),
                outlineVariant = Color(0xFF233038)
            )
        }
    } else {
        when {
            isLiquid -> {
                val strongAccent = darkenForLight(settings.accent)
                lightColorScheme(
                    primary = strongAccent,
                    onPrimary = Color.White,
                    primaryContainer = accent.copy(alpha = 0.18f),
                    onPrimaryContainer = strongAccent,
                    secondary = accent,
                    onSecondary = Color.White,
                    secondaryContainer = LiquidPearlVariant,
                    onSecondaryContainer = LiquidPearlInk,
                    tertiary = LiquidBurgundy,
                    background = LiquidPearlRoot,
                    onBackground = LiquidPearlInk,
                    surface = LiquidPearlChrome,
                    onSurface = LiquidPearlInk,
                    surfaceVariant = LiquidPearlVariant,
                    onSurfaceVariant = LiquidPearlInkSecondary,
                    outline = Color(0xFF0E0E12).copy(alpha = 0.14f),
                    outlineVariant = Color(0xFF0E0E12).copy(alpha = 0.08f)
                )
            }
            isExpressive -> {
                val strongAccent = darkenForLight(settings.accent)
                lightColorScheme(
                    primary = strongAccent,
                    onPrimary = Color.White,
                    primaryContainer = accent.copy(alpha = 0.22f),
                    onPrimaryContainer = lerpColor(strongAccent, Color.Black, 0.35f),
                    secondary = lerpColor(strongAccent, Color(0xFF3B82F6), 0.18f),
                    onSecondary = Color.White,
                    secondaryContainer = expressiveContainerLight,
                    onSecondaryContainer = Color(0xFF13221F),
                    tertiary = Color(0xFF6750A4),
                    background = expressiveTintLight,
                    onBackground = Color(0xFF12161C),
                    surface = expressiveSurfaceLight,
                    onSurface = Color(0xFF12161C),
                    surfaceVariant = expressiveContainerLight,
                    onSurfaceVariant = Color(0xFF47545C),
                    outline = lerpColor(Color(0xFF9AA7B0), strongAccent, 0.22f),
                    outlineVariant = Color(0xFFD6DEE5)
                )
            }
            else -> lightColorScheme(
                primary = darkenForLight(settings.accent),
                onPrimary = Color.White,
                primaryContainer = accent.copy(alpha = 0.16f),
                onPrimaryContainer = darkenForLight(settings.accent),
                secondary = accent,
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFE6EEEC),
                onSecondaryContainer = Color(0xFF12231E),
                background = if (isFrost) Color(0xFFF4F7F6) else Color(0xFFF6F8F7),
                onBackground = Color(0xFF121C1A),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF121C1A),
                surfaceVariant = Color(0xFFE7EFED),
                onSurfaceVariant = Color(0xFF4B5E59),
                outline = Color(0xFFBACAC6),
                outlineVariant = Color(0xFFD7E2DF)
            )
        }
    }

    val visualStyle = when (settings.themeStyle) {
        ThemeStyle.LIQUID_GLASS -> {
            if (isDark) {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.LIQUID_GLASS,
                    isDark = true,
                    isFrostGlass = true,
                    isExpressive = false,
                    isLiquidGlass = true,
                    glassSurface = Color(0xFF18181E).copy(alpha = 0.56f),
                    glassSurfaceStrong = Color(0xFF18181E).copy(alpha = 0.68f),
                    glassBorderTop = Color.White.copy(alpha = 0.28f),
                    glassBorderBottom = Color.White.copy(alpha = 0.14f),
                    accentColor = accent,
                    accentSoft = accent.copy(alpha = 0.14f),
                    backdropScrim = Color.Black.copy(alpha = 0.58f),
                    subtleText = Color.White.copy(alpha = 0.64f)
                )
            } else {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.LIQUID_GLASS,
                    isDark = false,
                    isFrostGlass = true,
                    isExpressive = false,
                    isLiquidGlass = true,
                    glassSurface = Color.White.copy(alpha = 0.62f),
                    glassSurfaceStrong = Color.White.copy(alpha = 0.78f),
                    glassBorderTop = Color.White.copy(alpha = 0.85f),
                    glassBorderBottom = Color(0xFF0F0F14).copy(alpha = 0.10f),
                    accentColor = darkenForLight(settings.accent),
                    accentSoft = accent.copy(alpha = 0.14f),
                    backdropScrim = Color(0xFFF3F3F7).copy(alpha = 0.30f),
                    subtleText = Color(0xFF0E0E12).copy(alpha = 0.56f)
                )
            }
        }
        ThemeStyle.FROST_GLASS -> {
            if (isDark) {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.FROST_GLASS,
                    isDark = true,
                    isFrostGlass = true,
                    isExpressive = false,
                    glassSurface = Color(0x730E161C),
                    glassSurfaceStrong = Color(0xAD0D151B),
                    // Uniform frosted glass border so every card, dock, rail & badge matches cleanly
                    glassBorderTop = Color.White.copy(alpha = 0.24f),
                    glassBorderBottom = Color.White.copy(alpha = 0.24f),
                    accentColor = accent,
                    accentSoft = accent.copy(alpha = 0.24f),
                    backdropScrim = Color(0xFF060B0F).copy(alpha = 0.42f),
                    subtleText = Color(0xFFC8D7D4)
                )
            } else {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.FROST_GLASS,
                    isDark = false,
                    isFrostGlass = true,
                    isExpressive = false,
                    glassSurface = Color.White.copy(alpha = 0.62f),
                    glassSurfaceStrong = Color.White.copy(alpha = 0.80f),
                    glassBorderTop = Color.White.copy(alpha = 0.72f),
                    glassBorderBottom = Color.White.copy(alpha = 0.72f),
                    accentColor = darkenForLight(settings.accent),
                    accentSoft = accent.copy(alpha = 0.18f),
                    backdropScrim = Color.White.copy(alpha = 0.18f),
                    subtleText = Color(0xFF334743)
                )
            }
        }
        ThemeStyle.MATERIAL3_EXPRESSIVE -> {
            if (isDark) {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.MATERIAL3_EXPRESSIVE,
                    isDark = true,
                    isFrostGlass = false,
                    isExpressive = true,
                    glassSurface = expressiveSurfaceDark,
                    glassSurfaceStrong = expressiveContainerDark,
                    glassBorderTop = Color.White.copy(alpha = 0.16f),
                    glassBorderBottom = Color.White.copy(alpha = 0.08f),
                    accentColor = lerpColor(accent, Color.White, 0.16f),
                    accentSoft = accent.copy(alpha = 0.26f),
                    backdropScrim = Color.Transparent,
                    subtleText = Color(0xFFBAC6CE)
                )
            } else {
                val strong = darkenForLight(settings.accent)
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.MATERIAL3_EXPRESSIVE,
                    isDark = false,
                    isFrostGlass = false,
                    isExpressive = true,
                    glassSurface = expressiveSurfaceLight,
                    glassSurfaceStrong = expressiveContainerLight,
                    glassBorderTop = Color.White.copy(alpha = 0.65f),
                    glassBorderBottom = Color(0xFF12161C).copy(alpha = 0.08f),
                    accentColor = strong,
                    accentSoft = accent.copy(alpha = 0.20f),
                    backdropScrim = Color.Transparent,
                    subtleText = Color(0xFF47545C)
                )
            }
        }
        ThemeStyle.MATERIAL3 -> {
            if (isDark) {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.MATERIAL3,
                    isDark = true,
                    isFrostGlass = false,
                    isExpressive = false,
                    glassSurface = Color(0xFF172127),
                    glassSurfaceStrong = Color(0xFF1E2B33),
                    glassBorderTop = Color.White.copy(alpha = 0.08f),
                    glassBorderBottom = Color.White.copy(alpha = 0.08f),
                    accentColor = accent,
                    accentSoft = accent.copy(alpha = 0.18f),
                    backdropScrim = Color.Transparent,
                    subtleText = Color(0xFFA2B5B1)
                )
            } else {
                NoteCraftVisualStyle(
                    themeStyle = ThemeStyle.MATERIAL3,
                    isDark = false,
                    isFrostGlass = false,
                    isExpressive = false,
                    glassSurface = Color(0xFFFFFFFF),
                    glassSurfaceStrong = Color(0xFFEDF3F1),
                    glassBorderTop = Color(0xFF121C1A).copy(alpha = 0.08f),
                    glassBorderBottom = Color(0xFF121C1A).copy(alpha = 0.08f),
                    accentColor = darkenForLight(settings.accent),
                    accentSoft = accent.copy(alpha = 0.14f),
                    backdropScrim = Color.Transparent,
                    subtleText = Color(0xFF4F6460)
                )
            }
        }
    }

    CompositionLocalProvider(LocalNoteCraftStyle provides visualStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildNoteCraftTypography(settings.fontChoice, settings.customFontPath),
            shapes = when {
                isLiquid -> LiquidGlassShapes
                isExpressive -> ExpressiveShapes
                else -> NoteCraftShapes
            },
            content = content
        )
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = a.alpha + (b.alpha - a.alpha) * f
    )
}

private fun darkenForLight(accent: AccentPalette): Color = when (accent) {
    AccentPalette.EMERALD -> Color(0xFF047857)
    AccentPalette.AMETHYST -> Color(0xFF7E22CE)
    AccentPalette.DIAMOND -> Color(0xFF0284C7)
    AccentPalette.GOLD -> Color(0xFFB45309)
    AccentPalette.REDSTONE -> Color(0xFFBE123C)
    AccentPalette.LAPIS -> Color(0xFF1D4ED8)
    AccentPalette.CRIMSON -> LiquidBurgundy
}
