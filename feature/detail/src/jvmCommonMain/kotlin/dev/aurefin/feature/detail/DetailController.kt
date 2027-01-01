package dev.aurefin.feature.detail

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.image.JellyfinImageUrlBuilder
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinEpisodeSummary
import dev.aurefin.core.jellyfin.JellyfinErrorMapper
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class DetailController(
    private val session: CachedSession,
    private val seedItem: CachedMediaItem,
    private val jellyfinClient: AurefinJellyfinClient,
    private val localStore: AurefinLocalStore,
    private val colorExtractor: HctSeedColorExtractor,
    private val scope: CoroutineScope,
    private val prefetchCache: DetailPrefetchCache? = null,
) {
    private val initialTag = seedItem.primaryImageTag ?: seedItem.backdropImageTag?.let { raw ->
        if (raw.contains(':')) raw else JellyfinImageUrlBuilder.encodeImageRef("Backdrop", raw)
    }
    private val initialTargetId = if (seedItem.primaryImageTag != null) seedItem.id else (seedItem.backdropItemId ?: seedItem.id)
    private val initialBundle = prefetchCache?.peekFreshBundle(seedItem.id)
    private val initialPrefetchedDetail = initialBundle?.detail

    private val _state = MutableStateFlow(
        run {
            val firstSource = initialPrefetchedDetail?.mediaSources?.firstOrNull()
            val cachedSeasons = initialBundle?.seasons ?: persistentListOf()
            val cachedSeasonId = initialBundle?.selectedSeasonId
                ?: cachedSeasons.firstOrNull { (it.seasonNumber ?: 0) >= 1 }?.id
                ?: cachedSeasons.firstOrNull()?.id
            val cachedEpisodes = cachedSeasonId?.let { initialBundle?.episodesBySeason?.get(it) } ?: persistentListOf()
            DetailUiState(
                serverUrl = session.serverUrl,
                seedItem = seedItem,
                detail = initialPrefetchedDetail,
                selectedSourceIndex = 0,
                selectedAudioIndex = firstSource?.defaultAudioIndex,
                selectedSubtitleIndex = firstSource?.defaultSubtitleIndex,
                seasons = cachedSeasons,
                selectedSeasonId = cachedSeasonId,
                episodes = cachedEpisodes,
                similarItems = initialBundle?.similarItems ?: persistentListOf(),
                seedColorArgb = colorExtractor.peekMemoryCache(initialTargetId, initialTag),
                isLoading = initialPrefetchedDetail == null,
            )
        },
    )
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    /** Playlist add/create/remove dialog controller bound to the detail's seed item. */
    val playlistActions: PlaylistActionController = PlaylistActionController(
        session = session,
        itemId = seedItem.id,
        jellyfinClient = jellyfinClient,
        scope = scope,
    )

    private var loadJob: Job? = null
    private var episodeJob: Job? = null
    private var urlSyncJob: Job? = null
    private var sameSeasonEpisodesDeferred: Deferred<ImmutableList<JellyfinEpisodeSummary>>? = null

    init {
        urlSyncJob = scope.launch {
            jellyfinClient.activeServerUrl.collect { newUrl ->
                if (newUrl.isNotBlank() && _state.value.serverUrl != newUrl) {
                    _state.update { it.copy(serverUrl = newUrl) }
                }
            }
        }
    }

    /**
     * Loads HCT seed color, item detail, similar items, and (for Series) seasons/episodes concurrently,
     * reusing any fresh entries from [DetailPrefetchCache] so revisits paint in 0ms with 0 redundant HTTP calls.
     */
    fun start() {
        if (loadJob != null) return

        loadJob = scope.launch {
            val prefetched = initialPrefetchedDetail
            val cachedSimilar = initialBundle?.similarItems
            val cachedSeasons = initialBundle?.seasons
            val cachedSelectedSeasonId = _state.value.selectedSeasonId
            val cachedEpisodes = cachedSelectedSeasonId?.let { initialBundle?.episodesBySeason?.get(it) }
            val seedItemType = prefetched?.itemType ?: seedItem.itemType
            val isLikelySeries = seedItemType.equals("Series", ignoreCase = true)
            val isLikelyEpisode = seedItemType.equals("Episode", ignoreCase = true)
            val isLikelyPlaylist = seedItemType.equals("Playlist", ignoreCase = true)
            val isLikelyContainer = isLikelyPlaylist || seedItemType.equals("BoxSet", ignoreCase = true)

            coroutineScope {
                val detailDeferred = if (prefetched == null) {
                    async { jellyfinClient.fetchItemDetail(seedItem.id) }
                } else {
                    null
                }
                val similarDeferred = if (cachedSimilar == null) {
                    async { jellyfinClient.fetchSimilarItems(seedItem.id, limit = 12) }
                } else {
                    null
                }
                val seasonsDeferred = if (isLikelySeries && cachedSeasons == null) {
                    async { jellyfinClient.fetchSeasons(seedItem.id) }
                } else {
                    null
                }
                val childrenDeferred = if (isLikelyContainer) {
                    async {
                        if (isLikelyPlaylist) {
                            jellyfinClient.fetchPlaylistItems(seedItem.id, limit = CONTAINER_ITEMS_LIMIT)
                        } else {
                            jellyfinClient.fetchBoxSetItems(seedItem.id, limit = CONTAINER_ITEMS_LIMIT)
                        }
                    }
                } else {
                    null
                }
                // Episodes depend only on seasons + itemId, NOT on full item detail: fetch immediately
                val episodesDeferred = if (isLikelySeries && cachedEpisodes == null) {
                    async {
                        val resolvedSeasons = cachedSeasons ?: seasonsDeferred?.await()?.getOrNull()
                        val seasonId = cachedSelectedSeasonId ?: resolvedSeasons
                            ?.let { list ->
                                list.firstOrNull { (it.seasonNumber ?: 0) >= 1 }?.id ?: list.firstOrNull()?.id
                            }
                        if (seasonId != null) {
                            seasonId to jellyfinClient.fetchEpisodes(seedItem.id, seasonId).getOrNull()
                        } else {
                            null
                        }
                    }
                } else {
                    null
                }
                val episodeSeasonJob = if (isLikelyEpisode) {
                    async {
                        val resolvedDetail = prefetched ?: detailDeferred?.await()?.getOrNull()
                        val resolvedSeriesId = resolvedDetail?.seriesId ?: seedItem.seriesId
                        val resolvedSeasonId = resolvedDetail?.seasonId
                        val targetSeasonNumber = resolvedDetail?.seasonNumber ?: seedItem.seasonNumber
                        if (resolvedSeriesId.isNullOrBlank()) {
                            persistentListOf()
                        } else {
                            val fetched = jellyfinClient.fetchEpisodes(
                                seriesId = resolvedSeriesId,
                                seasonId = resolvedSeasonId,
                            ).getOrNull().orEmpty()
                            val scoped = if (resolvedSeasonId == null && targetSeasonNumber != null) {
                                fetched.filter { it.seasonNumber == targetSeasonNumber }.ifEmpty { fetched }
                            } else {
                                fetched
                            }
                            scoped.distinctBy { it.id }.toImmutableList()
                        }
                    }
                } else {
                    null
                }
                sameSeasonEpisodesDeferred = episodeSeasonJob

                // 1. Publish detail as soon as its own HTTP call returns (no color/HCT gating, no quiet window)
                launch {
                    val detailResult = detailDeferred?.await()
                    val detail = prefetched ?: detailResult?.getOrNull()
                    if (prefetched == null && detail != null) {
                        prefetchCache?.put(seedItem.id, detail)
                    }
                    if (detail != null) {
                        val firstSource = detail.mediaSources.firstOrNull()
                        _state.update {
                            it.copy(
                                detail = detail,
                                selectedSourceIndex = 0,
                                selectedAudioIndex = firstSource?.defaultAudioIndex,
                                selectedSubtitleIndex = firstSource?.defaultSubtitleIndex,
                                isLoading = false,
                                errorMessage = null,
                            )
                        }
                    } else {
                        val err = detailResult?.exceptionOrNull()
                        _state.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = if (JellyfinErrorMapper.isUnauthorizedError(err)) {
                                    null
                                } else {
                                    "${AurefinStringsRuntime.current.detail.loadDetailFailedPrefix}${JellyfinErrorMapper.toUserMessage(err)}"
                                },
                            )
                        }
                    }
                }

                // 2. Similar items publish immediately on arrival
                if (similarDeferred != null) {
                    launch {
                        val similarList = similarDeferred.await()
                            .getOrNull()
                            ?.distinctBy { it.id }
                            ?.map { it.toCached(session.serverId) }
                            ?.toImmutableList()
                            ?: persistentListOf()
                        prefetchCache?.putSimilar(seedItem.id, similarList)
                        if (similarList.isNotEmpty()) {
                            _state.update { it.copy(similarItems = similarList) }
                        }
                    }
                }

                // 3. Seasons publish immediately on arrival
                if (isLikelySeries && cachedSeasons == null) {
                    launch {
                        val resolvedSeasons = seasonsDeferred?.await()
                            ?.getOrNull()
                            ?.distinctBy { it.id }
                            ?.toImmutableList()
                        if (!resolvedSeasons.isNullOrEmpty()) {
                            val defaultSeasonId = cachedSelectedSeasonId
                                ?: resolvedSeasons.firstOrNull { (it.seasonNumber ?: 0) >= 1 }?.id
                                ?: resolvedSeasons.first().id
                            prefetchCache?.putSeasons(seedItem.id, resolvedSeasons, defaultSeasonId)
                            _state.update {
                                it.copy(
                                    seasons = resolvedSeasons,
                                    selectedSeasonId = defaultSeasonId,
                                )
                            }
                        }
                    }
                }

                // 3.5 Container children (BoxSet / Playlist) publish immediately when ready
                if (childrenDeferred != null) {
                    launch {
                        _state.update { it.copy(isLoadingChildren = true) }
                        val children = childrenDeferred.await()
                            .getOrNull()
                            ?.items
                            ?.distinctBy { child -> child.id }
                            ?.map { child -> child.toCached(session.serverId) }
                            ?.toImmutableList()
                            ?: persistentListOf()
                        _state.update {
                            it.copy(
                                childItems = children,
                                isLoadingChildren = false,
                            )
                        }
                    }
                }

                // 4. Episodes publish immediately when ready
                if (episodesDeferred != null) {
                    launch {
                        _state.update { it.copy(isLoadingEpisodes = true) }
                        val pair = episodesDeferred.await()
                        val episodesList = pair?.second
                            ?.distinctBy { ep -> ep.id }
                            ?.toImmutableList()
                            ?: persistentListOf()
                        if (pair != null) {
                            prefetchCache?.putEpisodes(seedItem.id, pair.first, episodesList)
                        }
                        // Drop stale initial episodes only if the user already picked another season
                        // (a still-null selectedSeasonId means the seasons list has not published yet).
                        val selectedNow = _state.value.selectedSeasonId
                        if (pair != null && selectedNow != null && selectedNow != pair.first) {
                            return@launch
                        }
                        _state.update {
                            it.copy(
                                episodes = episodesList,
                                isLoadingEpisodes = false,
                            )
                        }
                    }
                }

                if (episodeSeasonJob != null) {
                    launch {
                        _state.update { it.copy(isLoadingEpisodes = true) }
                        val seasonEpisodes = episodeSeasonJob.await()
                        val resolvedSeasonId = _state.value.detail?.seasonId
                        _state.update {
                            it.copy(
                                selectedSeasonId = resolvedSeasonId ?: it.selectedSeasonId,
                                episodes = seasonEpisodes,
                                isLoadingEpisodes = false,
                            )
                        }
                    }
                }
            }
        }
    }

    fun selectSeason(seasonId: String) {
        val seriesId = _state.value.detail?.id ?: seedItem.id
        if (_state.value.selectedSeasonId == seasonId && _state.value.episodes.isNotEmpty()) return
        // A season switch always supersedes any in-flight episode request for a previous season,
        // including when the newly selected season is served straight from the prefetch cache.
        episodeJob?.cancel()
        episodeJob = null
        val cachedEps = prefetchCache?.peekFreshBundle(seedItem.id)?.episodesBySeason?.get(seasonId)
        if (cachedEps != null) {
            _state.update {
                it.copy(
                    selectedSeasonId = seasonId,
                    episodes = cachedEps,
                    isLoadingEpisodes = false,
                )
            }
            return
        }
        _state.update { it.copy(selectedSeasonId = seasonId) }
        loadEpisodes(seriesId, seasonId)
    }

    private fun loadEpisodes(seriesId: String, seasonId: String) {
        episodeJob?.cancel()
        episodeJob = scope.launch {
            _state.update { it.copy(isLoadingEpisodes = true) }
            jellyfinClient.fetchEpisodes(seriesId = seriesId, seasonId = seasonId)
                .onSuccess { eps ->
                    // Ignore stale responses if the user switched to another season meanwhile.
                    if (_state.value.selectedSeasonId != seasonId) return@onSuccess
                    val unique = eps.distinctBy { ep -> ep.id }.toImmutableList()
                    prefetchCache?.putEpisodes(seedItem.id, seasonId, unique)
                    _state.update { it.copy(episodes = unique, isLoadingEpisodes = false) }
                }
                .onFailure {
                    if (_state.value.selectedSeasonId != seasonId) return@onFailure
                    _state.update { it.copy(isLoadingEpisodes = false) }
                }
        }
    }

    fun selectMediaSource(index: Int) {
        val source = _state.value.detail?.mediaSources?.getOrNull(index) ?: return
        _state.update {
            it.copy(
                selectedSourceIndex = index,
                selectedAudioIndex = source.defaultAudioIndex,
                selectedSubtitleIndex = source.defaultSubtitleIndex,
            )
        }
    }

    fun selectAudioTrack(streamIndex: Int) {
        _state.update { it.copy(selectedAudioIndex = streamIndex) }
    }

    fun selectSubtitleTrack(streamIndex: Int?) {
        _state.update { it.copy(selectedSubtitleIndex = streamIndex) }
    }

    fun togglePlayed() {
        val current = _state.value
        if (current.isUpdatingUserData) return
        val nextPlayed = !current.played
        _state.update { it.copy(isUpdatingUserData = true) }
        scope.launch {
            jellyfinClient.setItemPlayed(seedItem.id, nextPlayed)
                .onSuccess { confirmed ->
                    localStore.updateItemPlayed(session.serverId, seedItem.id, confirmed)
                    prefetchCache?.patchUserData(seedItem.id, played = confirmed)
                    _state.update { st ->
                        st.copy(
                            detail = st.detail?.copy(
                                played = confirmed,
                                playbackPositionTicks = if (confirmed) 0L else st.detail.playbackPositionTicks,
                            ),
                            isUpdatingUserData = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(isUpdatingUserData = false) }
                }
        }
    }

    fun toggleFavorite() {
        val current = _state.value
        if (current.isUpdatingUserData) return
        val nextFav = !current.isFavorite
        _state.update { it.copy(isUpdatingUserData = true) }
        scope.launch {
            jellyfinClient.setItemFavorite(seedItem.id, nextFav)
                .onSuccess { confirmed ->
                    prefetchCache?.patchUserData(seedItem.id, isFavorite = confirmed)
                    _state.update { st ->
                        st.copy(
                            detail = st.detail?.copy(isFavorite = confirmed),
                            isUpdatingUserData = false,
                        )
                    }
                }
                .onFailure {
                    _state.update { it.copy(isUpdatingUserData = false) }
                }
        }
    }

    suspend fun buildPlaybackRequestAwaitingEpisodes(timeoutMs: Long = 1_500L): PlaybackLaunchRequest {
        if (_state.value.isEpisode && _state.value.episodes.isEmpty()) {
            val pending = sameSeasonEpisodesDeferred
            if (pending != null) {
                val loaded = withTimeoutOrNull(timeoutMs) { pending.await() }
                if (!loaded.isNullOrEmpty() && _state.value.episodes.isEmpty()) {
                    _state.update { it.copy(episodes = loaded, isLoadingEpisodes = false) }
                }
            }
        }
        return buildPlaybackRequest()
    }

    fun buildPlaybackRequest(episode: JellyfinEpisodeSummary? = null): PlaybackLaunchRequest {
        val current = _state.value
        val serverUrl = current.serverUrl
        val currentItemId = current.detail?.id ?: seedItem.id
        val fallbackPosterTag = current.detail?.primaryImageTag ?: seedItem.primaryImageTag
        val fallbackPosterUrl = JellyfinImageUrlBuilder.smtcThumbnailUrl(serverUrl, currentItemId, fallbackPosterTag)
        val seriesTitle = if (current.isEpisode) {
            current.detail?.seriesName?.takeIf { it.isNotBlank() } ?: seedItem.seriesName.orEmpty()
        } else {
            current.detail?.name ?: seedItem.name
        }

        fun formatQueueTitle(ep: JellyfinEpisodeSummary): String =
            formatEpisodeDisplayTitle(
                seriesName = seriesTitle,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                episodeName = ep.name,
            )

        fun buildEpisodeQueueEntries(): ImmutableList<PlaybackQueueEntry> = current.episodes.map { ep ->
            val epThumb = JellyfinImageUrlBuilder.smtcThumbnailUrl(serverUrl, ep.id, ep.primaryImageTag)
                ?: fallbackPosterUrl
            PlaybackQueueEntry(
                itemId = ep.id,
                title = formatQueueTitle(ep),
                subtitle = ep.overview,
                startPositionTicks = ep.playbackPositionTicks,
                posterUrl = epThumb,
            )
        }.toImmutableList()

        if (episode != null) {
            val queue = buildEpisodeQueueEntries()
            val idx = queue.indexOfFirst { it.itemId == episode.id }
            val epThumb = JellyfinImageUrlBuilder.smtcThumbnailUrl(serverUrl, episode.id, episode.primaryImageTag)
                ?: fallbackPosterUrl
            val isCurrentDetailEpisode = current.isEpisode && episode.id == currentItemId
            val source = if (isCurrentDetailEpisode) current.activeSource else null
            return PlaybackLaunchRequest(
                itemId = episode.id,
                title = formatQueueTitle(episode),
                subtitle = if (isCurrentDetailEpisode) source?.name ?: episode.overview else episode.overview,
                mediaSourceId = source?.id,
                audioStreamIndex = if (isCurrentDetailEpisode) current.selectedAudioIndex else null,
                subtitleStreamIndex = if (isCurrentDetailEpisode) current.selectedSubtitleIndex else null,
                startPositionTicks = if (isCurrentDetailEpisode) {
                    current.detail?.playbackPositionTicks ?: episode.playbackPositionTicks
                } else {
                    episode.playbackPositionTicks
                },
                chapters = if (isCurrentDetailEpisode) current.detail?.chapters ?: persistentListOf() else persistentListOf(),
                posterUrl = epThumb,
                episodeQueue = queue,
                queueIndex = idx,
            )
        }
        if (current.isContainer) {
            buildContainerLaunchRequest(serverUrl, current.childItems)?.let { return it }
        }
        if (current.isSeries) {
            val targetEp = current.episodes.firstOrNull { !it.played } ?: current.episodes.firstOrNull()
            if (targetEp != null) return buildPlaybackRequest(targetEp)
        }
        val source = current.activeSource
        if (current.isEpisode && current.episodes.isNotEmpty()) {
            val queue = buildEpisodeQueueEntries()
            val idx = queue.indexOfFirst { it.itemId == currentItemId }
            if (idx >= 0) {
                val entry = queue[idx]
                return PlaybackLaunchRequest(
                    itemId = currentItemId,
                    title = entry.title,
                    subtitle = source?.name ?: entry.subtitle,
                    mediaSourceId = source?.id,
                    audioStreamIndex = current.selectedAudioIndex,
                    subtitleStreamIndex = current.selectedSubtitleIndex,
                    startPositionTicks = current.detail?.playbackPositionTicks ?: seedItem.playbackPositionTicks,
                    chapters = current.detail?.chapters ?: persistentListOf(),
                    posterUrl = entry.posterUrl ?: fallbackPosterUrl,
                    episodeQueue = queue,
                    queueIndex = idx,
                )
            }
        }
        return PlaybackLaunchRequest(
            itemId = currentItemId,
            title = current.detail?.name ?: seedItem.name,
            subtitle = source?.name,
            mediaSourceId = source?.id,
            audioStreamIndex = current.selectedAudioIndex,
            subtitleStreamIndex = current.selectedSubtitleIndex,
            startPositionTicks = current.detail?.playbackPositionTicks ?: seedItem.playbackPositionTicks,
            chapters = current.detail?.chapters ?: persistentListOf(),
            posterUrl = fallbackPosterUrl,
        )
    }

    /**
     * Shuffle play for Series / BoxSet / Playlist: episodes + movies are fetched with
     * `SortBy=Random` (or a playlist's entries are shuffled locally) and returned as a queue request.
     * Returns null when there is nothing playable.
     */
    suspend fun buildShuffleRequest(): PlaybackLaunchRequest? {
        val current = _state.value
        val id = current.detail?.id ?: seedItem.id
        val serverUrl = current.serverUrl
        val items: List<JellyfinMediaSummary> = when {
            current.isPlaylist -> jellyfinClient.fetchPlaylistItems(id, limit = CONTAINER_ITEMS_LIMIT)
                .getOrNull()
                ?.items
                ?.toList()
                ?.shuffled()
                .orEmpty()

            else -> jellyfinClient.fetchShuffleItems(parentId = id, limit = SHUFFLE_QUEUE_LIMIT)
                .getOrNull()
                .orEmpty()
        }
        return buildShuffleLaunchRequest(serverUrl, items)
    }

    fun stop() {
        loadJob?.cancel()
        episodeJob?.cancel()
        urlSyncJob?.cancel()
        loadJob = null
        episodeJob = null
        urlSyncJob = null
        playlistActions.cancel()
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

internal fun formatEpisodeCode(season: Int?, episode: Int?): String = when {
    season != null && episode != null -> "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
    episode != null -> "E${episode.toString().padStart(2, '0')}"
    else -> ""
}

internal fun formatRuntimeMinutes(runtimeTicks: Long): String? {
    if (runtimeTicks <= 0L) return null
    val totalMinutes = (runtimeTicks / 600_000_000L).toInt()
    if (totalMinutes <= 0) return null
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
}
