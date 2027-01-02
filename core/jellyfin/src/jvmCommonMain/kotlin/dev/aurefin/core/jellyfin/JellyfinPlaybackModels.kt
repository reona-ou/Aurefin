package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.jellyfin.sdk.model.api.CodecProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.DirectPlayProfile
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.EncodingContext
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.ProfileCondition
import org.jellyfin.sdk.model.api.ProfileConditionType
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.api.SubtitleProfile
import org.jellyfin.sdk.model.api.TranscodeSeekInfo
import org.jellyfin.sdk.model.api.TranscodingProfile
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class JellyfinPlayMethod(val sdkMethod: PlayMethod, val displayLabel: String) {
    DIRECT_PLAY(PlayMethod.DIRECT_PLAY, "Direct Play"),
    DIRECT_STREAM(PlayMethod.DIRECT_STREAM, "Direct Stream"),
    TRANSCODE(PlayMethod.TRANSCODE, "Transcode"),
}

enum class PlaybackCodecPreference(
    val code: String,
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val descZh: String,
    private val descEn: String,
    private val descJa: String,
    private val badgeZh: String,
    private val badgeEn: String,
    private val badgeJa: String,
    val allowSoftwareDirectPlay: Boolean = false,
) {
    AUTO(
        code = "auto",
        labelZh = "自动",
        labelEn = "Auto",
        labelJa = "自動",
        descZh = "优先直连原画；需要转码时按客户机与服务端支持依次选择 AV1 → HEVC → AVC",
        descEn = "Prefer Direct Play; when transcoding is needed, pick AV1 → HEVC → AVC by support",
        descJa = "ダイレクト再生を優先し、変換時は対応状況に応じて AV1 → HEVC → AVC を選択",
        badgeZh = "推荐",
        badgeEn = "Recommended",
        badgeJa = "推奨",
    ),
    FORCE_DIRECT(
        code = "direct_force",
        labelZh = "强制原画直出",
        labelEn = "Force Direct Play",
        labelJa = "強制ダイレクト再生",
        descZh = "忽略硬解与码率限制直接播放原画，无硬解时自动回落软解",
        descEn = "Play original stream ignoring hardware/bitrate caps; falls back to software decode if needed",
        descJa = "ハードウェア・ビットレート制限を無視して原画再生（非対応時はソフトデコード）",
        badgeZh = "原画",
        badgeEn = "Original",
        badgeJa = "原画",
        allowSoftwareDirectPlay = true,
    ),
    AV1(
        code = "av1",
        labelZh = "AV1",
        labelEn = "AV1",
        labelJa = "AV1",
        descZh = "优先直连/转码为 AV1（服务端不支持时自动回落 HEVC / AVC）",
        descEn = "Prefer AV1 direct play or transcoding (falls back to HEVC / AVC if unsupported)",
        descJa = "AV1 を優先（サーバー非対応時は HEVC / AVC へ自動フォールバック）",
        badgeZh = "AV1",
        badgeEn = "AV1",
        badgeJa = "AV1",
    ),
    HEVC(
        code = "hevc",
        labelZh = "HEVC (H.265)",
        labelEn = "HEVC (H.265)",
        labelJa = "HEVC (H.265)",
        descZh = "优先直连/转码为 HEVC（服务端不支持时自动回落 AVC）",
        descEn = "Prefer HEVC direct play or transcoding (falls back to AVC if unsupported)",
        descJa = "HEVC を優先（サーバー非対応時は AVC へ自動フォールバック）",
        badgeZh = "HEVC",
        badgeEn = "HEVC",
        badgeJa = "HEVC",
    ),
    H264(
        code = "h264",
        labelZh = "AVC (H.264)",
        labelEn = "AVC (H.264)",
        labelJa = "AVC (H.264)",
        descZh = "优先直连/转码为 H.264（兼容性最佳）",
        descEn = "Prefer H.264 direct play or transcoding for maximum compatibility",
        descJa = "互換性が最も高い H.264 を優先",
        badgeZh = "H.264",
        badgeEn = "H.264",
        badgeJa = "H.264",
    );

    val displayLabel: String
        get() = JellyfinI18n.pick(labelZh, labelEn, labelJa)

    val description: String
        get() = JellyfinI18n.pick(descZh, descEn, descJa)

    val badge: String
        get() = JellyfinI18n.pick(badgeZh, badgeEn, badgeJa)

    companion object {
        fun fromCode(code: String?): PlaybackCodecPreference =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: AUTO

        fun fromPreset(preset: PlaybackQualityPreset): PlaybackCodecPreference =
            if (preset.allowSoftwareDirectPlay) FORCE_DIRECT else AUTO
    }
}

