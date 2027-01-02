package dev.aurefin.core.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import java.util.Locale

/**
 * Android actuals (temporary until bundled `res/font` / shared font resources are wired):
 * - No Skiko rasterization knobs: keep the incoming [TextStyle] unchanged.
 * - No custom font pipeline: returning `null` leaves [AurefinFonts.fontFamilyState] at
 *   `FontFamily.SansSerif`, so text renders with the platform sans-serif family (incl. CJK fallback).
 */
internal actual fun TextStyle.withAurefinCrispRaster(): TextStyle = this

internal actual fun platformDefaultFontCacheDir(): File =
    File(System.getProperty("java.io.tmpdir") ?: ".", "Aurefin/fonts")

internal actual fun loadPlatformFontSet(
    locale: Locale,
    targetDir: File,
): AurefinFonts.BundledFontSet? = null

internal actual fun loadPlatformJpFontFamily(targetDir: File): FontFamily? = null

internal actual fun platformReadBundledFontLicenseText(which: String): String =
    "Copyright holders and SIL Open Font License 1.1: https://openfontlicense.org"
