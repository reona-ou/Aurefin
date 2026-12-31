package dev.aurefin.feature.detail

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackQueueBuilderTest {

    private fun summary(
        id: String,
        type: String,
        name: String,
        seriesName: String? = null,
        season: Int? = null,
        episode: Int? = null,
        posterTag: String? = "tag-$id",
        positionTicks: Long = 0L,
    ) = JellyfinMediaSummary(
        id = id,
        parentId = "lib-1",
        itemType = type,
        name = name,
        seriesName = seriesName,
        seriesId = null,
        seasonNumber = season,
        episodeNumber = episode,
        productionYear = 2024,
        communityRating = null,
        officialRating = null,
        runtimeTicks = 0L,
        playbackPositionTicks = positionTicks,
        played = false,
        primaryImageTag = posterTag,
        backdropImageTag = null,
        backdropItemId = null,
    )

    private fun cached(id: String, type: String, name: String, year: Int = 2024) = CachedMediaItem(
        id = id,
        serverId = "srv-1",
        parentId = "lib-1",
        itemType = type,
        name = name,
        seriesName = if (type == "Episode") "Show" else null,
        seriesId = null,
        seasonNumber = if (type == "Episode") 1 else null,
        episodeNumber = if (type == "Episode") 2 else null,
        productionYear = year,
        communityRating = null,
        officialRating = null,
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = "tag-$id",
        backdropImageTag = null,
        backdropItemId = null,
        videoResolution = null,
        videoRange = null,
        audioChannels = null,
    )

    @Test
    fun buildsQueueFromMoviesAndEpisodesSkippingNonPlayableItems() {
        val items = listOf(
            summary("m1", "Movie", "Dune", posterTag = "t1", positionTicks = 1000L),
            summary("s1", "Series", "Series Name"),
            summary("e1", "Episode", "Pilot", seriesName = "Show", season = 1, episode = 2, posterTag = "t2", positionTicks = 500L),
            summary("b1", "BoxSet", "Collection"),
            summary("e2", "Episode", "Bonus", seriesName = null, season = null, episode = 3, posterTag = null),
        )

        val request = buildShuffleLaunchRequest("http://127.0.0.1:8096", items)
        assertNotNull(request)
        assertEquals("m1", request.itemId)
        assertEquals("Dune", request.title)
        assertEquals(1000L, request.startPositionTicks)
        assertEquals(0, request.queueIndex)
        assertEquals(listOf("m1", "e1", "e2"), request.episodeQueue.map { it.itemId })
        assertEquals(listOf("Dune", "Show · S01E02 Pilot", "E03 Bonus"), request.episodeQueue.map { it.title })
        assertEquals(1000L, request.episodeQueue[0].startPositionTicks)
        assertEquals(500L, request.episodeQueue[1].startPositionTicks)
        assertNotNull(request.episodeQueue[0].posterUrl)
        assertNotNull(request.episodeQueue[1].posterUrl)
        assertNull(request.episodeQueue[2].posterUrl, "missing image tag yields null poster")
    }

    @Test
    fun shuffleFlagKeepsAllPlayableItemsAndMatchesHead() {
        val items = listOf(
            summary("m1", "Movie", "Alpha"),
            summary("m2", "Movie", "Beta"),
            summary("e1", "Episode", "Gamma", seriesName = "Show", season = 1, episode = 1),
            summary("s1", "Series", "Ignored"),
        )
        val request = buildQueueLaunchRequest("http://127.0.0.1:8096", items, shuffle = true)
        assertNotNull(request)
        assertEquals(setOf("m1", "m2", "e1"), request.episodeQueue.map { it.itemId }.toSet())
        assertEquals(request.itemId, request.episodeQueue.first().itemId)
        assertEquals(request.title, request.episodeQueue.first().title)
    }

    @Test
    fun returnsNullWhenNoPlayableItemsExist() {
        assertNull(buildShuffleLaunchRequest("http://h", emptyList()))
        assertNull(
            buildShuffleLaunchRequest(
                "http://h",
                listOf(summary("s1", "Series", "Show"), summary("b1", "BoxSet", "Set")),
            ),
        )
    }

    @Test
    fun containerRequestPreservesChildrenOrderAndSkipsContainers() {
        val children = listOf(
            cached("m1", "Movie", "First", 2020),
            cached("s1", "Series", "Nested"),
            cached("e1", "Episode", "Pilot"),
        )
        val request = buildContainerLaunchRequest("http://127.0.0.1:8096", children)
        assertNotNull(request)
        assertEquals(listOf("m1", "e1"), request.episodeQueue.map { it.itemId })
        assertEquals("First", request.episodeQueue[0].title)
        assertEquals("Show · S01E02 Pilot", request.episodeQueue[1].title)
        assertEquals("m1", request.itemId)
    }

    @Test
    fun queueEntryTitleFormatsEpisodeAndMovieTitles() {
        assertEquals("Movie", queueEntryTitle(summary("m1", "Movie", "Movie")))
        assertEquals(
            "Show · S02E03 Name",
            queueEntryTitle(summary("e1", "Episode", "Name", seriesName = "Show", season = 2, episode = 3)),
        )
        assertEquals(
            "E05 Solo",
            queueEntryTitle(summary("e2", "Episode", "Solo", seriesName = null, season = null, episode = 5)),
        )
        assertTrue(queueEntryTitle(summary("e3", "Episode", "Plain", seriesName = "", season = null, episode = null)) == "Plain")
    }

    @Test
    fun deduplicatesSeriesAndEpisodeCodeEmbeddedInJellyfin12EpisodeName() {
        assertEquals(
            "Re：从零开始的休息时间 · S04E02",
            queueEntryTitle(
                summary(
                    id = "ep-1",
                    type = "Episode",
                    name = "Re：从零开始的休息时间 - S04E02",
                    seriesName = "Re：从零开始的休息时间",
                    season = 4,
                    episode = 2,
                ),
            ),
        )
        assertEquals(
            "Re:从零开始的休息时间 · S04E02 番外篇",
            queueEntryTitle(
                summary(
                    id = "ep-2",
                    type = "Episode",
                    name = "Re：从零开始的休息时间 - S04E02 - 番外篇",
                    seriesName = "Re:从零开始的休息时间",
                    season = 4,
                    episode = 2,
                ),
            ),
        )
        assertEquals(
            "Show · S01E03 真实标题",
            queueEntryTitle(
                summary(
                    id = "ep-3",
                    type = "Episode",
                    name = "S01E03 真实标题",
                    seriesName = "Show",
                    season = 1,
                    episode = 3,
                ),
            ),
        )
        assertEquals(
            "S04E02",
            formatEpisodeSubtitle(
                seriesName = "Re：从零开始的休息时间",
                seasonNumber = 4,
                episodeNumber = 2,
                episodeName = "Re：从零开始的休息时间 - S04E02",
            ),
        )
    }
}
