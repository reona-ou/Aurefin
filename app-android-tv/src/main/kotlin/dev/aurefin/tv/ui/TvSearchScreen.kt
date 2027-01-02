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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.feature.search.SearchController
import dev.aurefin.feature.search.SearchPersonItem
import kotlinx.collections.immutable.ImmutableList

@Composable
fun TvSearchScreen(
    controller: SearchController,
    activeRailRequester: FocusRequester,
    restorePersonId: String?,
    onClearRestorePersonId: () -> Unit,
    onOpenDetail: (CachedMediaItem) -> Unit,
    onOpenPerson: (personId: String, name: String, imageTag: String?, role: String?) -> Unit,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val queryFieldRequester = remember { FocusRequester() }
    val personRestoreRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        controller.start()
    }

    LaunchedEffect(restorePersonId, state.people.size) {
        if (restorePersonId != null && state.people.any { it.id == restorePersonId }) {
            // LazyRow cards attach their focus node a frame later; retry until attached.
            for (attempt in 0..3) {
                withFrameNanos {}
                if (runCatching { personRestoreRequester.requestFocus() }.isSuccess) break
            }
            onClearRestorePersonId()
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 32.dp, end = 40.dp, top = 24.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        modifier = Modifier
            .fillMaxSize()
            .focusGroup(),
    ) {
        item(key = "tv_search_header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = strings.searchTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.onBackground,
                    )
                    if (state.isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TvEditableField(
                        label = strings.tvPick("关键词（按确认键唤起键盘输入）", "Keywords (press OK to open keyboard)", "キーワード（決定キーでキーボードを開く）"),
                        value = state.query,
                        placeholder = strings.searchIdleSubtitle,
                        onValueChange = controller::onQueryChange,
                        focusRequester = queryFieldRequester,
                        modifier = Modifier
                            .weight(1f)
                            .tvBridgeLeftToRail(activeRailRequester),
                    )
                    if (state.query.isNotEmpty()) {
                        TvButton(
                            label = strings.searchClear,
                            icon = Icons.Rounded.Clear,
                            onClick = {
                                // Move focus back to the search field before clearing removes this
                                // button from composition; otherwise focus falls back to the left
                                // rail's first item (Home) and switches destinations.
                                runCatching { queryFieldRequester.requestFocus() }
                                controller.clear()
                            },
                        )
                    }
                }
                state.errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                    )
                }
            }
        }

        if (!state.hasSearched && !state.isSearching && state.query.isBlank()) {
            item(key = "tv_search_hint") {
                Text(
                    text = strings.tvPick(
                        "输入片名、剧集名或演员姓名即可跨库搜索；按确认键才弹出输入法。",
                        "Search movies, series, or people across all libraries. Press OK on the field to open the keyboard.",
                        "作品名や人物名ですべてのライブラリを検索できます。決定キーで入力欄を開きます。",
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        if (state.isEmptyResult) {
            item(key = "tv_search_empty") {
                Text(
                    text = strings.tvPick(
                        "未找到与「${state.query.trim()}」匹配的内容",
                        "No results found for \"${state.query.trim()}\"",
                        "「${state.query.trim()}」に一致する結果が見つかりません",
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        if (state.movies.isNotEmpty()) {
            item(key = "tv_search_movies") {
                TvSearchPosterSection(
                    title = strings.searchGroupMovies,
                    serverUrl = state.serverUrl,
                    items = state.movies,
                    activeRailRequester = activeRailRequester,
                    onOpenDetail = onOpenDetail,
                )
            }
        }

        if (state.series.isNotEmpty()) {
            item(key = "tv_search_series") {
                TvSearchPosterSection(
                    title = strings.searchGroupSeries,
                    serverUrl = state.serverUrl,
                    items = state.series,
                    activeRailRequester = activeRailRequester,
                    onOpenDetail = onOpenDetail,
                )
            }
        }

        if (state.episodes.isNotEmpty()) {
            item(key = "tv_search_episodes") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.searchGroupEpisodes,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onBackground,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .focusRestorer(),
                    ) {
                        itemsIndexed(state.episodes, key = { _, it -> "se_${it.id}" }) { index, item ->
                            TvLandscapeCard(
                                serverUrl = state.serverUrl,
                                item = item,
                                onClick = { onOpenDetail(item) },
                                modifier = if (index == 0) {
                                    Modifier.tvBridgeLeftToRail(activeRailRequester)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                }
            }
        }

        if (state.collections.isNotEmpty()) {
            item(key = "tv_search_collections") {
                TvSearchPosterSection(
                    title = strings.searchGroupCollections,
                    serverUrl = state.serverUrl,
                    items = state.collections,
                    activeRailRequester = activeRailRequester,
                    onOpenDetail = onOpenDetail,
                )
            }
        }

        if (state.people.isNotEmpty()) {
            item(key = "tv_search_people") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = strings.searchGroupPeople,
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onBackground,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .focusRestorer(),
                    ) {
                        itemsIndexed(state.people, key = { _, it -> "sp_${it.id}" }) { index, person ->
                            TvSearchPersonCard(
                                serverUrl = state.serverUrl,
                                person = person,
                                onClick = {
                                    onOpenPerson(person.id, person.name, person.primaryImageTag, person.type)
                                },
                                modifier = Modifier
                                    .then(
                                        if (index == 0) {
                                            Modifier.tvBridgeLeftToRail(activeRailRequester)
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .then(
                                        if (person.id == restorePersonId) {
                                            Modifier.focusRequester(personRestoreRequester)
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

@Composable
private fun TvSearchPosterSection(
    title: String,
    serverUrl: String,
    items: ImmutableList<CachedMediaItem>,
    activeRailRequester: FocusRequester,
    onOpenDetail: (CachedMediaItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusGroup()
                .focusRestorer(),
        ) {
            itemsIndexed(items, key = { _, it -> "${title}_${it.id}" }) { index, item ->
                TvPosterCard(
                    serverUrl = serverUrl,
                    item = item,
                    onClick = { onOpenDetail(item) },
                    modifier = if (index == 0) {
                        Modifier.tvBridgeLeftToRail(activeRailRequester)
                    } else {
                        Modifier
                    },
                )
            }
        }
    }
}

@Composable
private fun TvSearchPersonCard(
    serverUrl: String,
    person: SearchPersonItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Column(
        modifier = modifier
            .width(120.dp)
            .graphicsLayer {
                val scale = if (isFocused) 1.06f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(104.dp)
                .aspectRatio(1f)
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh)
                .then(
                    if (isFocused) {
                        Modifier.border(3.dp, colors.primary, CircleShape)
                    } else {
                        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.3f), CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (person.primaryImageTag != null) {
                AurefinPosterImage(
                    serverUrl = serverUrl,
                    itemId = person.id,
                    imageTag = person.primaryImageTag,
                    targetWidth = 104.dp,
                    contentDescription = person.name,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Text(
            text = person.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (isFocused) colors.onBackground else colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
