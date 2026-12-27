package dev.aurefin.feature.library

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.database.LibrarySortOrder
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinSortMode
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
        if (_state.value.library?.id == library.id && observeJob != null) {
            return
        }
        cancelJobs()
        startUrlSync()
        nextStartIndex = 0
        _state.update {
            it.copy(
                library = library,
                searchQuery = "",
                totalCount = 0,
                hasMoreRemote = false,
                initialLoaded = false,
                errorMessage = null,
            )
        }
        startObservingLocal(library.id, _state.value.sortOrder)
        val lastSync = lastSyncedAtMs[library.id] ?: 0L
        if (System.currentTimeMillis() - lastSync > SWR_FRESHNESS_MS) {
            refreshRemote(reset = true)
        }
    }

    fun onSortOrderChange(sortOrder: LibrarySortOrder) {
        val lib = _state.value.library ?: return
        if (_state.value.sortOrder == sortOrder) return
        _state.update { it.copy(sortOrder = sortOrder) }
        val currentQuery = _state.value.searchQuery
        if (currentQuery.isBlank()) {
            startObservingLocal(lib.id, sortOrder)
            refreshRemote(reset = true)
        } else {
            runRemoteSearch(lib = lib, query = currentQuery, debounceMs = 0L)
        }
    }

    fun onToggleUnplayedOnly() {
        val next = !_state.value.unplayedOnly
        _state.update { it.copy(unplayedOnly = next) }
        val lib = _state.value.library ?: return
        val currentQuery = _state.value.searchQuery
        if (currentQuery.isBlank()) {
            startObservingLocal(lib.id, _state.value.sortOrder)
            refreshRemote(reset = true)
        } else {
            runRemoteSearch(lib = lib, query = currentQuery, debounceMs = 0L)
        }
    }

    fun onSearchQueryChange(query: String) {
        val lib = _state.value.library ?: return
        _state.update { it.copy(searchQuery = query, errorMessage = null) }
        searchJob?.cancel()

        if (query.isBlank()) {
            startObservingLocal(lib.id, _state.value.sortOrder)
            refreshRemote(reset = true)
            return
        }

        observeJob?.cancel()
        observeJob = null
        fetchJob?.cancel()
        fetchJob = null
        runRemoteSearch(lib = lib, query = query, debounceMs = 220L)
    }

    private fun runRemoteSearch(lib: CachedLibraryView, query: String, debounceMs: Long) {
        searchJob?.cancel()
        val sortSnapshot = _state.value.sortOrder
        val unplayedSnapshot = _state.value.unplayedOnly
        searchJob = scope.launch {
            // Instant local SQLite hits on frame 0
            val localHits = localStore.searchLocalItems(
                serverId = session.serverId,
                queryText = query,
                parentId = lib.id,
                limit = 500,
            ).let { list ->
                val filtered = if (unplayedSnapshot) list.filter { !it.played } else list
                when (sortSnapshot) {
                    LibrarySortOrder.NAME_ASC -> filtered.sortedBy { it.name.lowercase() }
                    LibrarySortOrder.YEAR_DESC -> filtered.sortedWith(compareByDescending<CachedMediaItem> { it.productionYear ?: Int.MIN_VALUE }.thenBy { it.name.lowercase() })
                    LibrarySortOrder.RATING_DESC -> filtered.sortedWith(compareByDescending<CachedMediaItem> { it.communityRating ?: Double.NEGATIVE_INFINITY }.thenBy { it.name.lowercase() })
                }
            }.toImmutableList()
            _state.update { it.copy(items = localHits, totalCount = localHits.size, errorMessage = null) }

            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            _state.update { it.copy(isSyncing = true) }
            val accumulated = LinkedHashMap<String, CachedMediaItem>()
            var start = 0
            var totalRemote = localHits.size
            var exhausted = false
            var pages = 0
            while (true) {
                val result = jellyfinClient.fetchLibraryItems(
                    parentId = lib.id,
                    startIndex = start,
                    limit = PAGE_SIZE,
                    sortMode = sortSnapshot.toJellyfinSort(),
                    searchTerm = query,
                    unplayedOnly = unplayedSnapshot,
                )
                val page = result.getOrElse { err ->
                    if (err is CancellationException) throw err
                    _state.update { it.copy(isSyncing = false, errorMessage = "远程搜索失败：${err.message ?: "请检查网络"}") }
                    return@launch
                }
                totalRemote = page.totalRecordCount
                val mapped = page.items.map { it.toCached(session.serverId, lib.id) }
                mapped.forEach { accumulated[it.id] = it }
                start += mapped.size
                pages++
                if (mapped.isEmpty() || start >= totalRemote || pages >= MAX_SEARCH_PAGES) {
                    exhausted = mapped.isEmpty() || start >= totalRemote
                    break
                }
            }
            val all = accumulated.values.toList().toImmutableList()
            _state.update {
                it.copy(
                    items = all,
                    totalCount = maxOf(totalRemote, all.size),
                    hasMoreRemote = !exhausted,
                    isSyncing = false,
                    isLoadingMore = false,
                    errorMessage = null,
                )
            }
        }
    }

    fun loadNextPage() {
        val current = _state.value
        if (!current.hasMore || current.isLoadingMore || current.isSyncing) return
        if (current.searchQuery.isNotBlank()) return
        refreshRemote(reset = false)
    }

    /**
     * Loads up to [MAX_AUTO_PAGES] pages per batch and writes them into SQLite in a single atomic
     * transaction, so the grid updates once per batch instead of streaming partial pages. Remaining
     * pages are fetched on demand via [loadNextPage] as the user scrolls near the end. Local SQLite
     * rows paint immediately at 0ms while syncing.
     */
    fun refreshRemote(reset: Boolean = true) {
        val lib = _state.value.library ?: return
        fetchJob?.cancel()
        if (reset) nextStartIndex = 0
        _state.update {
            it.copy(
                isSyncing = reset,
                isLoadingMore = !reset,
                errorMessage = null,
            )
        }

        val startIndexSnapshot = nextStartIndex
        val querySnapshot = _state.value.searchQuery
        val unplayedSnapshot = _state.value.unplayedOnly
        val sortSnapshot = _state.value.sortOrder

        fetchJob = scope.launch {
            val accumulated = LinkedHashMap<String, CachedMediaItem>()
            var start = startIndexSnapshot
            var lastTotal = 0
            var pages = 0
            var exhausted = false
            var failedMessage: String? = null

            while (true) {
                val result = jellyfinClient.fetchLibraryItems(
                    parentId = lib.id,
                    startIndex = start,
                    limit = PAGE_SIZE,
                    sortMode = sortSnapshot.toJellyfinSort(),
                    searchTerm = querySnapshot.takeIf { it.isNotBlank() },
                    unplayedOnly = unplayedSnapshot,
                )
                val page = result.getOrElse { err ->
                    if (err is CancellationException) throw err
                    failedMessage = err.message ?: "请检查网络"
                    break
                }
                lastTotal = page.totalRecordCount
                val cached = page.items.map { it.toCached(session.serverId, lib.id) }
                cached.forEach { accumulated[it.id] = it }
                start += cached.size
                pages++

                if (cached.isEmpty() || start >= lastTotal || pages >= MAX_AUTO_PAGES) {
                    exhausted = cached.isEmpty() || start >= lastTotal
                    break
                }
            }

            val fetchedList = accumulated.values.toList()
            nextStartIndex = start

            // Single atomic SQLite batch (only prune stale rows once we fetched the entire library cleanly)
            val isPlainBrowse = querySnapshot.isBlank() && !unplayedSnapshot
            if (failedMessage == null && (fetchedList.isNotEmpty() || isPlainBrowse)) {
                localStore.upsertLibraryItems(
                    serverId = session.serverId,
                    parentId = lib.id,
                    items = fetchedList,
                    pruneMissing = reset && isPlainBrowse && exhausted,
                )
            }

            if (reset && failedMessage == null) lastSyncedAtMs[lib.id] = System.currentTimeMillis()

            val remoteHasMore = !exhausted
            _state.update { current ->
                val nextTotal = if (unplayedSnapshot && querySnapshot.isBlank()) {
                    fetchedList.count { !it.played }.coerceAtLeast(current.items.size)
                } else {
                    maxOf(lastTotal, current.items.size)
                }
                current.copy(
                    totalCount = if (failedMessage == null) nextTotal else current.totalCount,
                    hasMoreRemote = failedMessage == null && remoteHasMore && fetchedList.isNotEmpty(),
                    isSyncing = false,
                    isLoadingMore = false,
                    initialLoaded = true,
                    errorMessage = failedMessage?.let { "加载媒体库失败：$it" },
                )
            }
        }
    }

    private fun startObservingLocal(parentId: String, sortOrder: LibrarySortOrder) {
        observeJob?.cancel()
        observeJob = scope.launch {
            localStore.observeLibraryItems(session.serverId, parentId, sortOrder)
                .collect { rows ->
                    val filtered = if (_state.value.unplayedOnly) {
                        rows.filter { !it.played }.toImmutableList()
                    } else {
                        rows
                    }
                    _state.update { current ->
                        current.copy(
                            items = filtered,
                            totalCount = maxOf(current.totalCount, filtered.size),
                            initialLoaded = true,
                        )
                    }
                }
        }
    }

    fun cancelJobs() {
        observeJob?.cancel()
        fetchJob?.cancel()
        searchJob?.cancel()
        urlSyncJob?.cancel()
        observeJob = null
        fetchJob = null
        searchJob = null
        urlSyncJob = null
    }

    private fun LibrarySortOrder.toJellyfinSort(): JellyfinSortMode = when (this) {
        LibrarySortOrder.NAME_ASC -> JellyfinSortMode.NAME_ASC
        LibrarySortOrder.YEAR_DESC -> JellyfinSortMode.PREMIERE_YEAR_DESC
        LibrarySortOrder.RATING_DESC -> JellyfinSortMode.COMMUNITY_RATING_DESC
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
    }
}
