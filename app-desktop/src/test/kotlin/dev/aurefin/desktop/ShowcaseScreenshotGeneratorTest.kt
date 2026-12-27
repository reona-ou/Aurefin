package dev.aurefin.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinFloatingToolbar
import dev.aurefin.core.designsystem.AurefinFonts
import dev.aurefin.core.designsystem.AurefinJellyfishLogo
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinNavigationRail
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.NavRailDestination
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.railFixedExpandedContent
import dev.aurefin.core.jellyfin.AddressProbeResult
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinChapterMarker
import dev.aurefin.core.jellyfin.JellyfinMediaSegment
import dev.aurefin.core.jellyfin.JellyfinMediaSegmentType
import dev.aurefin.core.jellyfin.ServerAddressEntry
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.PlayerTimeState
import dev.aurefin.feature.settings.AurefinSettingsScreen
import dev.aurefin.feature.settings.SettingsRuntimeInfo
import dev.aurefin.desktop.update.AurefinUpdateChecker
import dev.aurefin.feature.settings.SettingsSection
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.feature.settings.UpdateReleaseAsset
import dev.aurefin.feature.settings.UpdateReleaseInfo
import dev.aurefin.feature.login.LoginController
import dev.aurefin.feature.login.LoginScreen
import dev.aurefin.feature.player.ExpressiveSeekBar
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Renders 100% sanitized, deterministic showcase screenshots for README & GitHub Releases
 * using purely synthetic demo data (zero personal IPs, libraries, usernames, or tokens).
 *
 * Run explicitly with:
 *   $env:AUREFIN_GENERATE_SCREENSHOTS="true"; .\gradlew.bat :app-desktop:test --tests "*ShowcaseScreenshotGeneratorTest" --rerun-tasks
 */
@OptIn(ExperimentalComposeUiApi::class)
class ShowcaseScreenshotGeneratorTest {

    private data class DemoPoster(
        val title: String,
        val subtitle: String,
        val badge: String?,
        val progress: Float,
        val played: Boolean,
        val c1: Color,
        val c2: Color,
        val accent: Color,
        val monogram: String,
    )

