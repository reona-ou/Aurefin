package dev.aurefin.feature.search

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
import dev.aurefin.core.jellyfin.JellyfinGlobalSearchResult
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinPersonSearchResult
import kotlinx.collections.immutable.persistentListOf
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
 * Headless composition smoke test for [SearchScreen]: renders the populated grouped shelves
 * (movies, series, episodes, people, collections) without throwing.
 */
@OptIn(ExperimentalComposeUiApi::class)
class SearchScreenRenderTest {

    private fun summary(id: String, type: String, name: String) = JellyfinMediaSummary(
        id = id,
        parentId = "lib-1",
        itemType = type,
        name = name,
        seriesName = if (type == "Episode") "Signal" else null,
        seriesId = null,
        seasonNumber = if (type == "Episode") 1 else null,
        episodeNumber = if (type == "Episode") 3 else null,
        productionYear = 2024,
        communityRating = 8.1,
        officialRating = "PG-13",
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = null,
        backdropImageTag = null,
        backdropItemId = null,
    )

    private fun waitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(condition(), "condition not met within ${timeoutMs}ms")
    }

    @Test
    fun searchScreenRendersGroupedShelvesForPopulatedQuery() {
        val width = 1000
        val height = 700
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = SearchController(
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
            debounceMillis = 0L,
        ) { query, _ ->
            Result.success(
                JellyfinGlobalSearchResult(
                    movies = persistentListOf(summary("m1", "Movie", "Movie $query")),
                    series = persistentListOf(summary("s1", "Series", "Series $query")),
                    episodes = persistentListOf(summary("e1", "Episode", "Episode $query")),
                    collections = persistentListOf(summary("b1", "BoxSet", "Set $query")),
                    people = persistentListOf(JellyfinPersonSearchResult("p1", "Jane Doe", "Actor", null)),
                ),
            )
        }

        try {
            controller.onQueryChange("signal")
            waitUntil { controller.state.value.hasSearched && !controller.state.value.isSearching }

            val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
            val bitmap = Bitmap().apply { allocPixels(info) }
            val scene = ImageComposeScene(width = width, height = height) {
                AurefinTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        SearchScreen(
                            controller = controller,
                            onOpenItem = {},
                            onOpenPerson = {},
                        )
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
                val distinctByteValues = bytes.toSet().size
                assertTrue(
                    distinctByteValues > 8,
                    "Expected SearchScreen to paint field and grouped shelves; distinct byte values=$distinctByteValues",
                )
            } finally {
                scene.close()
            }
        } finally {
            controller.cancelJobs()
            scope.cancel()
        }
    }
}
