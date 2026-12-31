package dev.aurefin.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.AurefinFonts
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.jellyfin.AddressProbeResult
import dev.aurefin.core.jellyfin.ServerAddressEntry
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.desktop.update.AurefinUpdateChecker
import dev.aurefin.feature.settings.AurefinSettingsScreen
import dev.aurefin.feature.settings.SettingsRuntimeInfo
import dev.aurefin.feature.settings.SettingsSection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class SettingsNarrowLayoutTest {

    @Test
    fun portrait360dpSettingsToolbarAndSelectorsRenderWithoutClipping() {
        AurefinFonts.loadAndPublishBlocking(locale = Locale.SIMPLIFIED_CHINESE)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val manager = ServerAddressManager(
            scope = scope,
            probeEndpoint = { url, _ ->
                if (url.contains("192.168")) AddressProbeResult(true, 4L) else AddressProbeResult(true, 32L)
            },
        )
        manager.configureSession(
            serverId = "srv-1",
            serverName = "Home-NAS",
            currentUrl = "http://192.168.1.100:8096",
            savedAddresses = listOf(
                ServerAddressEntry(label = "局域网主线路", url = "http://192.168.1.100:8096"),
                ServerAddressEntry(label = "VPN 备用", url = "http://100.64.0.8:8096"),
            ),
            autoSwitchEnabled = true,
        )
        runBlocking { manager.selectBestFromPrimary("测速", probeAll = true) }

        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val checker = AurefinUpdateChecker()

        fun renderAndAssert(
            fileName: String,
            language: AppLanguage,
            initialSection: SettingsSection,
            expectedTabLabels: List<String>,
            expectedTextWidths: Map<String, Float>,
        ) {
            val scene = ImageComposeScene(width = 360, height = 800, density = Density(1f)) {
                AurefinTheme(darkTheme = true, appLanguage = language) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        AurefinSettingsScreen(
                            localStore = store,
                            appearanceMode = AppearanceMode.SYSTEM,
                            onAppearanceModeChange = {},
                            updateChecker = checker,
                            updateResult = null,
                            isChecking = false,
                            runtimeInfo = SettingsRuntimeInfo(
                                appVersion = "0.3.0",
                                platformArch = "android-arm64-v8a",
                                runtimeLabel = "Android 16 (API 36)",
                                graphicsLabel = "OPPO OPG06 · arm64-v8a",
                                hardwareDecodeSummary = "HW",
                                mediaEnginePath = null,
                            ),
                            onCheckNow = {},
                            appLanguage = language,
                            showTouchModeSetting = language != AppLanguage.ZH_CN,
                            serverAddressManager = manager,
                            initialSection = initialSection,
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
                fun allNodes(): List<SemanticsNode> {
                    val out = mutableListOf<SemanticsNode>()
                    fun walk(n: SemanticsNode) { out.add(n); n.children.forEach(::walk) }
                    scene.semanticsOwners.forEach { walk(it.unmergedRootSemanticsNode) }
                    return out
                }
                fun textNode(label: String): SemanticsNode? =
                    allNodes().firstOrNull {
                        it.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { s -> s.text } == label
                    }

                step(40)
                // Every tab label must have real non-collapsed width in the scrollable toolbar
                val hScrollNode = allNodes().firstOrNull {
                    it.config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange) != null
                }
                assertTrue(hScrollNode != null, "$fileName: settings toolbar must expose horizontal scroll on 360dp")
                val scrollAction = hScrollNode.config.getOrNull(SemanticsActions.ScrollBy)
                assertTrue(scrollAction != null, "$fileName: toolbar ScrollBy action missing")
                val firstTab = expectedTabLabels.first()
                val firstNode = textNode(firstTab)
                assertTrue(firstNode != null && firstNode.boundsInRoot.width >= 20f, "$fileName: first tab '$firstTab' collapsed: $firstNode")
                // Scroll to end to confirm the last tab is fully visible and not crushed
                scrollAction.action?.invoke(400f, 0f)
                step(10)
                val lastTab = expectedTabLabels.last()
                val lastNode = textNode(lastTab)
                assertTrue(lastNode != null && lastNode.boundsInRoot.width >= 24f, "$fileName: last tab '$lastTab' not reachable after horizontal scroll: $lastNode")
                // Export scrolled-right PNG for ZH general too
                val outFileEnd = File("build/${fileName}-scrolled.png")
                outFileEnd.parentFile?.mkdirs()
                outFileEnd.writeBytes(
                    scene.render(now).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG, 100)!!.bytes,
                )
                // Scroll back to start for screenshot & selector assertions
                scrollAction.action?.invoke(-400f, 0f)
                step(10)

                expectedTextWidths.forEach { (label, minWidth) ->
                    val n = textNode(label)
                    assertTrue(n != null, "$fileName: missing expected text '$label'")
                    assertTrue(
                        n.boundsInRoot.width >= minWidth,
                        "$fileName: text '$label' clipped (width=${n.boundsInRoot.width}, expected >= $minWidth)",
                    )
                }

                val outFile = File("build/$fileName.png")
                outFile.parentFile?.mkdirs()
                outFile.writeBytes(
                    scene.render(now).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG, 100)!!.bytes,
                )
            } finally {
                AurefinMotionRuntime.updateReduceMotion(false)
                scene.close()
            }
        }

        try {
            renderAndAssert(
                fileName = "settings-narrow-zh-general",
                language = AppLanguage.ZH_CN,
                initialSection = SettingsSection.GENERAL,
                expectedTabLabels = listOf("通用", "播放", "服务器", "关于"),
                expectedTextWidths = mapOf(
                    "跟随系统" to 44f,
                    "深色模式" to 44f,
                    "浅色模式" to 44f,
                    "简体中文" to 44f,
                    "English" to 30f,
                    "日本語" to 30f,
                ),
            )
            renderAndAssert(
                fileName = "settings-narrow-ja-general",
                language = AppLanguage.JA,
                initialSection = SettingsSection.GENERAL,
                expectedTabLabels = listOf("一般", "再生", "サーバー", "情報と更新"),
                expectedTextWidths = mapOf(
                    "システム準拠" to 64f,
                    "ダーク" to 30f,
                    "ライト" to 30f,
                ),
            )
            renderAndAssert(
                fileName = "settings-narrow-zh-server",
                language = AppLanguage.ZH_CN,
                initialSection = SettingsSection.SERVER,
                expectedTabLabels = listOf("通用", "播放", "服务器", "关于"),
                expectedTextWidths = mapOf(
                    "局域网主线路" to 64f,
                    "http://192.168.1.100:8096" to 120f,
                ),
            )
        } finally {
            scope.cancel()
        }
    }
}
