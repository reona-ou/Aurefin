package dev.aurefin.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.hoverBleed
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class LibraryGridResizeTest {

    @Test
    fun fixedSizeGridKeepsCardWidthAndHeightPixelConstantDuringRailWidthResize() {
        val width = 1000
        val height = 600
        var containerWidthDp by mutableStateOf(960f)

        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        var bytes = ByteArray(width * height * 4)

        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface),
                ) {
                    Box(
                        modifier = Modifier
                            .padding(start = 20.dp, top = 40.dp)
                            .width(Dp(containerWidthDp))
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        LazyVerticalGrid(
                            state = rememberLazyGridState(),
                            columns = GridCells.FixedSize(168.dp),
                            contentPadding = PaddingValues(start = 8.dp, top = 12.dp, end = 22.dp, bottom = 40.dp),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                        ) {
                            items((0 until 18).toList(), key = { it }) { idx ->
                                AurefinPosterCard(
                                    title = "Item $idx",
                                    subtitle = "2026",
                                    progressFraction = 0f,
                                    played = false,
                                    onClick = {},
                                ) {
                                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
                                }
                            }
                        }
                    }
                }
            }
        }

        try {
            var nowNs = 0L
            fun renderFrame(wDp: Float) {
                containerWidthDp = wDp
                nowNs += 16_000_000L
                val img = scene.render(nowNs)
                img.readPixels(bitmap)
                bytes = bitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: error("null pixels")
            }

            fun blue(x: Int, y: Int): Int = bytes[(y * width + x) * 4].toInt() and 0xFF

            // Warm up theme resolution
            repeat(30) { renderFrame(960f) }
            val bgBlue = blue(4, 4)
            val widths = mutableListOf<Int>()
            val heights = mutableListOf<Int>()

            // Simulate continuous rail width change: 960 -> 860 -> 960 in 2dp/frame steps
            val sequence = (960 downTo 860 step 2) + (860..960 step 2)
            for (w in sequence) {
                renderFrame(w.toFloat())
                val sampleRow = 160
                var left = -1
                var right = -1
                for (x in 0 until width - 40) {
                    if (abs(blue(x, sampleRow) - bgBlue) > 12) {
                        if (left < 0) left = x
                        right = x
                    } else if (left >= 0 && x > right + 4) {
                        break
                    }
                }
                var top = -1
                var bottom = -1
                val midX = left + 70
                for (y in 20 until height - 40) {
                    if (abs(blue(midX, y) - bgBlue) > 12) {
                        if (top < 0) top = y
                        bottom = y
                    } else if (top >= 0 && y > bottom + 4) {
                        break
                    }
                }
                widths.add(right - left + 1)
                heights.add(bottom - top + 1)
            }

            val minW = widths.minOrNull() ?: 0
            val maxW = widths.maxOrNull() ?: 0
            val minH = heights.minOrNull() ?: 0
            val maxH = heights.maxOrNull() ?: 0

            assertTrue(minW in 166..170, "expected fixed 168dp card width, got range $minW..$maxW")
            assertTrue(
                maxW - minW <= 1,
                "card width must stay pixel-constant during rail resize, observed range $minW..$maxW",
            )
            assertTrue(
                maxH - minH <= 1,
                "card height must stay pixel-constant during rail resize, observed range $minH..$maxH",
            )
        } finally {
            scene.close()
        }
    }
}
