package dev.aurefin.feature.person

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import dev.aurefin.core.jellyfin.JellyfinPersonDetail
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Person screen controller: fetches the person profile (`fetchPersonDetail`) and their
 * library works (`fetchItemsByPerson`) concurrently, and mirrors server URL failover.
 */
class PersonController(
    private val session: CachedSession,
    personId: String,
    initialName: String,
    initialImageTag: String? = null,
    initialRole: String? = null,
    private val jellyfinClient: AurefinJellyfinClient,
    private val scope: CoroutineScope,
    private val loadPersonDetail: suspend (String) -> Result<JellyfinPersonDetail> =
        { id -> jellyfinClient.fetchPersonDetail(id) },
    private val loadWorks: suspend (String, Int) -> Result<ImmutableList<JellyfinMediaSummary>> =
        { id, limit -> jellyfinClient.fetchItemsByPerson(personId = id, limit = limit) },
) {
    private val _state = MutableStateFlow(
        PersonUiState(
            serverUrl = session.serverUrl,
            personId = personId,
            initialName = initialName,
            initialImageTag = initialImageTag,
            initialRole = initialRole,
        ),
    )
    val state: StateFlow<PersonUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var urlSyncJob: Job? = null
    private var started = false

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
        if (!started) {
            started = true
            load()
        }
    }

    fun retry() {
        load()
    }

    private fun load() {
        loadJob?.cancel()
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        loadJob = scope.launch {
            val id = _state.value.personId
            val detailResult: Result<JellyfinPersonDetail>
            val worksResult: Result<ImmutableList<JellyfinMediaSummary>>
            coroutineScope {
                val detailDeferred = async { loadPersonDetail(id) }
                val worksDeferred = async { loadWorks(id, WORKS_LIMIT) }
                detailResult = detailDeferred.await()
                worksResult = worksDeferred.await()
            }
            val detail = detailResult.getOrNull()
            val works = worksResult.getOrNull()
            val error = detailResult.exceptionOrNull() ?: worksResult.exceptionOrNull()
            _state.update { current ->
                current.copy(
                    detail = detail ?: current.detail,
                    works = works?.map { it.toCached(session.serverId) }?.toImmutableList() ?: current.works,
                    isLoading = false,
                    errorMessage = if (error != null && detail == null && works == null) {
                        "${AurefinStringsRuntime.current.browse.personLoadFailedPrefix}${error.message ?: AurefinStringsRuntime.current.detail.checkNetwork}"
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun cancelJobs() {
        loadJob?.cancel()
        loadJob = null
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
        const val WORKS_LIMIT: Int = 60
    }
}
