package dev.aurefin.feature.library

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.LibrarySortOrder
import kotlinx.collections.immutable.persistentSetOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryFilterStateTest {

    private fun item(id: String, name: String, year: Int?, rating: Double? = null) = CachedMediaItem(
        id = id,
        serverId = "srv-1",
        parentId = "lib-1",
        itemType = "Movie",
        name = name,
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = year,
        communityRating = rating,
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

    @Test
    fun defaultFiltersAreInactiveAndTogglesTrackActiveCount() {
        val start = LibraryFilterState()
        assertFalse(start.isActive)
        assertEquals(0, start.activeCount)

        val toggled = start
            .toggleUnplayedOnly()
            .toggleFavoritesOnly()
            .toggleGenre("Action")
            .toggleGenre("Drama")
            .toggleYear(2024)
            .toggleTag("4K")
            .toggleOfficialRating("PG-13")
        assertTrue(toggled.isActive)
        assertEquals(7, toggled.activeCount)
        assertEquals(setOf("Action", "Drama"), toggled.selectedGenres)
        assertEquals(setOf(2024), toggled.selectedYears)
        assertEquals(setOf("4K"), toggled.selectedTags)
        assertEquals(setOf("PG-13"), toggled.officialRatings)

        // Toggling the same facet again removes it.
        val untoggled = toggled
            .toggleUnplayedOnly()
            .toggleGenre("Action")
            .toggleYear(2024)
            .toggleFavoritesOnly()
            .toggleTag("4K")
            .toggleOfficialRating("PG-13")
        assertEquals(setOf("Drama"), untoggled.selectedGenres)
        assertFalse(untoggled.unplayedOnly)
        assertTrue(untoggled.isActive)
        assertEquals(1, untoggled.activeCount)
    }

    @Test
    fun dualChannelRoutingKeepsBasicSortLocalAndRoutesFiltersAndRemoteSorts() {
        val clean = LibraryFilterState()

        // Default: no query + no filter + basic sort -> local SQLite channel.
        LibrarySortOrder.entries.filter { it.isLocalSortable }.forEach { sort ->
            assertFalse(
                shouldUseRemoteChannel("", clean, sort),
                "expected local channel for $sort",
            )
        }
        assertTrue(LibrarySortOrder.NAME_ASC.isLocalSortable)
        assertTrue(LibrarySortOrder.NAME_DESC.isLocalSortable)
        assertTrue(LibrarySortOrder.YEAR_DESC.isLocalSortable)
        assertTrue(LibrarySortOrder.YEAR_ASC.isLocalSortable)
        assertTrue(LibrarySortOrder.RATING_DESC.isLocalSortable)

        // Remote-only sorts bypass SQLite.
        listOf(
            LibrarySortOrder.DATE_ADDED_DESC,
            LibrarySortOrder.RECENTLY_PLAYED_DESC,
            LibrarySortOrder.RANDOM,
        ).forEach { sort ->
            assertFalse(sort.isLocalSortable)
            assertTrue(shouldUseRemoteChannel("", clean, sort), "expected remote channel for $sort")
        }

        // Any active filter flips to remote even for basic sorts.
        val filteredStates = listOf(
            LibraryFilterState(unplayedOnly = true),
            LibraryFilterState(favoritesOnly = true),
            LibraryFilterState(selectedGenres = persistentSetOf("Action")),
            LibraryFilterState(selectedYears = persistentSetOf(2020)),
            LibraryFilterState(selectedTags = persistentSetOf("4K")),
            LibraryFilterState(officialRatings = persistentSetOf("R")),
        )
        filteredStates.forEach { state ->
            assertTrue(state.isActive)
            assertTrue(shouldUseRemoteChannel("", state, LibrarySortOrder.NAME_ASC))
        }

        // Non-blank query always goes remote.
        assertTrue(shouldUseRemoteChannel("dune", clean, LibrarySortOrder.NAME_ASC))
        assertTrue(shouldUseRemoteChannel("  ", clean, LibrarySortOrder.NAME_ASC).not())
    }

    @Test
    fun uiStateDerivesRemoteChannelAndHasMore() {
        val local = LibraryUiState(sortOrder = LibrarySortOrder.NAME_ASC)
        assertFalse(local.isRemoteChannel)
        assertFalse(local.hasMore)

        val remoteSort = LibraryUiState(sortOrder = LibrarySortOrder.RANDOM)
        assertTrue(remoteSort.isRemoteChannel)

        val filtered = LibraryUiState(filters = LibraryFilterState(favoritesOnly = true))
        assertTrue(filtered.isRemoteChannel)

        val paging = LibraryUiState(hasMoreRemote = true)
        assertTrue(paging.hasMore)
        assertFalse(paging.copy(isSyncing = true).hasMore)
        assertFalse(paging.copy(isLoadingMore = true).hasMore)
    }

    @Test
    fun localSortingAndLabelsCoverAllOrders() {
        val items = listOf(
            item("b", "beta", 2020, 7.0),
            item("a", "Alpha", 2024, 8.5),
            item("c", "Gamma", 2022, 6.0),
        )
        assertEquals(listOf("c", "b", "a"), sortLocalLibraryItems(items, LibrarySortOrder.NAME_DESC).map { it.id })
        assertEquals(listOf("b", "c", "a"), sortLocalLibraryItems(items, LibrarySortOrder.YEAR_ASC).map { it.id })
        assertEquals(listOf("a", "c", "b"), sortLocalLibraryItems(items, LibrarySortOrder.YEAR_DESC).map { it.id })
        assertEquals(listOf("a", "b", "c"), sortLocalLibraryItems(items, LibrarySortOrder.RATING_DESC).map { it.id })
        // Remote-only orders leave local ordering untouched.
        assertEquals(listOf("b", "a", "c"), sortLocalLibraryItems(items, LibrarySortOrder.RANDOM).map { it.id })

        LibrarySortOrder.entries.forEach { order ->
            assertTrue(librarySortLabel(order).isNotBlank(), "missing label for $order")
        }
    }
}
