package dev.aurefin.feature.player

/**
 * Bridge registered by `MainActivity` using `ActivityResultContracts.OpenDocument` so the shared
 * player drawer can invoke Android's Storage Access Framework for local subtitles.
 */
object AndroidSubtitlePickerBridge {
    @Volatile
    var pickSubtitle: (suspend () -> String?)? = null
}

actual suspend fun pickLocalSubtitleFile(): String? =
    AndroidSubtitlePickerBridge.pickSubtitle?.invoke()
