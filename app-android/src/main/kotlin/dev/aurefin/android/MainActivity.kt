package dev.aurefin.android

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEvent
import androidx.core.view.WindowCompat
import dev.aurefin.shared.AurefinApp

class MainActivity : ComponentActivity() {
    private val container: AndroidAppContainer
        get() = (application as AurefinAndroidApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        val platformHost = AndroidAurefinPlatformHost(
            context = applicationContext,
            applySystemBarsTheme = ::applySystemBarsTheme,
        )

        setContent {
            val backHandler = remember { mutableStateOf<(() -> Boolean)?>(null) }
            val keyHandler = remember { mutableStateOf<((KeyEvent) -> Boolean)?>(null) }
            val searchFocusRequester = remember { FocusRequester() }
            var isFullscreen by remember { mutableStateOf(false) }

            // Route system back (button / gesture) through the shared shell's back handler first.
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

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            container.close()
        }
    }
}
