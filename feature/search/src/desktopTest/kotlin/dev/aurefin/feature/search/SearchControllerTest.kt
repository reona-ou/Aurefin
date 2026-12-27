package dev.aurefin.feature.search

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinGlobalSearchResult
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinPersonSearchResult
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchControllerTest {

    private val session = CachedSession(
        serverId = "srv-1",
        serverName = "Home Jellyfin",
        serverUrl = "http://127.0.0.1:8096",
        userId = "u-1",
        username = "tester",
        accessToken = "dummy-test-token",
        deviceId = "dev-1",
        isActive = true,
        updatedAt = 0L,
    )

    private fun summary(id: String, type: String, name: String) = JellyfinMediaSummary(
        id = id,
        parentId = "lib-1",
        itemType = type,
        name = name,
        seriesName = if (type == "Episode") "Show $id" else null,
        seriesId = null,
        seasonNumber = if (type == "Episode") 1 else null,
        episodeNumber = if (type == "Episode") 2 else null,
        productionYear = 2024,
        communityRating = null,
        officialRating = null,
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = null,
        backdropImageTag = null,
        backdropItemId = null,
    )

    private fun sampleResult(query: String) = JellyfinGlobalSearchResult(
        movies = persistentListOf(summary("m1", "Movie", "Movie $query")),
        series = persistentListOf(summary("s1", "Series", "Series $query")),
        episodes = persistentListOf(summary("e1", "Episode", "Episode $query")),
        collections = persistentListOf(summary("b1", "BoxSet", "Set $query")),
        people = persistentListOf(JellyfinPersonSearchResult("p1", "Person $query", "Actor", null)),
    )

    @Test
    fun debounces250msAndCancelsSupersededQueries() = runTest {
        val calls = mutableListOf<String>()
        val controller = SearchController(
            session = session,
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            debounceMillis = 250L,
        ) { query, _ ->
            calls += query
            Result.success(sampleResult(query))
        }

        controller.onQueryChange("m")
        advanceTimeBy(100)
        controller.onQueryChange("mo")
        advanceTimeBy(100)
        controller.onQueryChange("mov")
        assertEquals(250L, SearchController.DEFAULT_DEBOUNCE_MS)
        assertTrue(controller.state.value.isSearching)

        advanceTimeBy(249)
        runCurrent()
        assertTrue(calls.isEmpty(), "search must not fire before the 250ms debounce elapses")

        advanceTimeBy(1)
        runCurrent()
        assertEquals(listOf("mov"), calls)

        val state = controller.state.value
        assertFalse(state.isSearching)
        assertTrue(state.hasSearched)
        assertNull(state.errorMessage)
        assertEquals(listOf("Movie mov"), state.movies.map { it.name })
        assertEquals(listOf("Series mov"), state.series.map { it.name })
        assertEquals(listOf("Episode mov"), state.episodes.map { it.name })
        assertEquals(listOf("Set mov"), state.collections.map { it.name })
        assertEquals(listOf("p1"), state.people.map { it.id })
        assertEquals("Actor", state.people.first().type)
        assertFalse(state.isEmptyResult)
    }

    @Test
    fun clearingQueryCancelsPendingRequestAndResetsState() = runTest {
        val calls = mutableListOf<String>()
        val controller = SearchController(
            session = session,
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            debounceMillis = 250L,
        ) { query, _ ->
            calls += query
            Result.success(sampleResult(query))
        }

        controller.onQueryChange("avatar")
        advanceTimeBy(120)
        controller.clear()
        advanceTimeBy(400)
        runCurrent()

        assertTrue(calls.isEmpty())
        val state = controller.state.value
        assertEquals("", state.query)
        assertFalse(state.isSearching)
        assertFalse(state.hasSearched)
        assertFalse(state.hasAnyResult)
        assertFalse(state.isEmptyResult)
    }

    @Test
    fun failureSurfacesErrorAndRetryReissuesQuery() = runTest {
        var attempts = 0
        val controller = SearchController(
            session = session,
            jellyfinClient = AurefinJellyfinClient(clientVersion = "test"),
            scope = backgroundScope,
            debounceMillis = 250L,
        ) { query, _ ->
            attempts += 1
            if (attempts == 1) {
                Result.failure(IllegalStateException("offline"))
            } else {
                Result.success(sampleResult(query))
            }
        }

        controller.onQueryChange("dune")
        advanceTimeBy(250)
        runCurrent()
        var state = controller.state.value
        assertFalse(state.isSearching)
        assertTrue(state.hasSearched)
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("offline"))
        assertFalse(state.hasAnyResult)

        controller.retry()
        advanceTimeBy(250)
        runCurrent()
        state = controller.state.value
        assertEquals(2, attempts)
        assertNull(state.errorMessage)
        assertEquals(listOf("Movie dune"), state.movies.map { it.name })
    }

    @Test
    fun searchCardTextFormatsEpisodesWithSeriesAndCode() {
        val episode = CachedMediaItem(
            id = "e1",
            serverId = "srv-1",
            parentId = null,
            itemType = "Episode",
            name = "Pilot",
            seriesName = "Show",
            seriesId = "s1",
            seasonNumber = 2,
            episodeNumber = 3,
            productionYear = 2024,
            communityRating = null,
            officialRating = null,
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            played = false,
            primaryImageTag = null,
            backdropImageTag = null,
            backdropItemId = null,
            videoResolution = null,
            videoRange = null,
            audioChannels = null,
        )
        assertEquals("Show" to "S02E03 · Pilot", searchCardText(episode))

        val movie = episode.copy(itemType = "Movie", seriesName = null, seasonNumber = null, episodeNumber = null, name = "Dune")
        assertEquals("Dune" to "2024", searchCardText(movie))
    }
}
