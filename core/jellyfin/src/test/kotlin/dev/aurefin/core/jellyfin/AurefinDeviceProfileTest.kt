package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AurefinDeviceProfileTest {
    @Test
    fun `libmpv device profile reflects probed GPU hardware capabilities and populates HLS transcoding profiles`() {
        val fullGpu = ClientHardwareDecodeCapabilities(
            adapterName = "Test GPU",
            probedByHardwareApi = true,
            h264 = true,
            h264Bit10 = false,
            hevc = true,
            hevc10Bit = true,
            av1 = true,
            av1Bit10 = true,
            vp9 = true,
            vp9Bit10 = true,
            maxWidth = 7680,
            maxHeight = 4320,
        )
        val profile = AurefinDeviceProfileFactory.createForLibMpv(capabilities = fullGpu)

        val videoDirectPlay = profile.directPlayProfiles.first { it.type == DlnaProfileType.VIDEO }
        assertTrue(videoDirectPlay.container.orEmpty().contains("mkv"))
        assertTrue(videoDirectPlay.videoCodec.orEmpty().contains("hevc"))
        assertTrue(videoDirectPlay.videoCodec.orEmpty().contains("av1"))
        assertTrue(videoDirectPlay.audioCodec.orEmpty().contains("truehd"))

        // H.264 10-bit (Hi10P) must be excluded from Direct Play via CodecProfile so Jellyfin transcodes it
        val h264Profile = profile.codecProfiles.first { it.type == CodecType.VIDEO && it.codec == "h264" }
        assertTrue(h264Profile.conditions.any { it.property == ProfileConditionValue.VIDEO_BIT_DEPTH && it.value == "8" })
        assertTrue(h264Profile.conditions.any { it.property == ProfileConditionValue.VIDEO_PROFILE && !it.value.orEmpty().contains("high 10") })

        // Transcoding profiles must be populated (HLS fMP4 + TS)
        val hlsTargets = profile.transcodingProfiles.filter { it.type == DlnaProfileType.VIDEO && it.protocol == MediaStreamProtocol.HLS }
        assertTrue(hlsTargets.any { it.container == "mp4" && it.videoCodec.contains("hevc") })
        assertTrue(hlsTargets.any { it.container == "ts" && it.videoCodec.contains("h264") })

        val assProfiles = profile.subtitleProfiles.filter { it.format == "ass" }
        assertTrue(assProfiles.any { it.method == SubtitleDeliveryMethod.EMBED })
        assertTrue(assProfiles.any { it.method == SubtitleDeliveryMethod.EXTERNAL })
        assertTrue(assProfiles.none { it.method == SubtitleDeliveryMethod.ENCODE })
    }

    @Test
    fun `arm64 gpu without AV1 omits av1 from direct play so Jellyfin server transcodes it`() {
        val adreno680 = ClientHardwareDecodeCapabilities(
            adapterName = "Qualcomm Adreno 680",
            probedByHardwareApi = true,
            h264 = true,
            h264Bit10 = false,
            hevc = true,
            hevc10Bit = true,
            av1 = false,
            av1Bit10 = false,
            vp9 = true,
            vp9Bit10 = true,
            maxWidth = 3840,
            maxHeight = 2160,
        )
        val autoProfile = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = adreno680,
            qualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
        )
        val autoCodecs = autoProfile.directPlayProfiles.first { it.type == DlnaProfileType.VIDEO }.videoCodec.orEmpty()
        assertFalse(autoCodecs.contains("av1"), "GPU without AV1 hardware decode should not claim AV1 Direct Play")
        assertTrue(autoCodecs.contains("hevc"))
        assertTrue(autoCodecs.contains("h264"))

        val forceDirect = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = adreno680,
            qualityPreset = PlaybackQualityPreset.DIRECT_PLAY_FORCE,
        )
        assertTrue(
            forceDirect.directPlayProfiles.first { it.type == DlnaProfileType.VIDEO }.videoCodec.orEmpty().contains("av1"),
            "Force direct play preset should still allow software decode for all libmpv codecs",
        )
        assertTrue(forceDirect.codecProfiles.isEmpty())
    }

    @Test
    fun `extractTranscodeReasons parses comma-separated reasons from Jellyfin HLS URL`() {
        val reasons = JellyfinPlaybackUrlBuilder.extractTranscodeReasons(
            "/videos/abc/master.m3u8?MediaSourceId=1&TranscodeReasons=VideoBitDepthNotSupported%2CVideoProfileNotSupported&api_key=x",
        )
        assertEquals(listOf("VideoBitDepthNotSupported", "VideoProfileNotSupported"), reasons)
    }

    @Test
    fun `playback url builder generates static direct play and external subtitle urls`() {
        val videoUrl = JellyfinPlaybackUrlBuilder.buildDirectPlayVideoUrl(
            serverUrl = "http://192.168.1.10:8096/",
            itemId = "item-123",
            mediaSourceId = "src-456",
            accessToken = "tok-abc",
            playSessionId = "sess-789",
        )
        assertEquals(
            "http://192.168.1.10:8096/Videos/item-123/stream?Static=true&MediaSourceId=src-456&PlaySessionId=sess-789&api_key=tok-abc",
            videoUrl,
        )

        val subUrl = JellyfinPlaybackUrlBuilder.buildExternalSubtitleUrl(
            serverUrl = "http://192.168.1.10:8096/",
            itemId = "item-123",
            mediaSourceId = "src-456",
            streamIndex = 3,
            codec = "ass",
            deliveryUrl = "/Videos/item-123/src-456/Subtitles/3/0/Stream.ass",
            accessToken = "tok-abc",
        )
        assertEquals(
            "http://192.168.1.10:8096/Videos/item-123/src-456/Subtitles/3/0/Stream.ass?api_key=tok-abc",
            subUrl,
        )
    }
}
