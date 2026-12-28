package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AurefinEngineDeviceProfileTest {

    @Test
    fun androidMedia3ProfileRespectsPassthroughAndExternalizesAss() {
        val caps = ClientHardwareDecodeCapabilities(
            h264 = true,
            hevc = true,
            hevc10Bit = true,
            av1 = false,
            vp9 = true,
        )

        val baseProfile = AurefinDeviceProfileFactory.createForEngine(
            engine = PlaybackEngineProfile.ANDROID_MEDIA3,
            capabilities = caps,
            supportsAc3Passthrough = false,
            supportsDtsPassthrough = false,
        )
        assertEquals("Aurefin Android (Media3)", baseProfile.name)
        val baseVideo = baseProfile.directPlayProfiles.first()
        assertTrue(baseVideo.videoCodec.orEmpty().contains("hevc"))
        assertFalse(baseVideo.videoCodec.orEmpty().contains("av1"))
        assertFalse(baseVideo.audioCodec.orEmpty().contains("ac3"))
        assertFalse(baseVideo.audioCodec.orEmpty().contains("dts"))

        val assEmbedded = baseProfile.subtitleProfiles.any {
            it.format == "ass" && it.method == SubtitleDeliveryMethod.EMBED
        }
        val assExternal = baseProfile.subtitleProfiles.any {
            it.format == "ass" && it.method == SubtitleDeliveryMethod.EXTERNAL
        }
        assertFalse(assEmbedded)
        assertTrue(assExternal)

        val passthroughProfile = AurefinDeviceProfileFactory.createForEngine(
            engine = PlaybackEngineProfile.ANDROID_MEDIA3,
            capabilities = caps,
            supportsAc3Passthrough = true,
            supportsDtsPassthrough = true,
        )
        val ptAudio = passthroughProfile.directPlayProfiles.first().audioCodec.orEmpty()
        assertTrue(ptAudio.contains("ac3"))
        assertTrue(ptAudio.contains("eac3"))
        assertTrue(ptAudio.contains("dts"))
        assertTrue(ptAudio.contains("truehd"))
    }

    @Test
    fun desktopAndAndroidMpvProfilesRetainEmbeddedAss() {
        val desktop = AurefinDeviceProfileFactory.createForEngine(PlaybackEngineProfile.DESKTOP_LIBMPV)
        val androidMpv = AurefinDeviceProfileFactory.createForEngine(PlaybackEngineProfile.ANDROID_MPV)

        assertEquals("Aurefin Desktop (libmpv)", desktop.name)
        assertEquals("Aurefin Android (mpv-android)", androidMpv.name)
        assertTrue(androidMpv.subtitleProfiles.any { it.format == "ass" && it.method == SubtitleDeliveryMethod.EMBED })
    }

    @Test
    fun preferMpegTsHlsPlacesTsBeforeFmp4ForMedia3Compatibility() {
        val defaultProfile = AurefinDeviceProfileFactory.createForLibMpv()
        assertEquals("mp4", defaultProfile.transcodingProfiles.first().container)

        val androidProfile = AurefinDeviceProfileFactory.createForLibMpv(preferMpegTsHls = true)
        assertEquals("ts", androidProfile.transcodingProfiles.first().container)
        assertFalse(androidProfile.transcodingProfiles.any { it.container == "mp4" })

        val media3Profile = AurefinDeviceProfileFactory.createForEngine(PlaybackEngineProfile.ANDROID_MEDIA3)
        assertEquals("ts", media3Profile.transcodingProfiles.first().container)
        assertFalse(media3Profile.transcodingProfiles.any { it.container == "mp4" })
    }
}