    @Test
    fun generateSanitizedShowcaseScreenshotsWhenEnabled() {
        val enabled = System.getProperty("aurefin.generateScreenshots").equals("true", ignoreCase = true) ||
            System.getenv("AUREFIN_GENERATE_SCREENSHOTS").equals("true", ignoreCase = true)
        if (!enabled) {
            return
        }

        AurefinFonts.loadAndPublishBlocking(locale = Locale.SIMPLIFIED_CHINESE)
        AurefinMotionRuntime.updateReduceMotion(true)

        val outDir = File("../docs/screenshots").apply { mkdirs() }
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val checker = AurefinUpdateChecker()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        val demoServerManager = ServerAddressManager(
            scope = scope,
            probeEndpoint = { url, _ ->
                when {
                    url.contains("192.168.") -> AddressProbeResult(reachable = true, latencyMs = 3L)
                    url.contains("100.64.") -> AddressProbeResult(reachable = true, latencyMs = 24L)
                    else -> AddressProbeResult(reachable = true, latencyMs = 68L)
                }
            },
        )
        demoServerManager.configureSession(
            serverId = "demo-server",
            serverName = "Demo Media Server",
            currentUrl = "http://192.168.1.100:8096",
            savedAddresses = listOf(
                ServerAddressEntry(label = "LAN", url = "http://192.168.1.100:8096"),
                ServerAddressEntry(label = "VPN", url = "http://100.64.0.10:8096"),
                ServerAddressEntry(label = "Public", url = "https://media.example.com"),
            ),
            autoSwitchEnabled = true,
        )
        runBlocking { demoServerManager.selectBestFromPrimary("Demo Probe", probeAll = true) }

        val demoUpdateAvailable = UpdateCheckResult.UpdateAvailable(
            currentVersion = "0.1.0",
            release = UpdateReleaseInfo(
                version = "0.2.0",
                publishedAt = "2026-12-27T00:00:00Z",
                releaseNotes = "- Windows SMTC hardware media keys & flyout\n- MediaSegments auto-skip intro/outro\n- English / 简体中文 / 日本語 language switcher",
                releasePageUrl = "https://github.com/example/Aurefin/releases/tag/v0.2.0",
                matchingAsset = UpdateReleaseAsset(
                    fileName = "Aurefin-0.2.0-win-x64.msi",
                    downloadUrl = "https://github.com/example/Aurefin/releases/download/v0.2.0/Aurefin-0.2.0-win-x64.msi",
                    sha256 = "0000",
                    isInstaller = true,
                ),
            ),
        )

        try {
            // 1. Library Screen (Dark, synthetic 100% sanitized movie posters)
            renderToPng(File(outDir, "library-dark.png")) {
                AurefinTheme(darkTheme = true, appLanguage = AppLanguage.ZH_CN) {
                    DemoShellFrame(selectedId = "movies") {
                        DemoLibraryContent()
                    }
                }
            }

            // 2. Player Screen with M3E OSD + ExpressiveSeekBar + MediaSegments Skip Intro
            renderToPng(File(outDir, "player-osd-dark.png")) {
                AurefinTheme(darkTheme = true, appLanguage = AppLanguage.ZH_CN) {
                    DemoPlayerOsdShowcase()
                }
            }

            // 3. Settings - General (Dark, zh-CN, showing Appearance + Language + Tablet Mode)
            renderToPng(File(outDir, "settings-general-dark.png")) {
                AurefinTheme(darkTheme = true, appLanguage = AppLanguage.ZH_CN) {
                    DemoShellFrame(selectedId = "settings") {
                        AurefinSettingsScreen(
                            localStore = store,
                            appearanceMode = AppearanceMode.DARK,
                            onAppearanceModeChange = {},
                            appLanguage = AppLanguage.ZH_CN,
                            onAppLanguageChange = {},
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
                                hardwareDecodeSummary = "D3D11VA · H.264 / HEVC 10-bit / AV1",
                                mediaEnginePath = "libmpv-2.dll",
                            ),
                            onCheckNow = {},
                            serverAddressManager = demoServerManager,
                            initialSection = SettingsSection.GENERAL,
                        )
                    }
                }
            }

            // 4. Settings - Server Multi-Endpoint (Light, zh-CN, sanitized LAN/VPN/Public)
            renderToPng(File(outDir, "settings-server-light.png")) {
                AurefinTheme(darkTheme = false, appLanguage = AppLanguage.ZH_CN) {
                    DemoShellFrame(selectedId = "settings") {
                        AurefinSettingsScreen(
                            localStore = store,
                            appearanceMode = AppearanceMode.LIGHT,
                            onAppearanceModeChange = {},
                            appLanguage = AppLanguage.ZH_CN,
                            onAppLanguageChange = {},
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
                                hardwareDecodeSummary = "D3D11VA · H.264 / HEVC 10-bit / AV1",
                                mediaEnginePath = "libmpv-2.dll",
                            ),
                            onCheckNow = {},
                            serverAddressManager = demoServerManager,
                            initialSection = SettingsSection.SERVER,
                        )
                    }
                }
            }

            // 5. Settings - About & Online Update (Dark, English)
            renderToPng(File(outDir, "settings-about-en.png")) {
                AurefinTheme(darkTheme = true, appLanguage = AppLanguage.EN) {
                    DemoShellFrame(selectedId = "settings") {
                        AurefinSettingsScreen(
                            localStore = store,
                            appearanceMode = AppearanceMode.DARK,
                            onAppearanceModeChange = {},
                            appLanguage = AppLanguage.EN,
                            onAppLanguageChange = {},
                            railExpanded = true,
                            onRailExpandedChange = {},
                            updateChecker = checker,
                            updateResult = demoUpdateAvailable,
                            isChecking = false,
                            runtimeInfo = SettingsRuntimeInfo(
                                appVersion = "0.1.0",
                                platformArch = "win-x64",
                                runtimeLabel = "JDK 25.0.4 (amd64)",
                                graphicsLabel = "Skiko DIRECT3D · VSync=true",
                                hardwareDecodeSummary = "D3D11VA · H.264 / HEVC 10-bit / AV1",
                                mediaEnginePath = "libmpv-2.dll",
                            ),
                            onCheckNow = {},
                            serverAddressManager = demoServerManager,
                            initialSection = SettingsSection.ABOUT,
                        )
                    }
                }
            }