enum class PlaybackBitrateLimit(
    val code: String,
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val descZh: String,
    private val descEn: String,
    private val descJa: String,
    private val badgeZh: String,
    private val badgeEn: String,
    private val badgeJa: String,
    val maxBitrateBps: Int,
    val maxHeight: Int? = null,
) {
    AUTO(
        code = "auto",
        labelZh = "自动（不限）",
        labelEn = "Auto (Unlimited)",
        labelJa = "自動（無制限）",
        descZh = "不限制码率（上限 140 Mbps）",
        descEn = "No bitrate cap (up to 140 Mbps)",
        descJa = "ビットレート制限なし（上限 140 Mbps）",
        badgeZh = "自动",
        badgeEn = "Auto",
        badgeJa = "自動",
        maxBitrateBps = 140_000_000,
    ),
    LIMIT_120M("120m", "120 Mbps", "120 Mbps", "120 Mbps", "", "", "", "120M", "120M", "120M", 120_000_000),
    LIMIT_100M("100m", "100 Mbps", "100 Mbps", "100 Mbps", "", "", "", "100M", "100M", "100M", 100_000_000),
    LIMIT_80M("80m", "80 Mbps", "80 Mbps", "80 Mbps", "", "", "", "80M", "80M", "80M", 80_000_000),
    LIMIT_60M("60m", "60 Mbps", "60 Mbps", "60 Mbps", "", "", "", "60M", "60M", "60M", 60_000_000),
    LIMIT_40M("40m", "40 Mbps", "40 Mbps", "40 Mbps", "", "", "", "40M", "40M", "40M", 40_000_000),
    LIMIT_30M("30m", "30 Mbps", "30 Mbps", "30 Mbps", "", "", "", "30M", "30M", "30M", 30_000_000),
    LIMIT_20M("20m", "20 Mbps", "20 Mbps", "20 Mbps", "", "", "", "20M", "20M", "20M", 20_000_000),
    LIMIT_16M("16m", "16 Mbps", "16 Mbps", "16 Mbps", "", "", "", "16M", "16M", "16M", 16_000_000),
    LIMIT_12M("12m", "12 Mbps", "12 Mbps", "12 Mbps", "", "", "", "12M", "12M", "12M", 12_000_000),
    LIMIT_10M("10m", "10 Mbps", "10 Mbps", "10 Mbps", "", "", "", "10M", "10M", "10M", 10_000_000),
    LIMIT_8M("8m", "8 Mbps", "8 Mbps", "8 Mbps", "", "", "", "8M", "8M", "8M", 8_000_000),
    LIMIT_6M("6m", "6 Mbps", "6 Mbps", "6 Mbps", "", "", "", "6M", "6M", "6M", 6_000_000),
    LIMIT_4M("4m", "4 Mbps", "4 Mbps", "4 Mbps", "", "", "", "4M", "4M", "4M", 4_000_000),
    LIMIT_3M("3m", "3 Mbps", "3 Mbps", "3 Mbps", "", "", "", "3M", "3M", "3M", 3_000_000),
    LIMIT_2M("2m", "2 Mbps", "2 Mbps", "2 Mbps", "", "", "", "2M", "2M", "2M", 2_000_000),
    LIMIT_1M("1m", "1 Mbps", "1 Mbps", "1 Mbps", "", "", "", "1M", "1M", "1M", 1_000_000);

    val displayLabel: String
        get() = JellyfinI18n.pick(labelZh, labelEn, labelJa)

    val description: String
        get() = JellyfinI18n.pick(descZh, descEn, descJa)

    val badge: String
        get() = JellyfinI18n.pick(badgeZh, badgeEn, badgeJa)

    companion object {
        fun fromCode(code: String?): PlaybackBitrateLimit =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: AUTO

        fun fromPreset(preset: PlaybackQualityPreset): PlaybackBitrateLimit = when (preset) {
            PlaybackQualityPreset.TRANSCODE_1080P_12M -> LIMIT_12M
            PlaybackQualityPreset.TRANSCODE_720P_6M -> LIMIT_6M
            PlaybackQualityPreset.AUTO_HARDWARE, PlaybackQualityPreset.DIRECT_PLAY_FORCE -> AUTO
        }
    }
}

enum class PlaybackQualityPreset(
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val descZh: String,
    private val descEn: String,
    private val descJa: String,
    private val badgeZh: String,
    private val badgeEn: String,
    private val badgeJa: String,
    val maxBitrateBps: Int,
    val maxHeight: Int?,
    val allowSoftwareDirectPlay: Boolean,
) {
    AUTO_HARDWARE(
        labelZh = "自动（按本机硬解能力）",
        labelEn = "Auto (Hardware Capability)",
        labelJa = "自動（端末ハードウェア対応）",
        descZh = "本机硬解支持的格式直出；不支持的格式（如 H.264 10-bit、无硬解 AV1）自动由 Jellyfin 转码",
        descEn = "Direct Play supported codecs; unsupported formats are automatically transcoded by Jellyfin",
        descJa = "対応形式はダイレクト再生、非対応形式は Jellyfin が自動変換します",
        badgeZh = "推荐",
        badgeEn = "Recommended",
        badgeJa = "推奨",
        maxBitrateBps = 140_000_000,
        maxHeight = null,
        allowSoftwareDirectPlay = false,
    ),
    DIRECT_PLAY_FORCE(
        labelZh = "强制原画直出",
        labelEn = "Force Direct Play",
        labelJa = "強制ダイレクト再生",
        descZh = "所有格式均优先直接播放原画，不支持硬解时自动回落软解",
        descEn = "Direct Play all formats, falling back to software decoding when unsupported",
        descJa = "すべての形式を原画再生優先（非対応時はソフトデコード）",
        badgeZh = "原画",
        badgeEn = "Original",
        badgeJa = "原画",
        maxBitrateBps = 140_000_000,
        maxHeight = null,
        allowSoftwareDirectPlay = true,
    ),
    TRANSCODE_1080P_12M(
        labelZh = "1080p · 12 Mbps",
        labelEn = "1080p · 12 Mbps",
        labelJa = "1080p · 12 Mbps",
        descZh = "限制分辨率与码率，超出上限时由 Jellyfin 服务端实时转码",
        descEn = "Cap resolution and bitrate; Jellyfin transcodes streams above the limit",
        descJa = "解像度とビットレートを制限し、上限超過時はサーバーでリアルタイム変換",
        badgeZh = "1080p",
        badgeEn = "1080p",
        badgeJa = "1080p",
        maxBitrateBps = 12_000_000,
        maxHeight = 1080,
        allowSoftwareDirectPlay = false,
    ),
    TRANSCODE_720P_6M(
        labelZh = "720p · 6 Mbps",
        labelEn = "720p · 6 Mbps",
        labelJa = "720p · 6 Mbps",
        descZh = "省流量/弱网模式，超出上限时由 Jellyfin 服务端实时转码",
        descEn = "Data-saver mode for slower networks; Jellyfin transcodes streams above the limit",
        descJa = "通信量節約・低速回線モード（上限超過時はサーバーで変換）",
        badgeZh = "720p",
        badgeEn = "720p",
        badgeJa = "720p",
        maxBitrateBps = 6_000_000,
        maxHeight = 720,
        allowSoftwareDirectPlay = false,
    );

    val displayLabel: String
        get() = JellyfinI18n.pick(labelZh, labelEn, labelJa)

    val description: String
        get() = JellyfinI18n.pick(descZh, descEn, descJa)

    val badge: String
        get() = JellyfinI18n.pick(badgeZh, badgeEn, badgeJa)
}

