package dev.aurefin.tv

import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.AurefinMemoryTier
import dev.aurefin.core.jellyfin.AurefinDeviceProfileFactory
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.PlaybackEngineProfile
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.ProfileConditionValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TvAppContainerTest {

    @Test
    fun resolvesUltraLowAndLowMemoryTiersForAndroidTvDevices() {
        val projectorTier = AurefinMemoryProfile.resolveAndroidTier(
            is64Bit = false,
            isLowRamDevice = true,
            memoryClassMb = 128,
            totalRamBytes = 984L * 1024L * 1024L,
        )
        assertEquals(AurefinMemoryTier.ULTRA_LOW, projectorTier)

        val ultraLowProfile = AurefinMemoryProfile.forTier(projectorTier)
        assertEquals(10L * 1024L * 1024L, ultraLowProfile.imageMemoryCacheMaxBytes)

        val lowRamTier = AurefinMemoryProfile.resolveAndroidTier(
            is64Bit = true,
            isLowRamDevice = false,
            memoryClassMb = 256,
            totalRamBytes = 2_800L * 1024L * 1024L,
        )
        assertEquals(AurefinMemoryTier.LOW, lowRamTier)
    }

    @Test
    fun applyDirectPlayHeightCapScalesCapabilitiesAndUpdatesDeviceProfile() {
        val probed4k = ClientHardwareDecodeCapabilities(
            adapterName = "Amlogic T950S",
            probedByHardwareApi = true,
            h264 = true,
            hevc = true,
            hevc10Bit = true,
            av1 = false,
            vp9 = true,
            maxWidth = 3840,
            maxHeight = 2160,
        )

        val capped1080 = applyDirectPlayHeightCap(probed4k, 1080)
        assertEquals(1920, capped1080.maxWidth)
        assertEquals(1080, capped1080.maxHeight)

        val cappedProfile = AurefinDeviceProfileFactory.createForEngine(
            engine = PlaybackEngineProfile.DESKTOP_LIBMPV,
            capabilities = capped1080,
        )
        val cappedHevc = cappedProfile.codecProfiles.first { it.type == CodecType.VIDEO && it.codec == "hevc" }
        assertTrue(cappedHevc.conditions.any { it.property == ProfileConditionValue.WIDTH && it.value == "1920" })
        assertTrue(cappedHevc.conditions.any { it.property == ProfileConditionValue.HEIGHT && it.value == "1080" })

        val uncapped = applyDirectPlayHeightCap(probed4k, null)
        assertEquals(3840, uncapped.maxWidth)
        assertEquals(2160, uncapped.maxHeight)

        val uncappedProfile = AurefinDeviceProfileFactory.createForEngine(
            engine = PlaybackEngineProfile.DESKTOP_LIBMPV,
            capabilities = uncapped,
        )
        val uncappedHevc = uncappedProfile.codecProfiles.first { it.type == CodecType.VIDEO && it.codec == "hevc" }
        assertTrue(uncappedHevc.conditions.any { it.property == ProfileConditionValue.WIDTH && it.value == "3840" })
        assertTrue(uncappedHevc.conditions.any { it.property == ProfileConditionValue.HEIGHT && it.value == "2160" })

        // Generic scaling also works for non-1080 caps such as 720p.
        val capped720 = applyDirectPlayHeightCap(probed4k, 720)
        assertEquals(1280, capped720.maxWidth)
        assertEquals(720, capped720.maxHeight)
    }
}
