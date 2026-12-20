package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AppFontChoice

import java.io.File

val PlusJakartaSansFamily = FontFamily(Font(R.font.plus_jakarta_sans, FontWeight.Normal))
val InterFamily = FontFamily(Font(R.font.inter, FontWeight.Normal))
val CalSansFamily = FontFamily(Font(R.font.cal_sans, FontWeight.Normal))
val GoogleSansFamily = FontFamily(Font(R.font.google_sans, FontWeight.Normal))
val SpaceGroteskFamily = FontFamily(Font(R.font.space_grotesk, FontWeight.Normal))
val OutfitFamily = FontFamily(Font(R.font.outfit, FontWeight.Normal))
val PlayfairDisplayFamily = FontFamily(Font(R.font.playfair_display, FontWeight.Normal))
val JetBrainsMonoFamily = FontFamily(Font(R.font.jetbrains_mono, FontWeight.Normal))
val SilkscreenFamily = FontFamily(Font(R.font.silkscreen, FontWeight.Normal))

private var cachedCustomPath: String? = null
private var cachedCustomMod: Long = -1L
private var cachedCustomFamily: FontFamily? = null

fun loadCustomFontFamily(path: String?): FontFamily? {
    if (path.isNullOrBlank()) return null
    val file = File(path)
    if (!file.exists() || !file.canRead() || file.length() < 16L) return null
    val mod = file.lastModified()
    if (path == cachedCustomPath && mod == cachedCustomMod && cachedCustomFamily != null) {
        return cachedCustomFamily
    }
    val loaded = runCatching { FontFamily(Font(file, FontWeight.Normal)) }.getOrNull()
    if (loaded != null) {
        cachedCustomPath = path
        cachedCustomMod = mod
        cachedCustomFamily = loaded
    }
    return loaded
}

fun fontFamilyFor(choice: AppFontChoice, customFontPath: String? = null): FontFamily = when (choice) {
    AppFontChoice.PLUS_JAKARTA -> PlusJakartaSansFamily
    AppFontChoice.INTER -> InterFamily
    AppFontChoice.CAL_SANS -> CalSansFamily
    AppFontChoice.GOOGLE_SANS -> GoogleSansFamily
    AppFontChoice.SPACE_GROTESK -> SpaceGroteskFamily
    AppFontChoice.OUTFIT -> OutfitFamily
    AppFontChoice.PLAYFAIR -> PlayfairDisplayFamily
    AppFontChoice.JETBRAINS_MONO -> JetBrainsMonoFamily
    AppFontChoice.SILKSCREEN -> SilkscreenFamily
    AppFontChoice.CUSTOM_TTF -> loadCustomFontFamily(customFontPath) ?: PlusJakartaSansFamily
}

fun buildNoteCraftTypography(choice: AppFontChoice, customFontPath: String? = null): Typography {
    val display = fontFamilyFor(choice, customFontPath)
    val body = if (choice == AppFontChoice.SILKSCREEN) PlusJakartaSansFamily else display
    val isPixel = choice == AppFontChoice.SILKSCREEN

    return Typography(
        displaySmall = TextStyle(
            fontFamily = display,
            fontWeight = FontWeight.Bold,
            fontSize = if (isPixel) 26.sp else 32.sp,
            lineHeight = if (isPixel) 34.sp else 40.sp,
            letterSpacing = (-0.5).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = display,
            fontWeight = FontWeight.Bold,
            fontSize = if (isPixel) 20.sp else 26.sp,
            lineHeight = if (isPixel) 28.sp else 32.sp,
            letterSpacing = (-0.3).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = display,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isPixel) 18.sp else 22.sp,
            lineHeight = 28.sp
        ),
        titleLarge = TextStyle(
            fontFamily = display,
            fontWeight = FontWeight.SemiBold,
            fontSize = if (isPixel) 16.sp else 20.sp,
            lineHeight = 26.sp
        ),
        titleMedium = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            letterSpacing = 0.1.sp
        ),
        titleSmall = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.Normal,
            fontSize = 13.5.sp,
            lineHeight = 19.sp
        ),
        bodySmall = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.Normal,
            fontSize = 12.sp,
            lineHeight = 16.sp
        ),
        labelLarge = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            letterSpacing = 0.2.sp
        ),
        labelMedium = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.3.sp
        ),
        labelSmall = TextStyle(
            fontFamily = body,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            letterSpacing = 0.4.sp
        )
    )
}
