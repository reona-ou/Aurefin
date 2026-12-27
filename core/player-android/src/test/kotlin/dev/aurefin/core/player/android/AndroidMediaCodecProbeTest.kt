package dev.aurefin.core.player.android

import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.StubPlayerController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AndroidMediaCodecProbeTest {

    @Test
    fun parseCodecCapabilitiesFiltersHardwareDecodersOnly() {
        val descriptors = listOf(
            AndroidCodecDescriptor(
                name = "c2.google.av1.decoder",
                isEncoder = false,
                isHardwareAccelerated = false,
                supportedTypes = listOf("video/av01"),
                supportsMain10 = true,
            ),
            AndroidCodecDescriptor(
                name = "c2.qti.avc.encoder",
                isEncoder = true,
                isHardwareAccelerated = true,
                supportedTypes = listOf("video/avc"),
            ),
            AndroidCodecDescriptor(
                name = "c2.qti.hevc.decoder",
                isEncoder = false,
                isHardwareAccelerated = true,
                supportedTypes = listOf("video/hevc"),
                supportsMain10 = true,
                maxWidth = 3840,
                maxHeight = 2160,
            ),
            AndroidCodecDescriptor(
                name = "c2.qti.avc.decoder",
                isEncoder = false,
                isHardwareAccelerated = true,
                supportedTypes = listOf("video/avc"),
                maxWidth = 3840,
                maxHeight = 2160,
            ),
        )

        val caps = AndroidMediaCodecProbe.parseCodecCapabilities(descriptors, "Test SoC")
        assertTrue(caps.probedByHardwareApi)
        assertTrue(caps.h264)
        assertTrue(caps.hevc)
        assertTrue(caps.hevc10Bit)
        assertFalse(caps.av1, "Software AV1 decoder must not be reported as hardware decode")
        assertEquals(3840, caps.maxWidth)
        assertEquals(2160, caps.maxHeight)
    }

    @Test
    fun mpvMemoryBudgetTightensOn32BitProcess() {
        val b64 = AndroidMpvMemoryBudget.forProcess(is64Bit = true)
        val b32 = AndroidMpvMemoryBudget.forProcess(is64Bit = false)

        assertTrue(b32.demuxerMaxBytes < b64.demuxerMaxBytes)
        assertTrue(b32.demuxerMaxBackBytes < b64.demuxerMaxBackBytes)
        assertEquals(24L * 1024L * 1024L, b32.demuxerMaxBytes)
        assertEquals(8L * 1024L * 1024L, b32.demuxerMaxBackBytes)
    }

    @Test
    fun resolveAndroidPlayerControllerFallsBackToMedia3WhenNativeMpvMissing() {
        val media3 = StubPlayerController("media3-stub")
        val resolved = resolveAndroidPlayerController(
            preference = AndroidPlayerEnginePreference(
                engineType = AndroidPlayerEngineType.MPV_ANDROID,
                autoSwitchMpvOnAss = true,
            ),
            hasAssSubtitle = true,
            mpvBridge = NoOpAndroidMpvEngineBridge,
            is64BitProcess = false,
            media3Factory = { media3 },
        )
        assertSame(media3, resolved)

        val customMpv = StubPlayerController("mpv-stub")
        val fakeBridge = object : AndroidMpvEngineBridge {
            override val isNativeLibraryAvailable: Boolean = true
            override fun createController(memoryBudget: AndroidMpvMemoryBudget): AurefinPlayerController {
                assertEquals(24L * 1024L * 1024L, memoryBudget.demuxerMaxBytes)
                return customMpv
            }
        }
        val resolvedMpv = resolveAndroidPlayerController(
            preference = AndroidPlayerEnginePreference(
                engineType = AndroidPlayerEngineType.MEDIA3,
                autoSwitchMpvOnAss = true,
            ),
            hasAssSubtitle = true,
            mpvBridge = fakeBridge,
            is64BitProcess = false,
            media3Factory = { media3 },
        )
        assertSame(customMpv, resolvedMpv)
    }
}
