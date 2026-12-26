package dev.aurefin.core.player

/**
 * Inbound transport control commands received from the OS media controller
 * (e.g., Windows System Media Transport Controls / Bluetooth headset / keyboard media keys).
 */
sealed interface SmtcCommand {
    data object Play : SmtcCommand
    data object Pause : SmtcCommand
    data object Stop : SmtcCommand
    data object Next : SmtcCommand
    data object Previous : SmtcCommand
    data object FastForward : SmtcCommand
    data object Rewind : SmtcCommand
    data class SeekTo(val positionSeconds: Double) : SmtcCommand
}

enum class SmtcPlaybackStatus(val winrtValue: Int) {
    CLOSED(0),
    CHANGING(1),
    STOPPED(2),
    PLAYING(3),
    PAUSED(4),
}

data class SmtcMetadata(
    val title: String,
    val subtitle: String? = null,
    val thumbnailUrl: String? = null,
)

data class SmtcPlaybackState(
    val status: SmtcPlaybackStatus = SmtcPlaybackStatus.CLOSED,
    val canNext: Boolean = false,
    val canPrevious: Boolean = false,
    val playbackRate: Double = 1.0,
)

data class SmtcTimeline(
    val positionSeconds: Double,
    val durationSeconds: Double,
)

/**
 * Platform-agnostic bridge to OS-level media transport controls.
 * On Windows 10/11 (x64 & ARM64), backed by WinRT SystemMediaTransportControls via JNA.
 */
interface SystemMediaControls {
    val isSupported: Boolean

    fun attach(windowHwnd: Long, onCommand: (SmtcCommand) -> Unit)
    fun updateMetadata(metadata: SmtcMetadata)
    fun updatePlaybackState(state: SmtcPlaybackState)
    fun updateTimeline(timeline: SmtcTimeline, force: Boolean = false)
    fun clear()
    fun close()

    companion object {
        fun createDefault(): SystemMediaControls {
            val isWindows = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
            return if (isWindows) WindowsSmtcController() else NoOpSystemMediaControls
        }
    }
}

object NoOpSystemMediaControls : SystemMediaControls {
    override val isSupported: Boolean = false
    override fun attach(windowHwnd: Long, onCommand: (SmtcCommand) -> Unit) = Unit
    override fun updateMetadata(metadata: SmtcMetadata) = Unit
    override fun updatePlaybackState(state: SmtcPlaybackState) = Unit
    override fun updateTimeline(timeline: SmtcTimeline, force: Boolean) = Unit
    override fun clear() = Unit
    override fun close() = Unit
}
