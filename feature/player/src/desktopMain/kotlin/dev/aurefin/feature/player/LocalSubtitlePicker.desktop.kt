package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.SwingUtilities

private val SUPPORTED_SUBTITLE_EXTENSIONS = setOf("ass", "ssa", "srt", "vtt", "sub", "sup", "idx")

actual suspend fun pickLocalSubtitleFile(): String? = withContext(Dispatchers.IO) {
    var selectedPath: String? = null
    runCatching {
        SwingUtilities.invokeAndWait {
            val dialog = FileDialog(null as Frame?, AurefinStringsRuntime.current.player.pickLocalSubtitleTitle, FileDialog.LOAD).apply {
                isMultipleMode = false
                setFilenameFilter { _, name ->
                    val ext = name.substringAfterLast('.', "").lowercase()
                    ext in SUPPORTED_SUBTITLE_EXTENSIONS
                }
            }
            dialog.isVisible = true
            val dir = dialog.directory
            val file = dialog.file
            if (dir != null && file != null) {
                selectedPath = File(dir, file).absolutePath
            }
            dialog.dispose()
        }
    }
    selectedPath
}
