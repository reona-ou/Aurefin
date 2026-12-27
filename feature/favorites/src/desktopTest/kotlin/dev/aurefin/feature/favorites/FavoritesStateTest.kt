package dev.aurefin.feature.favorites

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.jellyfin.JellyfinFavoriteItemType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoritesStateTest {
    @Test
    fun `each tab maps to its Jellyfin favorite item family`() {
        assertEquals(JellyfinFavoriteItemType.MOVIE, FavoritesTab.MOVIES.toFavoriteItemType())
        assertEquals(JellyfinFavoriteItemType.SERIES, FavoritesTab.SERIES.toFavoriteItemType())
        assertEquals(JellyfinFavoriteItemType.EPISODE, FavoritesTab.EPISODES.toFavoriteItemType())
    }

    @Test
    fun `updateTab only mutates the targeted tab and preserves the rest`() {
        val initial = FavoritesUiState(serverUrl = "http://10.0.0.2:8096")
        val updated = initial.updateTab(FavoritesTab.SERIES) { it.copy(totalCount = 7, hasLoaded = true) }

        assertEquals(7, updated.tab(FavoritesTab.SERIES).totalCount)
        assertTrue(updated.tab(FavoritesTab.SERIES).hasLoaded)
        assertEquals(0, updated.tab(FavoritesTab.MOVIES).totalCount)
        assertFalse(updated.tab(FavoritesTab.MOVIES).hasLoaded)
        assertEquals(initial.tab(FavoritesTab.EPISODES), updated.tab(FavoritesTab.EPISODES))
        assertEquals("http://10.0.0.2:8096", updated.serverUrl)
    }

    @Test
    fun `hasMore only becomes true after load when more items remain on server`() {
        val page = FavoritesTabState(
            items = kotlinx.collections.immutable.persistentListOf(sampleItem("m1")),
            totalCount = 2,
            hasLoaded = true,
        )
        assertTrue(page.hasMore)
        assertFalse(page.copy(isLoading = true).hasMore)
        assertFalse(page.copy(isLoadingMore = true).hasMore)
        assertFalse(page.copy(totalCount = 1).hasMore)
        assertFalse(page.copy(hasLoaded = false).hasMore)
    }

    @Test
    fun `episode card shows series title with SxxEyy subtitle and movie card falls back to year`() {
        val episode = sampleItem("ep-1").copy(
            itemType = "Episode",
            name = "Pilot",
            seriesName = "Test Series",
            seasonNumber = 1,
            episodeNumber = 2,
            productionYear = 2024,
        )
        assertEquals("Test Series" to "S01E02 · Pilot", favoriteCardText(episode, FavoritesTab.EPISODES))

        val unnamedSeriesEpisode = episode.copy(seriesName = null)
        assertEquals("Pilot" to "S01E02", favoriteCardText(unnamedSeriesEpisode, FavoritesTab.EPISODES))

        val movie = sampleItem("m-1").copy(name = "Dune", productionYear = 2021)
        assertEquals("Dune" to "2021", favoriteCardText(movie, FavoritesTab.MOVIES))
    }

    private fun sampleItem(id: String) = CachedMediaItem(
        id = id,
        serverId = "srv-1",
        parentId = "lib",
        itemType = "Movie",
        name = "Movie $id",
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = 2024,
        communityRating = 8.0,
        officialRating = "PG-13",
        runtimeTicks = 7_200_000_000L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = "tag-$id",
        backdropImageTag = null,
        backdropItemId = null,
        videoResolution = null,
        videoRange = null,
        audioChannels = null,
    )
}