/**
 * Platform-agnostic snapshot of the current client GPU's hardware decode capabilities,
 * populated on startup from Windows D3D11 Video (`ID3D11VideoDevice`).
 */
data class ClientHardwareDecodeCapabilities(
    val adapterName: String? = null,
    val probedByHardwareApi: Boolean = false,
    val h264: Boolean = true,
    val h264Bit10: Boolean = false,
    val hevc: Boolean = true,
    val hevc10Bit: Boolean = true,
    val av1: Boolean = false,
    val av1Bit10: Boolean = false,
    val vp9: Boolean = true,
    val vp9Bit10: Boolean = false,
    val vp8: Boolean = false,
    val mpeg2: Boolean = false,
    val vc1: Boolean = false,
    val maxWidth: Int = 3840,
    val maxHeight: Int = 2160,
) {
    fun summaryLabel(): String {
        val codecs = buildList {
            if (h264) add(if (h264Bit10) "H.264 10-bit" else "H.264 8-bit")
            if (hevc) add(if (hevc10Bit) "HEVC 10-bit" else "HEVC 8-bit")
            if (av1) add(if (av1Bit10) "AV1 10-bit" else "AV1 8-bit")
            if (vp9) add(if (vp9Bit10) "VP9 10-bit" else "VP9 8-bit")
        }.joinToString(" / ").ifBlank { JellyfinI18n.pick("无硬解", "Software Only", "ハードウェア非対応") }
        val res = when {
            maxWidth >= 7680 -> "8K"
            maxWidth >= 3840 -> "4K"
            else -> "1080p"
        }
        val gpu = adapterName?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
        return "$gpu$codecs ($res)"
    }
}

data class JellyfinExternalSubtitle(
    val streamIndex: Int,
    val title: String,
    val language: String?,
    val codec: String?,
    val deliveryUrl: String,
    val isDefault: Boolean,
    val isForced: Boolean,
)

data class JellyfinFontAttachment(
    val fileName: String,
    val mimeType: String?,
    val deliveryUrl: String,
)

data class JellyfinChapterMarker(
    val name: String,
    val startSeconds: Double,
)

enum class JellyfinMediaSegmentType(
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val skipZh: String,
    private val skipEn: String,
    private val skipJa: String,
    private val toastZh: String,
    private val toastEn: String,
    private val toastJa: String,
) {
    INTRO(
        labelZh = "片头",
        labelEn = "Intro",
        labelJa = "オープニング",
        skipZh = "跳过片头",
        skipEn = "Skip Intro",
        skipJa = "OP をスキップ",
        toastZh = "已自动跳过片头",
        toastEn = "Skipped intro",
        toastJa = "OP を自動スキップしました",
    ),
    OUTRO(
        labelZh = "片尾",
        labelEn = "Outro",
        labelJa = "エンディング",
        skipZh = "跳过片尾",
        skipEn = "Skip Outro",
        skipJa = "ED をスキップ",
        toastZh = "已自动跳过片尾",
        toastEn = "Skipped outro",
        toastJa = "ED を自動スキップしました",
    ),
    RECAP(
        labelZh = "前情回顾",
        labelEn = "Recap",
        labelJa = "あらすじ",
        skipZh = "跳过前情回顾",
        skipEn = "Skip Recap",
        skipJa = "あらすじをスキップ",
        toastZh = "已自动跳过前情回顾",
        toastEn = "Skipped recap",
        toastJa = "あらすじを自動スキップしました",
    ),
    PREVIEW(
        labelZh = "下集预告",
        labelEn = "Preview",
        labelJa = "次回予告",
        skipZh = "跳过预告",
        skipEn = "Skip Preview",
        skipJa = "予告をスキップ",
        toastZh = "已自动跳过预告",
        toastEn = "Skipped preview",
        toastJa = "予告を自動スキップしました",
    ),
    COMMERCIAL(
        labelZh = "广告",
        labelEn = "Commercial",
        labelJa = "広告",
        skipZh = "跳过广告",
        skipEn = "Skip Ad",
        skipJa = "広告をスキップ",
        toastZh = "已自动跳过广告",
        toastEn = "Skipped ad",
        toastJa = "広告を自動スキップしました",
    );

    val displayLabel: String
        get() = JellyfinI18n.pick(labelZh, labelEn, labelJa)

    val skipActionLabel: String
        get() = JellyfinI18n.pick(skipZh, skipEn, skipJa)

    val autoSkippedToast: String
        get() = JellyfinI18n.pick(toastZh, toastEn, toastJa)
}

data class JellyfinMediaSegment(
    val id: String,
    val type: JellyfinMediaSegmentType,
    val startSeconds: Double,
    val endSeconds: Double,
) {
    val durationSeconds: Double
        get() = (endSeconds - startSeconds).coerceAtLeast(0.0)

    fun contains(positionSeconds: Double): Boolean {
        if (endSeconds <= startSeconds + 0.5) return false
        return positionSeconds >= startSeconds && positionSeconds < (endSeconds - 0.5)
    }
}

