package dev.aurefin.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinAnimatedSurface
import dev.aurefin.core.designsystem.AurefinHorizontalShelf
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.requestTouchKeyboardOnFocus
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchPosterImages

/**
 * Global cross-library search page: 250ms debounced query handled by [SearchController],
 * results grouped into Movies / Series / Episodes / People / Collections shelves.
 */
@Composable
fun SearchScreen(
    controller: SearchController,
    onOpenItem: (CachedMediaItem) -> Unit,
    onOpenPerson: (SearchPersonItem) -> Unit,
    focusRequester: FocusRequester? = null,
    focusRequestToken: Int = 0,
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val strings = aurefinStrings()
    val state by controller.state.collectAsState()
    val listState = rememberLazyListState()

    LaunchedEffect(focusRequestToken) {
        if (focusRequestToken > 0 && focusRequester != null) {
            withFrameNanos { }
            runCatching { focusRequester.requestFocus() }
        }
    }

    val density = LocalDensity.current.density
    val platformContext = LocalPlatformContext.current
    LaunchedEffect(
        state.serverUrl,
        state.movies,
        state.series,
        state.episodes,
        state.collections,
        density,
    ) {
        prefetchPosterImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = (state.movies + state.series + state.episodes + state.collections)
                .map { PosterImageRef(it.id, it.primaryImageTag) },
            targetWidthDp = 164f,
            density = density,
            maxCount = 40,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompact = maxWidth < 680.dp
        val hPad = if (isCompact) 16.dp else 28.dp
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
                        text = strings.searchTitle,
                        style = if (isCompact) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.headlineLarge
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = strings.searchSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.isSearching) {
                    AurefinMorphingLoadingIndicator(size = 26.dp)
                }
            }

            Spacer(Modifier.height(14.dp))

            val fieldModifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .requestTouchKeyboardOnFocus()
            val isTouch = LocalInputMode.current.isTouchLike
            val searchHint = if (isTouch) {
                strings.searchPlaceholder
                    .replace("（Ctrl+K）", "")
                    .replace(" (Ctrl+K)", "")
            } else {
                strings.searchPlaceholder
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = controller::onQueryChange,
                placeholder = { Text(searchHint) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = controller::clear) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.searchClear)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                modifier = fieldModifier,
            )

            Spacer(Modifier.height(16.dp))

            when {
                state.errorMessage != null && !state.hasAnyResult -> {
                    CenteredMessage(
                        title = state.errorMessage.orEmpty(),
                        subtitle = null,
                        titleColor = MaterialTheme.colorScheme.error,
                        action = {
                            FilledTonalButton(onClick = controller::retry) {
                                Text(strings.retry)
                            }
                        },
                    )
                }

                state.trimmedQueryEmpty() && !state.hasSearched -> {
                    CenteredMessage(
                        title = strings.searchIdleTitle,
                        subtitle = strings.searchIdleSubtitle,
                    )
                }

                state.isSearching && !state.hasSearched -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        AurefinMorphingLoadingIndicator(size = 44.dp)
                    }
                }

                state.isEmptyResult -> {
                    CenteredMessage(
                        title = strings.searchEmptyTitle,
                        subtitle = strings.searchEmptySubtitle,
                    )
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 2.dp, bottom = 36.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .smoothDesktopVerticalScroll(listState),
                    ) {
                        if (state.movies.isNotEmpty()) {
                            item(key = "group_movies", contentType = "search_shelf") {
                                MediaShelf(
                                    title = strings.searchGroupMovies,
                                    items = state.movies,
                                    serverUrl = state.serverUrl,
                                    onOpenItem = onOpenItem,
                                    onPrefetchItem = onPrefetchItem,
                                )
                            }
                        }
                        if (state.series.isNotEmpty()) {
                            item(key = "group_series", contentType = "search_shelf") {
                                MediaShelf(
                                    title = strings.searchGroupSeries,
                                    items = state.series,
                                    serverUrl = state.serverUrl,
                                    onOpenItem = onOpenItem,
                                    onPrefetchItem = onPrefetchItem,
                                )
                            }
                        }
                        if (state.episodes.isNotEmpty()) {
                            item(key = "group_episodes", contentType = "search_shelf") {
                                MediaShelf(
                                    title = strings.searchGroupEpisodes,
                                    items = state.episodes,
                                    serverUrl = state.serverUrl,
                                    onOpenItem = onOpenItem,
                                    onPrefetchItem = onPrefetchItem,
                                )
                            }
                        }
                        if (state.people.isNotEmpty()) {
                            item(key = "group_people", contentType = "search_people_shelf") {
                                PeopleShelf(
                                    title = strings.searchGroupPeople,
                                    people = state.people,
                                    serverUrl = state.serverUrl,
                                    onOpenPerson = onOpenPerson,
                                )
                            }
                        }
                        if (state.collections.isNotEmpty()) {
                            item(key = "group_collections", contentType = "search_shelf") {
                                MediaShelf(
                                    title = strings.searchGroupCollections,
                                    items = state.collections,
                                    serverUrl = state.serverUrl,
                                    onOpenItem = onOpenItem,
                                    onPrefetchItem = onPrefetchItem,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun SearchUiState.trimmedQueryEmpty(): Boolean = query.trim().isEmpty()

@Composable
private fun CenteredMessage(
    title: String,
    subtitle: String?,
    titleColor: Color? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val resolvedTitleColor = titleColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = resolvedTitleColor,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (action != null) {
                Spacer(Modifier.height(4.dp))
                action()
            }
        }
    }
}

@Composable
private fun MediaShelf(
    title: String,
    items: List<CachedMediaItem>,
    serverUrl: String,
    onOpenItem: (CachedMediaItem) -> Unit,
    onPrefetchItem: ((CachedMediaItem) -> Unit)?,
) {
    val rowState = rememberLazyListState()
    SearchShelfFrame(title = title, count = items.size, listState = rowState) {
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = it.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        ) {
            items(
                items = items,
                key = { it.id },
                contentType = { it.itemType },
            ) { item ->
                val card = remember(item) { searchCardText(item) }
                AurefinPosterCard(
                    title = card.first,
                    subtitle = card.second,
                    progressFraction = item.progressFraction,
                    played = item.played,
                    onClick = { onOpenItem(item) },
                    onHoverIntent = onPrefetchItem?.let { prefetch -> { prefetch(item) } },
                    modifier = Modifier.width(152.dp),
                ) {
                    AurefinPosterImage(
                        serverUrl = serverUrl,
                        itemId = item.id,
                        imageTag = item.primaryImageTag,
                        targetWidth = 176.dp,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PeopleShelf(
    title: String,
    people: List<SearchPersonItem>,
    serverUrl: String,
    onOpenPerson: (SearchPersonItem) -> Unit,
) {
    val rowState = rememberLazyListState()
    SearchShelfFrame(title = title, count = people.size, listState = rowState) {
        LazyRow(
            state = rowState,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = it.hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        ) {
            items(
                items = people,
                key = { it.id },
                contentType = { "search_person_card" },
            ) { person ->
                SearchPersonCard(
                    serverUrl = serverUrl,
                    person = person,
                    onClick = { onOpenPerson(person) },
                )
            }
        }
    }
}

@Composable
private fun SearchShelfFrame(
    title: String,
    count: Int,
    listState: LazyListState,
    content: @Composable (Modifier) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AurefinHorizontalShelf(listState = listState) { shelfModifier ->
            content(shelfModifier)
        }
    }
}

@Composable
private fun SearchPersonCard(
    serverUrl: String,
    person: SearchPersonItem,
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
            person.type?.takeIf { it.isNotBlank() }?.let { type ->
                Text(
                    text = type,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
