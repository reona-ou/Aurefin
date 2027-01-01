package dev.aurefin.feature.home

import dev.aurefin.core.designsystem.aurefinStrings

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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompact = maxWidth < 680.dp
        val isShortViewport = maxHeight < 500.dp
        val hPad = if (isCompact) 16.dp else 28.dp
        val vPad = if (isShortViewport) 14.dp else 22.dp
        val sectionSpacing = if (isShortViewport) 18.dp else 28.dp
        val heroHeight = if (isShortViewport) {
            (maxHeight * 0.52f).coerceIn(176.dp, 224.dp)
        } else {
            292.dp
        }
        val posterCardWidth = if (isShortViewport || maxWidth < 400.dp) 128.dp else 164.dp
        val backdropCardWidth = (maxWidth - hPad * 2 - 16.dp).coerceIn(
            220.dp,
            if (isShortViewport) 248.dp else 300.dp,
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = hPad, vertical = vPad),
            verticalArrangement = Arrangement.spacedBy(sectionSpacing),
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(listState),
        ) {
        item(key = "header", contentType = "header") {
            val s = aurefinStrings()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = s.browse.homeWelcomeFormat.format(state.username),
                        style = if (isCompact) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineLarge
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = state.serverName + if (state.isSyncing) s.browse.homeSyncingSuffix else s.browse.homeCacheReadySuffix,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = s.browse.homeRefreshCd,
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
                    heroHeight = heroHeight,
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
                        text = aurefinStrings().navLibraries,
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
                        text = aurefinStrings().homeContinueWatching,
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
                                    modifier = Modifier.width(backdropCardWidth),
                                ) {
                                    AurefinBackdropImage(
                                        serverUrl = state.serverUrl,
                                        itemId = item.backdropItemId ?: item.id,
                                        imageTag = item.backdropImageTag,
                                        fallbackPrimaryItemId = item.id,
                                        fallbackPrimaryTag = item.primaryImageTag,
                                        targetWidth = backdropCardWidth,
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
                                    modifier = Modifier.width(backdropCardWidth),
                                ) {
                                    AurefinBackdropImage(
                                        serverUrl = state.serverUrl,
                                        itemId = item.backdropItemId ?: item.id,
                                        imageTag = item.backdropImageTag,
                                        fallbackPrimaryItemId = item.id,
                                        fallbackPrimaryTag = item.primaryImageTag,
                                        targetWidth = backdropCardWidth,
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
                    text = aurefinStrings().homeRecentlyAdded,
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
                                    modifier = Modifier.width(posterCardWidth),
                                ) {
                                    AurefinPosterImage(
                                        serverUrl = state.serverUrl,
                                        itemId = item.id,
                                        imageTag = item.primaryImageTag,
                                        targetWidth = posterCardWidth,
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
    heroHeight: androidx.compose.ui.unit.Dp = 292.dp,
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
    val heroShape = RoundedCornerShape(26.dp)
    val isDark = surfaceColor.luminance() < 0.5f
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .then(mouseHoverModifier)
            .expressivePointerHand()
            // In light themes, composite background + backdrop image + light scrim into an
            // offscreen buffer first, then clip once to the rounded corners so Skia anti-aliasing
            // never bleeds dark image pixels through the light scrim along the four corner arcs.
            .graphicsLayer {
                shape = heroShape
                clip = true
                compositingStrategy = if (isDark) {
                    CompositingStrategy.Auto
                } else {
                    CompositingStrategy.Offscreen
                }
            }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .then(
                if (items.size > 1) {
                    Modifier.pointerInput(items.size, safeIndex) {
                        var startX = 0f
                        var swipeDx = 0f
                        val edgeGuardPx = 24.dp.toPx()
                        val swipeThresholdPx = 48.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x
                                swipeDx = 0f
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                val w = size.width.toFloat()
                                if (startX in edgeGuardPx..(w - edgeGuardPx)) {
                                    swipeDx += dragAmount
                                }
                            },
                            onDragEnd = {
                                val w = size.width.toFloat()
                                if (startX !in edgeGuardPx..(w - edgeGuardPx)) return@detectHorizontalDragGestures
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
        val isShortHero = maxHeight < 236.dp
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
                transitionSpec = {
                    if (isShortHero) {
                        AurefinMotion.immersiveFadeTransition()
                    } else {
                        AurefinMotion.horizontalStepTransition(forward = movingForward)
                    }
                },
                label = "heroForegroundTransition",
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = if (isCompactHero) 20.dp else 28.dp,
                        end = if (isCompactHero) 20.dp else 28.dp,
                        bottom = when {
                            isShortHero -> 16.dp
                            isCompactHero -> 58.dp
                            else -> 36.dp
                        },
                    )
                    .fillMaxWidth(
                        when {
                            isShortHero && isCompactHero -> 0.70f
                            isCompactHero -> 0.92f
                            else -> 0.62f
                        },
                    ),
            ) { heroItem ->
                Column(verticalArrangement = Arrangement.Bottom) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        heroItem.productionYear?.let { AurefinMediaBadge(text = it.toString()) }
                        heroItem.officialRating?.let { AurefinMediaBadge(text = it) }
                        heroItem.communityRating?.let {
                            AurefinMediaBadge(text = "★ ${String.format("%.1f", it)}", emphasized = true)
                        }
                    }
                    Spacer(Modifier.height(if (isShortHero) 6.dp else 10.dp))
                    Text(
                        text = heroItem.name,
                        style = if (isShortHero) {
                            MaterialTheme.typography.headlineSmall
                        } else {
                            MaterialTheme.typography.displaySmall
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (isShortHero) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(if (isShortHero) 10.dp else 16.dp))
                    AurefinMorphingButton(
                        text = if (heroItem.progressFraction > 0.01f) aurefinStrings().detailResume else aurefinStrings().browse.homeViewDetails,
                        icon = Icons.Rounded.PlayArrow,
                        onClick = { onOpenItem(heroItem) },
                    )
                }
            }
        }

        if (items.size > 1) {
            val compactIndicators = maxWidth < 420.dp
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (compactIndicators) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = if (compactIndicators) 14.dp else 24.dp, vertical = 14.dp),
            ) {
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.ChevronLeft,
                    contentDescription = aurefinStrings().browse.homePrevItem,
                    onClick = {
                        movingForward = false
                        activeIndex = if (safeIndex == 0) items.lastIndex else safeIndex - 1
                    },
                    size = if (compactIndicators) 30.dp else 34.dp,
                    iconSize = 18.dp,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )

                items.forEachIndexed { index, _ ->
                    val active = index == safeIndex
                    val activeW = if (compactIndicators) 18.dp else 26.dp
                    val inactiveW = if (compactIndicators) 6.dp else 8.dp
                    val pillWidth = animateDpAsState(
                        targetValue = if (active) activeW else inactiveW,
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
                            .width(activeW)
                            .height(24.dp)
                            .drawBehind {
                                val w = pillWidth.value.toPx().coerceIn(inactiveW.toPx(), size.width)
                                val h = inactiveW.toPx()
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
                    contentDescription = aurefinStrings().browse.homeNextItem,
                    onClick = {
                        movingForward = true
                        activeIndex = (safeIndex + 1) % items.size
                    },
                    size = if (compactIndicators) 30.dp else 34.dp,
                    iconSize = 18.dp,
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
