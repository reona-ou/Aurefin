package dev.aurefin.feature.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.jellyfin.JellyfinPlaylistSummary
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Headless composition smoke test for the Detail screen playlist dialog body: create field,
 * message banner and playlist rows with add/remove actions.
 */
@OptIn(ExperimentalComposeUiApi::class)
class DetailDialogsRenderTest {

    @Test
    fun playlistActionPanelRendersPlaylistsAndCreateField() {
        val width = 560
        val height = 640
        val state = PlaylistActionUiState(
            playlists = persistentListOf(
                JellyfinPlaylistSummary(id = "pl-1", name = "Watchlist", itemCount = 3),
                JellyfinPlaylistSummary(id = "pl-2", name = "Anime", itemCount = 0),
            ),
            membershipEntryIds = persistentMapOf("pl-1" to "entry-1"),
            loaded = true,
            message = "已添加到播放列表",
        )
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = true) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    PlaylistActionPanel(
                        state = state,
                        onAdd = {},
                        onRemove = {},
                        onCreate = {},
                        onRetry = {},
                        onDismiss = {},
                    )
                }
            }
        }
        try {
            var nowNs = 0L
            var bytes = ByteArray(0)
            repeat(24) {
                nowNs += 16_000_000L
                val img = scene.render(nowNs)
                img.readPixels(bitmap)
                bytes = bitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: error("readPixels returned null")
            }
            val distinct = bytes.toSet().size
            assertTrue(distinct > 8, "Expected playlist panel to paint rows and field; distinct=$distinct")
        } finally {
            scene.close()
        }
    }
}
