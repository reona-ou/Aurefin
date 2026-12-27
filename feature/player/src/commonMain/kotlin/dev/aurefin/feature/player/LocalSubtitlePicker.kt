package dev.aurefin.feature.player

/**
 * Opens a platform-native picker for a local external subtitle file (`.srt`, `.ass`, `.ssa`,
 * `.vtt`, `.sub`, `.sup`). Returns the selected path/URI string, or `null` if cancelled or
 * unsupported on the current platform stub.
 */
expect suspend fun pickLocalSubtitleFile(): String?
