package dev.aurefin.feature.library

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import coil3.compose.LocalPlatformContext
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.LibrarySortOrder
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinFloatingToolbar
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinToolbarDivider
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import dev.aurefin.core.designsystem.computeGridBottomReflowBuffer
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.LocalAurefinMemoryProfile
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchPosterImages

@Composable
fun LibraryScreen(
    controller: LibraryController,
    searchFocusRequester: FocusRequester,
    onOpenItem: (CachedMediaItem) -> Unit,
    onShuffle: ((CachedLibraryView) -> Unit)? = null,
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val gridState = rememberLazyGridState()
    var filterDialogOpen by remember { mutableStateOf(false) }

    val shouldLoadMore by remember(state.hasMore) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.hasMore && layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 24
        }
    }

    LaunchedEffect(shouldLoadMore, state.items.size, state.isLoadingMore) {
        if (shouldLoadMore && !state.isLoadingMore && state.hasMore) {
            controller.loadNextPage()
        }
    }

    // Pre-warm the first rows of posters into Coil cache ahead of scrolling. Bounded to 60 items
    // (~45MB decoded at 2x) so the 96MB memory cache is not thrashed by a full-library prefetch.
    val imageDensity = LocalDensity.current.density
    val platformContext = LocalPlatformContext.current
    val memoryProfile = LocalAurefinMemoryProfile.current
    LaunchedEffect(state.serverUrl, state.items, imageDensity, memoryProfile) {
        prefetchPosterImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = state.items.map { PosterImageRef(it.id, it.primaryImageTag) },
            targetWidthDp = 176f,
            density = imageDensity,
            maxCount = memoryProfile.libraryPosterPrefetchCount,
            memoryProfile = memoryProfile,
        )
    }

    // Keep placementSpec non-null across layout reflows (sort/filter/search and rail width changes),
    // disabling it only during active scrolling so pinned cards never fly back into view.
    // Toggling placementSpec null -> spring in the same layout pass as a column reflow makes LazyGrid
    // skip placement animation and snap cards straight to their new positions.
    val motionRevision = AurefinMotionRuntime.revision
    val isTouch = LocalInputMode.current.isTouchLike
    val reduceMotion = AurefinMotionRuntime.reduceMotion
    val placementSpec = remember(motionRevision, reduceMotion) {
        if (reduceMotion) null else AurefinMotion.spatialPlacementSpring()
    }
    val fadeInSpec = remember(motionRevision) { AurefinMotion.slowedTween<Float>(200) }
    val fadeOutSpec = remember(motionRevision) { AurefinMotion.slowedTween<Float>(140) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompact = maxWidth < 680.dp
        val hPad = if (isCompact) 16.dp else 28.dp
        val containerWidth = maxWidth
        val containerHeight = maxHeight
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
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = state.library?.name ?: aurefinStrings().navLibraries,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = aurefinStrings().browse.libraryTotalFormat.format(state.totalCount) + if (state.isSyncing) aurefinStrings().browse.librarySyncingSuffix else "",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AurefinExpressiveIconButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = aurefinStrings().browse.libraryRefreshCd,
                            onClick = { controller.refreshRemote(reset = true) },
                        )
                    }
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = controller::onSearchQueryChange,
                        placeholder = { Text(if (isTouch) aurefinStrings().browse.librarySearchTitle else aurefinStrings().browse.librarySearchTitleShortcut) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { controller.onSearchQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = aurefinStrings().searchClear)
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
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = state.library?.name ?: aurefinStrings().navLibraries,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = aurefinStrings().browse.libraryTotalFormat.format(state.totalCount) + if (state.isSyncing) aurefinStrings().browse.librarySyncingSuffix else "",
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
                            placeholder = { Text(if (isTouch) aurefinStrings().browse.librarySearchTitle else aurefinStrings().browse.librarySearchTitleShortcut) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { controller.onSearchQueryChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = aurefinStrings().searchClear)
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
                            contentDescription = aurefinStrings().browse.libraryRefreshCd,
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
                    var sortMenuOpen by remember { mutableStateOf(false) }
                    Box {
                        AurefinExpressiveChip(
                            label = aurefinStrings().browse.librarySortPrefixFormat.format(librarySortLabel(state.sortOrder)),
                            selected = false,
                            icon = Icons.AutoMirrored.Rounded.Sort,
                            onClick = { sortMenuOpen = true },
                        )
                        DropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                        ) {
                            LibrarySortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(librarySortLabel(order), style = MaterialTheme.typography.bodyMedium) },
                                    trailingIcon = if (state.sortOrder == order) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        sortMenuOpen = false
                                        controller.onSortOrderChange(order)
                                    },
                                )
                            }
                        }
                    }
                    AurefinExpressiveChip(
                        label = if (state.filters.isActive) aurefinStrings().browse.libraryFilterCountFormat.format(state.filters.activeCount) else aurefinStrings().browse.libraryFilter,
                        selected = state.filters.isActive,
                        icon = Icons.Rounded.FilterList,
                        onClick = { filterDialogOpen = true },
                    )
                    AurefinExpressiveChip(
                        label = aurefinStrings().browse.libraryUnplayedOnly,
                        selected = state.filters.unplayedOnly,
                        onClick = controller::onToggleUnplayedOnly,
                    )
                    AurefinExpressiveChip(
                        label = aurefinStrings().browse.libraryFavoritesOnly,
                        selected = state.filters.favoritesOnly,
                        onClick = controller::onToggleFavoritesOnly,
                    )
                    if (state.filters.isActive) {
                        AurefinExpressiveChip(
                            label = aurefinStrings().browse.libraryClearFilters,
                            selected = false,
                            onClick = controller::clearFilters,
                        )
                    }
                    if (onShuffle != null) {
                        AurefinToolbarDivider()
                        AurefinExpressiveChip(
                            label = aurefinStrings().browse.libraryShuffle,
                            selected = false,
                            icon = Icons.Rounded.Shuffle,
                            onClick = { state.library?.let(onShuffle) },
                        )
                    }
                }
            }

            if (filterDialogOpen) {
                LibraryFilterDialog(
                    filters = state.filters,
                    available = state.availableFilters,
                    isLoading = state.isLoadingFilters,
                    onToggleUnplayed = controller::onToggleUnplayedOnly,
                    onToggleFavorites = controller::onToggleFavoritesOnly,
                    onToggleGenre = controller::onToggleGenre,
                    onToggleYear = controller::onToggleYear,
                    onToggleTag = controller::onToggleTag,
                    onToggleOfficialRating = controller::onToggleOfficialRating,
                    onClear = controller::clearFilters,
                    onDismiss = { filterDialogOpen = false },
                )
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
                    text = when {
                        state.filters.isActive -> aurefinStrings().browse.libraryEmptyFiltered
                        state.searchQuery.isNotBlank() -> aurefinStrings().browse.libraryEmptySearchFormat.format(state.searchQuery)
                        else -> aurefinStrings().browse.libraryEmptyDefault
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val cellWidth = if (isCompact) 142.dp else 168.dp
            val bottomReflowBuffer = computeGridBottomReflowBuffer(
                viewportWidth = (containerWidth - hPad * 2).coerceAtLeast(cellWidth),
                viewportHeight = (containerHeight - 160.dp).coerceAtLeast(310.dp),
                cellWidth = cellWidth,
                rowPitch = if (isCompact) 310.dp else 360.dp,
                maxExtraRows = if (memoryProfile == AurefinMemoryProfile.LOW) 1 else 2,
            )
            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.FixedSize(cellWidth),
                    contentPadding = PaddingValues(
                        start = 8.dp,
                        top = 12.dp,
                        end = 22.dp,
                        bottom = 40.dp + bottomReflowBuffer,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .hoverBleed(
                            verticalBleed = 12.dp,
                            horizontalBleed = 8.dp,
                            bottomReflowBuffer = bottomReflowBuffer,
                        )
                        .smoothDesktopVerticalScroll(gridState),
                ) {
                    items(
                        items = state.items,
                        key = { it.id },
                        contentType = { it.itemType },
                    ) { item ->
                        val yearText = remember(item.productionYear) { item.productionYear?.toString() }
                        val ratingText = remember(item.communityRating) {
                            item.communityRating?.let { String.format(java.util.Locale.US, "%.1f", it) }
                        }
                        val onCardClick = remember(item, onOpenItem) { { onOpenItem(item) } }
                        val onCardHoverIntent = remember(item, onPrefetchItem) {
                            if (isTouch) null else onPrefetchItem?.let { prefetch -> { prefetch(item) } }
                        }
                        val cardModifier = Modifier.animateItem(
                            fadeInSpec = fadeInSpec,
                            placementSpec = placementSpec,
                            fadeOutSpec = fadeOutSpec,
                        )
                        AurefinPosterCard(
                            title = item.name,
                            subtitle = yearText,
                            progressFraction = item.progressFraction,
                            played = item.played,
                            badge = ratingText,
                            onClick = onCardClick,
                            onHoverIntent = onCardHoverIntent,
                            modifier = cardModifier,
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
                    extraBottomViewport = bottomReflowBuffer,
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
