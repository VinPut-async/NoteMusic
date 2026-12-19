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
        glassSurface = Color(0x99111920),
        glassSurfaceStrong = Color(0xCC111920),
        glassBorderTop = Color.White.copy(alpha = 0.28f),
        glassBorderBottom = Color.White.copy(alpha = 0.06f),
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

@Composable
fun NoteCraftTheme(
    settings: UserSettings,
    content: @Composable () -> Unit
) {
    val isDark = settings.themeMode == ThemeMode.DARK
    val isFrost = settings.themeStyle == ThemeStyle.FROST_GLASS
    val accent = Color(settings.accent.primaryHex)
    val accentSecondary = Color(settings.accent.secondaryHex)

    val colorScheme = if (isDark) {
        darkColorScheme(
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
    } else {
        lightColorScheme(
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
            surface = if (isFrost) Color(0xFFFFFFFF) else Color(0xFFFFFFFF),
            onSurface = Color(0xFF121C1A),
            surfaceVariant = Color(0xFFE7EFED),
            onSurfaceVariant = Color(0xFF4B5E59),
            outline = Color(0xFFBACAC6),
            outlineVariant = Color(0xFFD7E2DF)
        )
    }

    val visualStyle = if (isFrost) {
        if (isDark) {
            NoteCraftVisualStyle(
                themeStyle = ThemeStyle.FROST_GLASS,
                isDark = true,
                isFrostGlass = true,
                glassSurface = Color(0x730E161C),
                glassSurfaceStrong = Color(0xAD0D151B),
                glassBorderTop = Color.White.copy(alpha = 0.30f),
                glassBorderBottom = Color.White.copy(alpha = 0.06f),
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
                glassSurface = Color.White.copy(alpha = 0.62f),
                glassSurfaceStrong = Color.White.copy(alpha = 0.80f),
                glassBorderTop = Color.White.copy(alpha = 0.90f),
                glassBorderBottom = Color.White.copy(alpha = 0.35f),
                accentColor = darkenForLight(settings.accent),
                accentSoft = accent.copy(alpha = 0.18f),
                backdropScrim = Color.White.copy(alpha = 0.18f),
                subtleText = Color(0xFF334743)
            )
        }
    } else {
        if (isDark) {
            NoteCraftVisualStyle(
                themeStyle = ThemeStyle.MATERIAL3,
                isDark = true,
                isFrostGlass = false,
                glassSurface = Color(0xFF172127),
                glassSurfaceStrong = Color(0xFF1E2B33),
                glassBorderTop = Color.White.copy(alpha = 0.06f),
                glassBorderBottom = Color.White.copy(alpha = 0.02f),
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
                glassSurface = Color(0xFFFFFFFF),
                glassSurfaceStrong = Color(0xFFEDF3F1),
                glassBorderTop = Color(0xFF121C1A).copy(alpha = 0.06f),
                glassBorderBottom = Color(0xFF121C1A).copy(alpha = 0.03f),
                accentColor = darkenForLight(settings.accent),
                accentSoft = accent.copy(alpha = 0.14f),
                backdropScrim = Color.Transparent,
                subtleText = Color(0xFF4F6460)
            )
        }
    }

    CompositionLocalProvider(LocalNoteCraftStyle provides visualStyle) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildNoteCraftTypography(settings.fontChoice),
            shapes = NoteCraftShapes,
            content = content
        )
    }
}

private fun darkenForLight(accent: AccentPalette): Color = when (accent) {
    AccentPalette.EMERALD -> Color(0xFF047857)
    AccentPalette.AMETHYST -> Color(0xFF7E22CE)
    AccentPalette.DIAMOND -> Color(0xFF0284C7)
    AccentPalette.GOLD -> Color(0xFFB45309)
    AccentPalette.REDSTONE -> Color(0xFFBE123C)
    AccentPalette.LAPIS -> Color(0xFF1D4ED8)
}
