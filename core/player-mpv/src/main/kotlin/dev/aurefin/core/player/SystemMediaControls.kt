@file:JvmName("DesktopSystemMediaControlsKt")

package dev.aurefin.core.player

/**
 * Desktop factory for [SystemMediaControls] — returns WinRT SMTC on Windows and no-op elsewhere.
 */
fun createDesktopSystemMediaControls(): SystemMediaControls {
    val isWindows = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
    return if (isWindows) WindowsSmtcController() else NoOpSystemMediaControls
}
