package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.audio.VisualizerStyle
import com.example.data.AccentPalette
import com.example.data.AppFontChoice
import com.example.data.BuiltInWallpaper
import com.example.data.MotionStyle
import com.example.data.NoteCraftBackupManager
import com.example.data.ThemeMode
import com.example.data.ThemeStyle
import com.example.data.UserSettings
import com.example.ui.components.ExpressiveShapesTokens
import com.example.ui.components.GlassCard
import com.example.ui.components.LiquidGlassSlider
import com.example.ui.components.LiquidGlassToggle
import com.example.ui.components.LiquidGlassVariant
import com.example.ui.components.UNIFIED_GLASS_BORDER_WIDTH
import com.example.ui.components.expressiveGlossSheen
import com.example.ui.components.liquidGlassSurface
import com.example.ui.theme.LocalNoteCraftStyle
import com.example.ui.theme.fontFamilyFor
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: UserSettings,
    discordStatus: String,
    openWorldSignInInitially: Boolean,
    onConsumeWorldSignInTrigger: () -> Unit,
    onSetThemeStyle: (ThemeStyle) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetMotionStyle: (MotionStyle) -> Unit,
    onSetAccent: (AccentPalette) -> Unit,
    onSetFont: (AppFontChoice) -> Unit,
    onImportCustomFont: (Uri) -> Unit,
    onClearCustomFont: () -> Unit,
    onSetWallpaper: (BuiltInWallpaper) -> Unit,
    onPickCustomWallpaper: (Uri) -> Unit,
    onSetFrostBlur: (Float) -> Unit,
    onSetAutoFallback: (Boolean) -> Unit,
    onSetVisualizerEnabled: (Boolean) -> Unit,
    onSetVisualizerStyleEnabled: (VisualizerStyle, Boolean) -> Unit,
    onSetDiscordRpcEnabled: (Boolean) -> Unit,
    onSetDiscordBridgeUrl: (String) -> Unit,
    onShareToDiscord: () -> Unit,
    onWorldSessionSynced: (String) -> Unit,
    onWorldSignOut: () -> Unit,
    onExportBackup: (Uri, Boolean) -> Unit,
    onImportBackup: (Uri) -> Unit,
    onOpenEqualizer: () -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    val context = LocalContext.current
    var showWorldSignInDialog by remember { mutableStateOf(false) }
    var bridgeUrlDraft by remember(settings.discordBridgeUrl) { mutableStateOf(settings.discordBridgeUrl) }
    var includeAudioInBackup by remember { mutableStateOf(true) }

    LaunchedEffect(openWorldSignInInitially) {
        if (openWorldSignInInitially) {
            showWorldSignInDialog = true
            onConsumeWorldSignInTrigger()
        }
    }

    // Zero-permission Android Photo Picker for custom Frost Glass wallpaper
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onPickCustomWallpaper(uri)
    }

    // Zero-permission SAF picker for custom .ttf / .otf fonts
    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportCustomFont(uri)
    }

    // Zero-permission SAF launchers for custom NoteCraft .ncb (NCB1) backups
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) onExportBackup(uri, includeAudioInBackup)
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportBackup(uri)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = 20.dp,
            bottom = contentBottomPadding.calculateBottomPadding() + 24.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text("Settings", style = MaterialTheme.typography.displaySmall)
                Text(
                    "Theme, motion, fonts, Discord presence & accounts",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
            }
        }

        // Theme Style & Mode Matrix (8 combinations: M3, M3 Expressive, Frost Glass & Liquid Glass, Light/Dark)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Style, contentDescription = null, tint = accent)
                    Text("Theme Appearance (8 Modes)", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(12.dp))
                val combos = listOf(
                    Triple(ThemeStyle.MATERIAL3, ThemeMode.LIGHT, "Material 3 Light"),
                    Triple(ThemeStyle.MATERIAL3, ThemeMode.DARK, "Material 3 Dark"),
                    Triple(ThemeStyle.MATERIAL3_EXPRESSIVE, ThemeMode.LIGHT, "M3 Expressive Light"),
                    Triple(ThemeStyle.MATERIAL3_EXPRESSIVE, ThemeMode.DARK, "M3 Expressive Dark"),
                    Triple(ThemeStyle.FROST_GLASS, ThemeMode.LIGHT, "Frost Glass Light"),
                    Triple(ThemeStyle.FROST_GLASS, ThemeMode.DARK, "Frost Glass Dark"),
                    Triple(ThemeStyle.LIQUID_GLASS, ThemeMode.LIGHT, "Liquid Glass Light"),
                    Triple(ThemeStyle.LIQUID_GLASS, ThemeMode.DARK, "Liquid Glass Dark")
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    combos.chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { (ts, tm, label) ->
                                val selected = settings.themeStyle == ts && settings.themeMode == tm
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .then(
                                            if (style.isLiquidGlass) {
                                                Modifier.liquidGlassSurface(
                                                    style = style,
                                                    shape = RoundedCornerShape(14.dp),
                                                    variant = if (selected) LiquidGlassVariant.HYDRO else LiquidGlassVariant.PRISM,
                                                    cornerRadius = 14.dp,
                                                    veilColor = if (selected) accent.copy(alpha = 0.14f) else null,
                                                    borderAccent = if (selected) accent else null
                                                )
                                            } else {
                                                Modifier
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        if (selected) accent.copy(alpha = 0.22f)
                                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                    )
                                                    .expressiveGlossSheen(
                                                        enabled = style.isExpressive,
                                                        isDark = style.isDark,
                                                        intensity = if (selected) 0.85f else 0.50f
                                                    )
                                                    .border(
                                                        width = if (selected) 1.5.dp else UNIFIED_GLASS_BORDER_WIDTH,
                                                        color = if (selected) accent else style.glassBorderTop,
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                            }
                                        )
                                        .clickable {
                                            onSetThemeStyle(ts)
                                            onSetThemeMode(tm)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 14.dp)
                                        .testTag("theme_${ts.name.lowercase()}_${tm.name.lowercase()}")
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(
                                            imageVector = if (tm == ThemeMode.DARK) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                                            contentDescription = null,
                                            tint = if (selected) accent else style.subtleText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) accent else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Motion & Transition Effects
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().testTag("settings_motion_card")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Animation, contentDescription = null, tint = accent)
                    Column {
                        Text("Motion & Transitions", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Applies to tabs, dock indicator & Now Playing",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MotionStyle.entries.forEach { motion ->
                        val selected = settings.motionStyle == motion
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (style.isLiquidGlass) {
                                        Modifier.liquidGlassSurface(
                                            style = style,
                                            shape = RoundedCornerShape(14.dp),
                                            variant = if (selected) LiquidGlassVariant.HYDRO else LiquidGlassVariant.PRISM,
                                            cornerRadius = 14.dp,
                                            veilColor = if (selected) accent.copy(alpha = 0.14f) else null,
                                            borderAccent = if (selected) accent else null
                                        )
                                    } else {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (selected) accent.copy(alpha = 0.20f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                            )
                                            .expressiveGlossSheen(
                                                enabled = style.isExpressive,
                                                isDark = style.isDark,
                                                intensity = if (selected) 0.72f else 0.38f
                                            )
                                            .border(
                                                width = if (selected) 1.5.dp else UNIFIED_GLASS_BORDER_WIDTH,
                                                color = if (selected) accent else style.glassBorderTop,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                    }
                                )
                                .clickable { onSetMotionStyle(motion) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("motion_${motion.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(motion.label, style = MaterialTheme.typography.titleSmall)
                                Text(motion.subtitle, style = MaterialTheme.typography.bodySmall, color = style.subtleText)
                            }
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = accent)
                            }
                        }
                    }
                }
            }
        }

        // UI Accent Colors
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = accent)
                    Text("UI Accent Color", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(AccentPalette.entries) { index, palette ->
                        val color = Color(palette.primaryHex)
                        val selected = settings.accent == palette
                        val swatchShape = ExpressiveShapesTokens.squareButtonShape(
                            variantIndex = index,
                            isExpressive = style.isExpressive,
                            fallback = CircleShape
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSetAccent(palette) }
                                .padding(4.dp)
                                .testTag("accent_${palette.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .then(
                                        if (style.isLiquidGlass) {
                                            Modifier.liquidGlassSurface(
                                                style = style,
                                                shape = CircleShape,
                                                variant = LiquidGlassVariant.VELVET,
                                                cornerRadius = 22.dp,
                                                veilColor = color.copy(alpha = 0.92f),
                                                borderAccent = if (selected) MaterialTheme.colorScheme.onSurface else null
                                            )
                                        } else {
                                            Modifier
                                                .clip(swatchShape)
                                                .background(color, swatchShape)
                                                .expressiveGlossSheen(
                                                    enabled = style.isExpressive,
                                                    isDark = style.isDark,
                                                    intensity = 1.0f
                                                )
                                                .border(
                                                    width = if (selected) 2.5.dp else UNIFIED_GLASS_BORDER_WIDTH,
                                                    color = if (selected) MaterialTheme.colorScheme.onSurface else style.glassBorderTop,
                                                    shape = swatchShape
                                                )
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                                }
                            }
                            Text(palette.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Wallpaper & Frost Blur
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Wallpaper, contentDescription = null, tint = accent)
                    Text("Wallpaper & Glass Blur", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val builtins = listOf(
                        BuiltInWallpaper.EMERALD_AURORA to R.drawable.img_wall_emerald,
                        BuiltInWallpaper.AMETHYST_CAVERN to R.drawable.img_wall_amethyst,
                        BuiltInWallpaper.PASTEL_SUNSET to R.drawable.img_wall_sunset
                    )
                    items(builtins) { (wp, resId) ->
                        val selected = settings.customWallpaperUri == null && settings.wallpaper == wp
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(84.dp)
                                .clickable {
                                    onSetThemeStyle(ThemeStyle.FROST_GLASS)
                                    onSetWallpaper(wp)
                                }
                                .testTag("wallpaper_${wp.name.lowercase()}")
                        ) {
                            Image(
                                painter = painterResource(resId),
                                contentDescription = stringResource(R.string.cd_wallpaper),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 84.dp, height = 112.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = if (selected) 2.dp else UNIFIED_GLASS_BORDER_WIDTH,
                                        color = if (selected) accent else style.glassBorderTop,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(wp.label.substringBefore(' '), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pick_custom_wallpaper_button")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Custom Photo Wallpaper")
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.BlurOn, contentDescription = null, tint = style.subtleText, modifier = Modifier.size(18.dp))
                        Text("Frost Glass Blur", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("${settings.frostBlurDp.roundToInt()} dp", style = MaterialTheme.typography.labelMedium, color = accent)
                }
                if (style.isLiquidGlass) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LiquidGlassSlider(
                        value = settings.frostBlurDp,
                        onValueChange = onSetFrostBlur,
                        valueRange = 0f..32f,
                        showValue = false,
                        modifier = Modifier.fillMaxWidth().testTag("frost_blur_slider")
                    )
                } else {
                    Slider(
                        value = settings.frostBlurDp,
                        onValueChange = onSetFrostBlur,
                        valueRange = 0f..32f,
                        colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent),
                        modifier = Modifier.fillMaxWidth().testTag("frost_blur_slider")
                    )
                }
            }
        }

        // Local Bundled Fonts (Inter, Cal Sans, Google Sans, etc.) + Custom .ttf Import
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.FontDownload, contentDescription = null, tint = accent)
                    Text("Custom Typography Font", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { fontPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).testTag("import_custom_ttf_button")
                    ) {
                        Icon(
                            Icons.Rounded.UploadFile,
                            contentDescription = stringResource(R.string.cd_import_font),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (settings.customFontName.isNotBlank()) "Replace .ttf (${settings.customFontName})"
                            else "Import Custom .ttf Font",
                            maxLines = 1
                        )
                    }
                    if (settings.customFontPath != null) {
                        IconButton(
                            onClick = onClearCustomFont,
                            modifier = Modifier.testTag("clear_custom_ttf_button")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_clear_font),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppFontChoice.entries.forEach { font ->
                        val isCustom = font == AppFontChoice.CUSTOM_TTF
                        val customAvailable = !settings.customFontPath.isNullOrBlank()
                        if (isCustom && !customAvailable) return@forEach
                        val selected = settings.fontChoice == font
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (style.isLiquidGlass) {
                                        Modifier.liquidGlassSurface(
                                            style = style,
                                            shape = RoundedCornerShape(14.dp),
                                            variant = if (selected) LiquidGlassVariant.HYDRO else LiquidGlassVariant.PRISM,
                                            cornerRadius = 14.dp,
                                            veilColor = if (selected) accent.copy(alpha = 0.14f) else null,
                                            borderAccent = if (selected) accent else null
                                        )
                                    } else {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                if (selected) accent.copy(alpha = 0.18f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                            )
                                            .expressiveGlossSheen(
                                                enabled = style.isExpressive,
                                                isDark = style.isDark,
                                                intensity = if (selected) 0.70f else 0.36f
                                            )
                                            .border(
                                                width = if (selected) 1.5.dp else UNIFIED_GLASS_BORDER_WIDTH,
                                                color = if (selected) accent else style.glassBorderTop,
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                    }
                                )
                                .clickable { onSetFont(font) }
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .testTag("font_choice_${font.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = if (isCustom) settings.customFontName.ifBlank { font.label } else font.label,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = fontFamilyFor(font, settings.customFontPath)
                                    )
                                )
                                Text(
                                    text = if (isCustom) "Imported local .ttf/.otf font" else font.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = style.subtleText
                                )
                            }
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = accent)
                            }
                        }
                    }
                }
            }
        }

        // Discord Rich Presence
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().testTag("settings_discord_rpc_card"),
                borderAccent = if (settings.discordRpcEnabled) accent.copy(alpha = 0.6f) else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Headset, contentDescription = null, tint = accent)
                        Column {
                            Text("Discord Rich Presence", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = discordStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (settings.discordRpcEnabled) accent else style.subtleText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (style.isLiquidGlass) {
                        LiquidGlassToggle(
                            checked = settings.discordRpcEnabled,
                            onCheckedChange = onSetDiscordRpcEnabled,
                            modifier = Modifier.testTag("discord_rpc_switch")
                        )
                    } else {
                        Switch(
                            checked = settings.discordRpcEnabled,
                            onCheckedChange = onSetDiscordRpcEnabled,
                            modifier = Modifier.testTag("discord_rpc_switch")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Publishes live Android media broadcasts for Discord RPC bridges (e.g. Kizzy) or your own HTTP RPC bridge endpoint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = bridgeUrlDraft,
                        onValueChange = { bridgeUrlDraft = it },
                        label = { Text("RPC Bridge URL (Optional)") },
                        placeholder = { Text("http://127.0.0.1:8787/rpc") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("discord_bridge_url_input")
                    )
                    OutlinedButton(
                        onClick = { onSetDiscordBridgeUrl(bridgeUrlDraft) },
                        modifier = Modifier.testTag("discord_bridge_save_button")
                    ) {
                        Text("Save")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onShareToDiscord,
                    modifier = Modifier.fillMaxWidth().testTag("discord_share_button")
                ) {
                    Icon(
                        Icons.Rounded.Share,
                        contentDescription = stringResource(R.string.cd_discord_share),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share Now Playing to Discord")
                }
            }
        }

        // Note Block World Account (Web Sign-In for Google, GitHub, Epic Games)
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().testTag("settings_world_account_card"),
                borderAccent = if (settings.worldSignedIn) accent.copy(alpha = 0.6f) else null
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (settings.worldSignedIn) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                        contentDescription = null,
                        tint = accent
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Note Block World Account", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (settings.worldSignedIn) {
                                "Connected (${settings.worldAccountLabel.ifBlank { "Web Session" }})"
                            } else {
                                "Sign in with Google, GitHub, or Epic Games"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (settings.worldSignedIn) accent else style.subtleText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "NoteCraft syncs your real noteblock.world web session cookies so direct song search & downloads work seamlessly.",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showWorldSignInDialog = true },
                        modifier = Modifier.weight(1f).testTag("settings_world_signin_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (settings.worldSignedIn) "Refresh Sign-In" else "Sign In via Web")
                    }
                    if (settings.worldSignedIn) {
                        OutlinedButton(
                            onClick = onWorldSignOut,
                            modifier = Modifier.testTag("settings_world_signout_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Sign Out")
                        }
                    }
                }
            }
        }

        // Visualizer Performance & Per-Style Controls
        item {
            GlassCard(modifier = Modifier.fillMaxWidth().testTag("settings_visualizer_card")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = accent)
                        Column {
                            Text("Audio Visualizer", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Turn off animations if you notice frame drops",
                                style = MaterialTheme.typography.bodySmall,
                                color = style.subtleText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (style.isLiquidGlass) {
                        LiquidGlassToggle(
                            checked = settings.visualizerEnabled,
                            onCheckedChange = onSetVisualizerEnabled,
                            modifier = Modifier.testTag("visualizer_master_switch")
                        )
                    } else {
                        Switch(
                            checked = settings.visualizerEnabled,
                            onCheckedChange = onSetVisualizerEnabled,
                            modifier = Modifier.testTag("visualizer_master_switch")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VisualizerStyle.entries.forEach { vStyle ->
                        val isEnabled = vStyle in settings.enabledVisualizerStyles
                        val desc = when (vStyle) {
                            VisualizerStyle.BARS -> "Classic reactive spectrum bars"
                            VisualizerStyle.WAVEFORM -> "Smooth oscilloscope waveform"
                            VisualizerStyle.BLOCKS -> "Note-block step equalizer columns"
                            VisualizerStyle.RADIAL -> "Pulsing radial aura ring"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
                                .border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vStyle.label, style = MaterialTheme.typography.titleSmall)
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = style.subtleText)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (style.isLiquidGlass) {
                                LiquidGlassToggle(
                                    checked = isEnabled && settings.visualizerEnabled,
                                    onCheckedChange = { checked -> onSetVisualizerStyleEnabled(vStyle, checked) },
                                    modifier = Modifier.testTag("visualizer_toggle_${vStyle.name.lowercase()}")
                                )
                            } else {
                                Switch(
                                    checked = isEnabled && settings.visualizerEnabled,
                                    onCheckedChange = { checked -> onSetVisualizerStyleEnabled(vStyle, checked) },
                                    modifier = Modifier.testTag("visualizer_toggle_${vStyle.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        }

        // Audio & NBS Compatibility Engine
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = accent)
                        Column {
                            Text("Auto NBS Fallback Repair", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Safely decode incompatible v0–v6 or truncated .nbs files",
                                style = MaterialTheme.typography.bodySmall,
                                color = style.subtleText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (style.isLiquidGlass) {
                        LiquidGlassToggle(
                            checked = settings.autoFallbackRepair,
                            onCheckedChange = onSetAutoFallback,
                            modifier = Modifier.testTag("auto_fallback_switch")
                        )
                    } else {
                        Switch(
                            checked = settings.autoFallbackRepair,
                            onCheckedChange = onSetAutoFallback,
                            modifier = Modifier.testTag("auto_fallback_switch")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenEqualizer,
                    modifier = Modifier.fillMaxWidth().testTag("settings_open_eq_button")
                ) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Custom 5-Band Equalizer")
                }
            }
        }

        // Custom NoteCraft Backup (.ncb / NCB1 CRC-32 verified in Rust)
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth().testTag("settings_backup_card")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, tint = accent)
                    Column {
                        Text("Custom Backup (.ncb)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "NCB1 archive with CRC-32 check (Rust-accelerated)",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Save or restore your NoteCraft library, albums, play history, theme, equalizer, and optional audio files in one portable .ncb file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
                        .border(UNIFIED_GLASS_BORDER_WIDTH, style.glassBorderTop, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include audio files", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Bundles imported .nbs & audio inside .ncb",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (style.isLiquidGlass) {
                        LiquidGlassToggle(
                            checked = includeAudioInBackup,
                            onCheckedChange = { includeAudioInBackup = it },
                            modifier = Modifier.testTag("backup_include_audio_switch")
                        )
                    } else {
                        Switch(
                            checked = includeAudioInBackup,
                            onCheckedChange = { includeAudioInBackup = it },
                            modifier = Modifier.testTag("backup_include_audio_switch")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            backupExportLauncher.launch(NoteCraftBackupManager.suggestedFileName())
                        },
                        modifier = Modifier.weight(1f).testTag("backup_export_button")
                    ) {
                        Icon(
                            Icons.Rounded.FileUpload,
                            contentDescription = stringResource(R.string.cd_export_backup),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export .ncb", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            backupImportLauncher.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.weight(1f).testTag("backup_import_button")
                    ) {
                        Icon(
                            Icons.Rounded.FileDownload,
                            contentDescription = stringResource(R.string.cd_import_backup),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Import .ncb", maxLines = 1)
                    }
                }
            }
        }
    }

    if (showWorldSignInDialog) {
        WorldSignInWebDialog(
            onDoneAndSync = {
                onWorldSessionSynced("Web Session")
                showWorldSignInDialog = false
            },
            onOpenExternalBrowser = {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://noteblock.world"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                }
            },
            onDismiss = { showWorldSignInDialog = false }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WorldSignInWebDialog(
    onDoneAndSync: () -> Unit,
    onOpenExternalBrowser: () -> Unit,
    onDismiss: () -> Unit
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var progress by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 24.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("noteblock.world Sign-In", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Google, GitHub, or Epic Games",
                            style = MaterialTheme.typography.bodySmall,
                            color = style.subtleText
                        )
                    }
                    IconButton(onClick = onOpenExternalBrowser, modifier = Modifier.testTag("world_auth_open_browser")) {
                        Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open in browser", tint = accent)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("world_auth_close")) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }
                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = accent
                    )
                }
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("world_auth_webview"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    return scheme != "https" && scheme != "http"
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    CookieManager.getInstance().flush()
                                }
                            }
                            loadUrl("https://noteblock.world")
                        }
                    },
                    onRelease = { webView ->
                        runCatching {
                            CookieManager.getInstance().flush()
                            webView.stopLoading()
                            webView.destroy()
                        }
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            runCatching { CookieManager.getInstance().flush() }
                            onDoneAndSync()
                        },
                        modifier = Modifier.testTag("world_auth_done_sync")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Done & Sync")
                    }
                }
            }
        }
    }
}
