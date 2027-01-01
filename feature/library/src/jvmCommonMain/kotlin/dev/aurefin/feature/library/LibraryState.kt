package dev.aurefin.feature.library

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinStringsRuntime
import dev.aurefin.core.database.LibrarySortOrder
import dev.aurefin.core.jellyfin.JellyfinLibraryFilters
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet

/**
 * Advanced library filter facets. `isActive == false` (the default) keeps the 0ms local SQLite
 * SWR channel; any active facet switches the library to remote paged queries.
 */
@Immutable
data class LibraryFilterState(
    val unplayedOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    val selectedGenres: ImmutableSet<String> = persistentSetOf(),
    val selectedYears: ImmutableSet<Int> = persistentSetOf(),
    val selectedTags: ImmutableSet<String> = persistentSetOf(),
    val officialRatings: ImmutableSet<String> = persistentSetOf(),
) {
    val isActive: Boolean
        get() = unplayedOnly ||
            favoritesOnly ||
            selectedGenres.isNotEmpty() ||
            selectedYears.isNotEmpty() ||
            selectedTags.isNotEmpty() ||
            officialRatings.isNotEmpty()

    val activeCount: Int
        get() = (if (unplayedOnly) 1 else 0) +
            (if (favoritesOnly) 1 else 0) +
            selectedGenres.size +
            selectedYears.size +
            selectedTags.size +
            officialRatings.size

    fun toggleUnplayedOnly(): LibraryFilterState = copy(unplayedOnly = !unplayedOnly)

    fun toggleFavoritesOnly(): LibraryFilterState = copy(favoritesOnly = !favoritesOnly)

    fun toggleGenre(genre: String): LibraryFilterState =
        copy(selectedGenres = selectedGenres.toggle(genre))

    fun toggleYear(year: Int): LibraryFilterState =
        copy(selectedYears = selectedYears.toggle(year))

    fun toggleTag(tag: String): LibraryFilterState =
        copy(selectedTags = selectedTags.toggle(tag))

    fun toggleOfficialRating(rating: String): LibraryFilterState =
        copy(officialRatings = officialRatings.toggle(rating))

    private fun <T> ImmutableSet<T>.toggle(value: T): ImmutableSet<T> =
        if (contains(value)) (this - value).toImmutableSet() else (this + value).toImmutableSet()
}

/** Basic orders answerable by the indexed local SQLite cache; the rest are remote-only. */
val LibrarySortOrder.isLocalSortable: Boolean
    get() = when (this) {
        LibrarySortOrder.NAME_ASC,
        LibrarySortOrder.NAME_DESC,
        LibrarySortOrder.YEAR_DESC,
        LibrarySortOrder.YEAR_ASC,
        LibrarySortOrder.RATING_DESC,
        -> true
        LibrarySortOrder.DATE_ADDED_DESC,
        LibrarySortOrder.RECENTLY_PLAYED_DESC,
        LibrarySortOrder.RANDOM,
        -> false
    }

fun librarySortLabel(order: LibrarySortOrder): String {
    val s = AurefinStringsRuntime.current.browse
    return when (order) {
        LibrarySortOrder.NAME_ASC -> s.sortNameAsc
        LibrarySortOrder.NAME_DESC -> s.sortNameDesc
        LibrarySortOrder.YEAR_DESC -> s.sortYearDesc
        LibrarySortOrder.YEAR_ASC -> s.sortYearAsc
        LibrarySortOrder.RATING_DESC -> s.sortRatingDesc
        LibrarySortOrder.DATE_ADDED_DESC -> s.sortDateAddedDesc
        LibrarySortOrder.RECENTLY_PLAYED_DESC -> s.sortRecentlyPlayedDesc
        LibrarySortOrder.RANDOM -> s.sortRandom
    }
}

/**
 * Dual-channel routing rule: only the default "no filter + basic sort + no query" case is
 * served by local SQLite SWR (+ background full-library sync writing into SQLite). Any query,
 * active filter, or remote-only sort bypasses the local cache and pages directly from Jellyfin.
 */
fun shouldUseRemoteChannel(
    query: String,
    filters: LibraryFilterState,
    sortOrder: LibrarySortOrder,
): Boolean = query.isNotBlank() || filters.isActive || !sortOrder.isLocalSortable

internal fun sortLocalLibraryItems(
    items: List<CachedMediaItem>,
    sortOrder: LibrarySortOrder,
): List<CachedMediaItem> = when (sortOrder) {
    LibrarySortOrder.NAME_ASC -> items.sortedBy { it.name.lowercase() }
    LibrarySortOrder.NAME_DESC -> items.sortedByDescending { it.name.lowercase() }
    LibrarySortOrder.YEAR_DESC -> items.sortedWith(
        compareByDescending<CachedMediaItem> { it.productionYear ?: Int.MIN_VALUE }
            .thenBy { it.name.lowercase() },
    )
    LibrarySortOrder.YEAR_ASC -> items.sortedWith(
        compareBy<CachedMediaItem> { it.productionYear ?: Int.MAX_VALUE }
            .thenBy { it.name.lowercase() },
    )
    LibrarySortOrder.RATING_DESC -> items.sortedWith(
        compareByDescending<CachedMediaItem> { it.communityRating ?: Double.NEGATIVE_INFINITY }
            .thenBy { it.name.lowercase() },
    )
    else -> items
}

@Immutable
data class LibraryUiState(
    val serverUrl: String = "",
    val library: CachedLibraryView? = null,
    val items: ImmutableList<CachedMediaItem> = persistentListOf(),
    val totalCount: Int = 0,
    val searchQuery: String = "",
    val sortOrder: LibrarySortOrder = LibrarySortOrder.NAME_ASC,
    val filters: LibraryFilterState = LibraryFilterState(),
    val availableFilters: JellyfinLibraryFilters? = null,
    val isLoadingFilters: Boolean = false,
    val isSyncing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMoreRemote: Boolean = false,
    val initialLoaded: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasMore: Boolean
        get() = hasMoreRemote && !isSyncing && !isLoadingMore

    val isRemoteChannel: Boolean
        get() = shouldUseRemoteChannel(searchQuery, filters, sortOrder)
}
