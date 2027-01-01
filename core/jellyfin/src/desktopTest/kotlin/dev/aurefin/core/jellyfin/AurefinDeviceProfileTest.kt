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
    fun `auto transcode prioritizes AV1 then HEVC then H264 based on client hardware capabilities`() {
        val fullCaps = ClientHardwareDecodeCapabilities(
            h264 = true,
            hevc = true,
            hevc10Bit = true,
            av1 = true,
            av1Bit10 = true,
        )
        val desktopAuto = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = fullCaps,
            codecPreference = PlaybackCodecPreference.AUTO,
            bitrateLimit = PlaybackBitrateLimit.AUTO,
        )
        assertEquals("av1,hevc,h264", desktopAuto.transcodingProfiles.first { it.container == "mp4" }.videoCodec)
        assertEquals("hevc,h264", desktopAuto.transcodingProfiles.first { it.container == "ts" }.videoCodec)

        val media3WithAv1 = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = fullCaps,
            preferMpegTsHls = true,
            codecPreference = PlaybackCodecPreference.AUTO,
            bitrateLimit = PlaybackBitrateLimit.AUTO,
        )
        val firstMedia3Av1 = media3WithAv1.transcodingProfiles.first()
        assertEquals("mp4", firstMedia3Av1.container)
        assertEquals("av1", firstMedia3Av1.videoCodec)
        assertFalse(firstMedia3Av1.audioCodec.contains("opus"), "AV1 fMP4 profile for Media3 must omit Opus")
        assertEquals("ts", media3WithAv1.transcodingProfiles[1].container)
        assertEquals("hevc,h264", media3WithAv1.transcodingProfiles[1].videoCodec)

        val media3NoAv1 = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = fullCaps.copy(av1 = false, av1Bit10 = false),
            preferMpegTsHls = true,
            codecPreference = PlaybackCodecPreference.AUTO,
            bitrateLimit = PlaybackBitrateLimit.AUTO,
        )
        assertFalse(media3NoAv1.transcodingProfiles.any { it.container == "mp4" })
        assertEquals("hevc,h264", media3NoAv1.transcodingProfiles.first().videoCodec)
    }

    @Test
    fun `explicit codec preference and bitrate limit shape direct play and transcode profiles`() {
        val caps = ClientHardwareDecodeCapabilities(h264 = true, hevc = true, av1 = false)
        val forceH264 = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = caps,
            preferMpegTsHls = true,
            codecPreference = PlaybackCodecPreference.H264,
            bitrateLimit = PlaybackBitrateLimit.LIMIT_6M,
        )
        assertEquals("h264", forceH264.directPlayProfiles.first { it.type == DlnaProfileType.VIDEO }.videoCodec)
        assertEquals("h264", forceH264.transcodingProfiles.first { it.container == "ts" }.videoCodec)
        assertEquals(6_000_000, forceH264.maxStreamingBitrate)

        val forceDirect = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = caps,
            preferMpegTsHls = true,
            codecPreference = PlaybackCodecPreference.FORCE_DIRECT,
            bitrateLimit = PlaybackBitrateLimit.LIMIT_6M,
        )
        assertEquals(PlaybackBitrateLimit.AUTO.maxBitrateBps, forceDirect.maxStreamingBitrate)
        assertTrue(forceDirect.codecProfiles.isEmpty())

        val forceAv1 = AurefinDeviceProfileFactory.createForLibMpv(
            capabilities = caps,
            preferMpegTsHls = true,
            codecPreference = PlaybackCodecPreference.AV1,
            bitrateLimit = PlaybackBitrateLimit.LIMIT_12M,
        )
        assertEquals("av1", forceAv1.directPlayProfiles.first { it.type == DlnaProfileType.VIDEO }.videoCodec)
        assertEquals("mp4", forceAv1.transcodingProfiles.first().container)
        assertEquals("av1", forceAv1.transcodingProfiles.first().videoCodec)
        assertEquals(12_000_000, forceAv1.maxStreamingBitrate)

        assertEquals(
            listOf(
                120_000_000, 100_000_000, 80_000_000, 60_000_000,
                40_000_000, 30_000_000, 20_000_000, 16_000_000,
                12_000_000, 10_000_000, 8_000_000, 6_000_000,
                4_000_000, 3_000_000, 2_000_000, 1_000_000,
            ),
            PlaybackBitrateLimit.entries.drop(1).map { it.maxBitrateBps },
        )
    }

    @Test
    fun `resolveStreamContainer reports actual delivery container for transcode HLS streams`() {
        assertEquals(
            "MKV",
            JellyfinPlaybackUrlBuilder.resolveStreamContainer(
                playMethod = JellyfinPlayMethod.DIRECT_PLAY,
                sourceContainer = "MKV",
                streamUrl = "http://nas:8096/Videos/1/stream?Static=true",
            ),
        )
        assertEquals(
            "HLS / TS",
            JellyfinPlaybackUrlBuilder.resolveStreamContainer(
                playMethod = JellyfinPlayMethod.TRANSCODE,
                sourceContainer = "MKV",
                streamUrl = "http://nas:8096/videos/1/master.m3u8?SegmentContainer=ts&VideoCodec=h264",
            ),
        )
        assertEquals(
            "HLS / fMP4",
            JellyfinPlaybackUrlBuilder.resolveStreamContainer(
                playMethod = JellyfinPlayMethod.TRANSCODE,
                sourceContainer = "MKV",
                streamUrl = "http://nas:8096/videos/1/master.m3u8?SegmentContainer=mp4&VideoCodec=av1",
            ),
        )
        assertEquals(
            "HLS",
            JellyfinPlaybackUrlBuilder.resolveStreamContainer(
                playMethod = JellyfinPlayMethod.TRANSCODE,
                sourceContainer = "MKV",
                streamUrl = "http://nas:8096/videos/1/master.m3u8?VideoCodec=hevc",
            ),
        )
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
