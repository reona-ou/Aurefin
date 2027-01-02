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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinStrings
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.feature.favorites.FavoritesController
import dev.aurefin.feature.favorites.FavoritesTab

private const val TV_FAVORITES_COLUMNS = 5

@Composable
fun TvFavoritesScreen(
    controller: FavoritesController,
    gridState: LazyGridState,
    activeRailRequester: FocusRequester,
    restoreFocusItemId: String?,
    onClearRestoreFocusItemId: () -> Unit,
    onRememberFocusItemId: (String) -> Unit,
    onOpenDetail: (CachedMediaItem) -> Unit,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val tabState = state.tab(state.selectedTab)
    val restoreRequester = remember { FocusRequester() }
    val firstGridItemRequester = remember { FocusRequester() }
    val activeTabRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        controller.start()
    }

    LaunchedEffect(restoreFocusItemId, tabState.items.size) {
        if (restoreFocusItemId != null) {
            val targetIdx = tabState.items.indexOfFirst { it.id == restoreFocusItemId }
            if (targetIdx >= 0) {
                if (gridState.layoutInfo.visibleItemsInfo.none { it.index == targetIdx }) {
                    gridState.scrollToItem(targetIdx)
                }
                for (attempt in 0..3) {
                    withFrameNanos {}
                    if (runCatching { restoreRequester.requestFocus() }.isSuccess) break
                }
                onClearRestoreFocusItemId()
            }
        }
    }

    LaunchedEffect(state.selectedTab, tabState.hasLoaded, tabState.items.size) {
        if (restoreFocusItemId == null && tabState.hasLoaded && !tabState.isLoading && tabState.items.isNotEmpty()) {
            withFrameNanos {}
            runCatching { activeTabRequester.requestFocus() }
        }
    }

    val shouldLoadMore by remember(gridState) {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - (TV_FAVORITES_COLUMNS * 2)
        }
    }
    LaunchedEffect(shouldLoadMore, tabState.hasMore) {
        if (shouldLoadMore && tabState.hasMore) {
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
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = strings.favoritesTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
            if (tabState.totalCount > 0) {
                Text(
                    text = strings.tvPick("${tabState.totalCount} 项", "${tabState.totalCount} items", "${tabState.totalCount} 件"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
            if (tabState.isLoading || tabState.isLoadingMore) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
        ) {
            itemsIndexed(FavoritesTab.entries, key = { _, tab -> tab.name }) { index, tab ->
                TvChip(
                    label = tab.tvLabel(strings),
                    selected = tab == state.selectedTab,
                    onClick = { controller.selectTab(tab) },
                    modifier = Modifier
                        .then(if (tab == state.selectedTab) Modifier.focusRequester(activeTabRequester) else Modifier)
                        .then(
                            if (tabState.items.isNotEmpty()) {
                                Modifier.focusProperties { down = firstGridItemRequester }
                            } else {
                                Modifier
                            },
                        )
                        .then(
                            if (index == 0) {
                                Modifier.tvBridgeLeftToRail(activeRailRequester)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            item(key = "fav_refresh") {
                TvChip(
                    label = strings.refresh,
                    selected = false,
                    onClick = { controller.refresh() },
                )
            }
        }

        tabState.errorMessage?.let { err ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = err,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
            )
        }

        Spacer(Modifier.height(14.dp))

        when {
            tabState.items.isEmpty() && tabState.hasLoaded && !tabState.isLoading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = when (state.selectedTab) {
                                FavoritesTab.MOVIES -> strings.favoritesEmptyMovies
                                FavoritesTab.SERIES -> strings.favoritesEmptySeries
                                FavoritesTab.EPISODES -> strings.favoritesEmptyEpisodes
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurfaceVariant,
                        )
                        TvButton(
                            label = strings.retry,
                            icon = Icons.Rounded.Refresh,
                            primary = true,
                            onClick = { controller.refresh() },
                            modifier = Modifier.tvBridgeLeftToRail(activeRailRequester),
                        )
                    }
                }
            }

            else -> {
                val isEpisodeTab = state.selectedTab == FavoritesTab.EPISODES
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val columns = if (isEpisodeTab) {
                        ((maxWidth - 16.dp) / 274.dp).toInt().coerceIn(2, 5)
                    } else {
                        ((maxWidth - 16.dp) / 172.dp).toInt().coerceIn(3, 8)
                    }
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
                        itemsIndexed(tabState.items, key = { _, item -> item.id }) { index, item ->
                            val cardModifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(firstGridItemRequester) else Modifier)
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
                                )
                            if (isEpisodeTab) {
                                TvLandscapeCard(
                                    serverUrl = state.serverUrl,
                                    item = item,
                                    cardWidth = 256.dp,
                                    onClick = {
                                        onRememberFocusItemId(item.id)
                                        onOpenDetail(item)
                                    },
                                    modifier = cardModifier,
                                )
                            } else {
                                TvPosterCard(
                                    serverUrl = state.serverUrl,
                                    item = item,
                                    cardWidth = 152.dp,
                                    onClick = {
                                        onRememberFocusItemId(item.id)
                                        onOpenDetail(item)
                                    },
                                    modifier = cardModifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FavoritesTab.tvLabel(strings: AurefinStrings): String = when (this) {
    FavoritesTab.MOVIES -> strings.favoritesTabMovies
    FavoritesTab.SERIES -> strings.favoritesTabSeries
    FavoritesTab.EPISODES -> strings.favoritesTabEpisodes
}
