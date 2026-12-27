package dev.aurefin.feature.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Headless composition smoke test for [FavoritesScreen]: header, tab toolbar and the initial
 * loading state must render without throwing (guards against missing CompositionLocals or
 * layout crashes that unit tests of pure state helpers would miss).
 */
@OptIn(ExperimentalComposeUiApi::class)
class FavoritesScreenRenderTest {
    @Test
    fun favoritesScreenRendersHeaderTabsAndLoadingState() {
        val width = 900
        val height = 600
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = FavoritesController(
            session = CachedSession(
                serverId = "srv-1",
                serverName = "Home Jellyfin",
                serverUrl = "http://127.0.0.1:8096",
                userId = "u-1",
                username = "tester",
                accessToken = "dummy-test-token",
                deviceId = "dev-1",
                isActive = true,
                updatedAt = 0L,
            ),
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = scope,
        )

        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = true) {
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                    FavoritesScreen(controller = controller, onOpenItem = {})
                }
            }
        }
        try {
            var nowNs = 0L
            var bytes = ByteArray(0)
            repeat(30) {
                nowNs += 16_000_000L
                val img = scene.render(nowNs)
                img.readPixels(bitmap)
                bytes = bitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: error("readPixels returned null")
            }
            // Header text, floating tab toolbar and the loading indicator must paint more than a blank surface.
            val distinctByteValues = bytes.toSet().size
            assertTrue(
                distinctByteValues > 8,
                "Expected FavoritesScreen to paint header/tabs/loading; distinct byte values=$distinctByteValues",
            )
        } finally {
            scene.close()
            controller.cancelJobs()
            scope.cancel()
        }
    }
}
