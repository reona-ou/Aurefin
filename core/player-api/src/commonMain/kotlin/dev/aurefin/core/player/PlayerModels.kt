package dev.aurefin.core.player

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.roundToInt

enum class VideoAspectMode(
    val shortCode: String,
    val displayLabel: String,
    val mpvAspectOverride: String,
    val mpvPanscan: Double,
    val mpvKeepAspect: Boolean = true,
) {
    FIT(
        shortCode = "fit",
        displayLabel = "适应",
        mpvAspectOverride = "-1",
        mpvPanscan = 0.0,
    ),
    FILL(
        shortCode = "fill",
        displayLabel = "铺满裁剪",
        mpvAspectOverride = "-1",
        mpvPanscan = 1.0,
    ),
    STRETCH(
        shortCode = "stretch",
        displayLabel = "拉伸",
        mpvAspectOverride = "-1",
        mpvPanscan = 0.0,
        mpvKeepAspect = false,
    ),
    RATIO_16_9(
        shortCode = "16:9",
        displayLabel = "16:9",
        mpvAspectOverride = "16:9",
        mpvPanscan = 0.0,
    ),
    RATIO_4_3(
        shortCode = "4:3",
        displayLabel = "4:3",
        mpvAspectOverride = "4:3",
        mpvPanscan = 0.0,
    ),
    RATIO_21_9(
        shortCode = "21:9",
        displayLabel = "21:9",
        mpvAspectOverride = "21:9",
        mpvPanscan = 0.0,
    ),
    ;

    companion object {
        fun fromShortCode(raw: String?): VideoAspectMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.shortCode == normalized } ?: FIT
        }
    }
}

