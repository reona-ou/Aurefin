package dev.aurefin.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.KeyEvent
import dev.aurefin.core.player.WindowsHwndHelper
import dev.aurefin.core.player.WindowsTabletModeObserver
import dev.aurefin.core.player.WindowsTouchSupport
import dev.aurefin.desktop.update.AurefinBuildInfo
import dev.aurefin.feature.player.PersistentPlayerOsdHost
import dev.aurefin.feature.player.PlayerOsdHostState
import dev.aurefin.feature.player.PlayerScreen
import dev.aurefin.feature.player.PlayerSessionController
import dev.aurefin.shared.AurefinPlatformHost
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.skiko.SkikoProperties
import java.awt.Window

/**
 * Windows desktop implementation of [AurefinPlatformHost]:
 * - tablet-mode / soft-keyboard signals from Win32 (`WindowsInputModeBridge`, `WindowsTouchSupport`)
 * - DWM immersive dark title bar via `WindowsHwndHelper`
 * - libmpv HWND video surface + persistent transparent OSD overlay window anchored to [ownerWindow]
 * - runtime / SDK labels sourced from [AurefinBuildInfo] and Skiko
 */
class DesktopAurefinPlatformHost(
    private val ownerWindow: Window,
) : AurefinPlatformHost {
    override val isSystemTabletMode: StateFlow<Boolean>
        get() = WindowsTabletModeObserver.isSystemTabletMode

    override val appVersion: String
        get() = AurefinBuildInfo.version

    override val platformArch: String
        get() = AurefinBuildInfo.platformArch

    override val runtimeLabel: String
        get() = "JDK ${System.getProperty("java.version")} (${System.getProperty("os.arch")})"

    override val graphicsLabel: String
        get() = "Skiko ${SkikoProperties.renderApi} · VSync=${SkikoProperties.vsyncEnabled}"

    override val updateFeedUrl: String
        get() = AurefinBuildInfo.updateFeedUrl

    override fun requestTouchKeyboard() {
        WindowsTouchSupport.requestTouchKeyboard()
    }

    override fun applyDarkTitleBar(darkTheme: Boolean) {
        WindowsHwndHelper.applyImmersiveDarkTitleBar(ownerWindow, dark = darkTheme)
    }

    @Composable
    override fun PlayerHost(
        controller: PlayerSessionController,
        isFullscreen: Boolean,
        onToggleFullscreen: () -> Unit,
        onBack: () -> Unit,
        onRegisterKeyEventHandler: (((KeyEvent) -> Boolean)?) -> Unit,
        onUpdateExternalOsdHost: ((PlayerOsdHostState?) -> Unit)?,
    ) {
        PlayerScreen(
            controller = controller,
            ownerWindow = ownerWindow,
            isFullscreen = isFullscreen,
            onToggleFullscreen = onToggleFullscreen,
            onBack = onBack,
            onRegisterKeyEventHandler = onRegisterKeyEventHandler,
            onUpdateExternalOsdHost = onUpdateExternalOsdHost,
        )
    }

    @Composable
    override fun OsdHost(hostState: PlayerOsdHostState?) {
        PersistentPlayerOsdHost(
            ownerWindow = ownerWindow,
            hostState = hostState,
        )
    }
}