data class JellyfinPlaybackPlan(
    val itemId: String,
    val playSessionId: String,
    val mediaSourceId: String,
    val streamUrl: String,
    val authHeader: String?,
    val playMethod: JellyfinPlayMethod,
    val container: String?,
    val streamContainer: String? = null,
    val videoResolution: String?,
    val videoRange: String?,
    val videoCodec: String?,
    val runtimeTicks: Long,
    val sourceVideoBitrateBps: Long? = null,
    val audioTracks: ImmutableList<JellyfinStreamTrack> = persistentListOf(),
    val subtitleTracks: ImmutableList<JellyfinStreamTrack> = persistentListOf(),
    val externalSubtitles: ImmutableList<JellyfinExternalSubtitle> = persistentListOf(),
    val fontAttachments: ImmutableList<JellyfinFontAttachment> = persistentListOf(),
    val selectedAudioStreamIndex: Int? = null,
    val selectedSubtitleStreamIndex: Int? = null,
    val chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
    val transcodeReasons: ImmutableList<String> = persistentListOf(),
    val qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
    val codecPreference: PlaybackCodecPreference = PlaybackCodecPreference.AUTO,
    val bitrateLimit: PlaybackBitrateLimit = PlaybackBitrateLimit.AUTO,
    val trickplay: JellyfinTrickplayInfo? = null,
    val serverBaseUrl: String? = null,
) {
    /**
     * Human-readable transport + actual delivery container label (e.g. `Direct Play · MKV`
     * or `Transcode · HLS / TS`), avoiding showing the source container when transcoding.
     */
    val transportContainerLabel: String
        get() = listOfNotNull(playMethod.displayLabel, streamContainer ?: container)
            .joinToString(" · ")
            .ifBlank { "-" }

    /**
     * Returns the Jellyfin-reported bitrate (bps) for the specified or initially selected audio
     * track, used as a transparent fallback when the decoder/demuxer lacks bitrate metadata.
     */
    fun sourceAudioBitrateBps(streamIndex: Int? = selectedAudioStreamIndex): Long? {
        val target = streamIndex ?: selectedAudioStreamIndex
        val track = if (target != null) audioTracks.firstOrNull { it.index == target } else null
        return (track ?: audioTracks.firstOrNull { it.index == selectedAudioStreamIndex })
            ?.bitRateBps
            ?.takeIf { it > 0L }
    }
    /**
     * Builds the authenticated Trickplay sprite-sheet URL for [tileIndex], or `null` when this
     * media source has no Trickplay metadata or server base URL.
     */
    fun trickplayTileUrl(tileIndex: Int): String? {
        val info = trickplay ?: return null
        val base = serverBaseUrl?.takeIf { it.isNotBlank() } ?: return null
        return info.buildTileUrl(
            serverUrl = base,
            itemId = itemId,
            tileIndex = tileIndex,
            mediaSourceId = info.mediaSourceId ?: mediaSourceId,
        )
    }

    /**
     * Maps a Jellyfin audio stream index to a 0-based order among embedded audio tracks
     * so libmpv can select the matching stream cleanly when Direct Playing.
     */
    fun audioOrderForStreamIndex(streamIndex: Int?): Int? {
        if (streamIndex == null) return null
        val idx = audioTracks.indexOfFirst { it.index == streamIndex }
        return idx.takeIf { it >= 0 }
    }

    /**
     * Maps a Jellyfin subtitle stream index to a 0-based order among embedded subtitle tracks.
     */
    fun embeddedSubtitleOrderForStreamIndex(streamIndex: Int?): Int? {
        if (streamIndex == null) return null
        val embedded = subtitleTracks.filterNot { it.isExternal }
        val idx = embedded.indexOfFirst { it.index == streamIndex }
        return idx.takeIf { it >= 0 }
    }
}

/**
 * Builds an accurate Jellyfin DeviceProfile tailored to the current client's probed hardware
 * decode capabilities:
 * - Codecs & bit depths supported by GPU D3D11VA negotiate Direct Play with zero transcoding.
 * - Unsupported codecs/bit depths (e.g. H.264 10-bit Hi10P, AV1 on older GPUs, or over-limit
 *   resolution/bitrate) automatically negotiate Jellyfin HLS transcoding to a hardware-decodable
 *   target (HEVC/H.264) while keeping ASS/SSA subtitles delivered externally for native libass.
 */
enum class PlaybackEngineProfile {
    DESKTOP_LIBMPV,
    ANDROID_MEDIA3,
    ANDROID_MPV,
}

object AurefinDeviceProfileFactory {
    private const val DIRECT_PLAY_CONTAINERS =
        "mkv,mp4,m4v,mov,ts,m2ts,webm,avi,flv,wmv,asf,ogg,ogm,mpg,mpeg"
    private const val MEDIA3_DIRECT_PLAY_CONTAINERS =
        "mp4,m4v,mkv,webm,ts,m2ts,mov"
    private const val ALL_LIBMPV_VIDEO_CODECS =
        "h264,hevc,h265,av1,vp9,vp8,mpeg2video,mpeg4,vc1,mjpeg"
    private const val DIRECT_PLAY_AUDIO_CODECS =
        "aac,ac3,eac3,dts,dca,truehd,flac,opus,vorbis,mp3,mp2,pcm_s16le,pcm_s24le,pcm_s32le,pcm_bluray,alac"
    private const val MEDIA3_BASE_AUDIO_CODECS =
        "aac,mp3,opus,vorbis,flac,alac,pcm_s16le"
    private const val TRANSCODE_AUDIO_CODECS =
        "aac,opus,mp3,ac3,eac3"

    private val media3SubtitleFormats = listOf(
        "srt",
        "subrip",
        "vtt",
        "webvtt",
        "mov_text",
        "tx3g",
    )

