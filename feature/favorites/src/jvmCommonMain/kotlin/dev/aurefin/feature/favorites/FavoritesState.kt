package dev.aurefin.feature.favorites

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.jellyfin.JellyfinFavoriteItemType
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Tabs of the Favorites aggregation page. */
enum class FavoritesTab {
    MOVIES,
    SERIES,
    EPISODES,
}

internal fun FavoritesTab.toFavoriteItemType(): JellyfinFavoriteItemType = when (this) {
    FavoritesTab.MOVIES -> JellyfinFavoriteItemType.MOVIE
    FavoritesTab.SERIES -> JellyfinFavoriteItemType.SERIES
    FavoritesTab.EPISODES -> JellyfinFavoriteItemType.EPISODE
}

@Immutable
data class FavoritesTabState(
    val items: ImmutableList<CachedMediaItem> = persistentListOf(),
    val totalCount: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasMore: Boolean
        get() = hasLoaded && items.size < totalCount && !isLoading && !isLoadingMore
}

@Immutable
data class FavoritesUiState(
    val serverUrl: String = "",
    val selectedTab: FavoritesTab = FavoritesTab.MOVIES,
    val movies: FavoritesTabState = FavoritesTabState(),
    val series: FavoritesTabState = FavoritesTabState(),
    val episodes: FavoritesTabState = FavoritesTabState(),
) {
    fun tab(tab: FavoritesTab): FavoritesTabState = when (tab) {
        FavoritesTab.MOVIES -> movies
        FavoritesTab.SERIES -> series
        FavoritesTab.EPISODES -> episodes
    }

    fun updateTab(tab: FavoritesTab, transform: (FavoritesTabState) -> FavoritesTabState): FavoritesUiState =
        when (tab) {
            FavoritesTab.MOVIES -> copy(movies = transform(movies))
            FavoritesTab.SERIES -> copy(series = transform(series))
            FavoritesTab.EPISODES -> copy(episodes = transform(episodes))
        }
}
