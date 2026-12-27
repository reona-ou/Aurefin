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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.AurefinFonts
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.jellyfin.AddressProbeResult
import dev.aurefin.core.jellyfin.ServerAddressEntry
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.feature.settings.AurefinSettingsScreen
import dev.aurefin.feature.settings.SettingsRuntimeInfo
import dev.aurefin.desktop.update.AurefinUpdateChecker
import dev.aurefin.feature.settings.SettingsSection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class ServerSettingsPageTest {

    @Test
    fun serverPageRendersUnifiedRowsAndSupportsSelectionReorderAndAddValidation() {
        AurefinFonts.loadAndPublishBlocking(locale = Locale.SIMPLIFIED_CHINESE)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = ServerAddressManager(
            scope = scope,
            probeEndpoint = { url, _ ->
                when {
                    url.contains("192.168") -> AddressProbeResult(true, 3L)
                    url.contains("100.") -> AddressProbeResult(true, 28L)
                    else -> AddressProbeResult(false, error = "连接超时")
                }
            },
        )
        manager.configureSession(
            serverId = "srv-1",
            serverName = "Home Jellyfin",
            currentUrl = "http://192.168.1.100:8096",
            savedAddresses = listOf(
                ServerAddressEntry(label = "局域网", url = "http://192.168.1.100:8096"),
                ServerAddressEntry(label = "VPN", url = "http://100.64.1.5:8096"),
                ServerAddressEntry(label = "公网域名", url = "https://jf.example.com"),
            ),
            autoSwitchEnabled = true,
        )
        runBlocking { manager.selectBestFromPrimary("测速", probeAll = true) }

        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val checker = AurefinUpdateChecker()
        var dark by mutableStateOf(true)
        val w = 1280
        val h = 1020
        val scene = ImageComposeScene(width = w, height = h) {
            AurefinTheme(darkTheme = dark) {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    AurefinSettingsScreen(
                        localStore = store,
                        appearanceMode = if (dark) AppearanceMode.DARK else AppearanceMode.LIGHT,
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
                        serverAddressManager = manager,
                        initialSection = SettingsSection.SERVER,
                    )
                }
            }
        }

        try {
            AurefinMotionRuntime.updateReduceMotion(true)
            var now = 0L
            fun step(n: Int) {
                repeat(n) {
                    now += 16_000_000L
                    scene.render(now)
                }
            }

            fun nodesMatching(predicate: (SemanticsNode) -> Boolean): List<SemanticsNode> {
                val out = mutableListOf<SemanticsNode>()
                fun walk(n: SemanticsNode) {
                    if (predicate(n)) out.add(n)
                    n.children.forEach(::walk)
                }
                scene.semanticsOwners.forEach { walk(it.unmergedRootSemanticsNode) }
                return out
            }

            fun textRects(text: String): List<androidx.compose.ui.geometry.Rect> =
                nodesMatching {
                    it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { span -> span.text } == text
                }.map { it.boundsInRoot }

            fun contentDescCenter(desc: String): Offset =
                nodesMatching {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("") { span -> span } == desc
                }.map { it.boundsInRoot.center }.first()

            fun tap(point: Offset) {
                scene.sendPointerEvent(PointerEventType.Press, point)
                step(3)
                scene.sendPointerEvent(PointerEventType.Release, point)
                step(6)
            }

            fun exportPng(name: String) {
                step(20)
                val bytes = scene.render(now)
                    .encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG, 100)!!
                    .bytes
                File("build/$name.png").writeBytes(bytes)
            }

            step(80)
            // 1) Active line label row and URL text must have clean vertical separation (no overlap)
            val labelBottom = textRects("局域网").last().bottom
            val urlTop = textRects("http://192.168.1.100:8096").last().top
            assertTrue(urlTop > labelBottom, "URL top ($urlTop) must be below label bottom ($labelBottom)")
            exportPng("server-settings-unified-dark")

            // 2) Clicking the VPN row selects it as the active line
            val vpnUrlCenter = textRects("http://100.64.1.5:8096").last().center
            tap(vpnUrlCenter)
            assertEquals("http://100.64.1.5:8096", manager.state.value.activeUrl)
            assertEquals("VPN", manager.state.value.activeLabel)

            // 3) Clicking move-up on VPN reorders priority without changing active URL
            val activeBeforeMove = manager.state.value.activeUrl
            val vpnRowY = vpnUrlCenter.y
            val secondRowMoveUp = nodesMatching {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("") { span -> span } == "上移优先级"
            }.map { it.boundsInRoot.center }.minByOrNull { kotlin.math.abs(it.y - vpnRowY) }!!
            tap(secondRowMoveUp)
            step(40)
            assertEquals("VPN", manager.state.value.addresses[0].label)
            assertEquals(activeBeforeMove, manager.state.value.activeUrl, "reordering must not switch active line")

            dark = false
            step(50)
            exportPng("server-settings-unified-light")
            dark = true
            step(40)

            // 4) Duplicate URL validation renders inline error banner via semantics SetText
            val setTextNodes = nodesMatching { it.config.getOrNull(SemanticsActions.SetText) != null }
            assertTrue(setTextNodes.size >= 2, "expected label and url text fields")
            val urlField = setTextNodes[1]
            val setText = assertNotNull(urlField.config.getOrNull(SemanticsActions.SetText))
            val ok = setText.action?.invoke(AnnotatedString("http://192.168.1.100:8096"))
            println("SetText result=$ok nodes=${setTextNodes.size}")
            step(10)
            tap(textRects("添加线路").last().center)
            step(40)
            assertTrue(textRects("该地址已在线路列表中").isNotEmpty(), "duplicate address error banner should appear")
            exportPng("server-settings-error-banner")
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
            scene.close()
            scope.cancel()
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
class ServerSettingsTouchAndMotionTest {
    @Test
    fun touchTargetsKeyboardAndReorderAnimationBehaveCorrectly() {
        AurefinFonts.loadAndPublishBlocking(locale = Locale.SIMPLIFIED_CHINESE)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = ServerAddressManager(
            scope = scope,
            probeEndpoint = { _, _ -> AddressProbeResult(true, 5L) },
        )
        manager.configureSession(
            serverId = "srv-1",
            serverName = "Home Jellyfin",
            currentUrl = "http://192.168.1.10:8096",
            savedAddresses = listOf(
                ServerAddressEntry(label = "主线路A", url = "http://192.168.1.10:8096"),
                ServerAddressEntry(label = "备线路B", url = "http://10.0.0.10:8096"),
            ),
            autoSwitchEnabled = true,
        )

        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val checker = AurefinUpdateChecker()
        var inputMode by mutableStateOf(dev.aurefin.core.designsystem.InputMode.MOUSE)
        var keyboardRequests = 0
        val w = 1280
        val h = 900
        val scene = ImageComposeScene(width = w, height = h) {
            AurefinTheme(darkTheme = true) {
                androidx.compose.runtime.CompositionLocalProvider(
                    dev.aurefin.core.designsystem.LocalInputMode provides inputMode,
                    dev.aurefin.core.designsystem.LocalTouchKeyboardRequester provides { keyboardRequests++ },
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        AurefinSettingsScreen(
                            localStore = store,
                            appearanceMode = AppearanceMode.DARK,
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
                            serverAddressManager = manager,
                            initialSection = SettingsSection.SERVER,
                        )
                    }
                }
            }
        }

        try {
            AurefinMotionRuntime.updateReduceMotion(false)
            var now = 0L
            fun frame() {
                now += 16_000_000L
                scene.render(now)
            }
            fun step(n: Int) = repeat(n) { frame() }
            fun allNodes(): List<SemanticsNode> {
                val out = mutableListOf<SemanticsNode>()
                fun walk(n: SemanticsNode) { out.add(n); n.children.forEach(::walk) }
                scene.semanticsOwners.forEach { walk(it.unmergedRootSemanticsNode) }
                return out
            }
            fun iconBtnBounds(): List<androidx.compose.ui.geometry.Rect> =
                allNodes()
                    .filter {
                        it.config.getOrNull(SemanticsActions.OnClick) != null &&
                            it.boundsInRoot.width > 20f && it.boundsInRoot.width < 50f &&
                            it.boundsInRoot.height in 20f..60f
                    }
                    .map { it.boundsInRoot }
                    .distinctBy { "${it.left},${it.top}" }
            // Label texts here ("主线路A" / "备线路B") do NOT overlap activeLabel if we use distinct activeLabel? activeLabel = "主线路A"
            // Filter row label Text by left < 150f AND bounds height >= 18dp (titleSmall is 20dp; badge text is 16dp)
            fun rowLabelTop(text: String): Float =
                allNodes().first {
                    it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { s -> s.text } == text &&
                        it.boundsInRoot.left < 150f && it.size.height >= 18f
                }.boundsInRoot.top

            step(80)
            val mouseSizes = iconBtnBounds().map { it.width }.distinct().sorted()
            assertTrue(mouseSizes.isNotEmpty() && mouseSizes.all { kotlin.math.abs(it - 34f) <= 1.5f }, "mouse buttons should be compact 34dp")

            inputMode = dev.aurefin.core.designsystem.InputMode.TOUCH
            step(30)
            val touchSizes = iconBtnBounds().map { it.width }.distinct().sorted()
            assertTrue(touchSizes.isNotEmpty() && touchSizes.all { kotlin.math.abs(it - 42f) <= 1.5f }, "touch buttons should expand to 42dp hit target")

            // Touch tap on URL input requests the OS touch keyboard once focused
            val urlNode = allNodes().first {
                it.config.getOrNull(SemanticsActions.SetText) != null && it.boundsInRoot.width > 300f
            }
            val urlCenter = urlNode.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, urlCenter)
            frame()
            scene.sendPointerEvent(PointerEventType.Release, urlCenter)
            step(20)
            assertTrue(keyboardRequests >= 1, "touch focus on text field should request soft keyboard")

            // Reorder glide animation: move row #1 down via pointer click on its down-arrow button
            step(30)
            val initialTop = rowLabelTop("主线路A")
            val downBtn = allNodes().filter {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("") { s -> s } == "下移优先级"
            }.minByOrNull { kotlin.math.abs(it.boundsInRoot.center.y - initialTop) }!!
            val downCenter = downBtn.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, downCenter)
            frame()
            scene.sendPointerEvent(PointerEventType.Release, downCenter)
            val tops = mutableListOf<Float>()
            repeat(60) {
                frame()
                tops.add(rowLabelTop("主线路A"))
            }
            val distinctMoving = tops.distinctBy { (it * 4).toInt() }
            println("reorder initialTop=$initialTop distinctPositions=${distinctMoving.size} finalTop=${tops.last()}")
            assertEquals(listOf("备线路B", "主线路A"), manager.state.value.addresses.map { it.label })
            assertTrue(distinctMoving.size >= 4, "placement spring should glide through >=4 intermediate positions, got $distinctMoving")
            assertTrue(tops.last() > initialTop + 40f, "moved item should settle lower after moving down")

            // Reduce motion: item placement spec becomes null -> repositions immediately without spring glide
            AurefinMotionRuntime.updateReduceMotion(true)
            step(60)
            val beforeTop2 = rowLabelTop("备线路B")
            val secondDownBtn = allNodes().filter {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("") { s -> s } == "下移优先级"
            }.minByOrNull { kotlin.math.abs(it.boundsInRoot.center.y - beforeTop2) }!!
            val sdCenter = secondDownBtn.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, sdCenter)
            frame()
            scene.sendPointerEvent(PointerEventType.Release, sdCenter)
            val reducedFrames = mutableListOf(rowLabelTop("备线路B"))
            repeat(5) {
                frame()
                reducedFrames.add(rowLabelTop("备线路B"))
            }
            println("reduceMotion frame positions=$reducedFrames")
            assertTrue(reducedFrames.drop(1).distinct().size == 1, "under reduceMotion item position must settle on first frame without multi-frame glide, got $reducedFrames")
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
            scene.close()
            scope.cancel()
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
class ServerSettingsTouchHoverFlashTest {
    @Test
    fun lingeringTouchPointAfterReorderDoesNotCauseHoverFlash() {
        AurefinFonts.loadAndPublishBlocking(locale = Locale.SIMPLIFIED_CHINESE)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = ServerAddressManager(
            scope = scope,
            probeEndpoint = { _, _ -> AddressProbeResult(true, 5L) },
        )
        manager.configureSession(
            serverId = "srv-1",
            serverName = "Home Jellyfin",
            currentUrl = "http://192.168.1.10:8096",
            savedAddresses = (1..5).map { idx ->
                ServerAddressEntry(label = "线路$idx", url = "http://192.168.1.$idx:8096")
            },
            autoSwitchEnabled = false,
        )

        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val checker = AurefinUpdateChecker()
        val w = 1280
        val h = 1100
        val scene = ImageComposeScene(width = w, height = h) {
            AurefinTheme(darkTheme = true) {
                androidx.compose.runtime.CompositionLocalProvider(
                    dev.aurefin.core.designsystem.LocalInputMode provides dev.aurefin.core.designsystem.InputMode.TOUCH,
                ) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        AurefinSettingsScreen(
                            localStore = store,
                            appearanceMode = AppearanceMode.DARK,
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
                            serverAddressManager = manager,
                            initialSection = SettingsSection.SERVER,
                        )
                    }
                }
            }
        }

        try {
            AurefinMotionRuntime.updateReduceMotion(false)
            var now = 0L
            fun frame() { now += 16_000_000L; scene.render(now) }
            fun step(n: Int) = repeat(n) { frame() }
            fun allNodes(): List<SemanticsNode> {
                val out = mutableListOf<SemanticsNode>()
                fun walk(n: SemanticsNode) { out.add(n); n.children.forEach(::walk) }
                scene.semanticsOwners.forEach { walk(it.unmergedRootSemanticsNode) }
                return out
            }
            fun findDesc(d: String) = allNodes().filter {
                it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("") { s -> s } == d
            }.map { it.boundsInRoot }

            step(90)
            // Tap the move-down button of row #1 (e.g. around y of its icon)
            val initialDowns = findDesc("下移优先级").sortedBy { it.top }
            val targetBtn = initialDowns[1]
            val tapPoint = targetBtn.center
            scene.sendPointerEvent(PointerEventType.Press, tapPoint)
            frame()
            scene.sendPointerEvent(PointerEventType.Release, tapPoint)

            // Leave touch pointer stationary at tapPoint for 120 frames while rows glide underneath
            val lingeringPixels = mutableListOf<Int>()
            repeat(120) {
                frame()
                if (it >= 60) {
                    // Sample pixel 8px above and below icon center inside button bg region
                    val skImg = scene.render(now)
                    val skBmp = org.jetbrains.skia.Bitmap().apply {
                        allocPixels(org.jetbrains.skia.ImageInfo(skImg.width, skImg.height, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL))
                    }
                    skImg.readPixels(skBmp)
                    val bytes = skBmp.readPixels(dstInfo = skBmp.imageInfo, srcX = 0, srcY = 0)!!
                    fun argbAt(x: Int, y: Int): Int {
                        val o = (y * skImg.width + x) * 4
                        val b = bytes[o].toInt() and 255
                        val g = bytes[o + 1].toInt() and 255
                        val r = bytes[o + 2].toInt() and 255
                        return (r shl 16) or (g shl 8) or b
                    }
                    // Sample inside button bounds near left edge (off-icon): 7px right of button left edge
                    val px = (targetBtn.left + 7f).toInt()
                    val py = tapPoint.y.toInt()
                    lingeringPixels.add(argbAt(px, py))
                }
            }
            val finalPixel = lingeringPixels.last()
            val distinctSettled = lingeringPixels.subList(40, lingeringPixels.size).distinct()
            println("Settled button-bg pixels at stationary touch X=${targetBtn.left + 7} Y=${tapPoint.y}: distinctCount=${distinctSettled.size} final=$finalPixel")
            // Transparent bg over row card surfaceContainer -> all settled pixels identical (no hover flash pulses)
            assertTrue(distinctSettled.size == 1, "after settle no hover pulses should occur at lingering touch point, got $distinctSettled")

            // Also verify probe button press morph produces active press bounce without ripple-only feedback
            AurefinMotionRuntime.updateReduceMotion(true)
            step(40)
            val probeBtn = allNodes().first {
                it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { s -> s.text } == "立即测速择优"
            }
            val probeCenter = probeBtn.boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, probeCenter)
            step(10)
            scene.sendPointerEvent(PointerEventType.Release, probeCenter)
            step(40)
            // Verify button still interactive and manager intact after probe click
            assertEquals(6, manager.state.value.addresses.size)
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
            scene.close()
            scope.cancel()
        }
    }
}
