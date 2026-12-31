package dev.aurefin.core.player

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LibMpvRenderOptionsTest {

    @Test
    fun `hdrComputePeakOptionValue maps disabled to no and enabled to auto`() {
        assertEquals("no", LibMpvPlayerController.hdrComputePeakOptionValue(false))
        assertEquals("auto", LibMpvPlayerController.hdrComputePeakOptionValue(true))
    }

    @Test
    fun `renderQualityOptionsFor maps all presets cleanly`() {
        val fast = LibMpvPlayerController.renderQualityOptionsFor(DesktopRenderQualityMode.FAST).toMap()
        assertEquals("bilinear", fast["scale"])
        assertEquals("bilinear", fast["cscale"])
        assertEquals("bilinear", fast["dscale"])
        assertEquals("no", fast["dither-depth"])
        assertEquals("no", fast["correct-downscaling"])
        assertEquals("no", fast["sigmoid-upscaling"])
        assertEquals("hable", fast["tone-mapping"])

        val balanced = LibMpvPlayerController.renderQualityOptionsFor(DesktopRenderQualityMode.BALANCED).toMap()
        assertEquals("spline36", balanced["scale"])
        assertEquals("auto", balanced["dither-depth"])
        assertEquals("bt.2446a", balanced["tone-mapping"])

        val highQuality = LibMpvPlayerController.renderQualityOptionsFor(DesktopRenderQualityMode.HIGH_QUALITY).toMap()
        assertEquals("ewa_lanczossharp", highQuality["scale"])
        assertEquals("spline36", highQuality["cscale"])
        assertEquals("yes", highQuality["correct-downscaling"])
        assertEquals("yes", highQuality["sigmoid-upscaling"])
        assertEquals("bt.2446a", highQuality["tone-mapping"])
    }

    @Test
    fun `resolveShaderCacheDirectory creates nested mpv shader cache folder`() {
        val tempDir = Files.createTempDirectory("aurefin-shader-cache-test")
        try {
            val resolved = LibMpvPlayerController.resolveShaderCacheDirectory(
                appDataEnv = tempDir.toAbsolutePath().toString(),
                userHome = null,
            )
            assertNotNull(resolved)
            val path = java.nio.file.Path.of(resolved)
            assertTrue(Files.isDirectory(path))
            assertTrue(resolved.endsWith("mpv-shaders"))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }
}
