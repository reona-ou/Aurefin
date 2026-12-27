package dev.aurefin.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.hoverBleed
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Regression test for rail expand/collapse grid reflow:
 * [LibraryScreen] keeps placementSpec non-null outside scrolling so cards glide smoothly when
 * column count changes instead of teleporting (or fading out and back in) during rail width animation.
 */
@OptIn(ExperimentalComposeUiApi::class)
class LibraryGridPlacementResizeTest {

    @Composable
    private fun Harness(
        railExpanded: Boolean,
        placementSpecNonNull: Boolean,
        trackedIndex: Int = 5,
        bottomReflowBuffer: Dp = 0.dp,
    ) {
        val railProgress = remember { Animatable(1f) }
        LaunchedEffect(railExpanded) {
            railProgress.animateTo(if (railExpanded) 1f else 0f, AurefinMotion.railExpandSpring())
        }
        val placementSpring = remember { AurefinMotion.spatialPlacementSpring() }
        Box(modifier = Modifier.fillMaxSize().background(Color.White)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val railW = (84f + (224f - 84f) * railProgress.value).roundToInt()
                        val contentW = (constraints.maxWidth - railW).coerceAtLeast(0)
                        val p = measurable.measure(Constraints.fixed(contentW, constraints.maxHeight))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            p.placeRelative(railW, 0)
                        }
                    },
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isCompact = maxWidth < 680.dp
                    val hPad = if (isCompact) 16.dp else 28.dp
                    val gridState = rememberLazyGridState()
                    Box(modifier = Modifier.fillMaxSize().padding(horizontal = hPad, vertical = 20.dp)) {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.FixedSize(if (isCompact) 142.dp else 168.dp),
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
                                ),
                        ) {
                            items(items = (0 until 38).toList(), key = { it }) { idx ->
                                // Item #5 wraps row 2 col 1 <-> row 1 col 6; item #10 wraps offscreen row 3 col 1 <-> row 2 col 5.
                                val color = if (idx == trackedIndex) Color(0xFF00CC00) else Color(0xFF888888)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(252.dp)
                                        .animateItem(
                                            fadeInSpec = AurefinMotion.slowedTween(200),
                                            placementSpec = if (placementSpecNonNull) placementSpring else null,
                                            fadeOutSpec = AurefinMotion.slowedTween(140),
                                        )
                                        .background(color),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private class FrameStats(val maxStepPx: Double, val distinctPositions: Int, val minSaturation: Float)

    private fun measureTransition(
        name: String,
        placementSpecNonNull: Boolean,
        height: Int = 800,
        trackedIndex: Int = 5,
        bottomReflowBuffer: Dp = 0.dp,
    ): FrameStats {
        val width = 1360
        var railExpanded by mutableStateOf(true)
        val info = org.jetbrains.skia.ImageInfo(width, height, org.jetbrains.skia.ColorType.BGRA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL)
        val bitmap = org.jetbrains.skia.Bitmap().apply { allocPixels(info) }
        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = false) {
                Harness(railExpanded, placementSpecNonNull, trackedIndex, bottomReflowBuffer)
            }
        }
        val centers = mutableListOf<Pair<Float, Float>>()
        val saturations = mutableListOf<Float>()
        try {
            var nowNs = 0L
            for (f in 0 until 120) {
                val tMs = f * 16
                if (tMs == 496) railExpanded = false
                nowNs += 16_000_000L
                val img = scene.render(nowNs)
                img.readPixels(bitmap)
                if (tMs < 480 || tMs > 1700) continue
                val bytes = bitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: continue
                var minX = Int.MAX_VALUE; var maxX = Int.MIN_VALUE
                var minY = Int.MAX_VALUE; var maxY = Int.MIN_VALUE
                for (y in 30 until height - 20 step 2) {
                    for (x in 0 until width - 6 step 2) {
                        val i = (y * width + x) * 4
                        val b = bytes[i].toInt() and 0xFF
                        val g = bytes[i + 1].toInt() and 0xFF
                        val r = bytes[i + 2].toInt() and 0xFF
                        if (g > 170 && r < 90 && b < 90) {
                            if (x < minX) minX = x; if (x > maxX) maxX = x
                            if (y < minY) minY = y; if (y > maxY) maxY = y
                        }
                    }
                }
                if (minX < maxX) {
                    centers.add(((minX + maxX) / 2f).let { Pair(it, (minY + maxY) / 2f) })
                    var satSum = 0f; var n = 0
                    for (y in minY..maxY step 4) {
                        for (x in minX..maxX step 4) {
                            val i = (y * width + x) * 4
                            val b = bytes[i].toInt() and 0xFF
                            val g = bytes[i + 1].toInt() and 0xFF
                            val r = bytes[i + 2].toInt() and 0xFF
                            val mx = maxOf(r, maxOf(g, b)); val mn = minOf(r, minOf(g, b))
                            if (mx - mn > 30) { satSum += (mx - mn) / mx.toFloat(); n++ }
                        }
                    }
                    saturations.add(if (n > 0) satSum / n else 0f)
                }
            }
        } finally {
            scene.close()
        }
        var maxStep = 0.0
        for (i in 1 until centers.size) {
            val dx = (centers[i].first - centers[i - 1].first).toDouble()
            val dy = (centers[i].second - centers[i - 1].second).toDouble()
            maxStep = maxOf(maxStep, hypot(dx, dy))
        }
        val rounded = centers.map { (it.first / 8).roundToInt() to (it.second / 8).roundToInt() }.distinct().size
        return FrameStats(maxStep, rounded, saturations.minOrNull() ?: 0f)
    }

    @Test
    fun railResizeReflowGlidesSmoothlyWhenPlacementSpecStaysNonNull() {
        val stats = measureTransition("fixed_policy", placementSpecNonNull = true)
        println("[LibraryGridPlacementResizeTest] fixedPolicy: maxFrameStep=${stats.maxStepPx} distinct=${stats.distinctPositions} minSat=${stats.minSaturation}")
        assertTrue(stats.distinctPositions >= 6, "expected multi-frame glide on reflow, got ${stats.distinctPositions} buckets")
        assertTrue(stats.maxStepPx < 120.0, "expected no single-frame teleport on reflow, got maxFrameStep=${stats.maxStepPx}")
        assertTrue(stats.minSaturation >= 0.85f, "card should not fade out during rail reflow, minSat=${stats.minSaturation}")
    }

    @Test
    fun bottomRowOffscreenItemGlidesInInsteadOfPoppingWhenBuffered() {
        // 600px viewport shows 2 rows: at 5 cols, item #10 sits in off-screen row 3 col 1;
        // collapsing rail to 6 cols pulls item #10 into row 2 col 5. With bottomReflowBuffer,
        // row 3 stays in positionedItems so #10 glides diagonally up-right without fade-in pop.
        val stats = measureTransition(
            name = "bottom_row_buffered",
            placementSpecNonNull = true,
            height = 600,
            trackedIndex = 10,
            bottomReflowBuffer = 360.dp,
        )
        println("[LibraryGridPlacementResizeTest] bottomRowBuffered: maxFrameStep=${stats.maxStepPx} distinct=${stats.distinctPositions} minSat=${stats.minSaturation}")
        assertTrue(stats.distinctPositions >= 5, "expected multi-frame glide from offscreen row, got ${stats.distinctPositions} buckets")
        assertTrue(stats.minSaturation >= 0.85f, "bottom-row card should glide in at full opacity instead of fading in, minSat=${stats.minSaturation}")
    }
}
