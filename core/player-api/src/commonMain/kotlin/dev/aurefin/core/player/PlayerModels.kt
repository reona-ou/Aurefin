package dev.aurefin.core.player

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.roundToInt

enum class VideoAspectMode(
    val shortCode: String,
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    val mpvAspectOverride: String,
    val mpvPanscan: Double,
    val mpvKeepAspect: Boolean = true,
) {
    FIT(
        shortCode = "fit",
        labelZh = "适应",
        labelEn = "Fit",
        labelJa = "画面に合わせる",
        mpvAspectOverride = "-1",
        mpvPanscan = 0.0,
    ),
    FILL(
        shortCode = "fill",
        labelZh = "铺满裁剪",
        labelEn = "Fill & Crop",
        labelJa = "画面いっぱいに切り抜き",
        mpvAspectOverride = "-1",
        mpvPanscan = 1.0,
    ),
    STRETCH(
        shortCode = "stretch",
        labelZh = "拉伸",
        labelEn = "Stretch",
        labelJa = "引き伸ばし",
        mpvAspectOverride = "-1",
        mpvPanscan = 0.0,
        mpvKeepAspect = false,
    ),
    RATIO_16_9(
        shortCode = "16:9",
        labelZh = "16:9",
        labelEn = "16:9",
        labelJa = "16:9",
        mpvAspectOverride = "16:9",
        mpvPanscan = 0.0,
    ),
    RATIO_4_3(
        shortCode = "4:3",
        labelZh = "4:3",
        labelEn = "4:3",
        labelJa = "4:3",
        mpvAspectOverride = "4:3",
        mpvPanscan = 0.0,
    ),
    RATIO_21_9(
        shortCode = "21:9",
        labelZh = "21:9",
        labelEn = "21:9",
        labelJa = "21:9",
        mpvAspectOverride = "21:9",
        mpvPanscan = 0.0,
    ),
    ;

    val displayLabel: String
        get() = PlayerI18n.pick(labelZh, labelEn, labelJa)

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
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val descZh: String,
    private val descEn: String,
    private val descJa: String,
) {
    HARDWARE_DIRECT(
        shortCode = "hw-direct",
        labelZh = "硬件解码 (零拷贝)",
        labelEn = "Hardware Decode (Zero-Copy)",
        labelJa = "ハードウェアデコード (ゼロコピー)",
        descZh = "首选硬件解码，GPU 直出无内存回拷",
        descEn = "Prefer zero-copy GPU hardware decoding with no CPU readback",
        descJa = "GPU 直接出力のハードウェアデコードを優先（CPU コピーなし）",
    ),
    HARDWARE_COPY(
        shortCode = "hw-copy",
        labelZh = "硬件解码 (Copy)",
        labelEn = "Hardware Decode (Copy)",
        labelJa = "ハードウェアデコード (コピー)",
        descZh = "驱动异常或特殊滤镜时的兼容回退模式",
        descEn = "Compatibility fallback for driver issues or special video filters",
        descJa = "ドライバ不具合や特殊フィルタ利用時の互換モード",
    ),
    AUTO_SAFE(
        shortCode = "auto-safe",
        labelZh = "自动安全",
        labelEn = "Auto Safe",
        labelJa = "自動（安全）",
        descZh = "由播放引擎自动选择最稳妥的硬件解码器",
        descEn = "Let the player automatically pick the safest hardware decoder",
        descJa = "プレーヤーが最も安定したハードウェアデコーダーを自動選択",
    ),
    SOFTWARE(
        shortCode = "software",
        labelZh = "软件解码",
        labelEn = "Software Decode",
        labelJa = "ソフトウェアデコード",
        descZh = "纯 CPU 解码，仅作故障排查使用",
        descEn = "CPU-only decoding for troubleshooting",
        descJa = "CPU のみでデコード（トラブルシューティング用）",
    ),
    ;

    val displayLabel: String
        get() = PlayerI18n.pick(labelZh, labelEn, labelJa)

    val description: String
        get() = PlayerI18n.pick(descZh, descEn, descJa)

    companion object {
        fun fromShortCode(raw: String?): HardwareDecodeMode {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.shortCode == normalized } ?: HARDWARE_DIRECT
        }
    }
}

enum class DesktopRenderQualityMode(
    val shortCode: String,
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val descZh: String,
    private val descEn: String,
    private val descJa: String,
) {
    FAST(
        shortCode = "fast",
        labelZh = "节能流畅（默认）",
        labelEn = "Fast & Efficient (Default)",
        labelJa = "省電力・滑らか（標準）",
        descZh = "启用轻量双线性缩放与快速色调映射，显著降低 4K HDR10 GPU 占用与掉帧",
        descEn = "Lightweight scaling and fast tone mapping to minimize 4K HDR10 GPU load and frame drops",
        descJa = "軽量スケーリングと高速トーンマッピングで 4K HDR10 の GPU 負荷とコマ落ちを軽減",
    ),
    BALANCED(
        shortCode = "balanced",
        labelZh = "均衡画质",
        labelEn = "Balanced",
        labelJa = "バランス",
        descZh = "保留 spline36 缩放与 bt.2446a 色调映射，关闭额外重型后处理",
        descEn = "Keeps spline36 scaling and bt.2446a tone mapping without heavy post-processing",
        descJa = "spline36 スケーリングと bt.2446a トーンマッピングを維持し重い後処理を無効化",
    ),
    HIGH_QUALITY(
        shortCode = "high_quality",
        labelZh = "极致画质",
        labelEn = "High Quality",
        labelJa = "高画質",
        descZh = "启用高质量缩放、色度上采样、抗混叠降采样与高精度抖动（GPU 占用较高）",
        descEn = "Enables high-quality scaling, chroma upscaling, anti-ringing, and precision dithering (higher GPU usage)",
        descJa = "高品質スケーリング・クロマアップサンプリング・高精度ディザを有効化（GPU 負荷高）",
    );

    val displayLabel: String
        get() = PlayerI18n.pick(labelZh, labelEn, labelJa)

    val description: String
        get() = PlayerI18n.pick(descZh, descEn, descJa)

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
