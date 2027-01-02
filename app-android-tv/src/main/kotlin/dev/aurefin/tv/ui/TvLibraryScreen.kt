package dev.aurefin.tv.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.LibrarySortOrder
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.feature.library.LibraryController
import dev.aurefin.feature.library.librarySortLabel
import kotlinx.collections.immutable.ImmutableList

private val TV_LIBRARY_SORT_OPTIONS = listOf(
    LibrarySortOrder.NAME_ASC,
    LibrarySortOrder.DATE_ADDED_DESC,
    LibrarySortOrder.YEAR_DESC,
    LibrarySortOrder.RATING_DESC,
    LibrarySortOrder.RECENTLY_PLAYED_DESC,
)

private const val TV_LIBRARY_COLUMNS = 5

@Composable
fun TvLibraryScreen(
    libraries: ImmutableList<CachedLibraryView>,
    selectedLibraryId: String?,
    onSelectLibrary: (CachedLibraryView) -> Unit,
    controller: LibraryController,
    gridState: LazyGridState,
    contentEntryRequester: FocusRequester,
    activeRailRequester: FocusRequester,
    restoreFocusItemId: String?,
    onClearRestoreFocusItemId: () -> Unit,
    onRememberFocusItemId: (String) -> Unit,
    onOpenDetail: (CachedMediaItem) -> Unit,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val restoreRequester = remember { FocusRequester() }

    val activeLibrary = remember(libraries, selectedLibraryId) {
        libraries.firstOrNull { it.id == selectedLibraryId } ?: libraries.firstOrNull()
    }

    LaunchedEffect(activeLibrary?.id) {
        activeLibrary?.let { controller.openLibrary(it) }
    }

    LaunchedEffect(restoreFocusItemId, state.items.size) {
        if (restoreFocusItemId != null && state.items.any { it.id == restoreFocusItemId }) {
            runCatching { restoreRequester.requestFocus() }
            onClearRestoreFocusItemId()
        }
    }

    val shouldLoadMore by remember(gridState) {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - (TV_LIBRARY_COLUMNS * 2)
        }
    }
    LaunchedEffect(shouldLoadMore, state.hasMore) {
        if (shouldLoadMore && state.hasMore) {
            controller.loadNextPage()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 32.dp, end = 40.dp, top = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = activeLibrary?.name ?: strings.navLibraries,
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onBackground,
                )
                if (state.totalCount > 0) {
                    Text(
                        text = strings.tvPick("${state.totalCount} 项", "${state.totalCount} items", "${state.totalCount} 件"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                if (state.isSyncing || state.isLoadingMore) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (libraries.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp, end = 28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusGroup()
                    .focusRestorer(),
            ) {
                itemsIndexed(libraries, key = { _, lib -> lib.id }) { index, lib ->
                    TvChip(
                        label = lib.name,
                        selected = lib.id == activeLibrary?.id,
                        onClick = { onSelectLibrary(lib) },
                        modifier = if (index == 0) {
                            Modifier.tvBridgeLeftToRail(activeRailRequester)
                        } else {
                            Modifier
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 4.dp, end = 28.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
        ) {
            itemsIndexed(TV_LIBRARY_SORT_OPTIONS, key = { _, order -> order.name }) { index, order ->
                TvChip(
                    label = librarySortLabel(order),
                    selected = state.sortOrder == order,
                    onClick = { controller.onSortOrderChange(order) },
                    modifier = if (index == 0) {
                        Modifier.tvBridgeLeftToRail(activeRailRequester)
                    } else {
                        Modifier
                    },
                )
            }
            item(key = "filter_unplayed") {
                TvChip(
                    label = strings.tvPick("仅未看", "Unwatched", "未視聴のみ"),
                    selected = state.filters.unplayedOnly,
                    onClick = { controller.onToggleUnplayedOnly() },
                )
            }
            item(key = "filter_favorites") {
                TvChip(
                    label = strings.tvPick("仅收藏", "Favorites", "お気に入りのみ"),
                    selected = state.filters.favoritesOnly,
                    onClick = { controller.onToggleFavoritesOnly() },
                )
            }
            item(key = "action_refresh") {
                TvChip(
                    label = strings.refresh,
                    selected = false,
                    onClick = { controller.refreshRemote(reset = true) },
                )
            }
        }

        state.errorMessage?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = err,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
            )
        }

        Spacer(Modifier.height(14.dp))

        when {
            activeLibrary == null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = strings.libraryPickerEmpty,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            state.items.isEmpty() && state.initialLoaded && !state.isSyncing -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = strings.libraryEmptyTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurfaceVariant,
                        )
                        if (state.filters.isActive) {
                            TvButton(
                                label = strings.tvPick("清除筛选", "Clear Filters", "フィルターをクリア"),
                                primary = true,
                                onClick = { controller.clearFilters() },
                            )
                        } else {
                            TvButton(
                                label = strings.retry,
                                icon = Icons.Rounded.Refresh,
                                primary = true,
                                onClick = { controller.refreshRemote(reset = true) },
                            )
                        }
                    }
                }
            }

            else -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = ((maxWidth - 16.dp) / 172.dp).toInt().coerceIn(3, 8)
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(columns),
                        state = gridState,
                        contentPadding = PaddingValues(top = 6.dp, bottom = 48.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .focusGroup()
                            .focusRestorer(),
                    ) {
                        itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
                            TvPosterCard(
                                serverUrl = state.serverUrl,
                                item = item,
                                cardWidth = 152.dp,
                                onClick = {
                                    onRememberFocusItemId(item.id)
                                    onOpenDetail(item)
                                },
                                modifier = Modifier
                                    .then(
                                        if (restoreFocusItemId == item.id) {
                                            Modifier.focusRequester(restoreRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (index % columns == 0) {
                                            Modifier.tvBridgeLeftToRail(activeRailRequester)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}