    fun createForEngine(
        engine: PlaybackEngineProfile,
        capabilities: ClientHardwareDecodeCapabilities = ClientHardwareDecodeCapabilities(),
        qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
        maxBitrateBps: Int = qualityPreset.maxBitrateBps,
        supportsAc3Passthrough: Boolean = false,
        supportsDtsPassthrough: Boolean = false,
    ): DeviceProfile = when (engine) {
        PlaybackEngineProfile.DESKTOP_LIBMPV -> createForLibMpv(capabilities, qualityPreset, maxBitrateBps)
        PlaybackEngineProfile.ANDROID_MPV -> createForLibMpv(capabilities, qualityPreset, maxBitrateBps).copy(
            name = "Aurefin Android (mpv-android)",
        )
        PlaybackEngineProfile.ANDROID_MEDIA3 -> createForAndroidMedia3(
            capabilities = capabilities,
            qualityPreset = qualityPreset,
            maxBitrateBps = maxBitrateBps,
            supportsAc3Passthrough = supportsAc3Passthrough,
            supportsDtsPassthrough = supportsDtsPassthrough,
        )
    }

    fun createForAndroidMedia3(
        capabilities: ClientHardwareDecodeCapabilities,
        qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
        maxBitrateBps: Int = qualityPreset.maxBitrateBps,
        supportsAc3Passthrough: Boolean = false,
        supportsDtsPassthrough: Boolean = false,
    ): DeviceProfile {
        val videoCodecs = buildList {
            if (capabilities.h264) add("h264")
            if (capabilities.hevc) {
                add("hevc")
                add("h265")
            }
            if (capabilities.av1) add("av1")
            if (capabilities.vp9) add("vp9")
            if (isEmpty()) add("h264")
        }.joinToString(",")

        val audioCodecs = buildList {
            add(MEDIA3_BASE_AUDIO_CODECS)
            if (supportsAc3Passthrough) add("ac3,eac3")
            if (supportsDtsPassthrough) add("dts,dca,truehd")
        }.joinToString(",")

        val subtitleProfiles = buildList {
            for (fmt in media3SubtitleFormats) {
                add(SubtitleProfile(format = fmt, method = SubtitleDeliveryMethod.EMBED))
                add(SubtitleProfile(format = fmt, method = SubtitleDeliveryMethod.EXTERNAL))
            }
            // Deliver ASS/SSA externally rather than claiming full embedded Media3 rendering.
            add(SubtitleProfile(format = "ass", method = SubtitleDeliveryMethod.EXTERNAL))
            add(SubtitleProfile(format = "ssa", method = SubtitleDeliveryMethod.EXTERNAL))
        }

        val transcodingVideoCodecs = if (capabilities.hevc) "hevc,h264" else "h264"
        return DeviceProfile(
            name = "Aurefin Android (Media3)",
            maxStreamingBitrate = maxBitrateBps,
            maxStaticBitrate = maxBitrateBps,
            musicStreamingTranscodingBitrate = 320_000,
            directPlayProfiles = listOf(
                DirectPlayProfile(
                    container = MEDIA3_DIRECT_PLAY_CONTAINERS,
                    videoCodec = videoCodecs,
                    audioCodec = audioCodecs,
                    type = DlnaProfileType.VIDEO,
                ),
            ),
            transcodingProfiles = listOf(
                TranscodingProfile(
                    container = "ts",
                    type = DlnaProfileType.VIDEO,
                    videoCodec = transcodingVideoCodecs,
                    audioCodec = TRANSCODE_AUDIO_CODECS,
                    protocol = MediaStreamProtocol.HLS,
                    estimateContentLength = false,
                    enableMpegtsM2TsMode = false,
                    transcodeSeekInfo = TranscodeSeekInfo.AUTO,
                    copyTimestamps = false,
                    context = EncodingContext.STREAMING,
                    enableSubtitlesInManifest = false,
                    maxAudioChannels = "6",
                    minSegments = 1,
                    segmentLength = 6,
                    breakOnNonKeyFrames = true,
                    conditions = emptyList(),
                ),
            ),
            containerProfiles = emptyList(),
            codecProfiles = emptyList(),
            subtitleProfiles = subtitleProfiles,
        )
    }

    private val nativeSubtitleFormats = listOf(
        "ass",
        "ssa",
        "srt",
        "subrip",
        "vtt",
        "webvtt",
        "pgs",
        "pgssub",
        "dvdsub",
        "dvbsub",
        "mov_text",
        "tx3g",
        "smi",
        "sami",
        "sub",
    )

