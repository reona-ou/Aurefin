package dev.aurefin.tv.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.image.AurefinBackdropImage
import dev.aurefin.feature.home.HomeController
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun TvHomeScreen(
    controller: HomeController,
    listState: LazyListState,
    contentEntryRequester: FocusRequester,
    activeRailRequester: FocusRequester,
    restoreFocusKey: String?,
    onClearRestoreFocusKey: () -> Unit,
    onRememberFocusKey: (String) -> Unit,
    onOpenDetail: (CachedMediaItem) -> Unit,
    onOpenLibrary: (CachedLibraryView) -> Unit,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val scope = rememberCoroutineScope()
    val featuredItem = state.heroItems.firstOrNull() ?: state.latestItems.firstOrNull()
    val restoreRequester = remember { FocusRequester() }

    val heroRequester = remember { FocusRequester() }
    val continueRequester = remember { FocusRequester() }
    val nextUpRequester = remember { FocusRequester() }
    val librariesRequester = remember { FocusRequester() }
    val latestRequester = remember { FocusRequester() }

    val sectionOrder = remember(
        featuredItem != null,
        state.continueWatching.isNotEmpty(),
        state.nextUp.isNotEmpty(),
        state.libraries.isNotEmpty(),
        state.latestItems.isNotEmpty(),
    ) {
        buildList {
            add(if (featuredItem != null) "tv_home_hero" else "tv_home_empty")
            if (state.continueWatching.isNotEmpty()) add("tv_home_continue")
            if (state.nextUp.isNotEmpty()) add("tv_home_next_up")
            if (state.libraries.isNotEmpty()) add("tv_home_libraries")
            if (state.latestItems.isNotEmpty()) add("tv_home_latest")
        }
    }

    fun requesterForSection(key: String): FocusRequester = when (key) {
        "tv_home_hero", "tv_home_empty" -> heroRequester
        "tv_home_continue" -> continueRequester
        "tv_home_next_up" -> nextUpRequester
        "tv_home_libraries" -> librariesRequester
        "tv_home_latest" -> latestRequester
        else -> heroRequester
    }

    fun focusSection(targetIndex: Int) {
        if (targetIndex !in sectionOrder.indices) return
        val targetKey = sectionOrder[targetIndex]
        val targetRequester = requesterForSection(targetKey)
        scope.launch {
            val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
            if (targetIndex !in visibleIndices) {
                listState.animateScrollToItem(targetIndex)
            }
            for (attempt in 0..3) {
                withFrameNanos {}
                if (runCatching { targetRequester.requestFocus() }.isSuccess) break
            }
        }
    }

    fun Modifier.tvHomeSectionVerticalNav(sectionKey: String): Modifier = onPreviewKeyEvent { ev ->
        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val idx = sectionOrder.indexOf(sectionKey)
        if (idx < 0) return@onPreviewKeyEvent false
        when (ev.key) {
            Key.DirectionDown -> {
                if (idx + 1 < sectionOrder.size) {
                    focusSection(idx + 1)
                    true
                } else {
                    false
                }
            }
            Key.DirectionUp -> {
                if (idx - 1 >= 0) {
                    focusSection(idx - 1)
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    LaunchedEffect(restoreFocusKey, sectionOrder, state.continueWatching.size, state.nextUp.size, state.latestItems.size) {
        val key = restoreFocusKey ?: return@LaunchedEffect
        val targetSectionKey = when {
            key.startsWith("hero:") -> "tv_home_hero"
            key.startsWith("cw:") -> "tv_home_continue"
            key.startsWith("nu:") -> "tv_home_next_up"
            key.startsWith("latest:") -> "tv_home_latest"
            else -> null
        }
        val targetSectionIndex = targetSectionKey?.let { sectionOrder.indexOf(it) }?.takeIf { it >= 0 }
        if (targetSectionIndex != null) {
            val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
            if (targetSectionIndex !in visibleIndices) {
                listState.scrollToItem(targetSectionIndex)
            }
        }
        var focused = false
        for (attempt in 0..3) {
            withFrameNanos {}
            if (runCatching { restoreRequester.requestFocus() }.isSuccess) {
                focused = true
                break
            }
        }
        if (!focused && targetSectionKey != null) {
            focused = runCatching { requesterForSection(targetSectionKey).requestFocus() }.isSuccess
        }
        if (!focused) {
            // Fall back to the first visible section in viewport rather than an offscreen Hero button.
            val firstVisibleKey = listState.layoutInfo.visibleItemsInfo
                .firstOrNull()
                ?.key as? String
            val fallbackKey = firstVisibleKey?.takeIf { it in sectionOrder } ?: sectionOrder.firstOrNull()
            if (fallbackKey != null) {
                runCatching { requesterForSection(fallbackKey).requestFocus() }
            }
        }
        onClearRestoreFocusKey()
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 32.dp, end = 40.dp, top = 28.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(contentEntryRequester)
            .focusGroup(),
    ) {
        if (featuredItem != null) {
            item(key = "tv_home_hero") {
                TvHomeHeroBanner(
                    serverUrl = state.serverUrl,
                    item = featuredItem,
                    isSyncing = state.isSyncing,
                    primaryButtonModifier = Modifier
                        .focusRequester(heroRequester)
                        .then(
                            if (restoreFocusKey == "hero:${featuredItem.id}") {
                                Modifier.focusRequester(restoreRequester)
                            } else {
                                Modifier
                            },
                        )
                        .tvHomeSectionVerticalNav("tv_home_hero")
                        .tvBridgeLeftToRail(activeRailRequester),
                    secondaryButtonModifier = Modifier.tvHomeSectionVerticalNav("tv_home_hero"),
                    onOpenDetail = {
                        onRememberFocusKey("hero:${featuredItem.id}")
                        onOpenDetail(featuredItem)
                    },
                    onRefresh = { controller.refresh() },
                )
            }
        } else {
            item(key = "tv_home_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (state.isSyncing) {
                            strings.tvPick("正在同步媒体库…", "Syncing libraries…", "ライブラリを同期中…")
                        } else {
                            strings.tvPick("欢迎使用 Aurefin TV", "Welcome to Aurefin TV", "Aurefin TV へようこそ")
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.onBackground,
                    )
                    state.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.error,
                        )
                    }
                    TvButton(
                        label = strings.refresh,
                        icon = Icons.Rounded.Refresh,
                        primary = true,
                        onClick = { controller.refresh() },
                        modifier = Modifier
                            .focusRequester(heroRequester)
                            .tvHomeSectionVerticalNav("tv_home_empty")
                            .tvBridgeLeftToRail(activeRailRequester),
                    )
                }
            }
        }

        if (state.continueWatching.isNotEmpty()) {
            item(key = "tv_home_continue") {
                TvHomeShelfHeader(title = strings.homeContinueWatching)
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRestorer(continueRequester)
                        .tvHomeSectionVerticalNav("tv_home_continue"),
                ) {
                    itemsIndexed(state.continueWatching, key = { _, it -> "cw_${it.id}" }) { index, item ->
                        val focusKey = "cw:${item.id}"
                        TvLandscapeCard(
                            serverUrl = state.serverUrl,
                            item = item,
                            onClick = {
                                onRememberFocusKey(focusKey)
                                onOpenDetail(item)
                            },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(continueRequester) else Modifier)
                                .then(
                                    if (restoreFocusKey == focusKey) {
                                        Modifier.focusRequester(restoreRequester)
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
                }
            }
        }

        if (state.nextUp.isNotEmpty()) {
            item(key = "tv_home_next_up") {
                TvHomeShelfHeader(title = strings.homeNextUp)
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRestorer(nextUpRequester)
                        .tvHomeSectionVerticalNav("tv_home_next_up"),
                ) {
                    itemsIndexed(state.nextUp, key = { _, it -> "nu_${it.id}" }) { index, item ->
                        val focusKey = "nu:${item.id}"
                        TvLandscapeCard(
                            serverUrl = state.serverUrl,
                            item = item,
                            onClick = {
                                onRememberFocusKey(focusKey)
                                onOpenDetail(item)
                            },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(nextUpRequester) else Modifier)
                                .then(
                                    if (restoreFocusKey == focusKey) {
                                        Modifier.focusRequester(restoreRequester)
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
                }
            }
        }

        if (state.libraries.isNotEmpty()) {
            item(key = "tv_home_libraries") {
                TvHomeShelfHeader(title = strings.navLibraries)
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRestorer(librariesRequester)
                        .tvHomeSectionVerticalNav("tv_home_libraries"),
                ) {
                    itemsIndexed(state.libraries, key = { _, it -> "lib_${it.id}" }) { index, lib ->
                        TvLibraryCard(
                            serverUrl = state.serverUrl,
                            library = lib,
                            onClick = { onOpenLibrary(lib) },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(librariesRequester) else Modifier)
                                .then(
                                    if (index == 0) {
                                        Modifier.tvBridgeLeftToRail(activeRailRequester)
                                    } else {
                                        Modifier
                                    },
                                ),
                        )
                    }
                }
            }
        }

        if (state.latestItems.isNotEmpty()) {
            item(key = "tv_home_latest") {
                TvHomeShelfHeader(title = strings.homeRecentlyAdded)
                Spacer(Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .focusRestorer(latestRequester)
                        .tvHomeSectionVerticalNav("tv_home_latest"),
                ) {
                    itemsIndexed(state.latestItems, key = { _, it -> "latest_${it.id}" }) { index, item ->
                        val focusKey = "latest:${item.id}"
                        TvPosterCard(
                            serverUrl = state.serverUrl,
                            item = item,
                            onClick = {
                                onRememberFocusKey(focusKey)
                                onOpenDetail(item)
                            },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(latestRequester) else Modifier)
                                .then(
                                    if (restoreFocusKey == focusKey) {
                                        Modifier.focusRequester(restoreRequester)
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
                }
            }
        }
    }
}

@Composable
private fun TvHomeShelfHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
    )
}

@Composable
private fun TvHomeHeroBanner(
    serverUrl: String,
    item: CachedMediaItem,
    isSyncing: Boolean,
    primaryButtonModifier: Modifier,
    secondaryButtonModifier: Modifier,
    onOpenDetail: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(264.dp)
            .clip(shape)
            .background(colors.surfaceContainerHigh),
    ) {
        val compactHero = maxWidth < 680.dp
        AurefinBackdropImage(
            serverUrl = serverUrl,
            itemId = item.backdropItemId ?: item.id,
            imageTag = item.backdropImageTag,
            fallbackPrimaryItemId = item.id,
            fallbackPrimaryTag = item.primaryImageTag,
            targetWidth = 800.dp,
            contentDescription = item.name,
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.88f),
                            Color.Black.copy(alpha = 0.52f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .widthIn(max = 640.dp)
                .fillMaxWidth(if (compactHero) 0.92f else 0.72f)
                .padding(if (compactHero) 20.dp else 32.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactHero) 8.dp else 10.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val meta = buildList {
                item.productionYear?.let { add(it.toString()) }
                item.officialRating?.takeIf { it.isNotBlank() }?.let { add(it) }
                item.communityRating?.let { add("★ ${String.format(Locale.US, "%.1f", it)}") }
                formatTvRuntime(item.runtimeTicks)?.let { add(it) }
            }.joinToString("  ·  ")

            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(4.dp))

            val strings = aurefinStrings()
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.focusGroup(),
            ) {
                TvButton(
                    label = strings.tvPick("查看详情", "View Details", "詳細を見る"),
                    icon = Icons.Rounded.PlayArrow,
                    primary = true,
                    onClick = onOpenDetail,
                    modifier = primaryButtonModifier,
                )
                TvButton(
                    label = if (isSyncing) strings.tvPick("刷新中…", "Refreshing…", "更新中…") else strings.refresh,
                    icon = Icons.Rounded.Refresh,
                    enabled = !isSyncing,
                    onClick = onRefresh,
                    modifier = secondaryButtonModifier,
                )
            }
        }
    }
}
