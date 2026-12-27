package dev.aurefin.core.jellyfin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JellyfinSearchModelsTest {

    private fun item(id: String, type: String, name: String = id) = JellyfinMediaSummary(
        id = id,
        parentId = null,
        itemType = type,
        name = name,
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = 2020,
        communityRating = null,
        officialRating = null,
        runtimeTicks = 0L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = null,
        backdropImageTag = null,
        backdropItemId = null,
    )

    @Test
    fun groupItemsBucketsByItemTypePreservingOrder() {
        val items = listOf(
            item("m1", "Movie"),
            item("s1", "Series"),
            item("e1", "Episode"),
            item("b1", "BoxSet"),
            item("pl1", "Playlist"),
            item("m2", "Movie"),
            item("v1", "Video"),
        )
        val people = listOf(
            JellyfinPersonSearchResult(id = "p1", name = "Jane Doe", type = "Actor"),
            JellyfinPersonSearchResult(id = "p2", name = "John Roe", type = null),
        )

        val result = JellyfinGlobalSearchResult.groupItems(items, people)

        assertEquals(listOf("m1", "m2"), result.movies.map { it.id })
        assertEquals(listOf("s1"), result.series.map { it.id })
        assertEquals(listOf("e1"), result.episodes.map { it.id })
        assertEquals(listOf("b1", "pl1"), result.collections.map { it.id })
        assertEquals(listOf("p1", "p2"), result.people.map { it.id })
        assertEquals(8, result.totalCount)
        assertTrue(!result.isEmpty)
    }

    @Test
    fun groupItemsHandlesEmptyAndUnknownOnlyResults() {
        val empty = JellyfinGlobalSearchResult.groupItems(emptyList(), emptyList())
        assertTrue(empty.isEmpty)
        assertEquals(0, empty.totalCount)

        val onlyUnknown = JellyfinGlobalSearchResult.groupItems(listOf(item("x", "Folder")))
        assertTrue(onlyUnknown.isEmpty)
        assertTrue(onlyUnknown.movies.isEmpty() && onlyUnknown.collections.isEmpty())
    }
}
