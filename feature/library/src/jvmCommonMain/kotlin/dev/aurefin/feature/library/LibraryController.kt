package dev.aurefin.feature.library

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.database.LibrarySortOrder
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinSortMode
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Dual-channel library controller:
 * - **Local channel** (no query, no filters, basic sort): 0ms SQLite SWR via [observeLibraryItems],
 *   background full-library sync persisted to SQLite (batched pages, single atomic upsert).
 * - **Remote channel** (search query, any advanced filter, or remote-only sort such as date added /
 *   recently played / random): pages directly from Jellyfin, never writes into the local cache table.
 */
class LibraryController(
    private val session: CachedSession,
    private val jellyfinClient: AurefinJellyfinClient,
    private val localStore: AurefinLocalStore,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(LibraryUiState(serverUrl = session.serverUrl))
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private var observeJob: Job? = null
    private var fetchJob: Job? = null
    private var searchJob: Job? = null
    private var urlSyncJob: Job? = null
    private var filtersJob: Job? = null
    private var openedLibraryId: String? = null
    private var nextStartIndex: Int = 0
    private val lastSyncedAtMs = mutableMapOf<String, Long>()

    init {
        startUrlSync()
    }

    private fun startUrlSync() {
        if (urlSyncJob?.isActive == true) return
        urlSyncJob = scope.launch {
            jellyfinClient.activeServerUrl.collect { newUrl ->
                if (newUrl.isNotBlank() && _state.value.serverUrl != newUrl) {
                    val hadError = _state.value.errorMessage != null
                    _state.update { it.copy(serverUrl = newUrl, errorMessage = null) }
                    if (hadError && _state.value.library != null) {
                        refreshRemote(reset = true)
                    }
                }
            }
        }
    }

    fun openLibrary(library: CachedLibraryView) {
        if (openedLibraryId == library.id) return
        cancelJobs()
        openedLibraryId = library.id
        startUrlSync()
        nextStartIndex = 0
        _state.update {
            it.copy(
                library = library,
                searchQuery = "",
                filters = LibraryFilterState(),
                availableFilters = null,
                isLoadingFilters = false,
                items = persistentListOf(),
                totalCount = 0,
                hasMoreRemote = false,
                initialLoaded = false,
                errorMessage = null,
            )
        }
        loadAvailableFilters(library.id)
        val remote = _state.value.isRemoteChannel
        val lastSync = lastSyncedAtMs[library.id] ?: 0L
        val fresh = System.currentTimeMillis() - lastSync <= SWR_FRESHNESS_MS
        if (!remote && fresh) {
            startObservingLocal(library.id, _state.value.sortOrder)
        } else {
            loadChannel(reset = true)
        }
    }

    private fun loadAvailableFilters(parentId: String) {
        filtersJob?.cancel()
        _state.update { it.copy(isLoadingFilters = true) }
        filtersJob = scope.launch {
            jellyfinClient.fetchLibraryFilters(parentId).fold(
                onSuccess = { facets ->
                    _state.update { it.copy(availableFilters = facets, isLoadingFilters = false) }
                },
                onFailure = {
                    _state.update { it.copy(isLoadingFilters = false) }
                },
            )
        }
    }

    fun onSortOrderChange(sortOrder: LibrarySortOrder) {
        if (_state.value.sortOrder == sortOrder) return
        _state.update { it.copy(sortOrder = sortOrder) }
        loadChannel(reset = true)
    }

    fun onToggleUnplayedOnly() = updateFilters { it.toggleUnplayedOnly() }

    fun onToggleFavoritesOnly() = updateFilters { it.toggleFavoritesOnly() }

    fun onToggleGenre(genre: String) = updateFilters { it.toggleGenre(genre) }

    fun onToggleYear(year: Int) = updateFilters { it.toggleYear(year) }

    fun onToggleTag(tag: String) = updateFilters { it.toggleTag(tag) }

    fun onToggleOfficialRating(rating: String) = updateFilters { it.toggleOfficialRating(rating) }

    fun clearFilters() = updateFilters { LibraryFilterState() }

    private fun updateFilters(transform: (LibraryFilterState) -> LibraryFilterState) {
        val current = _state.value.filters
        val next = transform(current)
        if (next == current) return
        _state.update { it.copy(filters = next) }
        loadChannel(reset = true)
    }

    fun onSearchQueryChange(query: String) {
        val lib = _state.value.library ?: return
        _state.update { it.copy(searchQuery = query, errorMessage = null) }
        loadChannel(reset = true, debounceMs = if (query.isBlank()) 0L else SEARCH_DEBOUNCE_MS)

        val snapshot = _state.value
        if (query.isNotBlank() && !snapshot.filters.isActive && snapshot.sortOrder.isLocalSortable) {
            // 0ms local hits while the 220ms debounce / remote query is still in flight.
            searchJob?.cancel()
            searchJob = scope.launch {
                val localHits = sortLocalLibraryItems(
                    localStore.searchLocalItems(
                        serverId = session.serverId,
                        queryText = query.trim(),
                        parentId = lib.id,
                        limit = 500,
                    ),
                    snapshot.sortOrder,
                ).toImmutableList()
                if (_state.value.searchQuery == query && _state.value.library?.id == lib.id) {
                    _state.update { it.copy(items = localHits, totalCount = localHits.size) }
                }
            }
        }
    }

    fun loadNextPage() {
        val current = _state.value
        if (!current.hasMore || current.isLoadingMore || current.isSyncing) return
        loadChannel(reset = false)
    }

    /** Manual refresh; always reloads the active channel from Jellyfin. */
    fun refreshRemote(reset: Boolean = true) {
        loadChannel(reset = reset)
    }

    private fun loadChannel(reset: Boolean, debounceMs: Long = 0L) {
        val lib = _state.value.library ?: return
        val snapshot = _state.value
        val remote = snapshot.isRemoteChannel
        fetchJob?.cancel()
        searchJob?.cancel()
        searchJob = null
        if (reset) nextStartIndex = 0
        if (remote) {
            observeJob?.cancel()
            observeJob = null
        } else {
            startObservingLocal(lib.id, snapshot.sortOrder)
        }
        fetchRemote(
            lib = lib,
            snapshot = snapshot,
            reset = reset,
            remote = remote,
            debounceMs = debounceMs,
        )
    }

    private fun fetchRemote(
        lib: CachedLibraryView,
        snapshot: LibraryUiState,
        reset: Boolean,
        remote: Boolean,
        debounceMs: Long,
    ) {
        _state.update {
            it.copy(
                isSyncing = reset,
                isLoadingMore = !reset,
                errorMessage = null,
            )
        }
        val startIndexSnapshot = if (reset) 0 else nextStartIndex
        val querySnapshot = snapshot.searchQuery
        val filtersSnapshot = snapshot.filters
        val sortSnapshot = snapshot.sortOrder

        fetchJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)

            val accumulated = LinkedHashMap<String, CachedMediaItem>()
            if (!reset && remote) {
                // Remote paging appends to the currently displayed remote page set.
                _state.value.items.forEach { accumulated[it.id] = it }
            }
            var start = startIndexSnapshot
            var lastTotal = _state.value.totalCount
            var pages = 0
            var exhausted = false
            var failedMessage: String? = null
            val maxPages = if (querySnapshot.isNotBlank()) MAX_SEARCH_PAGES else MAX_AUTO_PAGES

            while (true) {
                val result = jellyfinClient.fetchLibraryItems(
                    parentId = lib.id,
                    startIndex = start,
                    limit = PAGE_SIZE,
                    sortMode = sortSnapshot.toJellyfinSort(),
                    searchTerm = querySnapshot.takeIf { it.isNotBlank() },
                    unplayedOnly = filtersSnapshot.unplayedOnly,
                    favoritesOnly = filtersSnapshot.favoritesOnly,
                    genres = filtersSnapshot.selectedGenres.toList(),
                    years = filtersSnapshot.selectedYears.toList(),
                    tags = filtersSnapshot.selectedTags.toList(),
                    officialRatings = filtersSnapshot.officialRatings.toList(),
                )
                val page = result.getOrElse { err ->
                    if (err is CancellationException) throw err
                    failedMessage = err.message ?: AurefinStringsRuntime.current.detail.checkNetwork
                    break
                }
                lastTotal = page.totalRecordCount
                val cached = page.items.map { it.toCached(session.serverId, lib.id) }
                cached.forEach { accumulated[it.id] = it }
                start += cached.size
                pages++

                if (cached.isEmpty() || start >= lastTotal || pages >= maxPages) {
                    exhausted = cached.isEmpty() || start >= lastTotal
                    break
                }
            }

            val fetchedList = accumulated.values.toList()
            nextStartIndex = start

            // Only the plain local channel (no query / no filters / basic sort) writes into SQLite.
            val isLocalCacheable = !remote
            if (failedMessage == null && isLocalCacheable && (fetchedList.isNotEmpty() || reset)) {
                localStore.upsertLibraryItems(
                    serverId = session.serverId,
                    parentId = lib.id,
                    items = fetchedList,
                    pruneMissing = reset && exhausted,
                )
            }
            if (reset && failedMessage == null && isLocalCacheable) {
                lastSyncedAtMs[lib.id] = System.currentTimeMillis()
            }

            val remoteHasMore = !exhausted
            _state.update { current ->
                // Discard results if the channel / query / library changed while in flight.
                if (current.library?.id != lib.id ||
                    current.searchQuery != querySnapshot ||
                    current.filters != filtersSnapshot ||
                    current.sortOrder != sortSnapshot
                ) {
                    return@update current
                }
                if (isLocalCacheable) {
                    current.copy(
                        totalCount = if (failedMessage == null) {
                            maxOf(lastTotal, current.items.size)
                        } else {
                            current.totalCount
                        },
                        hasMoreRemote = failedMessage == null && remoteHasMore && fetchedList.isNotEmpty(),
                        isSyncing = false,
                        isLoadingMore = false,
                        initialLoaded = true,
                        errorMessage = failedMessage?.let { "${AurefinStringsRuntime.current.browse.libraryLoadFailedPrefix}$it" },
                    )
                } else {
                    current.copy(
                        items = fetchedList.toImmutableList(),
                        totalCount = if (failedMessage == null) {
                            maxOf(lastTotal, fetchedList.size)
                        } else {
                            current.totalCount
                        },
                        hasMoreRemote = failedMessage == null && remoteHasMore && fetchedList.isNotEmpty(),
                        isSyncing = false,
                        isLoadingMore = false,
                        initialLoaded = true,
                        errorMessage = failedMessage?.let { "${AurefinStringsRuntime.current.browse.libraryLoadFailedPrefix}$it" },
                    )
                }
            }
        }
    }

    private fun startObservingLocal(parentId: String, sortOrder: LibrarySortOrder) {
        observeJob?.cancel()
        observeJob = scope.launch {
            localStore.observeLibraryItems(session.serverId, parentId, sortOrder)
                .collect { rows ->
                    _state.update { current ->
                        if (current.library?.id != parentId || current.isRemoteChannel) {
                            current
                        } else {
                            current.copy(
                                items = rows,
                                totalCount = maxOf(current.totalCount, rows.size),
                                initialLoaded = true,
                            )
                        }
                    }
                }
        }
    }

    fun cancelJobs() {
        observeJob?.cancel()
        fetchJob?.cancel()
        searchJob?.cancel()
        urlSyncJob?.cancel()
        filtersJob?.cancel()
        observeJob = null
        fetchJob = null
        searchJob = null
        urlSyncJob = null
        filtersJob = null
        openedLibraryId = null
        nextStartIndex = 0
    }

    private fun LibrarySortOrder.toJellyfinSort(): JellyfinSortMode = when (this) {
        LibrarySortOrder.NAME_ASC -> JellyfinSortMode.NAME_ASC
        LibrarySortOrder.NAME_DESC -> JellyfinSortMode.NAME_DESC
        LibrarySortOrder.YEAR_DESC -> JellyfinSortMode.PREMIERE_YEAR_DESC
        LibrarySortOrder.YEAR_ASC -> JellyfinSortMode.PREMIERE_YEAR_ASC
        LibrarySortOrder.RATING_DESC -> JellyfinSortMode.COMMUNITY_RATING_DESC
        LibrarySortOrder.DATE_ADDED_DESC -> JellyfinSortMode.DATE_ADDED_DESC
        LibrarySortOrder.RECENTLY_PLAYED_DESC -> JellyfinSortMode.DATE_PLAYED_DESC
        LibrarySortOrder.RANDOM -> JellyfinSortMode.RANDOM
    }

    private fun JellyfinMediaSummary.toCached(serverId: String, fallbackParent: String) = CachedMediaItem(
        id = id,
        serverId = serverId,
        parentId = fallbackParent,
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
        private const val PAGE_SIZE = 200
        // 6 pages (1200 items) per batch: bounds memory/SQLite/diff cost on large libraries;
        // the rest streams in via loadNextPage() as the grid approaches the end.
        private const val MAX_AUTO_PAGES = 6
        private const val MAX_SEARCH_PAGES = 10
        private const val SWR_FRESHNESS_MS = 60_000L
        private const val SEARCH_DEBOUNCE_MS = 220L
    }
}
