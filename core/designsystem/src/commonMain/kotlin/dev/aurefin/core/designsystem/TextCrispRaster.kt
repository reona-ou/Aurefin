package dev.aurefin.core.designsystem

import androidx.compose.ui.text.TextStyle

/**
 * Platform text rasterization hook:
 * - Desktop (`desktopMain`): rebuilds the style with Skia crisp rasterization settings
 *   (grayscale AntiAlias + Normal hinting + integer glyph positions for variable fonts).
 * - Android (`androidMain`): returns the style unchanged — the system text renderer handles hinting.
 */
internal expect fun TextStyle.withAurefinCrispRaster(): TextStyle
