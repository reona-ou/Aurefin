package dev.aurefin.feature.home

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class HomeUiState(
    val serverUrl: String = "",
    val serverName: String = "",
    val username: String = "",
    val libraries: ImmutableList<CachedLibraryView> = persistentListOf(),
    val heroItems: ImmutableList<CachedMediaItem> = persistentListOf(),
    val continueWatching: ImmutableList<CachedMediaItem> = persistentListOf(),
    val nextUp: ImmutableList<CachedMediaItem> = persistentListOf(),
    val latestItems: ImmutableList<CachedMediaItem> = persistentListOf(),
    val isSyncing: Boolean = false,
    val errorMessage: String? = null,
)
