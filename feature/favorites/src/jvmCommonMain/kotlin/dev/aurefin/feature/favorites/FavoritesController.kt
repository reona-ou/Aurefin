package dev.aurefin.feature.favorites

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinErrorMapper
import dev.aurefin.core.jellyfin.JellyfinI18n
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Favorites aggregation controller: Movies / Series / Episodes tabs, each backed by
 * [AurefinJellyfinClient.fetchFavoriteItems] (`/Items?isFavorite=true`, slim fields only)
 * and paged lazily (60 per page).
 *
 * Favorites live in memory per session: they are cheap to re-query and must reflect
 * server-side favorite toggles immediately.
 */
class FavoritesController(
    private val session: CachedSession,
    private val jellyfinClient: AurefinJellyfinClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(FavoritesUiState(serverUrl = session.serverUrl))
    val state: StateFlow<FavoritesUiState> = _state.asStateFlow()

    private var urlSyncJob: Job? = null
    private val loadJobs = mutableMapOf<FavoritesTab, Job>()

    fun start() {
        if (urlSyncJob == null) {
            urlSyncJob = scope.launch {
                jellyfinClient.activeServerUrl.collect { newUrl ->
                    if (newUrl.isNotBlank() && _state.value.serverUrl != newUrl) {
                        _state.update { it.copy(serverUrl = newUrl) }
                    }
                }
            }
        }
        val selected = _state.value.selectedTab
        val tabState = _state.value.tab(selected)
        if (!tabState.hasLoaded && !tabState.isLoading) {
            loadTab(selected, reset = true)
        }
    }

    fun selectTab(tab: FavoritesTab) {
        if (_state.value.selectedTab == tab) return
        _state.update { it.copy(selectedTab = tab) }
        val tabState = _state.value.tab(tab)
        if (!tabState.hasLoaded && !tabState.isLoading) {
            loadTab(tab, reset = true)
        }
    }

    fun refresh(tab: FavoritesTab = _state.value.selectedTab) {
        loadTab(tab, reset = true)
    }

    fun loadNextPage() {
        val tab = _state.value.selectedTab
        val tabState = _state.value.tab(tab)
        if (!tabState.hasMore) return
        loadTab(tab, reset = false)
    }

    fun cancelJobs() {
        urlSyncJob?.cancel()
        urlSyncJob = null
        loadJobs.values.forEach { it.cancel() }
        loadJobs.clear()
    }

    private fun loadTab(tab: FavoritesTab, reset: Boolean) {
        if (reset) {
            loadJobs.remove(tab)?.cancel()
        } else if (loadJobs[tab]?.isActive == true) {
            return
        }
        val current = _state.value.tab(tab)
        val startIndex = if (reset) 0 else current.items.size
        _state.update { st ->
            st.updateTab(tab) { t ->
                if (reset) {
                    t.copy(isLoading = true, isLoadingMore = false, errorMessage = null)
                } else {
                    t.copy(isLoadingMore = true, errorMessage = null)
                }
            }
        }
        loadJobs[tab] = scope.launch {
            val result = jellyfinClient.fetchFavoriteItems(
                itemTypes = listOf(tab.toFavoriteItemType()),
                startIndex = startIndex,
                limit = PAGE_SIZE,
            )
            _state.update { st ->
                val tabState = st.tab(tab)
                result.fold(
                    onSuccess = { page ->
                        val mapped = page.items.map { it.toCached(session.serverId) }
                        val merged = if (reset) {
                            mapped
                        } else {
                            (tabState.items + mapped).distinctBy { it.id }
                        }
                        st.updateTab(tab) {
                            it.copy(
                                items = merged.toImmutableList(),
                                totalCount = maxOf(page.totalRecordCount, merged.size),
                                isLoading = false,
                                isLoadingMore = false,
                                hasLoaded = true,
                                errorMessage = null,
                            )
                        }
                    },
                    onFailure = { err ->
                        st.updateTab(tab) {
                            it.copy(
                                isLoading = false,
                                isLoadingMore = false,
                                errorMessage = JellyfinI18n.pick(
                                    "加载收藏失败：${JellyfinErrorMapper.toUserMessage(err)}",
                                    "Failed to load favorites: ${JellyfinErrorMapper.toUserMessage(err)}",
                                    "お気に入りの読み込みに失敗しました: ${JellyfinErrorMapper.toUserMessage(err)}",
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    private fun JellyfinMediaSummary.toCached(serverId: String) = CachedMediaItem(
        id = id,
        serverId = serverId,
        parentId = parentId,
        itemType = itemType,
        name = name,
        seriesName = seriesName,
        seriesId = seriesId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        productionYear = productionYear,
        communityRating = communityRating,
        officialRating = officialRating,
        runtimeTicks = runtimeTicks,
        playbackPositionTicks = playbackPositionTicks,
        played = played,
        primaryImageTag = primaryImageTag,
        backdropImageTag = backdropImageTag,
        backdropItemId = backdropItemId,
        videoResolution = null,
        videoRange = null,
        audioChannels = null,
    )

    companion object {
        private const val PAGE_SIZE = 60
    }
}
