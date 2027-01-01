package dev.aurefin.feature.detail

import dev.aurefin.core.designsystem.AurefinStringsRuntime
import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import coil3.compose.LocalPlatformContext
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinFloatingToolbar
import dev.aurefin.core.designsystem.AurefinHorizontalShelf
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.AurefinAnimatedSurface
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMorphingButton
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import androidx.compose.ui.platform.LocalDensity
import dev.aurefin.core.designsystem.drawInsetRoundedBorder
import dev.aurefin.core.designsystem.expressiveInteractiveScale
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinBackdropImage
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchPosterImages
import dev.aurefin.core.jellyfin.JellyfinEpisodeSummary
import dev.aurefin.core.jellyfin.JellyfinMediaSourceOption
import dev.aurefin.core.jellyfin.JellyfinMetadataPatch
import dev.aurefin.core.jellyfin.JellyfinMetadataRefreshMode
import dev.aurefin.core.jellyfin.JellyfinPersonSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch

/**
 * Detail Screen (follows global dark/light theme):
 * - Uses 1280px WebP Backdrop + gradient scrim interpolated in the draw phase (zero real-time blur)
 * - Supports multi-version / audio / subtitle pre-selection, series seasons/episodes, cast, and similar items
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    controller: DetailController,
    onBack: () -> Unit,
    onPlay: (PlaybackLaunchRequest) -> Unit,
    onOpenSimilar: (CachedMediaItem) -> Unit,
    onOpenPerson: (JellyfinPersonSummary) -> Unit = {},
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    isAdministrator: Boolean = false,
    onRefreshMetadata: (suspend (itemId: String, mode: JellyfinMetadataRefreshMode) -> Result<Unit>)? = null,
    onUpdateMetadata: (suspend (itemId: String, patch: JellyfinMetadataPatch) -> Result<Unit>)? = null,
    onDeleteItem: (suspend (itemId: String) -> Result<Unit>)? = null,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val playlistState by controller.playlistActions.state.collectAsState()
    val actionScope = rememberCoroutineScope()
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showAdminMenu by remember { mutableStateOf(false) }
    var showRefreshDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var adminBusy by remember { mutableStateOf(false) }
    var adminError by remember { mutableStateOf<String?>(null) }

    run {
        val listState = rememberLazyListState()
        // Animated surface color interpolates HCT seed switches smoothly; read in draw phase only (0 recomposition)
        val surfaceColor = animateColorAsState(
            targetValue = MaterialTheme.colorScheme.surface,
            animationSpec = AurefinMotion.effectsSpring(),
            label = "detailSurfaceColor",
        )
        val detail = state.detail
        val detailBodyAlpha = remember(state.seedItem.id) { Animatable(if (detail != null) 1f else 0f) }
        // Pre-warm visible shelf/episode/avatar images once lists arrive. Counts stay well inside
        // the 96MB Coil memory cache budget so prefetched posters are not evicted before use.
        val posterDensity = LocalDensity.current.density
        val platformContext = LocalPlatformContext.current
        LaunchedEffect(state.serverUrl, state.episodes, state.similarItems, state.detail?.people, posterDensity) {
            prefetchPosterImages(
                context = platformContext,
                serverUrl = state.serverUrl,
                items = state.episodes.map { PosterImageRef(it.id, it.primaryImageTag) },
                targetWidthDp = 196f,
                density = posterDensity,
                maxCount = 18,
            )
            prefetchPosterImages(
                context = platformContext,
                serverUrl = state.serverUrl,
                items = state.similarItems.map { PosterImageRef(it.id, it.primaryImageTag) },
                targetWidthDp = 156f,
                density = posterDensity,
                maxCount = 8,
            )
            prefetchPosterImages(
                context = platformContext,
                serverUrl = state.serverUrl,
                items = (state.detail?.people ?: emptyList()).map { PosterImageRef(it.id, it.primaryImageTag) },
                targetWidthDp = 72f,
                density = posterDensity,
                maxCount = 12,
            )
        }
        LaunchedEffect(detail != null) {
            if (detail != null && detailBodyAlpha.value < 0.99f) {
                detailBodyAlpha.animateTo(1f, AurefinMotion.slowedTween(180))
            }
        }
        val item = state.seedItem
        val backdropId = detail?.backdropItemId ?: item.backdropItemId ?: item.id
        val backdropTag = detail?.backdropImageTag ?: item.backdropImageTag
        val posterId = detail?.id ?: item.id
        val posterTag = detail?.primaryImageTag ?: item.primaryImageTag

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .drawBehind { drawRect(color = surfaceColor.value) },
        ) {
            val isCompactDetail = maxWidth < 720.dp
            val isShortDetail = maxHeight < 480.dp
            val detailHPad = if (isCompactDetail) 16.dp else 32.dp
            val backdropHeight = if (isShortDetail) 220.dp else 380.dp
            val heroVPad = if (isShortDetail) 12.dp else 24.dp
            val heroTopSpacer = when {
                isShortDetail -> 14.dp
                isCompactDetail -> 56.dp
                else -> 104.dp
            }
            val posterWidth = when {
                isShortDetail -> 104.dp
                isCompactDetail -> 124.dp
                else -> 204.dp
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 44.dp),
                verticalArrangement = Arrangement.spacedBy(if (isShortDetail) 18.dp else 26.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .smoothDesktopVerticalScroll(listState),
            ) {
            item(key = "hero_stage", contentType = "hero_stage") {
                Box(modifier = Modifier.fillMaxWidth()) {
                    // Low-res 1280px WebP Backdrop + static gradient transition to solid surface (zero blur)
                    Box(modifier = Modifier.fillMaxWidth().height(backdropHeight)) {
                        AurefinBackdropImage(
                            serverUrl = state.serverUrl,
                            itemId = backdropId,
                            imageTag = backdropTag,
                            fallbackPrimaryItemId = posterId,
                            fallbackPrimaryTag = posterTag,
                            targetWidth = 1280.dp,
                            contentDescription = detail?.name ?: item.name,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawBehind {
                                    val c = surfaceColor.value
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0.0f to c.copy(alpha = 0.22f),
                                            0.55f to c.copy(alpha = 0.68f),
                                            1.0f to c,
                                        ),
                                    )
                                },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawBehind {
                                    val c = surfaceColor.value
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            0.0f to c.copy(alpha = 0.72f),
                                            0.52f to Color.Transparent,
                                            1.0f to Color.Transparent,
                                        ),
                                    )
                                },
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = detailHPad, vertical = heroVPad),
                    ) {
                        // Top Floating Pill Action Bar
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            AurefinFloatingToolbar {
                                AurefinExpressiveIconButton(
                                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = aurefinStrings().back,
                                    onClick = onBack,
                                    size = 36.dp,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )
                                AurefinExpressiveIconButton(
                                    icon = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = aurefinStrings().detail.favorite,
                                    onClick = controller::toggleFavorite,
                                    enabled = !state.isUpdatingUserData,
                                    selected = state.isFavorite,
                                    size = 36.dp,
                                    contentColor = if (state.isFavorite) {
                                        MaterialTheme.colorScheme.tertiary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                AurefinExpressiveIconButton(
                                    icon = if (state.played) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = aurefinStrings().detail.markPlayed,
                                    onClick = controller::togglePlayed,
                                    enabled = !state.isUpdatingUserData,
                                    selected = state.played,
                                    size = 36.dp,
                                    contentColor = if (state.played) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                AurefinExpressiveIconButton(
                                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = aurefinStrings().detail.addToPlaylist,
                                    onClick = {
                                        controller.playlistActions.refresh()
                                        showPlaylistDialog = true
                                    },
                                    size = 36.dp,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (isAdministrator) {
                                    Box {
                                        AurefinExpressiveIconButton(
                                            icon = Icons.Rounded.AdminPanelSettings,
                                            contentDescription = aurefinStrings().detail.manage,
                                            onClick = { showAdminMenu = true },
                                            size = 36.dp,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        DropdownMenu(
                                            expanded = showAdminMenu,
                                            onDismissRequest = { showAdminMenu = false },
                                        ) {
                                            if (onRefreshMetadata != null) {
                                                DropdownMenuItem(
                                                    text = { Text(text = aurefinStrings().detail.refreshMetadata) },
                                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                                    onClick = {
                                                        showAdminMenu = false
                                                        adminError = null
                                                        showRefreshDialog = true
                                                    },
                                                )
                                            }
                                            if (onUpdateMetadata != null) {
                                                DropdownMenuItem(
                                                    text = { Text(text = aurefinStrings().detail.editMetadata) },
                                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                                    onClick = {
                                                        showAdminMenu = false
                                                        adminError = null
                                                        showEditDialog = true
                                                    },
                                                )
                                            }
                                            if (onDeleteItem != null) {
                                                DropdownMenuItem(
                                                    text = { Text(text = aurefinStrings().detail.deleteItem, color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.DeleteOutline,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                        )
                                                    },
                                                    onClick = {
                                                        showAdminMenu = false
                                                        adminError = null
                                                        showDeleteDialog = true
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(heroTopSpacer))

                        // Main Poster + Metadata + Actions Row (compact poster on narrow/short screens)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (isCompactDetail || isShortDetail) 16.dp else 28.dp),
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(posterWidth)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(if (isCompactDetail || isShortDetail) 14.dp else 22.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(
                                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        RoundedCornerShape(if (isCompactDetail || isShortDetail) 14.dp else 22.dp),
                                    ),
                            ) {
                                AurefinPosterImage(
                                    serverUrl = state.serverUrl,
                                    itemId = detail?.id ?: item.id,
                                    imageTag = posterTag,
                                    targetWidth = 204.dp,
                                    contentDescription = detail?.name ?: item.name,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val year = detail?.productionYear ?: item.productionYear
                                    val rating = detail?.communityRating ?: item.communityRating
                                    val official = detail?.officialRating ?: item.officialRating
                                    val runtime = formatRuntimeMinutes(detail?.runtimeTicks ?: item.runtimeTicks)
                                    val activeSrc = state.activeSource

                                    year?.let { AurefinMediaBadge(text = it.toString()) }
                                    runtime?.let { AurefinMediaBadge(text = it) }
                                    official?.let { AurefinMediaBadge(text = it) }
                                    rating?.let { AurefinMediaBadge(text = "★ ${String.format("%.1f", it)}", emphasized = true) }
                                    activeSrc?.videoResolution?.let { AurefinMediaBadge(text = it, emphasized = true) }
                                    activeSrc?.videoRange?.let { AurefinMediaBadge(text = it, emphasized = true) }
                                    activeSrc?.videoCodec?.let { AurefinMediaBadge(text = it) }
                                    activeSrc?.audioSummary?.let { AurefinMediaBadge(text = it) }
                                    if (activeSrc?.hasAssSubtitle == true) {
                                        AurefinMediaBadge(text = "ASS")
                                    }
                                }

                                Text(
                                    text = detail?.name ?: item.name,
                                    style = if (isShortDetail) {
                                        MaterialTheme.typography.headlineMedium
                                    } else {
                                        MaterialTheme.typography.displaySmall
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                detail?.tagline?.takeIf { it.isNotBlank() }?.let { tagline ->
                                    Text(
                                        text = "“$tagline”",
                                        style = MaterialTheme.typography.titleMedium.copy(fontStyle = FontStyle.Italic),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                if (detail != null && detail.genres.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        detail.genres.take(6).forEach { genre ->
                                            AurefinAnimatedSurface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            ) {
                                                Text(
                                                    text = genre,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.height(2.dp))

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val playLabel = when {
                                        state.isSeries -> {
                                            val nextEp = state.episodes.firstOrNull { !it.played }
                                            if (nextEp != null) aurefinStrings().detail.playEpisodeCodeFormat.format(formatEpisodeCode(nextEp.seasonNumber, nextEp.episodeNumber)) else aurefinStrings().detail.playNow
                                        }
                                        state.progressFraction > 0.01f && !state.played -> aurefinStrings().detailResume
                                        else -> aurefinStrings().detail.playNow
                                    }
                                    val containerReady = !state.isContainer || state.childItems.isNotEmpty()
                                    AurefinMorphingButton(
                                        text = if (state.isContainer) aurefinStrings().detail.playAll else playLabel,
                                        icon = Icons.Rounded.PlayArrow,
                                        enabled = containerReady,
                                        onClick = {
                                            if (state.isEpisode && state.isLoadingEpisodes) {
                                                actionScope.launch {
                                                    onPlay(controller.buildPlaybackRequestAwaitingEpisodes())
                                                }
                                            } else {
                                                onPlay(controller.buildPlaybackRequest())
                                            }
                                        },
                                    )
                                    if (state.canShuffle) {
                                        AurefinMorphingButton(
                                            text = aurefinStrings().detail.shufflePlay,
                                            icon = Icons.Rounded.Shuffle,
                                            enabled = containerReady,
                                            onClick = {
                                                actionScope.launch {
                                                    controller.buildShuffleRequest()?.let(onPlay)
                                                }
                                            },
                                        )
                                    }
                                    if (state.isLoading) {
                                        Text(
                                            text = aurefinStrings().detail.syncingDetails,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                detail?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                                    val normalizedOverview = remember(overview) { normalizeOverviewParagraphs(overview) }
                                    Text(
                                        text = normalizedOverview,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 5,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.graphicsLayer { alpha = detailBodyAlpha.value },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // BoxSet / Playlist children strip
            if (state.isContainer) {
                item(key = "container_items", contentType = "container_items") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (state.isPlaylist) aurefinStrings().detail.playlistContents else aurefinStrings().detail.collectionContents,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (state.childItems.isNotEmpty()) {
                                Text(
                                    text = state.childItems.size.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        when {
                            state.isLoadingChildren && state.childItems.isEmpty() -> {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(120.dp),
                                ) {
                                    AurefinMorphingLoadingIndicator(size = 32.dp)
                                }
                            }
                            state.childItems.isEmpty() -> {
                                Text(
                                    text = aurefinStrings().detail.noItems,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            else -> {
                                val childRowState = rememberLazyListState()
                                AurefinHorizontalShelf(listState = childRowState) { shelfModifier ->
                                    LazyRow(
                                        state = childRowState,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                                    ) {
                                        items(
                                            items = state.childItems,
                                            key = { it.id },
                                            contentType = { it.itemType },
                                        ) { child ->
                                            val cardText = remember(child) { containerChildCardText(child) }
                                            AurefinPosterCard(
                                                title = cardText.first,
                                                subtitle = cardText.second,
                                                progressFraction = child.progressFraction,
                                                played = child.played,
                                                onClick = { onOpenSimilar(child) },
                                                modifier = Modifier.width(148.dp),
                                            ) {
                                                AurefinPosterImage(
                                                    serverUrl = state.serverUrl,
                                                    itemId = child.id,
                                                    imageTag = child.primaryImageTag,
                                                    targetWidth = 168.dp,
                                                    contentDescription = child.name,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Multi-Version / Audio / Subtitle Pre-Selector (Movies & Episodes)
            val sources = detail?.mediaSources
            if (sources != null && sources.isNotEmpty()) {
                item(key = "stream_selector", contentType = "stream_selector") {
                    MediaStreamPreselectorCard(
                        sources = sources,
                        selectedSourceIndex = state.selectedSourceIndex,
                        selectedAudioIndex = state.selectedAudioIndex,
                        selectedSubtitleIndex = state.selectedSubtitleIndex,
                        onSelectSource = controller::selectMediaSource,
                        onSelectAudio = controller::selectAudioTrack,
                        onSelectSubtitle = controller::selectSubtitleTrack,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    )
                }
            }

            // Series Seasons & Episodes Section
            if (state.isSeries && state.seasons.isNotEmpty()) {
                item(key = "seasons_header", contentType = "seasons_header") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = aurefinStrings().detail.episodesListTitle,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (state.isLoadingEpisodes) {
                                Text(
                                    text = aurefinStrings().detail.loading,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        val seasonsRowState = rememberLazyListState()
                        AurefinHorizontalShelf(listState = seasonsRowState) { shelfModifier ->
                            LazyRow(
                                state = seasonsRowState,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                            ) {
                                items(
                                    items = state.seasons,
                                    key = { it.id },
                                    contentType = { "season_chip" },
                                ) { season ->
                                    val label = buildString {
                                        append(season.name)
                                        season.episodeCount?.let { append(" ($it)") }
                                    }
                                    AurefinExpressiveChip(
                                        label = label,
                                        selected = season.id == state.selectedSeasonId,
                                        onClick = { controller.selectSeason(season.id) },
                                    )
                                }
                            }
                        }
                    }
                }

                // True LazyColumn virtualization: only composes visible episodes (eliminates 525ms stall!)
                items(
                    items = state.episodes,
                    key = { it.id },
                    contentType = { "episode_row" },
                ) { ep ->
                    EpisodeListRow(
                        serverUrl = state.serverUrl,
                        episode = ep,
                        compact = isCompactDetail,
                        onClick = { onPlay(controller.buildPlaybackRequest(ep)) },
                        modifier = Modifier.padding(horizontal = detailHPad),
                    )
                }
            }

            // Same-Season Episodes Section for single Episode detail pages
            if (state.isEpisode && (state.episodes.isNotEmpty() || state.isLoadingEpisodes)) {
                item(key = "episode_season_header", contentType = "seasons_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Text(
                            text = aurefinStrings().detail.seasonEpisodesTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (state.isLoadingEpisodes) {
                            Text(
                                text = aurefinStrings().detail.loading,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                items(
                    items = state.episodes,
                    key = { "season_ep_${it.id}" },
                    contentType = { "episode_row" },
                ) { ep ->
                    EpisodeListRow(
                        serverUrl = state.serverUrl,
                        episode = ep,
                        compact = isCompactDetail,
                        onClick = { onPlay(controller.buildPlaybackRequest(ep)) },
                        modifier = Modifier.padding(horizontal = detailHPad),
                    )
                }
            }

            // Cast & Crew Strip
            val people = detail?.people
            if (people != null && people.isNotEmpty()) {
                item(key = "cast_section", contentType = "cast_row") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Text(
                            text = aurefinStrings().detail.castTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val castRowState = rememberLazyListState()
                        AurefinHorizontalShelf(listState = castRowState) { shelfModifier ->
                            LazyRow(
                                state = castRowState,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                            ) {
                                itemsIndexed(
                                    items = people,
                                    key = { index, person -> "${person.id}_${person.type}_${person.role.orEmpty()}_$index" },
                                    contentType = { _, _ -> "person_card" },
                                ) { _, person ->
                                    PersonChipCard(
                                        serverUrl = state.serverUrl,
                                        person = person,
                                        onClick = { onOpenPerson(person) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Similar Recommendations Strip
            if (state.similarItems.isNotEmpty()) {
                item(key = "similar_section", contentType = "similar_row") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Text(
                            text = aurefinStrings().detail.similarTitle,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        val similarRowState = rememberLazyListState()
                        AurefinHorizontalShelf(listState = similarRowState) { shelfModifier ->
                            LazyRow(
                                state = similarRowState,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = shelfModifier.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
                            ) {
                                items(
                                    items = state.similarItems,
                                    key = { it.id },
                                    contentType = { it.itemType },
                                ) { sim ->
                                    AurefinPosterCard(
                                        title = sim.name,
                                        subtitle = sim.productionYear?.toString(),
                                        progressFraction = sim.progressFraction,
                                        played = sim.played,
                                        badge = sim.communityRating?.let { String.format("%.1f", it) },
                                        onClick = { onOpenSimilar(sim) },
                                        onHoverIntent = onPrefetchItem?.let { prefetch -> { prefetch(sim) } },
                                        modifier = Modifier.width(156.dp),
                                    ) {
                                        AurefinPosterImage(
                                            serverUrl = state.serverUrl,
                                            itemId = sim.id,
                                            imageTag = sim.primaryImageTag,
                                            targetWidth = 156.dp,
                                            contentDescription = sim.name,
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
                item(key = "detail_error", contentType = "error") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.padding(horizontal = 32.dp),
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

    if (showPlaylistDialog) {
        PlaylistActionDialog(
            state = playlistState,
            onAdd = controller.playlistActions::add,
            onRemove = controller.playlistActions::remove,
            onCreate = controller.playlistActions::createAndAdd,
            onRetry = controller.playlistActions::refresh,
            onDismiss = { showPlaylistDialog = false },
        )
    }

    val currentItemId = state.detail?.id ?: state.seedItem.id
    val currentItemTitle = state.detail?.name ?: state.seedItem.name

    if (isAdministrator && showRefreshDialog && onRefreshMetadata != null) {
        RefreshMetadataDialog(
            itemTitle = currentItemTitle,
            isBusy = adminBusy,
            errorMessage = adminError,
            onSelectMode = { mode ->
                adminBusy = true
                adminError = null
                actionScope.launch {
                    val result = onRefreshMetadata(currentItemId, mode)
                    adminBusy = false
                    if (result.isSuccess) {
                        showRefreshDialog = false
                    } else {
                        adminError = result.exceptionOrNull()?.message ?: AurefinStringsRuntime.current.detail.refreshMetadataFailed
                    }
                }
            },
            onDismiss = { if (!adminBusy) showRefreshDialog = false },
        )
    }

    if (isAdministrator && showEditDialog && onUpdateMetadata != null) {
        EditMetadataDialog(
            initialName = currentItemTitle,
            initialOriginalTitle = state.detail?.originalTitle.orEmpty(),
            initialOverview = state.detail?.overview.orEmpty(),
            initialYear = state.detail?.productionYear ?: state.seedItem.productionYear,
            initialOfficialRating = state.detail?.officialRating ?: state.seedItem.officialRating.orEmpty(),
            initialTags = emptyList(),
            isBusy = adminBusy,
            errorMessage = adminError,
            onSave = { patch ->
                adminBusy = true
                adminError = null
                actionScope.launch {
                    val result = onUpdateMetadata(currentItemId, patch)
                    adminBusy = false
                    if (result.isSuccess) {
                        showEditDialog = false
                        controller.start()
                    } else {
                        adminError = result.exceptionOrNull()?.message ?: AurefinStringsRuntime.current.detail.saveMetadataFailed
                    }
                }
            },
            onDismiss = { if (!adminBusy) showEditDialog = false },
        )
    }

    if (isAdministrator && showDeleteDialog && onDeleteItem != null) {
        DeleteItemConfirmDialog(
            itemTitle = currentItemTitle,
            isBusy = adminBusy,
            errorMessage = adminError,
            onConfirmDelete = {
                adminBusy = true
                adminError = null
                actionScope.launch {
                    val result = onDeleteItem(currentItemId)
                    adminBusy = false
                    if (result.isSuccess) {
                        showDeleteDialog = false
                        onBack()
                    } else {
                        adminError = result.exceptionOrNull()?.message ?: AurefinStringsRuntime.current.detail.deleteFailed
                    }
                }
            },
            onDismiss = { if (!adminBusy) showDeleteDialog = false },
        )
    }
}

private fun containerChildCardText(item: CachedMediaItem): Pair<String, String?> {
    if (!item.itemType.equals("Episode", ignoreCase = true)) {
        return item.name to item.productionYear?.toString()
    }
    val code = formatEpisodeCode(item.seasonNumber, item.episodeNumber)
    val series = item.seriesName?.takeIf { it.isNotBlank() }
    val subtitle = listOfNotNull(code.takeIf { it.isNotBlank() }, item.name).joinToString(" ")
    return if (series != null) series to subtitle else item.name to code.takeIf { it.isNotBlank() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaStreamPreselectorCard(
    sources: ImmutableList<JellyfinMediaSourceOption>,
    selectedSourceIndex: Int,
    selectedAudioIndex: Int?,
    selectedSubtitleIndex: Int?,
    onSelectSource: (Int) -> Unit,
    onSelectAudio: (Int) -> Unit,
    onSelectSubtitle: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSource = sources.getOrNull(selectedSourceIndex) ?: return

    AurefinAnimatedSurface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(20.dp),
        ) {
            Text(
                text = aurefinStrings().detail.playbackSpecsTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (sources.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.HighQuality, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(aurefinStrings().detail.videoVersion, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sources.forEachIndexed { idx, src ->
                            val bitrate = src.bitrateMbps?.let { " · ${String.format("%.1f", it)} Mbps" } ?: ""
                            AurefinExpressiveChip(
                                label = "${src.name}$bitrate",
                                selected = idx == selectedSourceIndex,
                                onClick = { onSelectSource(idx) },
                            )
                        }
                    }
                }
            }

            if (activeSource.audioTracks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(aurefinStrings().detail.audioTrack, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        activeSource.audioTracks.forEach { track ->
                            AurefinExpressiveChip(
                                label = track.title,
                                selected = track.index == selectedAudioIndex,
                                onClick = { onSelectAudio(track.index) },
                            )
                        }
                    }
                }
            }

            if (activeSource.subtitleTracks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(aurefinStrings().detail.subtitleTrack, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AurefinExpressiveChip(
                            label = aurefinStrings().detail.subtitlesOff,
                            selected = selectedSubtitleIndex == null,
                            onClick = { onSelectSubtitle(null) },
                        )
                        activeSource.subtitleTracks.forEach { sub ->
                            AurefinExpressiveChip(
                                label = sub.title,
                                selected = sub.index == selectedSubtitleIndex,
                                onClick = { onSelectSubtitle(sub.index) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeListRow(
    serverUrl: String,
    episode: JellyfinEpisodeSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val corner = animateDpAsState(
        targetValue = if (pressed) 12.dp else 18.dp,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "episodeCorner",
    )
    val bgColor = animateColorAsState(
        targetValue = when {
            pressed -> MaterialTheme.colorScheme.surfaceContainerHighest
            hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "episodeBg",
    )
    val focusColor = MaterialTheme.colorScheme.primary
    val focusStrokePx = with(LocalDensity.current) { 1.8.dp.toPx() }
    val playNudgePx = animateFloatAsState(
        targetValue = if (hovered) 4f else 0f,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "episodePlayNudge",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(
                hovered = hovered,
                pressed = pressed,
                focused = focused,
                hoverScale = 1.007f,
                pressScale = 0.986f,
            )
            .drawBehind {
                val r = corner.value.toPx().coerceIn(0f, size.minDimension / 2f)
                val cr = CornerRadius(r, r)
                drawRoundRect(color = bgColor.value, cornerRadius = cr)
                if (focused) {
                    drawInsetRoundedBorder(
                        color = focusColor,
                        widthPx = focusStrokePx,
                        cornerRadiusPx = r,
                    )
                }
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(if (compact) 128.dp else 196.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                AurefinPosterImage(
                    serverUrl = serverUrl,
                    itemId = episode.id,
                    imageTag = episode.primaryImageTag,
                    targetWidth = 196.dp,
                    contentDescription = episode.name,
                    modifier = Modifier.fillMaxSize(),
                )
                if (episode.progressFraction > 0.01f && !episode.played) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(8.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(episode.progressFraction)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val code = formatEpisodeCode(episode.seasonNumber, episode.episodeNumber)
                    if (code.isNotEmpty()) {
                        AurefinMediaBadge(text = code, emphasized = !episode.played)
                    }
                    formatRuntimeMinutes(episode.runtimeTicks)?.let { AurefinMediaBadge(text = it) }
                    if (episode.played) {
                        AurefinMediaBadge(text = aurefinStrings().detail.watchedBadge)
                    }
                }
                Text(
                    text = episode.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episode.overview?.takeIf { it.isNotBlank() }?.let { ov ->
                    val normalizedOv = remember(ov) { normalizeOverviewParagraphs(ov) }
                    Text(
                        text = normalizedOv,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = aurefinStrings().detail.playThisEpisode,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(26.dp)
                    .graphicsLayer { translationX = playNudgePx.value },
            )
        }
    }
}

private val OVERVIEW_LINE_BREAK_REGEX = Regex("[\\r\\n]+")
private val OVERVIEW_MULTI_SPACE_REGEX = Regex(" {2,}")

private fun normalizeOverviewParagraphs(raw: String): String =
    raw.replace(OVERVIEW_LINE_BREAK_REGEX, " ")
        .replace(OVERVIEW_MULTI_SPACE_REGEX, " ")
        .trim()

@Composable
private fun PersonChipCard(
    serverUrl: String,
    person: JellyfinPersonSummary,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    AurefinAnimatedSurface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .width(136.dp)
            .clip(shape)
            .clickable(onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                if (person.primaryImageTag != null) {
                    AurefinPosterImage(
                        serverUrl = serverUrl,
                        itemId = person.id,
                        imageTag = person.primaryImageTag,
                        targetWidth = 72.dp,
                        contentDescription = person.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = person.name.take(1).uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = person.name,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            person.role?.takeIf { it.isNotBlank() }?.let { role ->
                Text(
                    text = role,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
