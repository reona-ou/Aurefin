package dev.aurefin.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import coil3.PlatformContext
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinLibraryFilters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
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
 * Headless composition smoke tests for the library filter panel and the library screen toolbar
 * (sort menu, filter chip, shuffle chip, remote-channel filter indicators).
 */
@OptIn(ExperimentalComposeUiApi::class)
class LibraryScreenRenderTest {

    private fun renderAndCountDistinctBytes(
        width: Int,
        height: Int,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): Int {
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        val scene = ImageComposeScene(width = width, height = height, content = content)
        try {
            var nowNs = 0L
            var bytes = ByteArray(0)
            repeat(24) {
                nowNs += 16_000_000L
                val img = scene.render(nowNs)
                img.readPixels(bitmap)
                bytes = bitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: error("readPixels returned null")
            }
            return bytes.toSet().size
        } finally {
            scene.close()
        }
    }

    @Test
    fun filterPanelRendersFacetSectionsWithActiveSelections() {
        val distinct = renderAndCountDistinctBytes(640, 760) {
            AurefinTheme(darkTheme = true) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    LibraryFilterPanel(
                        filters = LibraryFilterState(
                            unplayedOnly = true,
                            favoritesOnly = true,
                            selectedGenres = persistentSetOf("Action"),
                            selectedYears = persistentSetOf(2024),
                            selectedTags = persistentSetOf("4K"),
                            officialRatings = persistentSetOf("PG-13"),
                        ),
                        available = JellyfinLibraryFilters(
                            genres = persistentListOf("Action", "Drama", "Sci-Fi"),
                            years = persistentListOf(2024, 2023, 2020),
                            tags = persistentListOf("4K", "HDR"),
                            officialRatings = persistentListOf("PG-13", "R"),
                        ),
                        isLoading = false,
                        onToggleUnplayed = {},
                        onToggleFavorites = {},
                        onToggleGenre = {},
                        onToggleYear = {},
                        onToggleTag = {},
                        onToggleOfficialRating = {},
                        onClear = {},
                        onDismiss = {},
                    )
                }
            }
        }
        assertTrue(distinct > 8, "Expected filter panel to paint sections/chips; distinct=$distinct")
    }

    @Test
    fun libraryScreenRendersToolbarWithSortFilterAndShuffle() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val db = AurefinDatabaseFactory.create(path = null)
        val store = AurefinLocalStore(db)
        val controller = LibraryController(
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
            localStore = store,
            scope = scope,
        )
        try {
            val distinct = renderAndCountDistinctBytes(1000, 640) {
                AurefinTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        LibraryScreen(
                            controller = controller,
                            searchFocusRequester = FocusRequester(),
                            onOpenItem = {},
                            onShuffle = {},
                        )
                    }
                }
            }
            assertTrue(distinct > 8, "Expected LibraryScreen to paint header/toolbar; distinct=$distinct")
        } finally {
            controller.cancelJobs()
            scope.cancel()
        }
    }
}
