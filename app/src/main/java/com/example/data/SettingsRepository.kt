package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.audio.SoundEngineMode
import com.example.audio.VisualizerStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "notecraft_settings")

enum class ThemeStyle(val label: String) {
    MATERIAL3("Material 3"),
    MATERIAL3_EXPRESSIVE("M3 Expressive"),
    FROST_GLASS("Frost Glass"),
    LIQUID_GLASS("Liquid Glass")
}

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark")
}

enum class MotionStyle(val label: String, val subtitle: String) {
    GOOGLE_EXPRESSIVE("Google Style", "M3 expressive spring"),
    BOUNCE("Bounce", "Playful elastic pop"),
    FRUIT_IOS("Like Fruit (iOS)", "Silky fluid glide"),
    HYPER_QUICK("Quick (HyperOS)", "Snappy instant snap"),
    SLIDE("Slide", "Crisp horizontal slide"),
    LIQUID_SPRING("Liquid Glass", "Optical spring stretch")
}

enum class AccentPalette(val label: String, val primaryHex: Long, val secondaryHex: Long) {
    EMERALD("Emerald", 0xFF10B981, 0xFF34D399),
    AMETHYST("Amethyst", 0xFFA855F7, 0xFFC084FC),
    DIAMOND("Diamond", 0xFF06B6D4, 0xFF38BDF8),
    GOLD("Gold", 0xFFF59E0B, 0xFFFBBF24),
    REDSTONE("Redstone", 0xFFF43F5E, 0xFFFB7185),
    LAPIS("Lapis", 0xFF3B82F6, 0xFF60A5FA),
    CRIMSON("Crimson", 0xFFC82B52, 0xFFE15678)
}

enum class AppFontChoice(val label: String, val subtitle: String) {
    PLUS_JAKARTA("Jakarta Sans", "Clean modern UI"),
    INTER("Sans (Inter)", "Crisp balanced sans"),
    CAL_SANS("Cal Sans", "Bold geometric display"),
    GOOGLE_SANS("Google Sans", "Friendly product sans"),
    SPACE_GROTESK("Space Grotesk", "Geometric studio"),
    OUTFIT("Outfit", "Soft rounded feel"),
    PLAYFAIR("Playfair Display", "Editorial classic"),
    JETBRAINS_MONO("JetBrains Mono", "Tracker monospace"),
    SILKSCREEN("Silkscreen", "Pixel retro block"),
    CUSTOM_TTF("Custom .ttf", "Imported local font")
}

enum class BuiltInWallpaper(val label: String) {
    EMERALD_AURORA("Emerald Aurora"),
    AMETHYST_CAVERN("Amethyst Cavern"),
    PASTEL_SUNSET("Horizon Sunset"),
    NONE("Solid Surface")
}

