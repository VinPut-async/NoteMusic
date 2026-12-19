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
    FROST_GLASS("Frost Glass")
}

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark")
}

enum class AccentPalette(val label: String, val primaryHex: Long, val secondaryHex: Long) {
    EMERALD("Emerald", 0xFF10B981, 0xFF34D399),
    AMETHYST("Amethyst", 0xFFA855F7, 0xFFC084FC),
    DIAMOND("Diamond", 0xFF06B6D4, 0xFF38BDF8),
    GOLD("Gold", 0xFFF59E0B, 0xFFFBBF24),
    REDSTONE("Redstone", 0xFFF43F5E, 0xFFFB7185),
    LAPIS("Lapis", 0xFF3B82F6, 0xFF60A5FA)
}

enum class AppFontChoice(val label: String, val subtitle: String) {
    PLUS_JAKARTA("Jakarta Sans", "Clean modern UI"),
    SPACE_GROTESK("Space Grotesk", "Geometric studio"),
    OUTFIT("Outfit", "Soft rounded feel"),
    PLAYFAIR("Playfair Display", "Editorial classic"),
    JETBRAINS_MONO("JetBrains Mono", "Tracker monospace"),
    SILKSCREEN("Silkscreen", "Pixel retro block")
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
    val accent: AccentPalette = AccentPalette.EMERALD,
    val fontChoice: AppFontChoice = AppFontChoice.PLUS_JAKARTA,
    val wallpaper: BuiltInWallpaper = BuiltInWallpaper.EMERALD_AURORA,
    val customWallpaperUri: String? = null,
    val frostBlurDp: Float = 18f,
    val defaultSoundMode: SoundEngineMode = SoundEngineMode.MINECRAFT,
    val visualizerStyle: VisualizerStyle = VisualizerStyle.BARS,
    val eqEnabled: Boolean = true,
    val eqPresetName: String = "Flat",
    val eqGainsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val autoFallbackRepair: Boolean = true
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent_palette")
        val FONT = stringPreferencesKey("font_choice")
        val WALLPAPER = stringPreferencesKey("wallpaper")
        val CUSTOM_WALLPAPER_URI = stringPreferencesKey("custom_wallpaper_uri")
        val FROST_BLUR = floatPreferencesKey("frost_blur_dp")
        val SOUND_MODE = stringPreferencesKey("default_sound_mode")
        val VISUALIZER = stringPreferencesKey("visualizer_style")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands_csv")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_fallback_repair")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val gains = prefs[Keys.EQ_BANDS]
            ?.split(",")
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0f, 0f, 0f, 0f, 0f)

        UserSettings(
            themeStyle = enumOrDefault(prefs[Keys.THEME_STYLE], ThemeStyle.FROST_GLASS),
            themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.DARK),
            accent = enumOrDefault(prefs[Keys.ACCENT], AccentPalette.EMERALD),
            fontChoice = enumOrDefault(prefs[Keys.FONT], AppFontChoice.PLUS_JAKARTA),
            wallpaper = enumOrDefault(prefs[Keys.WALLPAPER], BuiltInWallpaper.EMERALD_AURORA),
            customWallpaperUri = prefs[Keys.CUSTOM_WALLPAPER_URI]?.takeIf { it.isNotBlank() },
            frostBlurDp = prefs[Keys.FROST_BLUR] ?: 18f,
            defaultSoundMode = enumOrDefault(prefs[Keys.SOUND_MODE], SoundEngineMode.MINECRAFT),
            visualizerStyle = enumOrDefault(prefs[Keys.VISUALIZER], VisualizerStyle.BARS),
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
            eqPresetName = prefs[Keys.EQ_PRESET] ?: "Flat",
            eqGainsDb = gains,
            autoFallbackRepair = prefs[Keys.AUTO_FALLBACK] ?: true
        )
    }

    suspend fun setThemeStyle(style: ThemeStyle) = context.dataStore.edit { it[Keys.THEME_STYLE] = style.name }
    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    suspend fun setAccent(accent: AccentPalette) = context.dataStore.edit { it[Keys.ACCENT] = accent.name }
    suspend fun setFont(font: AppFontChoice) = context.dataStore.edit { it[Keys.FONT] = font.name }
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
    suspend fun setEqEnabled(enabled: Boolean) = context.dataStore.edit { it[Keys.EQ_ENABLED] = enabled }
    suspend fun setEq(presetName: String, gains: List<Float>) = context.dataStore.edit {
        it[Keys.EQ_PRESET] = presetName
        it[Keys.EQ_BANDS] = gains.joinToString(",")
    }
    suspend fun setAutoFallbackRepair(enabled: Boolean) = context.dataStore.edit { it[Keys.AUTO_FALLBACK] = enabled }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        return raw?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
    }
}
