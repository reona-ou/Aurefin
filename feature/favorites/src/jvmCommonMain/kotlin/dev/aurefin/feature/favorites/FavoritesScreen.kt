package dev.aurefin.feature.favorites

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinFloatingToolbar
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.computeGridBottomReflowBuffer
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.LocalAurefinMemoryProfile
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchPosterImages

/**
 * Favorites aggregation page: Movies / Series / Episodes tabs over server-side favorites
 * (`/Items?isFavorite=true`). Layout mirrors LibraryScreen (floating pill toolbar + adaptive
 * poster grid + vertical scrollbar), with lazy pagination near the grid end.
 */
@Composable
fun FavoritesScreen(
    controller: FavoritesController,
    onOpenItem: (CachedMediaItem) -> Unit,
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val strings = aurefinStrings()
    val state by controller.state.collectAsState()
    val activeTab = state.selectedTab
    val tabState = state.tab(activeTab)
    val gridState = rememberLazyGridState()

    val shouldLoadMore by remember(activeTab, tabState.hasMore) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            tabState.hasMore && layout.totalItemsCount > 0 && lastVisible >= layout.totalItemsCount - 16
        }
    }
    LaunchedEffect(shouldLoadMore, activeTab, tabState.items.size, tabState.isLoadingMore) {
        if (shouldLoadMore && !tabState.isLoadingMore && !tabState.isLoading && tabState.hasMore) {
            controller.loadNextPage()
        }
    }

    val imageDensity = LocalDensity.current.density
    val platformContext = LocalPlatformContext.current
    LaunchedEffect(state.serverUrl, activeTab, tabState.items, imageDensity) {
        prefetchPosterImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = tabState.items.map { PosterImageRef(it.id, it.primaryImageTag) },
            targetWidthDp = 176f,
            density = imageDensity,
            maxCount = 36,
        )
    }

    val motionRevision = AurefinMotionRuntime.revision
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                ) {
                    Text(
                        text = strings.favoritesTitle,
                        style = if (isCompact) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineLarge
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = strings.favoritesSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = strings.favoritesRefresh,
                    onClick = { controller.refresh() },
                )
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
                    FavoritesTab.entries.forEach { tab ->
                        AurefinExpressiveChip(
                            label = when (tab) {
                                FavoritesTab.MOVIES -> strings.favoritesTabMovies
                                FavoritesTab.SERIES -> strings.favoritesTabSeries
                                FavoritesTab.EPISODES -> strings.favoritesTabEpisodes
                            },
                            selected = activeTab == tab,
                            onClick = { controller.selectTab(tab) },
                        )
                    }
                }
            }

            if (tabState.errorMessage != null && tabState.items.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        text = tabState.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            when {
                tabState.items.isEmpty() && tabState.errorMessage != null -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = tabState.errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                            FilledTonalButton(onClick = { controller.refresh(activeTab) }) {
                                Text(strings.retry)
                            }
                        }
                    }
                }

                tabState.items.isEmpty() && (tabState.isLoading || !tabState.hasLoaded) -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        AurefinMorphingLoadingIndicator(size = 44.dp)
                    }
                }

                tabState.items.isEmpty() -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text(
                            text = when (activeTab) {
                                FavoritesTab.MOVIES -> strings.favoritesEmptyMovies
                                FavoritesTab.SERIES -> strings.favoritesEmptySeries
                                FavoritesTab.EPISODES -> strings.favoritesEmptyEpisodes
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                else -> {
                    val memoryProfile = LocalAurefinMemoryProfile.current
                    val cellWidth = if (isCompact) 142.dp else 168.dp
                    val bottomReflowBuffer = computeGridBottomReflowBuffer(
                        viewportWidth = (containerWidth - hPad * 2).coerceAtLeast(cellWidth),
                        viewportHeight = (containerHeight - 150.dp).coerceAtLeast(310.dp),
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
                                items = tabState.items,
                                key = { it.id },
                                contentType = { it.itemType },
                            ) { item ->
                                val card = remember(item, activeTab) { favoriteCardText(item, activeTab) }
                                val onCardClick = remember(item, onOpenItem) { { onOpenItem(item) } }
                                val onCardHoverIntent = remember(item, onPrefetchItem) {
                                    onPrefetchItem?.let { prefetch -> { prefetch(item) } }
                                }
                                AurefinPosterCard(
                                    title = card.first,
                                    subtitle = card.second,
                                    progressFraction = item.progressFraction,
                                    played = item.played,
                                    onClick = onCardClick,
                                    onHoverIntent = onCardHoverIntent,
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = fadeInSpec,
                                        placementSpec = placementSpec,
                                        fadeOutSpec = fadeOutSpec,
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

                            if (tabState.isLoadingMore) {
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
}

/** Title/subtitle pair for a favorites grid card; episodes show series + `SxxEyy · episode`. */
internal fun favoriteCardText(item: CachedMediaItem, tab: FavoritesTab): Pair<String, String?> {
    if (tab != FavoritesTab.EPISODES) {
        return item.name to item.productionYear?.toString()
    }
    val season = item.seasonNumber
    val episode = item.episodeNumber
    val code = if (season != null && episode != null) {
        "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
    } else {
        null
    }
    val seriesName = item.seriesName?.takeIf { it.isNotBlank() }
    return when {
        seriesName != null && code != null -> seriesName to "$code · ${item.name}"
        seriesName != null -> seriesName to item.name
        code != null -> item.name to code
        else -> item.name to null
    }
}
