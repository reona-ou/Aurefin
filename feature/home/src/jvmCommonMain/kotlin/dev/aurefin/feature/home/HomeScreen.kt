package dev.aurefin.feature.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.input.pointer.pointerInput
import coil3.compose.LocalPlatformContext
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinBackdropCard
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinHorizontalShelf
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMorphingButton
import androidx.compose.ui.platform.LocalDensity
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.drawInsetRoundedBorder
import dev.aurefin.core.designsystem.drawRoundedFill
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinTonalSkeleton
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import dev.aurefin.core.designsystem.expressiveInteractiveScale
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinBackdropImage
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.BackdropImageRef
import dev.aurefin.core.image.LocalAurefinMemoryProfile
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchBackdropImages
import dev.aurefin.core.image.prefetchPosterImages
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    controller: HomeController,
    onOpenLibrary: (CachedLibraryView) -> Unit,
    onOpenItem: (CachedMediaItem) -> Unit,
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    val state by controller.state.collectAsState()
    val strings = aurefinStrings()
    val homeImageDensity = LocalDensity.current.density
    val platformContext = LocalPlatformContext.current
    val memoryProfile = LocalAurefinMemoryProfile.current
    LaunchedEffect(
        state.serverUrl,
        state.heroItems,
        state.continueWatching,
        state.nextUp,
        state.latestItems,
        homeImageDensity,
        memoryProfile,
    ) {
        prefetchPosterImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = state.latestItems.map { PosterImageRef(it.id, it.primaryImageTag) },
            targetWidthDp = 164f,
            density = homeImageDensity,
            maxCount = memoryProfile.homePosterPrefetchCount,
            memoryProfile = memoryProfile,
        )
        prefetchBackdropImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = state.continueWatching.map {
                BackdropImageRef(
                    itemId = it.backdropItemId ?: it.id,
                    imageTag = it.backdropImageTag,
                    fallbackPrimaryItemId = it.id,
                    fallbackPrimaryTag = it.primaryImageTag,
                )
            },
            targetWidthDp = 300f,
            density = homeImageDensity,
            maxCount = memoryProfile.homeBackdropPrefetchCount,
            memoryProfile = memoryProfile,
        )
        prefetchBackdropImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = state.nextUp.map {
                BackdropImageRef(
                    itemId = it.backdropItemId ?: it.id,
                    imageTag = it.backdropImageTag,
                    fallbackPrimaryItemId = it.id,
                    fallbackPrimaryTag = it.primaryImageTag,
                )
            },
            targetWidthDp = 300f,
            density = homeImageDensity,
            maxCount = memoryProfile.homeBackdropPrefetchCount,
            memoryProfile = memoryProfile,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(listState),
        ) {
        item(key = "header", contentType = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = "欢迎回来，${state.username}",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = state.serverName + if (state.isSyncing) " · 正在同步增量更新" else " · 本地缓存已就绪",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "刷新首页",
                    onClick = controller::refresh,
                )
            }
        }

        if (state.heroItems.isNotEmpty()) {
            item(key = "hero_carousel", contentType = "hero") {
                HomeHeroCarousel(
                    serverUrl = state.serverUrl,
                    items = state.heroItems,
                    isActive = isActive,
                    onOpenItem = onOpenItem,
                )
            }
        } else if (state.isSyncing) {
            item(key = "hero_skeleton", contentType = "skeleton") {
                AurefinTonalSkeleton(
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    cornerRadius = 24.dp,
                )
            }
        }

        if (state.libraries.isNotEmpty()) {
            item(key = "libraries_section", contentType = "libraries") {
                val librariesRowState = rememberLazyListState()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "媒体库",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AurefinHorizontalShelf(listState = librariesRowState) { shelfModifier ->
                        LazyRow(
                            state = librariesRowState,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        ) {
                            items(
                                items = state.libraries,
                                key = { it.id },
                                contentType = { "library_pill" },
                            ) { lib ->
                                LibraryShortcutCard(
                                    library = lib,
                                    onClick = { onOpenLibrary(lib) },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.continueWatching.isNotEmpty()) {
            item(key = "continue_watching", contentType = "continue_row") {
                val continueRowState = rememberLazyListState()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "继续观看",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AurefinHorizontalShelf(listState = continueRowState) { shelfModifier ->
                        LazyRow(
                            state = continueRowState,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        ) {
                            items(
                                items = state.continueWatching,
                                key = { it.id },
                                contentType = { "backdrop_card" },
                            ) { item ->
                                val subtitle = buildContinueSubtitle(item)
                                val onCardClick = remember(item, onOpenItem) { { onOpenItem(item) } }
                                val onCardHover = remember(item, onPrefetchItem) {
                                    onPrefetchItem?.let { prefetch -> { prefetch(item) } }
                                }
                                AurefinBackdropCard(
                                    title = item.seriesName ?: item.name,
                                    subtitle = subtitle,
                                    progressFraction = item.progressFraction,
                                    onClick = onCardClick,
                                    onHoverIntent = onCardHover,
                                    modifier = Modifier.width(300.dp),
                                ) {
                                    AurefinBackdropImage(
                                        serverUrl = state.serverUrl,
                                        itemId = item.backdropItemId ?: item.id,
                                        imageTag = item.backdropImageTag,
                                        fallbackPrimaryItemId = item.id,
                                        fallbackPrimaryTag = item.primaryImageTag,
                                        targetWidth = 300.dp,
                                        contentDescription = item.name,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.nextUp.isNotEmpty()) {
            item(key = "next_up_section", contentType = "next_up_row") {
                val nextUpRowState = rememberLazyListState()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.homeNextUp,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AurefinHorizontalShelf(listState = nextUpRowState) { shelfModifier ->
                        LazyRow(
                            state = nextUpRowState,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        ) {
                            items(
                                items = state.nextUp,
                                key = { it.id },
                                contentType = { "next_up_card" },
                            ) { item ->
                                val subtitle = buildContinueSubtitle(item)
                                val onCardClick = remember(item, onOpenItem) { { onOpenItem(item) } }
                                val onCardHover = remember(item, onPrefetchItem) {
                                    onPrefetchItem?.let { prefetch -> { prefetch(item) } }
                                }
                                AurefinBackdropCard(
                                    title = item.seriesName ?: item.name,
                                    subtitle = subtitle,
                                    progressFraction = item.progressFraction,
                                    onClick = onCardClick,
                                    onHoverIntent = onCardHover,
                                    modifier = Modifier.width(300.dp),
                                ) {
                                    AurefinBackdropImage(
                                        serverUrl = state.serverUrl,
                                        itemId = item.backdropItemId ?: item.id,
                                        imageTag = item.backdropImageTag,
                                        fallbackPrimaryItemId = item.id,
                                        fallbackPrimaryTag = item.primaryImageTag,
                                        targetWidth = 300.dp,
                                        contentDescription = item.name,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "latest_section", contentType = "latest_row") {
            val latestRowState = rememberLazyListState()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "最新入库",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (state.latestItems.isEmpty() && state.isSyncing) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(count = 7, key = { "latest_sk_$it" }) {
                            AurefinTonalSkeleton(
                                modifier = Modifier.width(164.dp).height(246.dp),
                                cornerRadius = 18.dp,
                            )
                        }
                    }
                } else {
                    AurefinHorizontalShelf(listState = latestRowState) { shelfModifier ->
                        LazyRow(
                            state = latestRowState,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                        ) {
                            items(
                                items = state.latestItems,
                                key = { it.id },
                                contentType = { it.itemType },
                            ) { item ->
                                val onCardClick = remember(item, onOpenItem) { { onOpenItem(item) } }
                                val onCardHover = remember(item, onPrefetchItem) {
                                    onPrefetchItem?.let { prefetch -> { prefetch(item) } }
                                }
                                val ratingBadge = remember(item.communityRating) {
                                    item.communityRating?.let { String.format(java.util.Locale.US, "%.1f", it) }
                                }
                                AurefinPosterCard(
                                    title = item.name,
                                    subtitle = item.productionYear?.toString(),
                                    progressFraction = item.progressFraction,
                                    played = item.played,
                                    badge = ratingBadge,
                                    onClick = onCardClick,
                                    onHoverIntent = onCardHover,
                                    modifier = Modifier.width(164.dp),
                                ) {
                                    AurefinPosterImage(
                                        serverUrl = state.serverUrl,
                                        itemId = item.id,
                                        imageTag = item.primaryImageTag,
                                        targetWidth = 164.dp,
                                        contentDescription = item.name,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        state.errorMessage?.let { msg ->
            item(key = "error_banner", contentType = "error") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
        }

        AurefinVerticalScrollbar(
            listState = listState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = 2.dp, top = 8.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun HomeHeroCarousel(
    serverUrl: String,
    items: ImmutableList<CachedMediaItem>,
    isActive: Boolean,
    onOpenItem: (CachedMediaItem) -> Unit,
) {
    var activeIndex by remember(items.size) { mutableIntStateOf(0) }
    var movingForward by remember { mutableStateOf(true) }
    val safeIndex = activeIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value

    LaunchedEffect(items.size, safeIndex, hovered, isActive) {
        if (isActive && items.size > 1 && !hovered) {
            delay(8000)
            movingForward = true
            activeIndex = (safeIndex + 1) % items.size
        }
    }

    val item = items[safeIndex]
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val heroScrimBrush = remember(surfaceColor) {
        Brush.horizontalGradient(
            0.0f to surfaceColor.copy(alpha = 0.94f),
            0.56f to surfaceColor.copy(alpha = 0.52f),
            1.0f to Color.Transparent,
        )
    }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(292.dp)
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (items.size > 1) {
                    Modifier.pointerInput(items.size, safeIndex) {
                        var swipeDx = 0f
                        val swipeThresholdPx = 48.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { swipeDx = 0f },
                            onHorizontalDrag = { _, dragAmount -> swipeDx += dragAmount },
                            onDragEnd = {
                                if (swipeDx < -swipeThresholdPx) {
                                    movingForward = true
                                    activeIndex = (safeIndex + 1) % items.size
                                } else if (swipeDx > swipeThresholdPx) {
                                    movingForward = false
                                    activeIndex = if (safeIndex == 0) items.lastIndex else safeIndex - 1
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onOpenItem(item) },
            ),
    ) {
        val isCompactHero = maxWidth < 680.dp
        Box(modifier = Modifier.fillMaxSize()) {
            AurefinBackdropImage(
                serverUrl = serverUrl,
                itemId = item.backdropItemId ?: item.id,
                imageTag = item.backdropImageTag,
                fallbackPrimaryItemId = item.id,
                fallbackPrimaryTag = item.primaryImageTag,
                targetWidth = 960.dp,
                contentDescription = item.name,
                crossfadeMillis = AurefinMotion.slowDurationMillis(240),
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(heroScrimBrush),
            )

            AnimatedContent(
                targetState = item,
                transitionSpec = { AurefinMotion.horizontalStepTransition(forward = movingForward) },
                label = "heroForegroundTransition",
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = if (isCompactHero) 20.dp else 28.dp,
                        end = if (isCompactHero) 20.dp else 28.dp,
                        bottom = if (isCompactHero) 58.dp else 36.dp,
                    )
                    .fillMaxWidth(if (isCompactHero) 0.92f else 0.62f),
            ) { heroItem ->
                Column(verticalArrangement = Arrangement.Bottom) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        heroItem.productionYear?.let { AurefinMediaBadge(text = it.toString()) }
                        heroItem.officialRating?.let { AurefinMediaBadge(text = it) }
                        heroItem.communityRating?.let {
                            AurefinMediaBadge(text = "★ ${String.format("%.1f", it)}", emphasized = true)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = heroItem.name,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(16.dp))
                    AurefinMorphingButton(
                        text = if (heroItem.progressFraction > 0.01f) "继续播放" else "查看详情",
                        icon = Icons.Rounded.PlayArrow,
                        onClick = { onOpenItem(heroItem) },
                    )
                }
            }
        }

        if (items.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
            ) {
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = "上一条",
                    onClick = {
                        movingForward = false
                        activeIndex = if (safeIndex == 0) items.lastIndex else safeIndex - 1
                    },
                    size = 34.dp,
                    iconSize = 20.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )

                items.forEachIndexed { index, _ ->
                    val active = index == safeIndex
                    val pillWidth = animateDpAsState(
                        targetValue = if (active) 26.dp else 8.dp,
                        animationSpec = AurefinMotion.fastSpatialSpring(),
                        label = "heroIndicatorWidth",
                    )
                    val pillColor = animateColorAsState(
                        targetValue = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        },
                        animationSpec = AurefinMotion.fastEffectsSpring(),
                        label = "heroIndicatorColor",
                    )
                    Box(
                        modifier = Modifier
                            .expressivePointerHand()
                            .width(26.dp)
                            .height(24.dp)
                            .drawBehind {
                                val w = pillWidth.value.toPx().coerceIn(8.dp.toPx(), size.width)
                                val h = 8.dp.toPx()
                                drawRoundRect(
                                    color = pillColor.value,
                                    topLeft = Offset((size.width - w) * 0.5f, (size.height - h) * 0.5f),
                                    size = Size(w, h),
                                    cornerRadius = CornerRadius(h / 2f, h / 2f),
                                )
                            }
                            .clickable {
                                movingForward = index >= safeIndex
                                activeIndex = index
                            },
                    )
                }

                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.ChevronRight,
                    contentDescription = "下一条",
                    onClick = {
                        movingForward = true
                        activeIndex = (safeIndex + 1) % items.size
                    },
                    size = 34.dp,
                    iconSize = 20.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
internal fun LibraryShortcutCard(
    library: CachedLibraryView,
    onClick: () -> Unit,
) {
    val icon = when (library.collectionType.lowercase()) {
        "movies" -> Icons.Rounded.Movie
        "tvshows" -> Icons.Rounded.Tv
        else -> Icons.Rounded.VideoLibrary
    }
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val corner = animateDpAsState(
        targetValue = if (pressed) 12.dp else 18.dp,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "libCardCorner",
    )
    val containerColor = animateColorAsState(
        targetValue = when {
            pressed -> MaterialTheme.colorScheme.secondaryContainer
            hovered -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.86f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "libCardColor",
    )
    val focusColor = MaterialTheme.colorScheme.primary
    val focusStrokePx = with(LocalDensity.current) { 1.8.dp.toPx() }
    // Plain Box (no fixed-shape Surface clip): dynamic spring corners and the full focus ring
    // are drawn strictly inside bounds and can never be squared off or cut at the edges.
    Box(
        modifier = Modifier
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(
                hovered = hovered,
                pressed = pressed,
                focused = focused,
                hoverScale = 1.03f,
                pressScale = 0.958f,
            )
            .drawBehind {
                val r = corner.value.toPx().coerceIn(0f, size.minDimension / 2f)
                drawRoundedFill(color = containerColor.value, cornerRadiusPx = r)
                if (focused) {
                    drawInsetRoundedBorder(
                        color = focusColor,
                        widthPx = focusStrokePx,
                        cornerRadiusPx = r,
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = library.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

private fun buildContinueSubtitle(item: CachedMediaItem): String? {
    val s = item.seasonNumber
    val e = item.episodeNumber
    return when {
        s != null && e != null -> "S${s.toString().padStart(2, '0')}E${e.toString().padStart(2, '0')} · ${item.name}"
        item.productionYear != null -> item.productionYear.toString()
        else -> null
    }
}
