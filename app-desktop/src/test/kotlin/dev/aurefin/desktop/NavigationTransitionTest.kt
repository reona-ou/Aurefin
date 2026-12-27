package dev.aurefin.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinNavigationRail
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.NavRailCollapsedWidth
import dev.aurefin.core.designsystem.NavRailDestination
import dev.aurefin.core.designsystem.NavRailExpandedWidth
import dev.aurefin.core.designsystem.NavRailMotionMath
import dev.aurefin.shared.AppRoute
import dev.aurefin.shared.baseTabKey
import dev.aurefin.shared.computeRenderedDetailStack
import dev.aurefin.shared.computeRenderedOverlayStack
import dev.aurefin.shared.resolveTabDirection
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NavigationTransitionTest {

    private fun sampleItem(id: String) = CachedMediaItem(
        id = id,
        serverId = "srv",
        parentId = "lib-1",
        itemType = "Movie",
        name = "Item $id",
        seriesName = null,
        seriesId = null,
        seasonNumber = null,
        episodeNumber = null,
        productionYear = 2025,
        communityRating = 8.5,
        officialRating = "PG-13",
        runtimeTicks = 3_600_000_000L,
        playbackPositionTicks = 0L,
        played = false,
        primaryImageTag = null,
        backdropImageTag = null,
        backdropItemId = null,
        videoResolution = "1080p",
        videoRange = "SDR",
        audioChannels = "5.1",
    )

    private fun sampleLib(id: String) = CachedLibraryView(
        id = id,
        serverId = "srv",
        name = "Lib $id",
        collectionType = "movies",
        imageTag = null,
        sortOrder = 0,
    )

    @Test
    fun tabDirectionFollowsSidebarOrder() {
        val libs = listOf("movies", "tv", "anime")
        assertEquals("home", baseTabKey(AppRoute.Home))
        assertEquals("search", baseTabKey(AppRoute.Search))
        assertEquals("favorites", baseTabKey(AppRoute.Favorites))
        assertEquals("lib:movies", baseTabKey(AppRoute.Library(sampleLib("movies"))))
        assertEquals("settings", baseTabKey(AppRoute.Settings))

        assertEquals(1, resolveTabDirection("home", "lib:movies", libs))
        assertEquals(1, resolveTabDirection("home", "search", libs))
        assertEquals(1, resolveTabDirection("home", "favorites", libs))
        assertEquals(1, resolveTabDirection("search", "favorites", libs))
        assertEquals(1, resolveTabDirection("search", "lib:movies", libs))
        assertEquals(-1, resolveTabDirection("favorites", "search", libs))
        assertEquals(-1, resolveTabDirection("lib:movies", "search", libs))
        assertEquals(1, resolveTabDirection("favorites", "lib:movies", libs))
        assertEquals(-1, resolveTabDirection("lib:movies", "favorites", libs))
        assertEquals(-1, resolveTabDirection("favorites", "home", libs))
        assertEquals(1, resolveTabDirection("favorites", "settings", libs))
        assertEquals(1, resolveTabDirection("lib:movies", "lib:anime", libs))
        assertEquals(1, resolveTabDirection("home", "settings", libs))
        assertEquals(1, resolveTabDirection("lib:anime", "settings", libs))
        assertEquals(-1, resolveTabDirection("lib:anime", "lib:tv", libs))
        assertEquals(-1, resolveTabDirection("lib:movies", "home", libs))
        assertEquals(-1, resolveTabDirection("settings", "lib:anime", libs))
        assertEquals(-1, resolveTabDirection("settings", "home", libs))
    }

    @Test
    fun renderedDetailStackPreservesNestedDetailsAndClosingTop() {
        val detailA = AppRoute.Detail(item = sampleItem("A"), previous = AppRoute.Home, navId = 1L)
        val detailB = AppRoute.Detail(item = sampleItem("B"), previous = detailA, navId = 2L)
        val detailA2 = AppRoute.Detail(item = sampleItem("A"), previous = detailB, navId = 3L)

        // Nested Detail push keeps A alive underneath B
        val stacked = computeRenderedDetailStack(listOf(detailA, detailB), closingDetail = null)
        assertEquals(listOf(1L, 2L), stacked.map { it.navId })

        // Popping B back to A keeps A underneath and B on top as closingDetail
        val poppingB = computeRenderedDetailStack(listOf(detailA), closingDetail = detailB)
        assertEquals(listOf(1L, 2L), poppingB.map { it.navId })

        // Re-opening same media item A with a new navId stays distinct from the lower A frame
        val repeatedItem = computeRenderedDetailStack(listOf(detailA, detailB), closingDetail = detailA2)
        assertEquals(listOf(1L, 2L, 3L), repeatedItem.map { it.navId })

        // Closing single Detail back to Home still renders the closing Detail for exit glide
        val closingLast = computeRenderedDetailStack(emptyList(), closingDetail = detailA)
        assertEquals(listOf(1L), closingLast.map { it.navId })
    }

    @Test
    fun renderedOverlayStackInterleavesPersonAndDetails() {
        val detailA = AppRoute.Detail(item = sampleItem("A"), previous = AppRoute.Home, navId = 1L)
        val person = AppRoute.Person(
            personId = "p1",
            initialName = "Actor",
            initialImageTag = "tag",
            initialRole = "Actor",
            previous = detailA,
            navId = 2L,
        )
        val detailB = AppRoute.Detail(item = sampleItem("B"), previous = person, navId = 3L)

        // Detail -> Person -> Detail keeps all three layers alive in order
        val stacked = computeRenderedOverlayStack(listOf(detailA, person, detailB), closingOverlay = null)
        assertEquals(listOf(1L, 2L, 3L), stacked.map { it.navId })
        assertTrue(stacked[1] is AppRoute.Person)

        // Popping DetailB back to Person glides DetailB out above Person
        val poppingDetail = computeRenderedOverlayStack(listOf(detailA, person), closingOverlay = detailB)
        assertEquals(listOf(1L, 2L, 3L), poppingDetail.map { it.navId })
        assertTrue(poppingDetail[1] is AppRoute.Person)

        // Popping Person back to DetailA glides Person out above DetailA
        val poppingPerson = computeRenderedOverlayStack(listOf(detailA), closingOverlay = person)
        assertEquals(listOf(1L, 2L), poppingPerson.map { it.navId })
        assertTrue(poppingPerson.last() is AppRoute.Person)

        // Detail-only projection still yields just details
        assertEquals(
            listOf(1L, 3L),
            computeRenderedOverlayStack(listOf(detailA, person, detailB), null)
                .filterIsInstance<AppRoute.Detail>()
                .map { it.navId },
        )
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun navigationRailExpandsAndCollapsesSmoothlyInHeadlessComposeScene() {
        val destinations = persistentListOf(
            NavRailDestination("home", "首页", Icons.Rounded.Home),
            NavRailDestination("lib:movies", "电影", Icons.Rounded.Movie),
            NavRailDestination("lib:tv", "剧集", Icons.Rounded.Tv),
        )
        var expandedState by mutableStateOf(true)
        var selectedState by mutableStateOf("home")
        val observedWidths = mutableListOf<Int>()

        val scene = ImageComposeScene(width = 1280, height = 720) {
            AurefinTheme(darkTheme = true) {
                val progress = remember { Animatable(1f) }
                LaunchedEffect(expandedState) {
                    progress.animateTo(
                        targetValue = if (expandedState) 1f else 0f,
                        animationSpec = AurefinMotion.railExpandSpring(),
                    )
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    AurefinNavigationRail(
                        destinations = destinations,
                        selectedId = selectedState,
                        expanded = expandedState,
                        expandProgress = { progress.value },
                        onSelect = { selectedState = it },
                        modifier = Modifier.onSizeChanged { observedWidths += it.width },
                    )
                }
            }
        }

        try {
            var nowNs = 0L
            val frameStepNs = 16_000_000L // ~60fps

            // Settle initial expanded frame
            scene.render(nowNs)
            nowNs += frameStepNs
            scene.render(nowNs)
            val initialWidth = observedWidths.last()
            assertEquals(NavRailExpandedWidth.value.toInt(), initialWidth)

            // Trigger collapse and render 64 frames (~1024ms, budget accounts for slowed spring stiffness)
            observedWidths.clear()
            expandedState = false
            repeat(64) {
                nowNs += frameStepNs
                scene.render(nowNs)
            }
            val collapsedWidth = observedWidths.last()
            assertEquals(NavRailCollapsedWidth.value.toInt(), collapsedWidth)
            assertTrue(
                observedWidths.distinct().size >= 5,
                "expected smooth multi-frame collapse, got widths=$observedWidths",
            )
            assertTrue(
                observedWidths.all { it in collapsedWidth..initialWidth },
                "rail width must never overshoot bounds during collapse: $observedWidths",
            )

            // Switch selection and re-expand
            observedWidths.clear()
            selectedState = "lib:movies"
            expandedState = true
            repeat(64) {
                nowNs += frameStepNs
                scene.render(nowNs)
            }
            val reExpandedWidth = observedWidths.last()
            assertEquals(NavRailExpandedWidth.value.toInt(), reExpandedWidth)
            assertTrue(
                observedWidths.distinct().size >= 5,
                "expected smooth multi-frame expand, got widths=$observedWidths",
            )
            assertTrue(
                observedWidths.all { it in collapsedWidth..initialWidth },
                "rail width must never overshoot bounds during expand: $observedWidths",
            )
        } finally {
            scene.close()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun railAndContentPaneStayPixelLockedWithZeroRightEdgeClipping() {
        val totalW = 960
        val destinations = persistentListOf(
            NavRailDestination("home", "首页", Icons.Rounded.Home),
            NavRailDestination("lib:movies", "电影", Icons.Rounded.Movie),
        )
        val mockItems = (1..24).map { "item-$it" }
        var expandedState by mutableStateOf(true)
        var lastRailW = -1
        var lastContentW = -1
        var lastContentX = -1
        val frameChecks = mutableListOf<Triple<Int, Int, Int>>()

        val scene = ImageComposeScene(width = totalW, height = 620) {
            AurefinTheme(darkTheme = true) {
                val railProgress = remember { Animatable(1f) }
                LaunchedEffect(expandedState) {
                    railProgress.animateTo(
                        targetValue = if (expandedState) 1f else 0f,
                        animationSpec = AurefinMotion.railExpandSpring(),
                    )
                }
                Layout(
                    modifier = Modifier.fillMaxSize(),
                    content = {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 168.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(mockItems, key = { it }) { id ->
                                AurefinPosterCard(
                                    title = "测试影片 $id",
                                    subtitle = "2025",
                                    progressFraction = 0f,
                                    played = false,
                                    onClick = {},
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = null,
                                        placementSpec = AurefinMotion.spatialPlacementSpring(),
                                        fadeOutSpec = null,
                                    ),
                                ) {}
                            }
                        }
                        AurefinNavigationRail(
                            destinations = destinations,
                            selectedId = "home",
                            expanded = expandedState,
                            expandProgress = { railProgress.value },
                            onSelect = {},
                            modifier = Modifier.onSizeChanged { lastRailW = it.width },
                        )
                    },
                ) { measurables, constraints ->
                    val collapsedPx = NavRailCollapsedWidth.toPx()
                    val expandedPx = NavRailExpandedWidth.toPx()
                    val railW = NavRailMotionMath.interpolateWidthPx(
                        collapsedPx,
                        expandedPx,
                        railProgress.value,
                    ).roundToInt().coerceIn(0, constraints.maxWidth)
                    val contentW = (constraints.maxWidth - railW).coerceAtLeast(0)
                    lastContentX = railW
                    lastContentW = contentW
                    val railPlaceable = measurables[1].measure(Constraints.fixed(railW, constraints.maxHeight))
                    val contentPlaceable = measurables[0].measure(Constraints.fixed(contentW, constraints.maxHeight))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        contentPlaceable.placeRelative(railW, 0)
                        railPlaceable.placeRelative(0, 0)
                    }
                }
            }
        }

        try {
            var nowNs = 0L
            val stepNs = 16_000_000L
            scene.render(nowNs)
            nowNs += stepNs
            scene.render(nowNs)
            frameChecks += Triple(lastRailW, lastContentX, lastContentW)

            // Collapse across 64 frames (with 3->4 column reflow, budget covers slowed spring) then re-expand
            expandedState = false
            repeat(64) {
                nowNs += stepNs
                scene.render(nowNs)
                frameChecks += Triple(lastRailW, lastContentX, lastContentW)
            }
            val collapseDistinctContentW = frameChecks.map { it.third }.distinct().size
            assertTrue(
                collapseDistinctContentW >= 8,
                "expected smooth multi-frame content width transition during collapse, got $collapseDistinctContentW distinct widths",
            )
            assertEquals(NavRailCollapsedWidth.value.toInt(), frameChecks.last().first)

            // Re-expand and interrupt check
            expandedState = true
            repeat(64) {
                nowNs += stepNs
                scene.render(nowNs)
                frameChecks += Triple(lastRailW, lastContentX, lastContentW)
            }

            frameChecks.forEach { (railW, contentX, contentW) ->
                assertEquals(railW, contentX, "content left edge must match rail right edge")
                assertEquals(totalW, railW + contentW, "rail + content must equal exact viewport width")
            }
            assertEquals(NavRailExpandedWidth.value.toInt(), frameChecks.last().first)
        } finally {
            scene.close()
        }
    }
}

