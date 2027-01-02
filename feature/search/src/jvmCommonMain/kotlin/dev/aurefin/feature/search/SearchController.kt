package dev.aurefin.feature.search

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinErrorMapper
import dev.aurefin.core.jellyfin.JellyfinI18n
import dev.aurefin.core.jellyfin.JellyfinGlobalSearchResult
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Global cross-library search controller: 250ms debounced input, cancels superseded
 * requests (stale responses are also discarded by query identity), and groups results into
 * Movies / Series / Episodes / Collections / People.
 */
class SearchController(
    private val session: CachedSession,
    private val jellyfinClient: AurefinJellyfinClient,
    private val scope: CoroutineScope,
    private val debounceMillis: Long = DEFAULT_DEBOUNCE_MS,
    private val searchAction: suspend (query: String, limit: Int) -> Result<JellyfinGlobalSearchResult> =
        { query, limit -> jellyfinClient.searchGlobal(query = query, limit = limit) },
) {
    private val _state = MutableStateFlow(SearchUiState(serverUrl = session.serverUrl))
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var urlSyncJob: Job? = null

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
    }

    fun onQueryChange(raw: String) {
        val query = raw.trim()
        _state.update { it.copy(query = raw) }
        searchJob?.cancel()
        searchJob = null
        if (query.isEmpty()) {
            _state.update {
                it.copy(
                    isSearching = false,
                    hasSearched = false,
                    movies = persistentListOf(),
                    series = persistentListOf(),
                    episodes = persistentListOf(),
                    collections = persistentListOf(),
                    people = persistentListOf(),
                    errorMessage = null,
                )
            }
            return
        }
        _state.update { it.copy(isSearching = true, errorMessage = null) }
        searchJob = scope.launch {
            delay(debounceMillis)
            val result = searchAction(query, PAGE_LIMIT)
            _state.update { current ->
                // The user kept typing while this request was in flight: drop stale results.
                if (current.query.trim() != query) {
                    current
                } else {
                    result.fold(
                        onSuccess = { res ->
                            current.copy(
                                isSearching = false,
                                hasSearched = true,
                                movies = res.movies.map { it.toCached(session.serverId) }.toImmutableList(),
                                series = res.series.map { it.toCached(session.serverId) }.toImmutableList(),
                                episodes = res.episodes.map { it.toCached(session.serverId) }.toImmutableList(),
                                collections = res.collections.map { it.toCached(session.serverId) }.toImmutableList(),
                                people = res.people.map {
                                    SearchPersonItem(
                                        id = it.id,
                                        name = it.name,
                                        type = it.type,
                                        primaryImageTag = it.primaryImageTag,
                                    )
                                }.toImmutableList(),
                                errorMessage = null,
                            )
                        },
                        onFailure = { err ->
                            current.copy(
                                isSearching = false,
                                hasSearched = true,
                                movies = persistentListOf(),
                                series = persistentListOf(),
                                episodes = persistentListOf(),
                                collections = persistentListOf(),
                                people = persistentListOf(),
                                errorMessage = if (JellyfinErrorMapper.isUnauthorizedError(err)) {
                                    null
                                } else {
                                    JellyfinI18n.pick(
                                        "搜索失败：${JellyfinErrorMapper.toUserMessage(err)}",
                                        "Search failed: ${JellyfinErrorMapper.toUserMessage(err)}",
                                        "検索に失敗しました: ${JellyfinErrorMapper.toUserMessage(err)}",
                                    )
                                },
                            )
                        },
                    )
                }
            }
        }
    }

    fun clear() {
        onQueryChange("")
    }

    fun retry() {
        val current = _state.value.query
        if (current.isNotBlank()) {
            onQueryChange(current)
        }
    }

    fun cancelJobs() {
        searchJob?.cancel()
        searchJob = null
        urlSyncJob?.cancel()
        urlSyncJob = null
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
        const val DEFAULT_DEBOUNCE_MS: Long = 250L
        private const val PAGE_LIMIT = 20
    }
}
