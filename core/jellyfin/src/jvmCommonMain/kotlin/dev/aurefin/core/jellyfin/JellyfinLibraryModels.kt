package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Server-side filter facets for a library (`/Filter/GetQueryFiltersLegacy`). */
data class JellyfinLibraryFilters(
    val genres: ImmutableList<String> = persistentListOf(),
    val years: ImmutableList<Int> = persistentListOf(),
    val tags: ImmutableList<String> = persistentListOf(),
    val officialRatings: ImmutableList<String> = persistentListOf(),
) {
    val isEmpty: Boolean
        get() = genres.isEmpty() && years.isEmpty() && tags.isEmpty() && officialRatings.isEmpty()

    companion object {
        val EMPTY = JellyfinLibraryFilters()
    }
}

/** A user playlist entry returned by `/Items?IncludeItemTypes=Playlist`. */
data class JellyfinPlaylistSummary(
    val id: String,
    val name: String,
    val itemCount: Int? = null,
    val primaryImageTag: String? = null,
)
