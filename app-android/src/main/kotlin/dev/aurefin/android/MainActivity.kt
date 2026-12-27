package dev.aurefin.android

import android.app.PendingIntent
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEvent
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.aurefin.feature.player.AndroidSubtitlePickerBridge
import dev.aurefin.shared.AurefinApp
import kotlinx.coroutines.CompletableDeferred

class MainActivity : ComponentActivity() {
    private val container: AndroidAppContainer
        get() = (application as AurefinAndroidApplication).container

    private var pendingSubtitleDeferred: CompletableDeferred<String?>? = null
    private val openSubtitleLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        pendingSubtitleDeferred?.complete(uri?.toString())
        pendingSubtitleDeferred = null
    }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_PIP_PLAY_PAUSE -> container.playerController.togglePlayPause()
                ACTION_PIP_SEEK_FORWARD -> container.playerController.seekRelative(+10.0)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            IntentFilter().apply {
                addAction(ACTION_PIP_PLAY_PAUSE)
                addAction(ACTION_PIP_SEEK_FORWARD)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        AndroidSubtitlePickerBridge.pickSubtitle = {
            val deferred = CompletableDeferred<String?>()
            pendingSubtitleDeferred = deferred
            runOnUiThread {
                openSubtitleLauncher.launch(arrayOf("text/*", "application/x-subrip", "*/*"))
            }
            deferred.await()
        }

        val platformHost = AndroidAurefinPlatformHost(
            context = applicationContext,
            applySystemBarsTheme = ::applySystemBarsTheme,
            setImmersiveSystemBars = ::setImmersiveSystemBars,
            setScreenBrightness = ::applyScreenBrightness,
            adjustSystemVolume = ::adjustSystemMusicVolume,
            updatePipState = ::updatePictureInPictureParams,
        )

        setContent {
            val backHandler = remember { mutableStateOf<(() -> Boolean)?>(null) }
            val keyHandler = remember { mutableStateOf<((KeyEvent) -> Boolean)?>(null) }
            val searchFocusRequester = remember { FocusRequester() }
            var isFullscreen by remember { mutableStateOf(false) }

            BackHandler {
                if (backHandler.value?.invoke() != true) {
                    finish()
                }
            }

            AurefinApp(
                container = container,
                platformHost = platformHost,
                isFullscreen = isFullscreen,
                onSetFullscreen = { isFullscreen = it },
                searchFocusRequester = searchFocusRequester,
                onRegisterBackHandler = { handler -> backHandler.value = handler },
                onRegisterKeyEventHandler = { handler -> keyHandler.value = handler },
                onExitApplication = { finish() },
            )
        }
    }

    private fun applySystemBarsTheme(darkTheme: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    private fun setImmersiveSystemBars(immersive: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyScreenBrightness(brightness: Float) {
        val lp: WindowManager.LayoutParams = window.attributes
        lp.screenBrightness = brightness.coerceIn(0.05f, 1.0f)
        window.attributes = lp
    }

    private fun adjustSystemMusicVolume(deltaSteps: Int) {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (current + deltaSteps).coerceIn(0, max)
        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
    }

    private fun updatePictureInPictureParams(videoWidth: Int, videoHeight: Int, isPlaying: Boolean) {
        val playPauseIntent = PendingIntent.getBroadcast(
            this,
            1,
            Intent(ACTION_PIP_PLAY_PAUSE).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val ffIntent = PendingIntent.getBroadcast(
            this,
            2,
            Intent(ACTION_PIP_SEEK_FORWARD).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val actions = listOf(
            RemoteAction(
                Icon.createWithResource(this, if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play),
                if (isPlaying) "暂停" else "播放",
                if (isPlaying) "暂停播放" else "继续播放",
                playPauseIntent,
            ),
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_ff),
                "快进",
                "快进 10 秒",
                ffIntent,
            ),
        )
        runCatching {
            setPictureInPictureParams(buildPipParams(videoWidth, videoHeight, isPlaying, actions))
        }
    }

    override fun onDestroy() {
        AndroidSubtitlePickerBridge.pickSubtitle = null
        pendingSubtitleDeferred?.cancel()
        pendingSubtitleDeferred = null
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
        if (isFinishing) {
            container.close()
        }
    }

    companion object {
        private const val ACTION_PIP_PLAY_PAUSE = "dev.aurefin.android.PIP_PLAY_PAUSE"
        private const val ACTION_PIP_SEEK_FORWARD = "dev.aurefin.android.PIP_SEEK_FORWARD"
    }
}
