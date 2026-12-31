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

enum class PlaybackQualityPreset(
    val displayLabel: String,
    val description: String,
    val badge: String,
    val maxBitrateBps: Int,
    val maxHeight: Int?,
    val allowSoftwareDirectPlay: Boolean,
) {
    AUTO_HARDWARE(
        displayLabel = "自动（按本机硬解能力）",
        description = "本机硬解支持的格式直出；不支持的格式（如 H.264 10-bit、无硬解 AV1）自动由 Jellyfin 转码",
        badge = "推荐",
        maxBitrateBps = 140_000_000,
        maxHeight = null,
        allowSoftwareDirectPlay = false,
    ),
    DIRECT_PLAY_FORCE(
        displayLabel = "强制原画直出",
        description = "所有格式均优先直接播放原画，不支持硬解时自动回落软解",
        badge = "原画",
        maxBitrateBps = 140_000_000,
        maxHeight = null,
        allowSoftwareDirectPlay = true,
    ),
    TRANSCODE_1080P_12M(
        displayLabel = "1080p · 12 Mbps",
        description = "限制分辨率与码率，超出上限时由 Jellyfin 服务端实时转码",
        badge = "1080p",
        maxBitrateBps = 12_000_000,
        maxHeight = 1080,
        allowSoftwareDirectPlay = false,
    ),
    TRANSCODE_720P_6M(
        displayLabel = "720p · 6 Mbps",
        description = "省流量/弱网模式，超出上限时由 Jellyfin 服务端实时转码",
        badge = "720p",
        maxBitrateBps = 6_000_000,
        maxHeight = 720,
        allowSoftwareDirectPlay = false,
    ),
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
        }.joinToString(" / ").ifBlank { "无硬解" }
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
    val displayLabel: String,
    val skipActionLabel: String,
    val autoSkippedToast: String,
) {
    INTRO(
        displayLabel = "片头",
        skipActionLabel = "跳过片头",
        autoSkippedToast = "已自动跳过片头",
    ),
    OUTRO(
        displayLabel = "片尾",
        skipActionLabel = "跳过片尾",
        autoSkippedToast = "已自动跳过片尾",
    ),
    RECAP(
        displayLabel = "前情回顾",
        skipActionLabel = "跳过前情回顾",
        autoSkippedToast = "已自动跳过前情回顾",
    ),
    PREVIEW(
        displayLabel = "下集预告",
        skipActionLabel = "跳过预告",
        autoSkippedToast = "已自动跳过预告",
    ),
    COMMERCIAL(
        displayLabel = "广告",
        skipActionLabel = "跳过广告",
        autoSkippedToast = "已自动跳过广告",
    ),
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
    val videoResolution: String?,
    val videoRange: String?,
    val videoCodec: String?,
    val runtimeTicks: Long,
    val audioTracks: ImmutableList<JellyfinStreamTrack> = persistentListOf(),
    val subtitleTracks: ImmutableList<JellyfinStreamTrack> = persistentListOf(),
    val externalSubtitles: ImmutableList<JellyfinExternalSubtitle> = persistentListOf(),
    val fontAttachments: ImmutableList<JellyfinFontAttachment> = persistentListOf(),
    val selectedAudioStreamIndex: Int? = null,
    val selectedSubtitleStreamIndex: Int? = null,
    val chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
    val transcodeReasons: ImmutableList<String> = persistentListOf(),
    val qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
    val trickplay: JellyfinTrickplayInfo? = null,
    val serverBaseUrl: String? = null,
) {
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
    ): DeviceProfile {
        val subtitleProfiles = buildList {
            for (fmt in nativeSubtitleFormats) {
                add(SubtitleProfile(format = fmt, method = SubtitleDeliveryMethod.EMBED))
                add(SubtitleProfile(format = fmt, method = SubtitleDeliveryMethod.EXTERNAL))
            }
        }

        val directPlayVideoCodecs = if (qualityPreset.allowSoftwareDirectPlay) {
            ALL_LIBMPV_VIDEO_CODECS
        } else {
            buildList {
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

        val effectiveMaxHeight = qualityPreset.maxHeight?.let { minOf(it, capabilities.maxHeight) } ?: capabilities.maxHeight
        val effectiveMaxWidth = when (qualityPreset.maxHeight) {
            720 -> minOf(1280, capabilities.maxWidth)
            1080 -> minOf(1920, capabilities.maxWidth)
            else -> capabilities.maxWidth
        }

        val codecProfiles = if (qualityPreset.allowSoftwareDirectPlay) {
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

                if (qualityPreset.maxHeight != null) {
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
                                    value = maxBitrateBps.toString(),
                                    isRequired = false,
                                ),
                            ),
                            applyConditions = emptyList(),
                        ),
                    )
                }
            }
        }

        val fmp4TranscodeVideoCodecs = if (capabilities.hevc) "hevc,h264" else "h264"
        val tsTranscodeVideoCodecs = if (capabilities.hevc) "h264,hevc" else "h264"

        val fmp4Profile = TranscodingProfile(
            // Primary HLS fMP4 target for libmpv (supports 10-bit HEVC HDR & H.264, fast seeking)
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
        // When preferMpegTsHls is true (Android Media3), omit fMP4 from transcodingProfiles so
        // Jellyfin never skips MPEG-TS to preserve Opus audio in fMP4 (which triggers QSV negative
        // tfdt values that crash Media3's FragmentedMp4Extractor.parseTfdt).
        val transcodingProfiles = if (preferMpegTsHls) {
            listOf(tsProfile, audioProfile)
        } else {
            listOf(fmp4Profile, tsProfile, audioProfile)
        }

        return DeviceProfile(
            name = if (preferMpegTsHls) "Aurefin Android (Media3)" else "Aurefin Desktop (libmpv)",
            maxStreamingBitrate = maxBitrateBps,
            maxStaticBitrate = maxBitrateBps,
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