data class UserSettings(
    val themeStyle: ThemeStyle = ThemeStyle.FROST_GLASS,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val motionStyle: MotionStyle = MotionStyle.GOOGLE_EXPRESSIVE,
    val accent: AccentPalette = AccentPalette.EMERALD,
    val fontChoice: AppFontChoice = AppFontChoice.PLUS_JAKARTA,
    val customFontPath: String? = null,
    val customFontName: String = "",
    val wallpaper: BuiltInWallpaper = BuiltInWallpaper.EMERALD_AURORA,
    val customWallpaperUri: String? = null,
    val frostBlurDp: Float = 18f,
    val defaultSoundMode: SoundEngineMode = SoundEngineMode.MINECRAFT,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.BARS,
    val visualizerEnabled: Boolean = true,
    val enabledVisualizerStyles: Set<VisualizerStyle> = VisualizerStyle.entries.toSet(),
    val eqEnabled: Boolean = true,
    val eqPresetName: String = "Flat",
    val eqGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val autoFallbackRepair: Boolean = true,
    val worldSignedIn: Boolean = false,
    val worldAccountLabel: String = "",
    val discordRpcEnabled: Boolean = false,
    val discordBridgeUrl: String = ""
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val MOTION_STYLE = stringPreferencesKey("motion_style")
        val ACCENT = stringPreferencesKey("accent_palette")
        val FONT = stringPreferencesKey("font_choice")
        val CUSTOM_FONT_PATH = stringPreferencesKey("custom_font_path")
        val CUSTOM_FONT_NAME = stringPreferencesKey("custom_font_name")
        val WALLPAPER = stringPreferencesKey("wallpaper")
        val CUSTOM_WALLPAPER_URI = stringPreferencesKey("custom_wallpaper_uri")
        val FROST_BLUR = floatPreferencesKey("frost_blur_dp")
        val SOUND_MODE = stringPreferencesKey("default_sound_mode")
        val VISUALIZER = stringPreferencesKey("visualizer_style")
        val VISUALIZER_ENABLED = booleanPreferencesKey("visualizer_enabled")
        val ENABLED_VISUALIZER_STYLES = stringPreferencesKey("enabled_visualizer_styles")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands_csv")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_fallback_repair")
        val WORLD_SIGNED_IN = booleanPreferencesKey("world_signed_in")
        val WORLD_ACCOUNT_LABEL = stringPreferencesKey("world_account_label")
        val DISCORD_RPC_ENABLED = booleanPreferencesKey("discord_rpc_enabled")
        val DISCORD_BRIDGE_URL = stringPreferencesKey("discord_bridge_url")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val gains = prefs[Keys.EQ_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0f, 0f, 0f, 0f, 0f)

        val rawStyles = prefs[Keys.ENABLED_VISUALIZER_STYLES]
        val enabledStyles = if (rawStyles == null) {
            VisualizerStyle.entries.toSet()
        } else if (rawStyles.isBlank()) {
            emptySet()
        } else {
            rawStyles.split(",")
                .mapNotNull { name -> VisualizerStyle.entries.firstOrNull { it.name == name } }
                .toSet()
        }

        val customPath = prefs[Keys.CUSTOM_FONT_PATH]?.takeIf { it.isNotBlank() }

        UserSettings(
            themeStyle = enumOrDefault(prefs[Keys.THEME_STYLE], ThemeStyle.FROST_GLASS),
            themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.DARK),
            motionStyle = enumOrDefault(prefs[Keys.MOTION_STYLE], MotionStyle.GOOGLE_EXPRESSIVE),
            accent = enumOrDefault(prefs[Keys.ACCENT], AccentPalette.EMERALD),
            fontChoice = enumOrDefault(prefs[Keys.FONT], AppFontChoice.PLUS_JAKARTA),
            customFontPath = customPath,
            customFontName = prefs[Keys.CUSTOM_FONT_NAME].orEmpty(),
            wallpaper = enumOrDefault(prefs[Keys.WALLPAPER], BuiltInWallpaper.EMERALD_AURORA),
            customWallpaperUri = prefs[Keys.CUSTOM_WALLPAPER_URI]?.takeIf { it.isNotBlank() },
            frostBlurDp = prefs[Keys.FROST_BLUR] ?: 18f,
            defaultSoundMode = enumOrDefault(prefs[Keys.SOUND_MODE], SoundEngineMode.MINECRAFT),
            visualizerStyle = enumOrDefault(prefs[Keys.VISUALIZER], VisualizerStyle.BARS),
            visualizerEnabled = prefs[Keys.VISUALIZER_ENABLED] ?: true,
            enabledVisualizerStyles = enabledStyles,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            eqPresetName = prefs[Keys.EQ_PRESET] ?: "Flat",
            eqGainsDb = gains,
            autoFallbackRepair = prefs[Keys.AUTO_FALLBACK] ?: true,
            worldSignedIn = prefs[Keys.WORLD_SIGNED_IN] ?: false,
            worldAccountLabel = prefs[Keys.WORLD_ACCOUNT_LABEL].orEmpty(),
            discordRpcEnabled = prefs[Keys.DISCORD_RPC_ENABLED] ?: false,
            discordBridgeUrl = prefs[Keys.DISCORD_BRIDGE_URL].orEmpty()
        )
    }

    suspend fun setThemeStyle(style: ThemeStyle) = context.dataStore.edit { it[Keys.THEME_STYLE] = style.name }
    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setMotionStyle(style: MotionStyle) = context.dataStore.edit { it[Keys.MOTION_STYLE] = style.name }
    suspend fun setAccent(accent: AccentPalette) = context.dataStore.edit { it[Keys.ACCENT] = accent.name }
    suspend fun setFont(font: AppFontChoice) = context.dataStore.edit { it[Keys.FONT] = font.name }
    suspend fun setCustomFont(path: String, displayName: String) = context.dataStore.edit {
        it[Keys.CUSTOM_FONT_PATH] = path
        it[Keys.CUSTOM_FONT_NAME] = displayName
        it[Keys.FONT] = AppFontChoice.CUSTOM_TTF.name
    }
    suspend fun clearCustomFont() = context.dataStore.edit {
        it[Keys.CUSTOM_FONT_PATH] = ""
        it[Keys.CUSTOM_FONT_NAME] = ""
        if (it[Keys.FONT] == AppFontChoice.CUSTOM_TTF.name) {
            it[Keys.FONT] = AppFontChoice.PLUS_JAKARTA.name
        }
    }
    suspend fun setWallpaper(wp: BuiltInWallpaper) = context.dataStore.edit {
        it[Keys.WALLPAPER] = wp.name
        it[Keys.CUSTOM_WALLPAPER_URI] = ""
    }
    suspend fun setCustomWallpaperUri(uri: String) = context.dataStore.edit {
        it[Keys.CUSTOM_WALLPAPER_URI] = uri
    }
    suspend fun setFrostBlur(dp: Float) = context.dataStore.edit { it[Keys.FROST_BLUR] = dp.coerceIn(0f, 32f) }
    suspend fun setDefaultSoundMode(mode: SoundEngineMode) = context.dataStore.edit { it[Keys.SOUND_MODE] = mode.name }
    suspend fun setVisualizerStyle(style: VisualizerStyle) = context.dataStore.edit { it[Keys.VISUALIZER] = style.name }
    suspend fun setVisualizerEnabled(enabled: Boolean) = context.dataStore.edit {
        it[Keys.VISUALIZER_ENABLED] = enabled
        if (enabled) {
            val raw = it[Keys.ENABLED_VISUALIZER_STYLES]
            if (raw != null && raw.isBlank()) {
                it[Keys.ENABLED_VISUALIZER_STYLES] = VisualizerStyle.entries.joinToString(",") { s -> s.name }
            }
        }
    }
    suspend fun setVisualizerStyleEnabled(style: VisualizerStyle, enabled: Boolean) = context.dataStore.edit {
        val current = it[Keys.ENABLED_VISUALIZER_STYLES]?.let { raw ->
            if (raw.isBlank()) emptySet()
            else raw.split(",").mapNotNull { name -> VisualizerStyle.entries.firstOrNull { s -> s.name == name } }.toSet()
        } ?: VisualizerStyle.entries.toSet()

        val updated = if (enabled) current + style else current - style
        it[Keys.ENABLED_VISUALIZER_STYLES] = updated.joinToString(",") { s -> s.name }
        val active = enumOrDefault(it[Keys.VISUALIZER], VisualizerStyle.BARS)
        if (updated.isEmpty()) {
            it[Keys.VISUALIZER_ENABLED] = false
        } else {
            if (enabled) it[Keys.VISUALIZER_ENABLED] = true
            if (active !in updated) {
                it[Keys.VISUALIZER] = updated.first().name
            }
        }
    }
    suspend fun setEqEnabled(enabled: Boolean) = context.dataStore.edit { it[Keys.EQ_ENABLED] = enabled }
    suspend fun setEq(presetName: String, gains: List<Float>) = context.dataStore.edit {
        it[Keys.EQ_PRESET] = presetName
        it[Keys.EQ_BANDS] = gains.joinToString(",")
    }
    suspend fun setAutoFallbackRepair(enabled: Boolean) = context.dataStore.edit { it[Keys.AUTO_FALLBACK] = enabled }
    suspend fun setWorldSession(signedIn: Boolean, label: String = "") = context.dataStore.edit {
        it[Keys.WORLD_SIGNED_IN] = signedIn
        it[Keys.WORLD_ACCOUNT_LABEL] = if (signedIn) label else ""
    }
    suspend fun setDiscordRpcEnabled(enabled: Boolean) = context.dataStore.edit {
        it[Keys.DISCORD_RPC_ENABLED] = enabled
    }
    suspend fun setDiscordBridgeUrl(url: String) = context.dataStore.edit {
        it[Keys.DISCORD_BRIDGE_URL] = url.trim()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        return raw?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
    }
}
