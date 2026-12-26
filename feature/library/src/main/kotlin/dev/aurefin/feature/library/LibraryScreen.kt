package dev.aurefin.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.requestTouchKeyboardOnFocus
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.LibrarySortOrder
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinFloatingToolbar
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinToolbarDivider
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchPosterImages

@Composable
fun LibraryScreen(
    controller: LibraryController,
    searchFocusRequester: FocusRequester,
    onOpenItem: (CachedMediaItem) -> Unit,
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val gridState = rememberLazyGridState()

    val shouldLoadMore by remember(state.hasMore) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.hasMore && layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 24
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            controller.loadNextPage()
        }
    }

    // Pre-warm posters into Coil cache ahead of scrolling so cards paint immediately with no grey boxes
    val imageDensity = LocalDensity.current.density
    LaunchedEffect(state.serverUrl, state.items, imageDensity) {
        prefetchPosterImages(
            serverUrl = state.serverUrl,
            items = state.items.map { PosterImageRef(it.id, it.primaryImageTag) },
            targetWidthDp = 176f,
            density = imageDensity,
            maxCount = 300,
        )
    }

    // Enable grid placement spring during sort/filter/search OR column-count changes (rail expand/collapse),
    // while disabling it during scrolling so pinned cards never fly back into view.
    var allowPlacementAnim by remember { mutableStateOf(false) }
    var initializedPlacementKey by remember { mutableStateOf(false) }
    LaunchedEffect(gridState.isScrollInProgress) {
        if (gridState.isScrollInProgress) {
            allowPlacementAnim = false
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompact = maxWidth < 680.dp
        val hPad = if (isCompact) 16.dp else 28.dp
        val cardWidthDp = if (isCompact) 142f else 168f
        val availableGridWidthDp = (maxWidth.value - hPad.value * 2f - 30f).coerceAtLeast(cardWidthDp)
        val gridColumns = ((availableGridWidthDp + 16f) / (cardWidthDp + 16f)).toInt().coerceAtLeast(1)

        LaunchedEffect(state.sortOrder, state.unplayedOnly, state.searchQuery, gridColumns) {
            if (!initializedPlacementKey) {
                initializedPlacementKey = true
            } else {
                allowPlacementAnim = true
                delay(700L)
                allowPlacementAnim = false
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = hPad, vertical = 20.dp),
        ) {
            if (isCompact) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            Text(
                                text = state.library?.name ?: "媒体库",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "共 ${state.totalCount} 项" + if (state.isSyncing) " · 正在同步" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AurefinExpressiveIconButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "刷新媒体库",
                            onClick = { controller.refreshRemote(reset = true) },
                        )
                    }
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = controller::onSearchQueryChange,
                        placeholder = { Text("搜索标题 (Ctrl+K)") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { controller.onSearchQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清除搜索")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester)
                            .requestTouchKeyboardOnFocus(),
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Text(
                            text = state.library?.name ?: "媒体库",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "共 ${state.totalCount} 项" + if (state.isSyncing) " · 正在同步" else "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = controller::onSearchQueryChange,
                            placeholder = { Text("搜索标题 (Ctrl+K)") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { controller.onSearchQueryChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "清除搜索")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .widthIn(min = 240.dp, max = 340.dp)
                                .focusRequester(searchFocusRequester)
                                .requestTouchKeyboardOnFocus(),
                        )

                        AurefinExpressiveIconButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "刷新媒体库",
                            onClick = { controller.refreshRemote(reset = true) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            val toolbarScrollState = rememberScrollState()
            Box(
                modifier = if (isCompact) {
                    Modifier.fillMaxWidth().horizontalScroll(toolbarScrollState)
                } else {
                    Modifier
                },
            ) {
                AurefinFloatingToolbar {
                    AurefinExpressiveChip(
                        label = "按名称",
                        selected = state.sortOrder == LibrarySortOrder.NAME_ASC,
                        onClick = { controller.onSortOrderChange(LibrarySortOrder.NAME_ASC) },
                    )
                    AurefinExpressiveChip(
                        label = "按年份",
                        selected = state.sortOrder == LibrarySortOrder.YEAR_DESC,
                        onClick = { controller.onSortOrderChange(LibrarySortOrder.YEAR_DESC) },
                    )
                    AurefinExpressiveChip(
                        label = "按评分",
                        selected = state.sortOrder == LibrarySortOrder.RATING_DESC,
                        onClick = { controller.onSortOrderChange(LibrarySortOrder.RATING_DESC) },
                    )
                    AurefinToolbarDivider()
                    AurefinExpressiveChip(
                        label = "仅看未播",
                        selected = state.unplayedOnly,
                        onClick = controller::onToggleUnplayedOnly,
                    )
                }
            }

        state.errorMessage?.let { msg ->
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        if (state.items.isEmpty() && (state.isSyncing || !state.initialLoaded)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                AurefinMorphingLoadingIndicator(size = 44.dp)
            }
        } else if (state.items.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                Text(
                    text = if (state.searchQuery.isNotBlank()) "未找到匹配「${state.searchQuery}」的条目" else "该媒体库暂无条目",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.FixedSize(if (isCompact) 142.dp else 168.dp),
                    contentPadding = PaddingValues(start = 8.dp, top = 12.dp, end = 22.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp)
                        .smoothDesktopVerticalScroll(gridState),
                ) {
                    items(
                        items = state.items,
                        key = { it.id },
                        contentType = { it.itemType },
                    ) { item ->
                        val yearText = remember(item.productionYear) { item.productionYear?.toString() }
                        val ratingText = remember(item.communityRating) {
                            item.communityRating?.let { "%.1f".format(it) }
                        }
                        val onCardClick = remember(item, onOpenItem) { { onOpenItem(item) } }
                        val onCardHoverIntent = remember(item, onPrefetchItem) {
                            onPrefetchItem?.let { prefetch -> { prefetch(item) } }
                        }
                        AurefinPosterCard(
                            title = item.name,
                            subtitle = yearText,
                            progressFraction = item.progressFraction,
                            played = item.played,
                            badge = ratingText,
                            onClick = onCardClick,
                            onHoverIntent = onCardHoverIntent,
                            modifier = Modifier.animateItem(
                                fadeInSpec = AurefinMotion.slowedTween(200),
                                placementSpec = if (allowPlacementAnim) AurefinMotion.spatialPlacementSpring() else null,
                                fadeOutSpec = AurefinMotion.slowedTween(140),
                            ),
                        ) {
                            AurefinPosterImage(
                                serverUrl = state.serverUrl,
                                itemId = item.id,
                                imageTag = item.primaryImageTag,
                                targetWidth = 176.dp,
                                contentDescription = item.name,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }

                    if (state.isLoadingMore) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "loading_footer") {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                            ) {
                                AurefinMorphingLoadingIndicator(size = 32.dp)
                            }
                        }
                    }
                }

                AurefinVerticalScrollbar(
                    gridState = gridState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(vertical = 4.dp),
                )
            }
        }
        }
    }
}
