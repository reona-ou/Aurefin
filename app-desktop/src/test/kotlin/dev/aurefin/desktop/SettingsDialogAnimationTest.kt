package dev.aurefin.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.feature.settings.AurefinSettingsScreen
import dev.aurefin.feature.settings.SettingsRuntimeInfo
import dev.aurefin.desktop.update.AurefinUpdateChecker
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class SettingsDialogAnimationTest {

    @Test
    fun settingsPageAnimatesSectionsAndSupportsReducedMotionAndLightTheme() {
        val width = 1100
        val height = 760
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val updateChecker = AurefinUpdateChecker()

        var appearanceMode by mutableStateOf(AppearanceMode.DARK)
        var railExpanded by mutableStateOf(true)

        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val skiaBitmap = Bitmap().apply { allocPixels(info) }
        var rawBytes = ByteArray(width * height * 4)
        val argbInts = IntArray(width * height)

        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = appearanceMode != AppearanceMode.LIGHT) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    AurefinSettingsScreen(
                        localStore = store,
                        appearanceMode = appearanceMode,
                        onAppearanceModeChange = { appearanceMode = it },
                        railExpanded = railExpanded,
                        onRailExpandedChange = { railExpanded = it },
                        updateChecker = updateChecker,
                        updateResult = null,
                        isChecking = false,
                        runtimeInfo = SettingsRuntimeInfo(
                            appVersion = "0.1.0",
                            platformArch = "win-x64",
                            runtimeLabel = "JDK 25.0.4 (amd64)",
                            graphicsLabel = "Skiko DIRECT3D · VSync=true",
                            hardwareDecodeSummary = "Intel Iris Xe · HEVC / AV1",
                            mediaEnginePath = null,
                        ),
                        onCheckNow = {},
                    )
                }
            }
        }

        try {
            var nowNs = 0L
            val stepNs = 16_000_000L

            fun renderFrame() {
                nowNs += stepNs
                val frameImage = scene.render(nowNs)
                frameImage.readPixels(skiaBitmap)
                rawBytes = skiaBitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0)
                    ?: error("readPixels returned null")
            }

            fun renderFrames(count: Int) = repeat(count) { renderFrame() }

            fun findTextCenter(label: String): Offset {
                var center: Offset? = null
                fun walk(node: SemanticsNode) {
                    val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                    if (text == label) center = node.boundsInRoot.center
                    node.children.forEach(::walk)
                }
                scene.semanticsOwners.forEach { walk(it.unmergedRootSemanticsNode) }
                return center ?: error("Semantics node '$label' not found")
            }

            fun tap(point: Offset) {
                scene.sendPointerEvent(PointerEventType.Press, point)
                renderFrame()
                scene.sendPointerEvent(PointerEventType.Release, point)
                renderFrame()
            }

            fun exportSettledPng(name: String) {
                renderFrames(100)
                val hash = rawBytes.contentHashCode()
                renderFrames(10)
                assertEquals(hash, rawBytes.contentHashCode(), "$name must settle before export")

                for (i in 0 until width * height) {
                    val b = rawBytes[i * 4].toInt() and 0xFF
                    val g = rawBytes[i * 4 + 1].toInt() and 0xFF
                    val r = rawBytes[i * 4 + 2].toInt() and 0xFF
                    val a = rawBytes[i * 4 + 3].toInt() and 0xFF
                    argbInts[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
                val outFile = File("build/$name.png")
                outFile.parentFile.mkdirs()
                val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
                image.setRGB(0, 0, width, height, argbInts, 0, width)
                ImageIO.write(image, "png", outFile)
                assertTrue(outFile.length() > 10_000)
            }

            // Warm up async MaterialKolor theme resolution and capture General page
            renderFrames(45)
            exportSettledPng("settings-page-general")
            val generalHash = rawBytes.contentHashCode()

            // Switch to Playback section via chip semantics and verify animated transition frames
            val playbackTab = findTextCenter("播放")
            tap(playbackTab)
            val playbackTransitionHashes = mutableListOf<Int>()
            repeat(20) {
                renderFrame()
                playbackTransitionHashes.add(rawBytes.contentHashCode())
            }
            assertTrue(
                playbackTransitionHashes.zipWithNext().any { (a, b) -> a != b },
                "expected progressive frame-to-frame motion when switching to Playback section",
            )
            exportSettledPng("settings-page-playback")
            val playbackHash = rawBytes.contentHashCode()
            assertTrue(playbackHash != generalHash, "playback section must render different content from general")

            // Switch to About section
            tap(findTextCenter("关于"))
            exportSettledPng("settings-page-about")
            val aboutHash = rawBytes.contentHashCode()
            assertTrue(aboutHash != playbackHash, "about section must render different content from playback")

            // Reduced motion section switch settles cleanly and reflects the enabled reduceMotion toggle
            AurefinMotionRuntime.updateReduceMotion(true)
            tap(findTextCenter("通用"))
            exportSettledPng("settings-page-reduced-motion")
            val reducedGeneralHash = rawBytes.contentHashCode()
            assertTrue(reducedGeneralHash != aboutHash, "switching back to General under reduced motion must leave About")
            assertTrue(reducedGeneralHash != generalHash, "enabled reduceMotion toggle must update the General page state")

            // Light mode appearance differs clearly from dark mode
            AurefinMotionRuntime.updateReduceMotion(false)
            appearanceMode = AppearanceMode.LIGHT
            exportSettledPng("settings-page-general-light")
            assertTrue(rawBytes.contentHashCode() != generalHash, "light settings page must differ from dark page")
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
            scene.close()
        }
    }
}
