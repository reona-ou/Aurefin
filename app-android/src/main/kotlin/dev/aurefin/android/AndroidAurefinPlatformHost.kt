package dev.aurefin.android

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Process
import android.app.UiModeManager
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.viewinterop.AndroidView
import dev.aurefin.core.player.android.Media3PlayerController
import dev.aurefin.feature.player.PlayerOsdContent
import dev.aurefin.feature.player.PlayerOsdHostState
import dev.aurefin.feature.player.PlayerSessionController
import dev.aurefin.shared.AurefinPlatformHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Android implementation of [AurefinPlatformHost].
 *
 * - TV vs tablet: [UiModeManager.currentModeType] == [Configuration.UI_MODE_TYPE_TELEVISION]
 *   (falls back to the resource configuration when the service is unavailable).
 * - Tablets report a touch-first posture (`isSystemTabletMode = true`), so the shared shell
 *   resolves `InputMode.TOUCH`; TV keeps `false` (D-Pad / `InputMode.DPAD` lands with phase 4 TV work).
 * - Video playback is still the phase-1 placeholder: phase 4 replaces [PlayerHost] with
 *   Media3 / mpv-android surfaces. Android layers the OSD in the same window, so [OsdHost] is a no-op.
 */
class AndroidAurefinPlatformHost(
    context: Context,
    private val applySystemBarsTheme: (darkTheme: Boolean) -> Unit = {},
    private val setImmersiveSystemBars: (immersive: Boolean) -> Unit = {},
    private val setScreenBrightness: (Float) -> Unit = {},
    private val adjustSystemVolume: (deltaSteps: Int) -> Unit = {},
    private val updatePipState: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit = { _, _, _ -> },
    private val onImmersiveChanged: (Boolean) -> Unit = {},
) : AurefinPlatformHost {
    private val isTelevision: Boolean = isTelevisionUiMode(context)

    /** True when running on an Android TV (LEANBACK) device. */
    val isTv: Boolean get() = isTelevision

    override val isTvDevice: Boolean get() = isTelevision

    override val isSystemTabletMode: StateFlow<Boolean> = MutableStateFlow(!isTelevision)

    override val appVersion: String = readAppVersionName(context)

    override val platformArch: String = "android-${currentAbi()}"

    override val runtimeLabel: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    override val graphicsLabel: String = "${Build.MANUFACTURER} ${Build.MODEL} · ${currentAbi()}"

    override val updateFeedUrl: String = ""

    override val offlineDownloadsDirPath: String =
        (context.getExternalFilesDir("downloads") ?: File(context.filesDir, "downloads")).absolutePath

    override fun applyDarkTitleBar(darkTheme: Boolean) {
        // Android has no title bar; the host toggles system status/navigation bar icon contrast.
        applySystemBarsTheme(darkTheme)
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
        val media3 = controller.mpvController as? Media3PlayerController
        val engineState by controller.mpvState.collectAsState()

        LaunchedEffect(engineState.videoWidth, engineState.videoHeight, engineState.isPlaying) {
            updatePipState(engineState.videoWidth, engineState.videoHeight, engineState.isPlaying)
        }

        DisposableEffect(controller) {
            onImmersiveChanged(true)
            setImmersiveSystemBars(true)
            controller.attachOwnerWindow(1L)
            controller.start()
            onDispose {
                setImmersiveSystemBars(false)
                onImmersiveChanged(false)
                controller.stop()
                media3?.detachSurface()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (media3 != null) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceView(ctx).also { sv ->
                            media3.attachSurfaceView(sv)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            PlayerOsdContent(
                controller = controller,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onBack = onBack,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    @Composable
    override fun OsdHost(hostState: PlayerOsdHostState?) {
        // No separate transparent overlay window on Android: the OSD is composed above the video surface.
    }
}

internal fun isTelevisionUiMode(context: Context): Boolean {
    val fromService = (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
    val modeType = fromService ?: (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK)
    return modeType == Configuration.UI_MODE_TYPE_TELEVISION
}

@Suppress("DEPRECATION")
internal fun readAppVersionName(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.1.0"

internal fun currentAbi(): String {
    val abis = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
    return abis.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
        ?: abis.firstOrNull()
        ?: if (Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
}