    fun createForLibMpv(
        capabilities: ClientHardwareDecodeCapabilities = ClientHardwareDecodeCapabilities(),
        qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
        maxBitrateBps: Int = qualityPreset.maxBitrateBps,
        preferMpegTsHls: Boolean = false,
        codecPreference: PlaybackCodecPreference = PlaybackCodecPreference.fromPreset(qualityPreset),
        bitrateLimit: PlaybackBitrateLimit = PlaybackBitrateLimit.fromPreset(qualityPreset),
    ): DeviceProfile {
        val subtitleProfiles = buildList {
            for (fmt in nativeSubtitleFormats) {
                add(SubtitleProfile(format = fmt, method = SubtitleDeliveryMethod.EMBED))
                add(SubtitleProfile(format = fmt, method = SubtitleDeliveryMethod.EXTERNAL))
            }
        }

        val resolvedMaxBitrateBps = when {
            codecPreference == PlaybackCodecPreference.FORCE_DIRECT -> PlaybackBitrateLimit.AUTO.maxBitrateBps
            bitrateLimit != PlaybackBitrateLimit.AUTO -> bitrateLimit.maxBitrateBps
            else -> maxBitrateBps
        }
        val resolvedMaxHeight = if (codecPreference == PlaybackCodecPreference.FORCE_DIRECT) {
            null
        } else {
            bitrateLimit.maxHeight
        }

        val directPlayVideoCodecs = when (codecPreference) {
            PlaybackCodecPreference.FORCE_DIRECT -> ALL_LIBMPV_VIDEO_CODECS
            PlaybackCodecPreference.AV1 -> "av1"
            PlaybackCodecPreference.HEVC -> "hevc,h265"
            PlaybackCodecPreference.H264 -> "h264"
            PlaybackCodecPreference.AUTO -> buildList {
                if (capabilities.h264) add("h264")
                if (capabilities.hevc) {
                    add("hevc")
                    add("h265")
                }
                if (capabilities.av1) add("av1")
                if (capabilities.vp9) add("vp9")
                if (capabilities.vp8) add("vp8")
                if (capabilities.mpeg2) add("mpeg2video")
                if (capabilities.vc1) add("vc1")
                if (isEmpty()) add("h264")
            }.joinToString(",")
        }

        val effectiveMaxHeight = resolvedMaxHeight?.let { minOf(it, capabilities.maxHeight) } ?: capabilities.maxHeight
        val effectiveMaxWidth = when (resolvedMaxHeight) {
            720 -> minOf(1280, capabilities.maxWidth)
            1080 -> minOf(1920, capabilities.maxWidth)
            2160 -> minOf(3840, capabilities.maxWidth)
            else -> capabilities.maxWidth
        }

        val codecProfiles = if (codecPreference.allowSoftwareDirectPlay) {
            emptyList()
        } else {
            buildList {
                if (capabilities.h264) {
                    val h264Conditions = buildList {
                        if (!capabilities.h264Bit10) {
                            add(
                                ProfileCondition(
                                    condition = ProfileConditionType.LESS_THAN_EQUAL,
                                    property = ProfileConditionValue.VIDEO_BIT_DEPTH,
                                    value = "8",
                                    isRequired = false,
                                ),
                            )
                            add(
                                ProfileCondition(
                                    condition = ProfileConditionType.EQUALS_ANY,
                                    property = ProfileConditionValue.VIDEO_PROFILE,
                                    value = "high|main|baseline|constrained baseline",
                                    isRequired = false,
                                ),
                            )
                        }
                        add(
                            ProfileCondition(
                                condition = ProfileConditionType.LESS_THAN_EQUAL,
                                property = ProfileConditionValue.WIDTH,
                                value = effectiveMaxWidth.toString(),
                                isRequired = false,
                            ),
                        )
                        add(
                            ProfileCondition(
                                condition = ProfileConditionType.LESS_THAN_EQUAL,
                                property = ProfileConditionValue.HEIGHT,
                                value = effectiveMaxHeight.toString(),
                                isRequired = false,
                            ),
                        )
                    }
                    add(
                        CodecProfile(
                            type = CodecType.VIDEO,
                            codec = "h264",
                            conditions = h264Conditions,
                            applyConditions = emptyList(),
                        ),
                    )
                }

                if (capabilities.hevc) {
                    val hevcConditions = listOf(
                        ProfileCondition(
                            condition = ProfileConditionType.LESS_THAN_EQUAL,
                            property = ProfileConditionValue.VIDEO_BIT_DEPTH,
                            value = if (capabilities.hevc10Bit) "10" else "8",
                            isRequired = false,
                        ),
                        ProfileCondition(
                            condition = ProfileConditionType.EQUALS_ANY,
                            property = ProfileConditionValue.VIDEO_PROFILE,
                            value = if (capabilities.hevc10Bit) "main|main 10" else "main",
                            isRequired = false,
                        ),
                        ProfileCondition(
                            condition = ProfileConditionType.LESS_THAN_EQUAL,
                            property = ProfileConditionValue.WIDTH,
                            value = effectiveMaxWidth.toString(),
                            isRequired = false,
                        ),
                        ProfileCondition(
                            condition = ProfileConditionType.LESS_THAN_EQUAL,
                            property = ProfileConditionValue.HEIGHT,
                            value = effectiveMaxHeight.toString(),
                            isRequired = false,
                        ),
                    )
                    add(
                        CodecProfile(
                            type = CodecType.VIDEO,
                            codec = "hevc",
                            conditions = hevcConditions,
                            applyConditions = emptyList(),
                        ),
                    )
                }

                if (capabilities.vp9) {
                    val vp9Conditions = buildList {
                        if (!capabilities.vp9Bit10) {
                            add(
                                ProfileCondition(
                                    condition = ProfileConditionType.LESS_THAN_EQUAL,
                                    property = ProfileConditionValue.VIDEO_BIT_DEPTH,
                                    value = "8",
                                    isRequired = false,
                                ),
                            )
                        }
                        add(
                            ProfileCondition(
                                condition = ProfileConditionType.LESS_THAN_EQUAL,
                                property = ProfileConditionValue.WIDTH,
                                value = effectiveMaxWidth.toString(),
                                isRequired = false,
                            ),
                        )
                        add(
                            ProfileCondition(
                                condition = ProfileConditionType.LESS_THAN_EQUAL,
                                property = ProfileConditionValue.HEIGHT,
                                value = effectiveMaxHeight.toString(),
                                isRequired = false,
                            ),
                        )
                    }
                    add(
                        CodecProfile(
                            type = CodecType.VIDEO,
                            codec = "vp9",
                            conditions = vp9Conditions,
                            applyConditions = emptyList(),
                        ),
                    )
                }

                if (capabilities.av1) {
                    val av1Conditions = buildList {
                        if (!capabilities.av1Bit10) {
                            add(
                                ProfileCondition(
                                    condition = ProfileConditionType.LESS_THAN_EQUAL,
                                    property = ProfileConditionValue.VIDEO_BIT_DEPTH,
                                    value = "8",
                                    isRequired = false,
                                ),
                            )
                        }
                        add(
                            ProfileCondition(
                                condition = ProfileConditionType.LESS_THAN_EQUAL,
                                property = ProfileConditionValue.WIDTH,
                                value = effectiveMaxWidth.toString(),
                                isRequired = false,
                            ),
                        )
                        add(
                            ProfileCondition(
                                condition = ProfileConditionType.LESS_THAN_EQUAL,
                                property = ProfileConditionValue.HEIGHT,
                                value = effectiveMaxHeight.toString(),
                                isRequired = false,
                            ),
                        )
                    }
                    add(
                        CodecProfile(
                            type = CodecType.VIDEO,
                            codec = "av1",
                            conditions = av1Conditions,
                            applyConditions = emptyList(),
                        ),
                    )
                }

                if (resolvedMaxHeight != null) {
                    add(
                        CodecProfile(
                            type = CodecType.VIDEO,
                            conditions = listOf(
                                ProfileCondition(
                                    condition = ProfileConditionType.LESS_THAN_EQUAL,
                                    property = ProfileConditionValue.HEIGHT,
                                    value = effectiveMaxHeight.toString(),
                                    isRequired = false,
                                ),
                                ProfileCondition(
                                    condition = ProfileConditionType.LESS_THAN_EQUAL,
                                    property = ProfileConditionValue.VIDEO_BITRATE,
                                    value = resolvedMaxBitrateBps.toString(),
                                    isRequired = false,
                                ),
                            ),
                            applyConditions = emptyList(),
                        ),
                    )
                }
            }
        }

        val autoFmp4Order = buildList {
            if (capabilities.av1) add("av1")
            if (capabilities.hevc) add("hevc")
            add("h264")
        }.joinToString(",")
        val autoTsOrder = if (capabilities.hevc) "hevc,h264" else "h264"

        val fmp4TranscodeVideoCodecs = when (codecPreference) {
            PlaybackCodecPreference.AV1 -> buildList {
                add("av1")
                if (capabilities.hevc) add("hevc")
                add("h264")
            }.joinToString(",")
            PlaybackCodecPreference.HEVC -> "hevc,h264"
            PlaybackCodecPreference.H264 -> "h264"
            PlaybackCodecPreference.AUTO, PlaybackCodecPreference.FORCE_DIRECT -> autoFmp4Order
        }
        val tsTranscodeVideoCodecs = when (codecPreference) {
            PlaybackCodecPreference.HEVC -> "hevc,h264"
            PlaybackCodecPreference.H264 -> "h264"
            PlaybackCodecPreference.AUTO, PlaybackCodecPreference.FORCE_DIRECT, PlaybackCodecPreference.AV1 -> autoTsOrder
        }

        val fmp4Profile = TranscodingProfile(
            // Primary HLS fMP4 target for libmpv (supports AV1, 10-bit HEVC HDR & H.264, fast seeking)
            container = "mp4",
            type = DlnaProfileType.VIDEO,
            videoCodec = fmp4TranscodeVideoCodecs,
            audioCodec = TRANSCODE_AUDIO_CODECS,
            protocol = MediaStreamProtocol.HLS,
            estimateContentLength = false,
            enableMpegtsM2TsMode = false,
            transcodeSeekInfo = TranscodeSeekInfo.AUTO,
            copyTimestamps = false,
            context = EncodingContext.STREAMING,
            enableSubtitlesInManifest = false,
            maxAudioChannels = "6",
            minSegments = 1,
            segmentLength = 6,
            breakOnNonKeyFrames = true,
            conditions = emptyList(),
        )
        val fmp4Av1OnlyProfile = TranscodingProfile(
            // AV1-only HLS fMP4 target for Media3 when AV1 is supported or explicitly chosen.
            // Omits Opus so Jellyfin does not skip TS just to preserve Opus in fMP4.
            container = "mp4",
            type = DlnaProfileType.VIDEO,
            videoCodec = "av1",
            audioCodec = "aac,mp3,ac3,eac3",
            protocol = MediaStreamProtocol.HLS,
            estimateContentLength = false,
            enableMpegtsM2TsMode = false,
            transcodeSeekInfo = TranscodeSeekInfo.AUTO,
            copyTimestamps = false,
            context = EncodingContext.STREAMING,
            enableSubtitlesInManifest = false,
            maxAudioChannels = "6",
            minSegments = 1,
            segmentLength = 6,
            breakOnNonKeyFrames = true,
            conditions = emptyList(),
        )
        val tsProfile = TranscodingProfile(
            // Universal HLS MPEG-TS target (avoids Media3 FragmentedMp4Extractor negative tfdt failures)
            container = "ts",
            type = DlnaProfileType.VIDEO,
            videoCodec = tsTranscodeVideoCodecs,
            audioCodec = "aac,mp3,ac3,eac3",
            protocol = MediaStreamProtocol.HLS,
            estimateContentLength = false,
            enableMpegtsM2TsMode = false,
            transcodeSeekInfo = TranscodeSeekInfo.AUTO,
            copyTimestamps = false,
            context = EncodingContext.STREAMING,
            enableSubtitlesInManifest = false,
            maxAudioChannels = "6",
            minSegments = 1,
            segmentLength = 6,
            breakOnNonKeyFrames = true,
            conditions = emptyList(),
        )
        val audioProfile = TranscodingProfile(
            // Audio transcoding fallback
            container = "aac",
            type = DlnaProfileType.AUDIO,
            videoCodec = "",
            audioCodec = "aac",
            protocol = MediaStreamProtocol.HLS,
            context = EncodingContext.STREAMING,
            maxAudioChannels = "6",
            minSegments = 1,
            conditions = emptyList(),
        )
        // When preferMpegTsHls is true (Android Media3), omit general fMP4 from transcodingProfiles
        // so Jellyfin never skips MPEG-TS to preserve Opus audio in fMP4 (which triggers QSV negative
        // tfdt values that crash Media3's FragmentedMp4Extractor.parseTfdt).
        // Only add an AV1-only fMP4 profile (without Opus) when AV1 is explicitly requested or
        // hardware-supported, because MPEG-TS cannot carry AV1.
        val wantsAv1OnMedia3 = preferMpegTsHls && (
            codecPreference == PlaybackCodecPreference.AV1 ||
                (codecPreference == PlaybackCodecPreference.AUTO && capabilities.av1)
            )
        val transcodingProfiles = when {
            wantsAv1OnMedia3 -> listOf(fmp4Av1OnlyProfile, tsProfile, audioProfile)
            preferMpegTsHls -> listOf(tsProfile, audioProfile)
            else -> listOf(fmp4Profile, tsProfile, audioProfile)
        }

        return DeviceProfile(
            name = if (preferMpegTsHls) "Aurefin Android (Media3)" else "Aurefin Desktop (libmpv)",
            maxStreamingBitrate = resolvedMaxBitrateBps,
            maxStaticBitrate = resolvedMaxBitrateBps,
            musicStreamingTranscodingBitrate = 384_000,
            directPlayProfiles = listOf(
                DirectPlayProfile(
                    container = DIRECT_PLAY_CONTAINERS,
                    videoCodec = directPlayVideoCodecs,
                    audioCodec = DIRECT_PLAY_AUDIO_CODECS,
                    type = DlnaProfileType.VIDEO,
                ),
                DirectPlayProfile(
                    container = "flac,mp3,aac,m4a,ogg,opus,wav,alac",
                    audioCodec = DIRECT_PLAY_AUDIO_CODECS,
                    type = DlnaProfileType.AUDIO,
                ),
            ),
            transcodingProfiles = transcodingProfiles,
            containerProfiles = emptyList(),
            codecProfiles = codecProfiles,
            subtitleProfiles = subtitleProfiles,
        )
    }
}

