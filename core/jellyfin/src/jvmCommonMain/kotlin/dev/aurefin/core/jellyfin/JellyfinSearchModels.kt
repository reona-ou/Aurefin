package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** A person returned by `/Persons` during global search (slim: id, name, kind, primary image). */
data class JellyfinPersonSearchResult(
    val id: String,
    val name: String,
    val type: String? = null,
    val primaryImageTag: String? = null,
)

/**
 * Grouped result of [AurefinJellyfinClient.searchGlobal]: media items are bucketed into
 * Movies / Series / Episodes / Collections (`BoxSet`) and combined with person matches.
 */
data class JellyfinGlobalSearchResult(
    val movies: ImmutableList<JellyfinMediaSummary> = persistentListOf(),
    val series: ImmutableList<JellyfinMediaSummary> = persistentListOf(),
    val episodes: ImmutableList<JellyfinMediaSummary> = persistentListOf(),
    val collections: ImmutableList<JellyfinMediaSummary> = persistentListOf(),
    val people: ImmutableList<JellyfinPersonSearchResult> = persistentListOf(),
) {
    val totalCount: Int
        get() = movies.size + series.size + episodes.size + collections.size + people.size

    val isEmpty: Boolean
        get() = totalCount == 0

    companion object {
        /** Buckets a flat media result by `itemType`, preserving server-provided order. */
        fun groupItems(
            items: List<JellyfinMediaSummary>,
            people: List<JellyfinPersonSearchResult> = emptyList(),
        ): JellyfinGlobalSearchResult {
            val movies = ArrayList<JellyfinMediaSummary>()
            val series = ArrayList<JellyfinMediaSummary>()
            val episodes = ArrayList<JellyfinMediaSummary>()
            val collections = ArrayList<JellyfinMediaSummary>()
            items.forEach { item ->
                when (item.itemType.lowercase()) {
                    "movie" -> movies += item
                    "series" -> series += item
                    "episode" -> episodes += item
                    "boxset", "playlist" -> collections += item
                }
            }
            return JellyfinGlobalSearchResult(
                movies = movies.toImmutableList(),
                series = series.toImmutableList(),
                episodes = episodes.toImmutableList(),
                collections = collections.toImmutableList(),
                people = people.toImmutableList(),
            )
        }
    }
}

/**
 * Person profile from `/Persons/{personId}`: biography ([overview]) plus vital metadata.
 * Jellyfin stores a person's birth/death dates in `PremiereDate` / `EndDate` and birthplace in
 * `ProductionLocations`.
 */
data class JellyfinPersonDetail(
    val id: String,
    val name: String,
    val overview: String? = null,
    val birthDate: String? = null,
    val deathDate: String? = null,
    val birthPlace: String? = null,
    val primaryImageTag: String? = null,
)
