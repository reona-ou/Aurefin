package dev.aurefin.shared

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.KeyEvent
import dev.aurefin.feature.player.PlayerOsdHostState
import dev.aurefin.feature.player.PlayerSessionController
import kotlinx.coroutines.flow.StateFlow

/**
 * Platform services required by [AurefinApp] that cannot be expressed with current
 * Compose Multiplatform APIs or are inherently tied to the host OS window/model.
 *
 * - `app-desktop` implements this on top of `WindowsTabletModeObserver`, `WindowsTouchSupport`,
 *   `WindowsHwndHelper` and `java.awt.Window` (`MpvVideoSurface` + `TransparentOsdOverlayWindow`).
 * - `app-android` will implement it with touch-only input signals, `InputMethodManager` and
 *   `AndroidView(SurfaceView)` video host without a separate overlay window.
 */
interface AurefinPlatformHost {
    /** Whether the OS currently reports a tablet / touch-first posture (e.g. Windows tablet mode). */
    val isSystemTabletMode: StateFlow<Boolean>

    /** Whether Settings should show the manual tablet/touch mode toggle (desktop only). */
    val supportsTouchModeToggle: Boolean
        get() = true

    /**
     * Whether the shell should attach its custom left-edge horizontal drag-to-pop gesture on
     * touch devices. Disabled on Android where the OS owns system edge back navigation.
     */
    val supportsInAppEdgeBackGesture: Boolean
        get() = true

    /** Whether the device is an Android TV / 10-foot leanback host. */
    val isTvDevice: Boolean
        get() = false

    /** Human-readable application version shown in Settings -> About (e.g. `0.1.0`). */
    val appVersion: String

    /** Target platform / architecture label shown next to the version badge (e.g. `win-x64`). */
    val platformArch: String

    /** Runtime label shown in Settings -> About (e.g. `JDK 25.0.4 (amd64)`). */
    val runtimeLabel: String

    /** Graphics backend label shown in Settings -> About (e.g. `Skiko DIRECT3D · VSync=true`). */
    val graphicsLabel: String

    /** Diagnostic row label for the active media engine (e.g. `libmpv` on desktop, `播放引擎` on Android). */
    val mediaEngineLabel: String
        get() = "libmpv"

    /** Optional platform-provided media engine summary overriding `peekMediaEnginePath()`. */
    val mediaEngineSummary: String?
        get() = null

    /** Whether Settings -> About should show the desktop online update checker card. */
    val supportsOnlineUpdate: Boolean
        get() = true

    /** Base URL of the release update feed; blank disables the opt-in silent background check. */
    val updateFeedUrl: String
        get() = ""

    /** Requests the platform on-screen keyboard (no-op on platforms without one). */
    fun requestTouchKeyboard() {}

    /** Applies native window chrome for the active theme (title bar / system bars). */
    fun applyDarkTitleBar(darkTheme: Boolean) {}

    /** Hosts the fullscreen video surface + player OSD for [controller]. */
    @Composable
    fun PlayerHost(
        controller: PlayerSessionController,
        isFullscreen: Boolean,
        onToggleFullscreen: () -> Unit,
        onBack: () -> Unit,
        onRegisterKeyEventHandler: (((KeyEvent) -> Boolean)?) -> Unit,
        onUpdateExternalOsdHost: ((PlayerOsdHostState?) -> Unit)?,
    )

    /** Hosts the persistent window-level OSD surface (transparent overlay window on desktop). */
    @Composable
    fun OsdHost(hostState: PlayerOsdHostState?)
}
