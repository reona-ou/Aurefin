package dev.aurefin.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.image.AurefinBackdropImage
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.jellyfin.JellyfinEpisodeSummary
import dev.aurefin.feature.detail.DetailController
import dev.aurefin.feature.detail.PlaybackLaunchRequest
import java.util.Locale

@Composable
fun TvDetailScreen(
    controller: DetailController,
    onBack: () -> Unit,
    onOpenDetail: (CachedMediaItem) -> Unit,
    onPlayRequest: (PlaybackLaunchRequest) -> Unit,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val actionScope = rememberCoroutineScope()
    val detail = state.detail
    val seed = state.seedItem
    val playButtonRequester = remember { FocusRequester() }
    val selectedSeasonRequester = remember { FocusRequester() }
    val firstEpisodeRequester = remember { FocusRequester() }

    LaunchedEffect(seed.id) {
        runCatching { playButtonRequester.requestFocus() }
    }

    val title = detail?.name ?: seed.name
    val backdropItemId = detail?.backdropItemId ?: seed.backdropItemId ?: detail?.id ?: seed.id
    val backdropTag = detail?.backdropImageTag ?: seed.backdropImageTag
    val primaryTag = detail?.primaryImageTag ?: seed.primaryImageTag
    val primaryItemId = detail?.id ?: seed.id

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        // Full-bleed dark-scrimmed backdrop (zero Modifier.blur(), capped by ULTRA_LOW maxBackdropWidthPx).
        AurefinBackdropImage(
            serverUrl = state.serverUrl,
            itemId = backdropItemId,
            imageTag = backdropTag,
            fallbackPrimaryItemId = primaryItemId,
            fallbackPrimaryTag = primaryTag,
            targetWidth = 800.dp,
            contentDescription = title,
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .align(Alignment.TopCenter),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to colors.background.copy(alpha = 0.42f),
                        0.38f to colors.background.copy(alpha = 0.86f),
                        0.62f to colors.background,
                    ),
                ),
        )

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier
                .fillMaxSize()
                .focusGroup(),
        ) {
            item(key = "detail_hero") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .width(184.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceContainerHigh),
                    ) {
                        AurefinPosterImage(
                            serverUrl = state.serverUrl,
                            itemId = primaryItemId,
                            imageTag = primaryTag,
                            targetWidth = 184.dp,
                            contentDescription = title,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )

                        detail?.originalTitle?.takeIf { it.isNotBlank() && it != title }?.let { orig ->
                            Text(
                                text = orig,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val meta = buildList {
                            (detail?.productionYear ?: seed.productionYear)?.let { add(it.toString()) }
                            (detail?.officialRating ?: seed.officialRating)?.takeIf { it.isNotBlank() }?.let { add(it) }
                            (detail?.communityRating ?: seed.communityRating)?.let {
                                add("★ ${String.format(Locale.US, "%.1f", it)}")
                            }
                            formatTvRuntime(detail?.runtimeTicks ?: seed.runtimeTicks)?.let { add(it) }
                            if (detail?.genres?.isNotEmpty() == true) {
                                add(detail.genres.take(3).joinToString(" / "))
                            }
                        }.joinToString("  ·  ")

                        if (meta.isNotEmpty()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                        }

                        detail?.overview?.takeIf { it.isNotBlank() }?.let { overview ->
                            val normalizedOverview = remember(overview) { normalizeTvOverview(overview) }
                            Text(
                                text = normalizedOverview,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurface.copy(alpha = 0.9f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        state.errorMessage?.let { err ->
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.error,
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.focusGroup(),
                        ) {
                            val playLabel = when {
                                state.isSeries -> strings.tvPick("播放剧集", "Play Series", "シリーズを再生")
                                state.progressFraction > 0.01f && !state.played -> strings.detailResume
                                else -> strings.detailPlay
                            }
                            val nextRowDownTarget = when {
                                state.isSeries && state.seasons.isNotEmpty() -> selectedSeasonRequester
                                state.episodes.isNotEmpty() -> firstEpisodeRequester
                                else -> null
                            }
                            val actionDownModifier = if (nextRowDownTarget != null) {
                                Modifier.focusProperties { down = nextRowDownTarget }
                            } else {
                                Modifier
                            }
                            TvButton(
                                label = playLabel,
                                icon = Icons.Rounded.PlayArrow,
                                primary = true,
                                onClick = {
                                    if (state.isEpisode && state.isLoadingEpisodes) {
                                        actionScope.launch {
                                            onPlayRequest(controller.buildPlaybackRequestAwaitingEpisodes())
                                        }
                                    } else {
                                        onPlayRequest(controller.buildPlaybackRequest())
                                    }
                                },
                                modifier = Modifier
                                    .focusRequester(playButtonRequester)
                                    .then(actionDownModifier),
                            )
                            TvButton(
                                label = if (state.isFavorite) strings.tvPick("已收藏", "Favorited", "お気に入り済み") else strings.navFavorites,
                                icon = if (state.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                enabled = !state.isUpdatingUserData,
                                onClick = { controller.toggleFavorite() },
                                modifier = actionDownModifier,
                            )
                            TvButton(
                                label = if (state.played) strings.tvPick("已看", "Watched", "視聴済み") else strings.tvPick("标为已看", "Mark Watched", "視聴済みにする"),
                                icon = Icons.Rounded.CheckCircle,
                                enabled = !state.isUpdatingUserData,
                                onClick = { controller.togglePlayed() },
                                modifier = actionDownModifier,
                            )
                            TvButton(
                                label = strings.back,
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                onClick = onBack,
                                modifier = actionDownModifier,
                            )
                        }
                    }
                }
            }

            if (state.isSeries && (state.seasons.isNotEmpty() || state.isLoadingEpisodes)) {
                item(key = "detail_seasons") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = strings.detailEpisodes,
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.onBackground,
                            )
                            if (state.isLoadingEpisodes) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        }

                        if (state.seasons.isNotEmpty()) {
                            val selectedSeasonIndex = state.seasons
                                .indexOfFirst { it.id == state.selectedSeasonId }
                                .coerceAtLeast(0)
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .focusRestorer(selectedSeasonRequester),
                            ) {
                                itemsIndexed(state.seasons, key = { _, season -> season.id }) { index, season ->
                                    TvChip(
                                        label = season.name,
                                        selected = season.id == state.selectedSeasonId,
                                        onClick = { controller.selectSeason(season.id) },
                                        modifier = Modifier
                                            .then(
                                                if (index == selectedSeasonIndex) {
                                                    Modifier.focusRequester(selectedSeasonRequester)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .then(
                                                if (state.episodes.isNotEmpty()) {
                                                    Modifier.focusProperties { down = firstEpisodeRequester }
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                    )
                                }
                            }
                        }

                        if (state.episodes.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                contentPadding = PaddingValues(vertical = 6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .focusRestorer(firstEpisodeRequester),
                            ) {
                                itemsIndexed(state.episodes, key = { _, episode -> episode.id }) { index, episode ->
                                    TvEpisodeCard(
                                        serverUrl = state.serverUrl,
                                        episode = episode,
                                        onClick = { onPlayRequest(controller.buildPlaybackRequest(episode)) },
                                        modifier = if (index == 0) {
                                            Modifier.focusRequester(firstEpisodeRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.isEpisode && (state.episodes.isNotEmpty() || state.isLoadingEpisodes)) {
                item(key = "detail_episode_season") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = strings.tvPick("本季剧集", "Season Episodes", "このシーズンのエピソード"),
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.onBackground,
                            )
                            if (state.isLoadingEpisodes) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                        }

                        if (state.episodes.isNotEmpty()) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                contentPadding = PaddingValues(vertical = 6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusGroup()
                                    .focusRestorer(),
                            ) {
                                itemsIndexed(state.episodes, key = { _, ep -> "season_ep_${ep.id}" }) { index, episode ->
                                    TvEpisodeCard(
                                        serverUrl = state.serverUrl,
                                        episode = episode,
                                        onClick = { onPlayRequest(controller.buildPlaybackRequest(episode)) },
                                        modifier = if (index == 0) {
                                            Modifier.focusRequester(firstEpisodeRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.isContainer && state.childItems.isNotEmpty()) {
                item(key = "detail_children") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = strings.tvPick("包含内容", "Included Items", "収録作品"),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onBackground,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusGroup()
                                .focusRestorer(),
                        ) {
                            items(state.childItems, key = { it.id }) { child ->
                                TvPosterCard(
                                    serverUrl = state.serverUrl,
                                    item = child,
                                    onClick = { onOpenDetail(child) },
                                )
                            }
                        }
                    }
                }
            }

            if (state.similarItems.isNotEmpty()) {
                item(key = "detail_similar") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = strings.tvPick("相似推荐", "More Like This", "関連作品"),
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onBackground,
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            contentPadding = PaddingValues(vertical = 6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusGroup()
                                .focusRestorer(),
                        ) {
                            items(state.similarItems, key = { it.id }) { similar ->
                                TvPosterCard(
                                    serverUrl = state.serverUrl,
                                    item = similar,
                                    onClick = { onOpenDetail(similar) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvEpisodeCard(
    serverUrl: String,
    episode: JellyfinEpisodeSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = RoundedCornerShape(8.dp)
    val epCode = formatTvEpisodeCode(episode.seasonNumber, episode.episodeNumber)

    Column(
        modifier = modifier
            .width(268.dp)
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(colors.surfaceContainerHigh)
                .then(
                    if (isFocused) {
                        Modifier.border(3.dp, colors.primary, cardShape)
                    } else {
                        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.25f), cardShape)
                    },
                ),
        ) {
            AurefinBackdropImage(
                serverUrl = serverUrl,
                itemId = episode.id,
                imageTag = null,
                fallbackPrimaryItemId = episode.id,
                fallbackPrimaryTag = episode.primaryImageTag,
                targetWidth = 268.dp,
                contentDescription = episode.name,
                modifier = Modifier.fillMaxSize(),
            )

            if (episode.played) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            if (episode.progressFraction > 0.01f && !episode.played) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(episode.progressFraction)
                            .background(colors.primary),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val heading = if (epCode.isNotEmpty()) "$epCode · ${episode.name}" else episode.name
            Text(
                text = heading,
                style = MaterialTheme.typography.titleMedium,
                color = if (isFocused) colors.onBackground else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = remember(episode.runtimeTicks, episode.overview) {
                formatTvRuntime(episode.runtimeTicks)
                    ?: episode.overview?.takeIf { it.isNotBlank() }?.let(::normalizeTvOverview).orEmpty()
            }
            if (sub.isNotEmpty()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
