package dev.aurefin.core.player

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

enum class PlayerPlaybackStatus {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    BUFFERING,
    ENDED,
    ERROR,
}

/**
 * Platform-neutral hardware decode preference mapped by each concrete player backend
 * (e.g., `d3d11va` / `d3d11va-copy` on Windows libmpv, MediaCodec on Android).
 */
enum class HardwareDecodeMode(
    val shortCode: String,
    val displayLabel: String,
    val description: String,
) {
    HARDWARE_DIRECT(
        shortCode = "hw-direct",
        displayLabel = "硬件解码 (零拷贝)",
        description = "首选硬件解码，GPU 直出无内存回拷",
    ),
    HARDWARE_COPY(
        shortCode = "hw-copy",
        displayLabel = "硬件解码 (Copy)",
        description = "驱动异常或特殊滤镜时的兼容回退模式",
    ),
    AUTO_SAFE(
        shortCode = "auto-safe",
        displayLabel = "自动安全",
        description = "由播放引擎自动选择最稳妥的硬件解码器",
    ),
    SOFTWARE(
        shortCode = "software",
        displayLabel = "软件解码",
        description = "纯 CPU 解码，仅作故障排查使用",
    ),
    ;

    companion object {
        fun fromShortCode(raw: String?): HardwareDecodeMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.shortCode == normalized } ?: HARDWARE_DIRECT
        }
    }
}

data class ExternalSubtitleSource(
    val url: String,
    val title: String,
    val language: String? = null,
    val isDefault: Boolean = false,
)

data class MediaLoadOptions(
    val url: String,
    val startSeconds: Double = 0.0,
    val httpHeaders: Map<String, String> = emptyMap(),
    val externalSubtitles: List<ExternalSubtitleSource> = emptyList(),
    val preferredAudioTrackOrder: Int? = null,
    val preferredSubtitleTrackOrder: Int? = null,
    val disableSubtitles: Boolean = false,
)

/**
 * High-frequency playback clock state isolated into its own StateFlow so updating
 * playback position never triggers recomposition of the surrounding player OSD or drawers.
 */
data class PlayerTimeState(
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val bufferedSeconds: Double = 0.0,
) {
    val progressFraction: Float
        get() = if (durationSeconds > 0.0) {
            (positionSeconds / durationSeconds).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }

    val bufferedFraction: Float
        get() = if (durationSeconds > 0.0) {
            ((positionSeconds + bufferedSeconds) / durationSeconds).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

/**
 * Low-frequency transport & decoder diagnostics state shared across all player backends.
 */
data class PlayerEngineState(
    val isReady: Boolean = false,
    val isNativeAvailable: Boolean = false,
    val status: PlayerPlaybackStatus = PlayerPlaybackStatus.IDLE,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val volume: Int = 100,
    val loudnessBoostEnabled: Boolean = true,
    val speed: Double = 1.0,
    val hardwareDecoder: String = "auto",
    val configuredHwdec: HardwareDecodeMode = HardwareDecodeMode.HARDWARE_DIRECT,
    val videoCodec: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val fps: Double = 0.0,
    val backendName: String = "unknown",
    val libraryPath: String? = null,
    val unavailableReason: String? = null,
    val errorMessage: String? = null,
)

/**
 * Isolated real-time playback telemetry ("Stats for Nerds") state so frequent bitrate/drop-frame
 * updates only recompose the stats card when visible.
 */
data class PlayerStatsState(
    val videoFormat: String? = null,
    val videoCodec: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val pixelFormat: String? = null,
    val hwPixelFormat: String? = null,
    val colorPrimaries: String? = null,
    val colorGamma: String? = null,
    val containerFps: Double = 0.0,
    val estimatedFps: Double = 0.0,
    val displayFps: Double = 0.0,
    val videoBitrateBps: Long = 0L,
    val audioCodec: String? = null,
    val audioChannels: Int = 0,
    val audioSampleRate: Int = 0,
    val audioBitrateBps: Long = 0L,
    val droppedFramesVo: Long = 0L,
    val droppedFramesDecoder: Long = 0L,
    val hwdecCurrent: String = "auto",
)

enum class PlayerTrackType {
    AUDIO,
    SUBTITLE,
    VIDEO,
}

data class PlayerTrack(
    val id: Int,
    val type: PlayerTrackType,
    val title: String,
    val language: String? = null,
    val codec: String? = null,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
    val isSelected: Boolean = false,
) {
    val isAssOrSsa: Boolean
        get() = codec?.lowercase() in setOf("ass", "ssa", "substation")
}

data class PlayerTrackState(
    val audioTracks: ImmutableList<PlayerTrack> = persistentListOf(),
    val subtitleTracks: ImmutableList<PlayerTrack> = persistentListOf(),
    val activeAudioId: Int? = null,
    val activeSubtitleId: Int? = null,
)

sealed interface PlayerEvent {
    data object FileLoaded : PlayerEvent
    data class EndFile(val reason: String, val errorCode: Int = 0) : PlayerEvent
    data object VideoReconfig : PlayerEvent
    data class Error(val message: String) : PlayerEvent
}
