package dev.aurefin.feature.person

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
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinPersonDetail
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
 * Headless composition smoke test for [PersonScreen]: renders the loaded profile header
 * (avatar/name/metadata/biography) and the in-library works grid without throwing.
 */
@OptIn(ExperimentalComposeUiApi::class)
class PersonScreenRenderTest {

    private fun waitUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(condition(), "condition not met within ${timeoutMs}ms")
    }

    private fun summary(id: String, name: String, year: Int) = JellyfinMediaSummary(
        id = id,
        parentId = "lib-1",
        itemType = "Movie",
        name = name,
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = year,
        communityRating = 8.0,
        officialRating = "R",
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = null,
        backdropImageTag = null,
        backdropItemId = null,
    )

    @Test
    fun personScreenRendersHeaderAndWorksGrid() {
        val width = 900
        val height = 700
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = PersonController(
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
            personId = "p-1",
            initialName = "Keanu Reeves",
            initialImageTag = null,
            initialRole = "Actor",
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = scope,
            loadPersonDetail = {
                Result.success(
                    JellyfinPersonDetail(
                        id = "p-1",
                        name = "Keanu Reeves",
                        overview = "Known for The Matrix and John Wick.",
                        birthDate = "1964-09-02",
                        birthPlace = "Beirut, Lebanon",
                    ),
                )
            },
            loadWorks = { _, _ ->
                Result.success(
                    persistentListOf(
                        summary("m1", "The Matrix", 1999),
                        summary("m2", "John Wick", 2014),
                    ),
                )
            },
        )

        try {
            controller.start()
            waitUntil { !controller.state.value.isLoading && controller.state.value.works.isNotEmpty() }

            val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
            val bitmap = Bitmap().apply { allocPixels(info) }
            val scene = ImageComposeScene(width = width, height = height) {
                AurefinTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                        PersonScreen(
                            controller = controller,
                            onBack = {},
                            onOpenItem = {},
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
                    "Expected PersonScreen to paint profile header and works; distinct byte values=$distinctByteValues",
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