data class SubtitleStyle(
    val scale: Float = 1.0f,
    val verticalPosition: Int = 95,
    val backgroundAlpha: Float = 0.0f,
) {
    fun normalized(): SubtitleStyle = SubtitleStyle(
        scale = scale.coerceIn(0.5f, 2.5f),
        verticalPosition = verticalPosition.coerceIn(10, 100),
        backgroundAlpha = backgroundAlpha.coerceIn(0f, 1f),
    )

    /**
     * Converts [backgroundAlpha] to mpv's `#AARRGGBB` hex string for `sub-back-color`.
     */
    fun toMpvBackColor(): String {
        val alphaByte = (backgroundAlpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        val hex = alphaByte.toString(16).uppercase().padStart(2, '0')
        return "#${hex}000000"
    }

    companion object {
        val STANDARD = SubtitleStyle(scale = 1.0f, verticalPosition = 95, backgroundAlpha = 0.0f)
        val LARGE = SubtitleStyle(scale = 1.25f, verticalPosition = 92, backgroundAlpha = 0.0f)
        val BOXED = SubtitleStyle(scale = 1.05f, verticalPosition = 94, backgroundAlpha = 0.65f)
    }
}

/**
 * Computed rectangle of the actual rendered video content inside an arbitrary container
 * (covering letterbox on taller screens like 16:10/4:3/9:16 and pillarbox on wider screens
 * like 20:9/21:9 phones or 4:3 content on 16:9 TVs).
 */
data class FittedVideoBounds(
    val leftInset: Float,
    val rightInset: Float,
    val topInset: Float,
    val bottomInset: Float,
    val renderedWidth: Float,
    val renderedHeight: Float,
)

fun computeFittedVideoBounds(
    containerWidth: Float,
    containerHeight: Float,
    videoWidth: Int,
    videoHeight: Int,
    aspectMode: VideoAspectMode = VideoAspectMode.FIT,
): FittedVideoBounds {
    val safeW = containerWidth.coerceAtLeast(0f)
    val safeH = containerHeight.coerceAtLeast(0f)
    if (safeW <= 0f || safeH <= 0f ||
        aspectMode == VideoAspectMode.STRETCH ||
        aspectMode == VideoAspectMode.FILL ||
        videoWidth <= 0 || videoHeight <= 0
    ) {
        return FittedVideoBounds(0f, 0f, 0f, 0f, safeW, safeH)
    }
    val targetAspect = when (aspectMode) {
        VideoAspectMode.RATIO_16_9 -> 16f / 9f
        VideoAspectMode.RATIO_4_3 -> 4f / 3f
        VideoAspectMode.RATIO_21_9 -> 21f / 9f
        else -> videoWidth.toFloat() / videoHeight.toFloat()
    }
    val containerAspect = safeW / safeH
    return if (targetAspect > containerAspect) {
        // Letterbox: top & bottom black bars
        val renderedH = (safeW / targetAspect).coerceIn(0f, safeH)
        val bar = ((safeH - renderedH) * 0.5f).coerceAtLeast(0f)
        FittedVideoBounds(
            leftInset = 0f,
            rightInset = 0f,
            topInset = bar,
            bottomInset = bar,
            renderedWidth = safeW,
            renderedHeight = renderedH,
        )
    } else if (targetAspect < containerAspect) {
        // Pillarbox: left & right black bars
        val renderedW = (safeH * targetAspect).coerceIn(0f, safeW)
        val bar = ((safeW - renderedW) * 0.5f).coerceAtLeast(0f)
        FittedVideoBounds(
            leftInset = bar,
            rightInset = bar,
            topInset = 0f,
            bottomInset = 0f,
            renderedWidth = renderedW,
            renderedHeight = safeH,
        )
    } else {
        FittedVideoBounds(0f, 0f, 0f, 0f, safeW, safeH)
    }
}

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

enum class DesktopRenderQualityMode(
    val shortCode: String,
    val displayLabel: String,
    val description: String,
) {
    FAST(
        shortCode = "fast",
        displayLabel = "节能流畅（默认）",
        description = "启用轻量双线性缩放与快速色调映射，显著降低 4K HDR10 GPU 占用与掉帧",
    ),
    BALANCED(
        shortCode = "balanced",
        displayLabel = "均衡画质",
        description = "保留 spline36 缩放与 bt.2446a 色调映射，关闭额外重型后处理",
    ),
    HIGH_QUALITY(
        shortCode = "high_quality",
        displayLabel = "极致画质",
        description = "启用高质量缩放、色度上采样、抗混叠降采样与高精度抖动（GPU 占用较高）",
    );

    companion object {
        fun fromShortCode(raw: String?): DesktopRenderQualityMode =
            when (raw?.trim()?.lowercase()) {
                "balanced" -> BALANCED
                "high_quality", "quality", "high" -> HIGH_QUALITY
                else -> FAST
            }
    }
}

data class ExternalSubtitleSource(
    val url: String,
    val title: String,
    val language: String? = null,
    val isDefault: Boolean = false,
)

data class SubtitleFontAttachment(
    val fileName: String,
    val url: String,
)

data class MediaLoadOptions(
    val url: String,
    val startSeconds: Double = 0.0,
    val httpHeaders: Map<String, String> = emptyMap(),
    val externalSubtitles: List<ExternalSubtitleSource> = emptyList(),
    val fontAttachments: List<SubtitleFontAttachment> = emptyList(),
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
    val hdrComputePeakEnabled: Boolean = false,
    val renderQualityMode: DesktopRenderQualityMode = DesktopRenderQualityMode.FAST,
    val subtitleDelaySeconds: Double = 0.0,
    val subtitleStyle: SubtitleStyle = SubtitleStyle.STANDARD,
    val aspectRatioMode: VideoAspectMode = VideoAspectMode.FIT,
    val videoCodec: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val fps: Double = 0.0,
    val backendName: String = "unknown",
    val libraryPath: String? = null,
    val unavailableReason: String? = null,
    val errorMessage: String? = null,
) {
    /**
     * Whether the host platform should inhibit automatic display sleep / screen timeout.
     * Active while playing, loading, or buffering; released on pause, end, idle, or error.
     */
    val shouldKeepScreenOn: Boolean
        get() = isPlaying ||
            status == PlayerPlaybackStatus.PLAYING ||
            status == PlayerPlaybackStatus.BUFFERING ||
            status == PlayerPlaybackStatus.LOADING
}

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
    val videoBitrateIsMuxed: Boolean = false,
    val videoBitrateMeasured: Boolean = false,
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