            // 6. Login Screen (Dark, zh-CN)
            val loginController = LoginController(
                jellyfinClient = AurefinJellyfinClient(clientVersion = "0.1.0"),
                localStore = store,
                scope = scope,
                onAuthenticated = {},
            )
            renderToPng(File(outDir, "login-dark.png")) {
                AurefinTheme(darkTheme = true, appLanguage = AppLanguage.ZH_CN) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        LoginScreen(controller = loginController)
                    }
                }
            }
            loginController.cancelBackgroundJobs()

            listOf(
                "library-dark.png",
                "player-osd-dark.png",
                "settings-general-dark.png",
                "settings-server-light.png",
                "settings-about-en.png",
                "login-dark.png",
            ).forEach { name ->
                val f = File(outDir, name)
                assertTrue(f.exists() && f.length() > 10_000L, "Expected generated screenshot ${f.absolutePath}")
            }
        } finally {
            demoServerManager.clearSession()
            scope.cancel()
        }
    }

    @Composable
    private fun DemoLibraryContent() {
        val posters = listOf(
            DemoPoster("Neon Harbor", "2025 · ★ 8.7", "4K HDR", 0.35f, false, Color(0xFF132245), Color(0xFF28578E), Color(0xFF60EFFF), "NH"),
            DemoPoster("Starlight Drift", "2025 · ★ 8.9", "4K DV", 0.62f, false, Color(0xFF261447), Color(0xFF6A2C70), Color(0xFFF08A5D), "SD"),
            DemoPoster("Aurora Valley", "2024 · ★ 8.4", "4K", 0f, false, Color(0xFF0E2A33), Color(0xFF1F6F78), Color(0xFF93E4C1), "AV"),
            DemoPoster("Solstice Protocol", "2026 · ★ 9.1", "4K HDR", 0f, false, Color(0xFF2B1B17), Color(0xFF8C3B2B), Color(0xFFFFB563), "SP"),
            DemoPoster("Paper Lanterns", "2024 · ★ 8.6", "1080p", 1f, true, Color(0xFF33152A), Color(0xFF8B2E52), Color(0xFFFFC1CF), "PL"),
            DemoPoster("Deep Current", "2023 · ★ 8.2", "4K", 0.18f, false, Color(0xFF0B1D3A), Color(0xFF1B4965), Color(0xFF62B6CB), "DC"),
            DemoPoster("Glass Meridian", "2025 · ★ 8.5", "4K HDR", 0f, false, Color(0xFF1E2235), Color(0xFF4A5899), Color(0xFFA3B4F5), "GM"),
            DemoPoster("Orbital Echo", "2024 · ★ 8.8", "4K DV", 0f, false, Color(0xFF141E27), Color(0xFF2C5364), Color(0xFF7DE2D1), "OE"),
            DemoPoster("Midnight Tram", "2023 · ★ 8.1", "1080p", 1f, true, Color(0xFF231942), Color(0xFF5E548E), Color(0xFFBE95C4), "MT"),
            DemoPoster("Amber Horizon", "2025 · ★ 8.3", "4K", 0f, false, Color(0xFF2E1F14), Color(0xFF7F4F24), Color(0xFFE6CCB2), "AH"),
            DemoPoster("Silent Tide", "2024 · ★ 8.0", "4K HDR", 0f, false, Color(0xFF0F2027), Color(0xFF203A43), Color(0xFF8ECAE6), "ST"),
            DemoPoster("Velvet Sky", "2025 · ★ 8.7", "4K", 0.78f, false, Color(0xFF2A183B), Color(0xFF6C3483), Color(0xFFD7BDE2), "VS"),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Movies",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        AurefinMediaBadge(text = "1,248 项", emphasized = true)
                    }
                    Text(
                        text = "SQLite 本地优先缓存 · WebP 按需降采样 · 120Hz 虚拟网格",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = "",
                    onValueChange = {},
                    placeholder = { Text("搜索当前媒体库... (Ctrl+K)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.width(300.dp),
                )
            }

            Spacer(Modifier.height(14.dp))

            AurefinFloatingToolbar {
                AurefinExpressiveChip(label = "最近添加", selected = true, onClick = {})
                AurefinExpressiveChip(label = "按名称", selected = false, onClick = {})
                AurefinExpressiveChip(label = "按评分", icon = Icons.Rounded.Star, selected = false, onClick = {})
                AurefinExpressiveChip(label = "4K HDR", selected = false, onClick = {})
            }

            Spacer(Modifier.height(16.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                items(posters, key = { it.title }) { p ->
                    AurefinPosterCard(
                        title = p.title,
                        subtitle = p.subtitle,
                        progressFraction = p.progress,
                        played = p.played,
                        badge = p.badge,
                        onClick = {},
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.linearGradient(listOf(p.c1, p.c2))),
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    color = p.accent.copy(alpha = 0.22f),
                                    radius = size.width * 0.55f,
                                    center = Offset(size.width * 0.78f, size.height * 0.24f),
                                )
                                drawCircle(
                                    color = p.accent.copy(alpha = 0.14f),
                                    radius = size.width * 0.42f,
                                    center = Offset(size.width * 0.22f, size.height * 0.76f),
                                )
                            }
                            Text(
                                text = p.monogram,
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp,
                                ),
                                color = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier.align(Alignment.Center),
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DemoPlayerOsdShowcase() {
        val timeFlow = MutableStateFlow(
            PlayerTimeState(
                positionSeconds = 112.0,
                durationSeconds = 2840.0,
                bufferedSeconds = 420.0,
            ),
        )
        val chapters = persistentListOf(
            JellyfinChapterMarker(name = "Prologue", startSeconds = 0.0),
            JellyfinChapterMarker(name = "Opening", startSeconds = 85.0),
            JellyfinChapterMarker(name = "Act I · Drift", startSeconds = 175.0),
            JellyfinChapterMarker(name = "Act II · Meridian", startSeconds = 1120.0),
            JellyfinChapterMarker(name = "Finale", startSeconds = 2240.0),
        )
        val segments = persistentListOf(
            JellyfinMediaSegment(id = "intro", type = JellyfinMediaSegmentType.INTRO, startSeconds = 85.0, endSeconds = 175.0),
            JellyfinMediaSegment(id = "outro", type = JellyfinMediaSegmentType.OUTRO, startSeconds = 2690.0, endSeconds = 2840.0),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060913)),
        ) {
            // Synthetic cinematic 21:9 widescreen still (zero copyright / zero personal media)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barH = size.height * 0.09f
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF0C1838), Color(0xFF1B2B5C), Color(0xFF2E1F47), Color(0xFF0A1228)),
                        start = Offset(0f, barH),
                        end = Offset(size.width, size.height - barH),
                    ),
                    topLeft = Offset(0f, barH),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height - barH * 2f),
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF7CC6FE).copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(size.width * 0.52f, size.height * 0.44f),
                        radius = size.height * 0.42f,
                    ),
                    center = Offset(size.width * 0.52f, size.height * 0.44f),
                    radius = size.height * 0.42f,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFC084FC).copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(size.width * 0.34f, size.height * 0.54f),
                        radius = size.height * 0.32f,
                    ),
                    center = Offset(size.width * 0.34f, size.height * 0.54f),
                    radius = size.height * 0.32f,
                )
            }

            // Top & bottom scrims matching PlayerOsdContent (zero blur)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)))),
            )

            // Top OSD Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AurefinExpressiveIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        onClick = {},
                        contentColor = Color.White,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Starlight Drift · S01E01 · First Horizon",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AurefinMediaBadge(text = "4K HEVC 10-bit", emphasized = true)
                            AurefinMediaBadge(text = "D3D11VA 硬解直出")
                            AurefinMediaBadge(text = "DirectPlay · 120Hz")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.Info,
                        contentDescription = "播放诊断",
                        onClick = {},
                        contentColor = Color.White,
                    )
                }
            }

            // MediaSegments Skip Intro Floating Pill
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 28.dp, bottom = 152.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "跳过片头",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    AurefinMediaBadge(text = "Enter", emphasized = true)
                }
            }

            // Bottom M3E OSD Controls + ExpressiveSeekBar
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                ExpressiveSeekBar(
                    timeStateFlow = timeFlow,
                    chapters = chapters,
                    segments = segments,
                    onSeekCommit = {},
                    onScrubbingChanged = {},
                    onPointerActivity = {},
                    isPlaying = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "暂停",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        AurefinExpressiveIconButton(icon = Icons.Rounded.Replay10, contentDescription = "-10s", onClick = {}, contentColor = Color.White)
                        AurefinExpressiveIconButton(icon = Icons.Rounded.Forward10, contentDescription = "+10s", onClick = {}, contentColor = Color.White)
                        AurefinExpressiveIconButton(icon = Icons.Rounded.SkipNext, contentDescription = "下一集", onClick = {}, contentColor = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.88f),
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "80%",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {},
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("1.0x", style = MaterialTheme.typography.labelMedium)
                        }
                        Button(
                            onClick = {},
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.White.copy(alpha = 0.14f),
                                contentColor = Color.White,
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("音轨 · 字幕", style = MaterialTheme.typography.labelMedium)
                        }
                        AurefinExpressiveIconButton(icon = Icons.Rounded.ClosedCaption, contentDescription = "字幕", onClick = {}, contentColor = Color.White)
                        AurefinExpressiveIconButton(icon = Icons.Rounded.Fullscreen, contentDescription = "全屏", onClick = {}, contentColor = Color.White)
                    }
                }
            }
        }
    }

    @Composable
    private fun DemoShellFrame(
        selectedId: String,
        content: @Composable () -> Unit,
    ) {
        val s = aurefinStrings()
        val destinations = persistentListOf(
            NavRailDestination(id = "home", label = s.navHome, icon = Icons.Rounded.Home),
            NavRailDestination(id = "movies", label = "Movies", icon = Icons.Rounded.Movie),
            NavRailDestination(id = "shows", label = "TV Shows", icon = Icons.Rounded.Tv),
            NavRailDestination(id = "anime", label = "Anime", icon = Icons.Rounded.VideoLibrary),
            NavRailDestination(id = "settings", label = s.navSettings, icon = Icons.Rounded.Settings),
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            AurefinNavigationRail(
                destinations = destinations,
                selectedId = selectedId,
                expanded = true,
                onSelect = {},
                header = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .railFixedExpandedContent()
                            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                    ) {
                        AurefinJellyfishLogo(size = 30.dp, showBackdrop = false)
                        Text(
                            text = "Aurefin",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                },
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                content()
            }
        }
    }

    private fun renderToPng(
        targetFile: File,
        width: Int = 1440,
        height: Int = 900,
        content: @Composable () -> Unit,
    ) {
        val scene = ImageComposeScene(
            width = width,
            height = height,
            density = Density(1.25f, 1.0f),
            content = content,
        )
        try {
            var now = 0L
            repeat(60) {
                now += 16_000_000L
                scene.render(now)
            }
            val bytes = scene.render(now)
                .encodeToData(EncodedImageFormat.PNG, 100)!!
                .bytes
            targetFile.writeBytes(bytes)
        } finally {
            scene.close()
        }
    }
}
