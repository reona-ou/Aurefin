package dev.aurefin.feature.library

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.LibrarySortOrder
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class LibraryUiState(
    val serverUrl: String = "",
    val library: CachedLibraryView? = null,
    val items: ImmutableList<CachedMediaItem> = persistentListOf(),
    val totalCount: Int = 0,
    val searchQuery: String = "",
    val sortOrder: LibrarySortOrder = LibrarySortOrder.NAME_ASC,
    val unplayedOnly: Boolean = false,
    val isSyncing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMoreRemote: Boolean = false,
    val initialLoaded: Boolean = false,
    val errorMessage: String? = null,
) {
    val hasMore: Boolean
        get() = hasMoreRemote && !isSyncing && !isLoadingMore
}
