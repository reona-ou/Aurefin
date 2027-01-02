package dev.aurefin.feature.home

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.database.HomeSectionKey
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinErrorMapper
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Stale-While-Revalidate (SWR) Home Controller:
 * Emits cached SQLite rows immediately (0ms first paint), then refreshes from Jellyfin concurrently.
 */
class HomeController(
    private val session: CachedSession,
    private val jellyfinClient: AurefinJellyfinClient,
    private val localStore: AurefinLocalStore,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        HomeUiState(
            serverUrl = session.serverUrl,
            serverName = session.serverName,
            username = session.username,
        ),
    )
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    /**
     * Isolated libraries flow for the persistent NavigationRail so home section refreshes
     * and playback-progress SQLite updates never recompose the top-level shell.
     */
    private val _libraries = MutableStateFlow<ImmutableList<CachedLibraryView>>(persistentListOf())
    val libraries: StateFlow<ImmutableList<CachedLibraryView>> = _libraries.asStateFlow()

    private var observeJob: Job? = null
    private var syncJob: Job? = null
    private var urlSyncJob: Job? = null

    fun start() {
        if (urlSyncJob == null) {
            urlSyncJob = scope.launch {
                jellyfinClient.activeServerUrl.collect { newUrl ->
                    if (newUrl.isNotBlank() && _state.value.serverUrl != newUrl) {
                        val hadError = _state.value.errorMessage != null
                        _state.update { it.copy(serverUrl = newUrl, errorMessage = null) }
                        if (hadError) refresh()
                    }
                }
            }
        }
        var scheduledInitialRefresh = false
        if (observeJob == null) {
            observeJob = scope.launch {
                combine(
                    localStore.observeLibraries(session.serverId).distinctUntilChanged(),
                    localStore.observeHomeSection(session.serverId, HomeSectionKey.HERO).distinctUntilChanged(),
                    localStore.observeHomeSection(session.serverId, HomeSectionKey.CONTINUE_WATCHING).distinctUntilChanged(),
                    localStore.observeHomeSection(session.serverId, HomeSectionKey.NEXT_UP).distinctUntilChanged(),
                    localStore.observeHomeSection(session.serverId, HomeSectionKey.LATEST).distinctUntilChanged(),
                ) { libs, hero, resume, nextUp, latest ->
                    HomeDataSnapshot(
                        libraries = libs,
                        heroItems = hero,
                        continueWatching = resume,
                        nextUp = nextUp,
                        latestItems = latest,
                    )
                }.collect { snap ->
                    if (_libraries.value != snap.libraries) {
                        _libraries.value = snap.libraries
                    }
                    _state.update { current ->
                        if (current.libraries == snap.libraries &&
                            current.heroItems == snap.heroItems &&
                            current.continueWatching == snap.continueWatching &&
                            current.nextUp == snap.nextUp &&
                            current.latestItems == snap.latestItems
                        ) {
                            current
                        } else {
                            current.copy(
                                libraries = snap.libraries,
                                heroItems = snap.heroItems,
                                continueWatching = snap.continueWatching,
                                nextUp = snap.nextUp,
                                latestItems = snap.latestItems,
                            )
                        }
                    }
                    if (!scheduledInitialRefresh) {
                        scheduledInitialRefresh = true
                        val hasCachedContent = snap.libraries.isNotEmpty() ||
                            snap.heroItems.isNotEmpty() ||
                            snap.nextUp.isNotEmpty() ||
                            snap.latestItems.isNotEmpty()
                        // When local SQLite cache already paints the first frame, stagger background
                        // network + JSON + DB writes by 650ms so startup JIT & Skia shaping stay uncontended.
                        refresh(initialDelayMs = if (hasCachedContent) 650L else 0L)
                    }
                }
            }
        } else {
            refresh()
        }
    }

    private data class HomeDataSnapshot(
        val libraries: ImmutableList<CachedLibraryView>,
        val heroItems: ImmutableList<CachedMediaItem>,
        val continueWatching: ImmutableList<CachedMediaItem>,
        val nextUp: ImmutableList<CachedMediaItem>,
        val latestItems: ImmutableList<CachedMediaItem>,
    )

    fun refresh() = refresh(initialDelayMs = 0L)

    private fun refresh(initialDelayMs: Long) {
        if (System.getProperty("aurefin.aot.trainingMode") == "true") return
        syncJob?.cancel()
        syncJob = scope.launch {
            if (initialDelayMs > 0L) {
                delay(initialDelayMs)
            }
            _state.update { it.copy(isSyncing = true, errorMessage = null) }
            var syncError: Throwable? = null
            try {
                coroutineScope {
                    val libsDeferred = async { jellyfinClient.fetchUserLibraries() }
                    val resumeDeferred = async { jellyfinClient.fetchResumeItems(limit = 16) }
                    val nextUpDeferred = async { jellyfinClient.fetchNextUp(limit = 20) }
                    val latestDeferred = async { jellyfinClient.fetchLatestItems(limit = 24) }

                    val libsResult = libsDeferred.await()
                    val resumeResult = resumeDeferred.await()
                    val nextUpResult = nextUpDeferred.await()
                    val latestResult = latestDeferred.await()

                    libsResult.getOrNull()?.let { libs ->
                        localStore.syncLibraries(
                            serverId = session.serverId,
                            libraries = libs.mapIndexed { idx, lib ->
                                CachedLibraryView(
                                    id = lib.id,
                                    serverId = session.serverId,
                                    name = lib.name,
                                    collectionType = lib.collectionType,
                                    imageTag = lib.imageTag,
                                    sortOrder = idx,
                                )
                            },
                        )
                    }

                    resumeResult.getOrNull()?.let { resumeList ->
                        localStore.syncHomeSection(
                            serverId = session.serverId,
                            section = HomeSectionKey.CONTINUE_WATCHING,
                            items = resumeList.map { it.toCached(session.serverId) },
                        )
                    }

                    nextUpResult.getOrNull()?.let { nextUpList ->
                        localStore.syncHomeSection(
                            serverId = session.serverId,
                            section = HomeSectionKey.NEXT_UP,
                            items = nextUpList.map { it.toCached(session.serverId) },
                        )
                    }

                    latestResult.getOrNull()?.let { latestList ->
                        val cachedLatest = latestList.map { it.toCached(session.serverId) }
                        localStore.syncHomeSection(
                            serverId = session.serverId,
                            section = HomeSectionKey.LATEST,
                            items = cachedLatest,
                        )
                        val heroCandidates = cachedLatest
                            .filter { it.backdropImageTag != null }
                            .take(6)
                            .ifEmpty { cachedLatest.take(5) }
                        localStore.syncHomeSection(
                            serverId = session.serverId,
                            section = HomeSectionKey.HERO,
                            items = heroCandidates,
                        )
                    }

                    val results = listOf(libsResult, resumeResult, nextUpResult, latestResult)
                    if (results.all { it.isFailure }) {
                        syncError = results.firstNotNullOfOrNull { it.exceptionOrNull() }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                syncError = err
            }
            _state.update {
                it.copy(
                    isSyncing = false,
                    errorMessage = syncError?.takeUnless { err -> JellyfinErrorMapper.isUnauthorizedError(err) }?.let { err ->
                        "${AurefinStringsRuntime.current.browse.homeBgRefreshFailedPrefix}${JellyfinErrorMapper.toUserMessage(err)}"
                    },
                )
            }
        }
    }

    fun stop() {
        observeJob?.cancel()
        syncJob?.cancel()
        urlSyncJob?.cancel()
        observeJob = null
        syncJob = null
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
}
