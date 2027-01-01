package dev.aurefin.feature.detail

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinPageResult
import dev.aurefin.core.jellyfin.JellyfinPlaylistSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class PlaylistActionUiState(
    val playlists: ImmutableList<JellyfinPlaylistSummary> = persistentListOf(),
    /** playlistId -> playlist entry id of the current item when it is already in that playlist. */
    val membershipEntryIds: ImmutableMap<String, String> = persistentMapOf(),
    val isLoading: Boolean = false,
    val loaded: Boolean = false,
    val isCreating: Boolean = false,
    val busyPlaylistId: String? = null,
    val message: String? = null,
    val errorMessage: String? = null,
) {
    fun contains(playlistId: String): Boolean = membershipEntryIds.containsKey(playlistId)
}

/**
 * Drives the Detail screen's "add to playlist / create playlist / remove from playlist" dialog:
 * lists user playlists, resolves which of them already contain [itemId] (matching playlist entry
 * ids for removal), and performs create/add/remove mutations with reloads.
 */
class PlaylistActionController(
    private val session: CachedSession,
    private val itemId: String,
    private val jellyfinClient: AurefinJellyfinClient,
    private val scope: CoroutineScope,
    private val loadPlaylists: suspend () -> Result<ImmutableList<JellyfinPlaylistSummary>> =
        { jellyfinClient.fetchUserPlaylists() },
    private val loadPlaylistItems: suspend (String) -> Result<JellyfinPageResult> =
        { playlistId -> jellyfinClient.fetchPlaylistItems(playlistId, limit = CONTAINER_ITEMS_LIMIT) },
    private val createPlaylist: suspend (String, List<String>) -> Result<String> =
        { name, ids -> jellyfinClient.createPlaylist(name, ids) },
    private val addToPlaylist: suspend (String, List<String>) -> Result<Unit> =
        { playlistId, ids -> jellyfinClient.addItemToPlaylist(playlistId, ids) },
    private val removeFromPlaylist: suspend (String, List<String>) -> Result<Unit> =
        { playlistId, entryIds -> jellyfinClient.removeItemFromPlaylist(playlistId, entryIds) },
) {
    private val _state = MutableStateFlow(PlaylistActionUiState())
    val state: StateFlow<PlaylistActionUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /** Loads playlists and resolves membership of [itemId] across them concurrently. */
    fun refresh() {
        loadJob?.cancel()
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        loadJob = scope.launch {
            val playlistsResult = loadPlaylists()
            val playlists = playlistsResult.getOrElse { err ->
                _state.update {
                    it.copy(
                        isLoading = false,
                        loaded = true,
                        errorMessage = "${AurefinStringsRuntime.current.detail.loadPlaylistsFailedPrefix}${err.message ?: AurefinStringsRuntime.current.detail.checkNetwork}",
                    )
                }
                return@launch
            }
            val memberships = coroutineScope {
                playlists.map { playlist ->
                    async {
                        val entryId = runCatching { loadPlaylistItems(playlist.id) }
                            .getOrNull()
                            ?.getOrNull()
                            ?.items
                            ?.firstOrNull { it.id == itemId }
                            ?.let { it.playlistItemId ?: it.id }
                        playlist.id to entryId
                    }
                }.awaitAll()
            }
            val membershipMap = memberships.mapNotNull { (pid, entry) -> entry?.let { pid to it } }
                .toMap()
                .toImmutableMap()
            _state.update {
                it.copy(
                    playlists = playlists,
                    membershipEntryIds = membershipMap,
                    isLoading = false,
                    loaded = true,
                    errorMessage = null,
                )
            }
        }
    }

    fun createAndAdd(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || _state.value.isCreating) return
        _state.update { it.copy(isCreating = true, errorMessage = null, message = null) }
        scope.launch {
            createPlaylist(trimmed, listOf(itemId)).fold(
                onSuccess = {
                    _state.update {
                        it.copy(isCreating = false, message = AurefinStringsRuntime.current.detail.createdAndAddedFormat.format(trimmed))
                    }
                    refresh()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            isCreating = false,
                            errorMessage = "${AurefinStringsRuntime.current.detail.createPlaylistFailedPrefix}${err.message ?: AurefinStringsRuntime.current.detail.checkNetwork}",
                        )
                    }
                },
            )
        }
    }

    fun add(playlistId: String) {
        if (_state.value.busyPlaylistId != null || _state.value.contains(playlistId)) return
        _state.update { it.copy(busyPlaylistId = playlistId, errorMessage = null, message = null) }
        scope.launch {
            addToPlaylist(playlistId, listOf(itemId)).fold(
                onSuccess = {
                    _state.update { it.copy(busyPlaylistId = null, message = AurefinStringsRuntime.current.detail.addedToPlaylist) }
                    refresh()
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            busyPlaylistId = null,
                            errorMessage = "${AurefinStringsRuntime.current.detail.addFailedPrefix}${err.message ?: AurefinStringsRuntime.current.detail.checkNetwork}",
                        )
                    }
                },
            )
        }
    }

    fun remove(playlistId: String) {
        val entryId = _state.value.membershipEntryIds[playlistId] ?: return
        if (_state.value.busyPlaylistId != null) return
        _state.update { it.copy(busyPlaylistId = playlistId, errorMessage = null, message = null) }
        scope.launch {
            removeFromPlaylist(playlistId, listOf(entryId)).fold(
                onSuccess = {
                    _state.update { current ->
                        current.copy(
                            busyPlaylistId = null,
                            membershipEntryIds = (current.membershipEntryIds - playlistId).toImmutableMap(),
                            message = AurefinStringsRuntime.current.detail.removedFromPlaylist,
                        )
                    }
                },
                onFailure = { err ->
                    _state.update {
                        it.copy(
                            busyPlaylistId = null,
                            errorMessage = "${AurefinStringsRuntime.current.detail.removeFailedPrefix}${err.message ?: AurefinStringsRuntime.current.detail.checkNetwork}",
                        )
                    }
                },
            )
        }
    }

    fun clearNotice() {
        _state.update { it.copy(message = null, errorMessage = null) }
    }

    fun cancel() {
        loadJob?.cancel()
        loadJob = null
    }
}
