package dev.aurefin.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AurefinFonts
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.feature.settings.AurefinSettingsScreen
import dev.aurefin.feature.settings.SettingsRuntimeInfo
import dev.aurefin.desktop.update.AurefinUpdateChecker
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

class SettingsPlaybackIntroTextTest {
    @Test
    fun playbackIntroLineIsNotClippedByViewportCorner() {
        AurefinFonts.loadAndPublishBlocking(locale = Locale.SIMPLIFIED_CHINESE)
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val checker = AurefinUpdateChecker()
        val w = 1200
        val h = 1000
        val scene = ImageComposeScene(width = w, height = h, density = Density(1.5f, 1.0f)) {
            AurefinTheme(darkTheme = false) {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    AurefinSettingsScreen(
                        localStore = store,
                        appearanceMode = AppearanceMode.LIGHT,
                        onAppearanceModeChange = {},
                        railExpanded = true,
                        onRailExpandedChange = {},
                        updateChecker = checker,
                        updateResult = null,
                        isChecking = false,
                        runtimeInfo = SettingsRuntimeInfo(
                            appVersion = "0.1.0",
                            platformArch = "win-x64",
                            runtimeLabel = "JDK 25.0.4 (amd64)",
                            graphicsLabel = "Skiko DIRECT3D · VSync=true",
                            hardwareDecodeSummary = "Intel Iris Xe",
                            mediaEnginePath = null,
                        ),
                        onCheckNow = {},
                    )
                }
            }
        }
        try {
            var now = 0L
            fun step(n: Int) { repeat(n) { now += 16_000_000L; scene.render(now) } }
            step(80)

            var tabCenter: Offset? = null
            fun walkTab(node: androidx.compose.ui.semantics.SemanticsNode) {
                val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                if (label == "播放") tabCenter = node.boundsInRoot.center
                node.children.forEach(::walkTab)
            }
            scene.semanticsOwners.forEach { walkTab(it.unmergedRootSemanticsNode) }
            scene.sendPointerEvent(PointerEventType.Press, tabCenter!!)
            step(2)
            scene.sendPointerEvent(PointerEventType.Release, tabCenter)
            step(160)

            var introRect: androidx.compose.ui.geometry.Rect? = null
            fun walkText(node: androidx.compose.ui.semantics.SemanticsNode) {
                val label = node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
                if (label != null && label.startsWith("与播放器")) introRect = node.boundsInRoot
                node.children.forEach(::walkText)
            }
            scene.semanticsOwners.forEach { walkText(it.unmergedRootSemanticsNode) }
            val r = introRect ?: error("Intro Text not found in semantics")

            val frame = scene.render(now)
            val pngBytes = frame.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG, 100)!!.bytes
            java.io.File("build/playback-intro-test.png").writeBytes(pngBytes)
            val bi = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(pngBytes))
            val left = r.left.toInt()
            val bg = bi.getRGB(left - 4, r.top.toInt()) and 0xFF
            var firstInkX = -1
            outer@ for (x in (left - 4)..(left + 30)) {
                for (y in (r.top.toInt())..(r.bottom.toInt())) {
                    val v = bi.getRGB(x, y) and 0xFF
                    if (v < bg - 35) { firstInkX = x; break@outer }
                }
            }
            println("intro line rect=$r bg=$bg firstInkX=$firstInkX offset=${firstInkX - r.left}")
            assertTrue(firstInkX >= left, "first glyph must not draw left of Text layout bounds (got $firstInkX < $left)")
            assertTrue(firstInkX - left <= 7, "first glyph must start near Text left bearing (<=7px), offset=${firstInkX - left}")
        } finally {
            scene.close()
        }
    }
}
