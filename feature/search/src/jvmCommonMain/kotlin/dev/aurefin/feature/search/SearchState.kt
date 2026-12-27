package dev.aurefin.feature.search

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedMediaItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A person hit rendered in the search page's People section. */
@Immutable
data class SearchPersonItem(
    val id: String,
    val name: String,
    val type: String? = null,
    val primaryImageTag: String? = null,
)

@Immutable
data class SearchUiState(
    val serverUrl: String = "",
    val query: String = "",
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val movies: ImmutableList<CachedMediaItem> = persistentListOf(),
    val series: ImmutableList<CachedMediaItem> = persistentListOf(),
    val episodes: ImmutableList<CachedMediaItem> = persistentListOf(),
    val collections: ImmutableList<CachedMediaItem> = persistentListOf(),
    val people: ImmutableList<SearchPersonItem> = persistentListOf(),
    val errorMessage: String? = null,
) {
    val hasAnyResult: Boolean
        get() = movies.isNotEmpty() ||
            series.isNotEmpty() ||
            episodes.isNotEmpty() ||
            collections.isNotEmpty() ||
            people.isNotEmpty()

    val isEmptyResult: Boolean
        get() = hasSearched && !isSearching && errorMessage == null && !hasAnyResult
}

/**
 * Title/subtitle for a search result card. Episodes render as
 * `SeriesName` + `SxxEyy · EpisodeName`; everything else uses title + year.
 */
fun searchCardText(item: CachedMediaItem): Pair<String, String?> {
    if (!item.itemType.equals("Episode", ignoreCase = true)) {
        return item.name to item.productionYear?.toString()
    }
    val season = item.seasonNumber
    val episode = item.episodeNumber
    val code = if (season != null && episode != null) {
        "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
    } else {
        null
    }
    val seriesName = item.seriesName?.takeIf { it.isNotBlank() }
    return when {
        seriesName != null && code != null -> seriesName to "$code · ${item.name}"
        seriesName != null -> seriesName to item.name
        code != null -> item.name to code
        else -> item.name to null
    }
}