object JellyfinPlaybackUrlBuilder {
    fun extractTranscodeReasons(transcodingUrl: String?): List<String> {
        if (transcodingUrl.isNullOrBlank()) return emptyList()
        val query = transcodingUrl.substringAfter('?', "")
        if (query.isBlank()) return emptyList()
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            val key = pair.substring(0, idx)
            if (key.equals("TranscodeReasons", ignoreCase = true)) {
                val rawVal = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)
                return rawVal.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            }
        }
        return emptyList()
    }

    /**
     * Resolves the actual delivery container label for stats/diagnostics so transcode streams
     * display `HLS / TS` or `HLS / fMP4` instead of the source file container (e.g. `MKV`).
     */
    fun resolveStreamContainer(
        playMethod: JellyfinPlayMethod,
        sourceContainer: String?,
        streamUrl: String?,
    ): String? {
        if (playMethod == JellyfinPlayMethod.DIRECT_PLAY) {
            return sourceContainer?.takeIf { it.isNotBlank() }?.uppercase()
        }
        val url = streamUrl.orEmpty()
        val path = url.substringBefore('?').lowercase()
        val query = url.substringAfter('?', "")
        val isHls = path.endsWith(".m3u8") || query.contains("SegmentContainer=", ignoreCase = true)
        if (!isHls) {
            return sourceContainer?.takeIf { it.isNotBlank() }?.uppercase()
        }
        val segContainer = extractQueryParam(query, "SegmentContainer")
            ?: extractQueryParam(query, "Container")
        return when (segContainer?.lowercase()) {
            "mp4", "fmp4", "m4s" -> "HLS / fMP4"
            "ts", "mpegts" -> "HLS / TS"
            else -> "HLS"
        }
    }

    private fun extractQueryParam(query: String, name: String): String? {
        if (query.isBlank()) return null
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx <= 0) continue
            if (pair.substring(0, idx).equals(name, ignoreCase = true)) {
                return URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)
                    .trim()
                    .takeIf { it.isNotEmpty() }
            }
        }
        return null
    }
    fun buildDirectPlayVideoUrl(
        serverUrl: String,
        itemId: String,
        mediaSourceId: String,
        accessToken: String?,
        playSessionId: String? = null,
    ): String {
        val base = serverUrl.trimEnd('/')
        val query = buildList {
            add("Static=true")
            add("MediaSourceId=${encode(mediaSourceId)}")
            if (!playSessionId.isNullOrBlank()) {
                add("PlaySessionId=${encode(playSessionId)}")
            }
            if (!accessToken.isNullOrBlank()) {
                add("api_key=${encode(accessToken)}")
            }
        }.joinToString("&")
        return "$base/Videos/${encode(itemId)}/stream?$query"
    }

    fun resolveServerRelativeUrl(
        serverUrl: String,
        relativeOrAbsoluteUrl: String,
        accessToken: String?,
    ): String {
        val trimmed = relativeOrAbsoluteUrl.trim()
        val absolute = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            val base = serverUrl.trimEnd('/')
            val path = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
            "$base$path"
        }
        if (accessToken.isNullOrBlank() || absolute.contains("api_key=", ignoreCase = true)) {
            return absolute
        }
        val sep = if (absolute.contains("?")) "&" else "?"
        return "$absolute${sep}api_key=${encode(accessToken)}"
    }

    fun buildExternalSubtitleUrl(
        serverUrl: String,
        itemId: String,
        mediaSourceId: String,
        streamIndex: Int,
        codec: String?,
        deliveryUrl: String?,
        accessToken: String?,
    ): String {
        if (!deliveryUrl.isNullOrBlank()) {
            return resolveServerRelativeUrl(serverUrl, deliveryUrl, accessToken)
        }
        val ext = when (codec?.lowercase()) {
            "ass", "ssa" -> "ass"
            "vtt", "webvtt" -> "vtt"
            else -> "srt"
        }
        val base = serverUrl.trimEnd('/')
        val raw = "$base/Videos/${encode(itemId)}/${encode(mediaSourceId)}/Subtitles/$streamIndex/0/Stream.$ext"
        return if (!accessToken.isNullOrBlank()) {
            "$raw?api_key=${encode(accessToken)}"
        } else {
            raw
        }
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
}
