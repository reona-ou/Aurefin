package dev.aurefin.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.hoverBleed
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class FirstRowHoverBleedTest {

    @Test
    fun firstRowCardHoverScaleIsNotClippedAtGridTopViewportEdge() {
        val width = 560
        val height = 520
        val gridTopOffsetDp = 40f

        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        var bytes = ByteArray(width * height * 4)

        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = true) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(start = 20.dp, top = gridTopOffsetDp.dp, end = 20.dp, bottom = 20.dp),
                ) {
                    val gs = rememberLazyGridState()
                    LazyVerticalGrid(
                        state = gs,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 8.dp, top = 12.dp, end = 22.dp, bottom = 40.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .hoverBleed(verticalBleed = 12.dp, horizontalBleed = 8.dp),
                    ) {
                        items((0 until 6).toList(), key = { it }) { idx ->
                            AurefinPosterCard(
                                title = "Item $idx",
                                subtitle = "2026",
                                progressFraction = 0f,
                                played = false,
                                onClick = {},
                                modifier = Modifier.padding(end = 16.dp),
                            ) {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest))
                            }
                        }
                    }
                }
            }
        }

        try {
            var nowNs = 0L
            fun renderFrames(n: Int) {
                repeat(n) {
                    nowNs += 16_000_000L
                    val img = scene.render(nowNs)
                    img.readPixels(bitmap)
                    bytes = bitmap.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: error("null pixels")
                }
            }

            fun blue(x: Int, y: Int): Int = bytes[(y * width + x) * 4].toInt() and 0xFF

            fun savePng(name: String) {
                val argb = IntArray(width * height)
                for (i in argb.indices) {
                    val b = bytes[i * 4].toInt() and 0xFF
                    val g = bytes[i * 4 + 1].toInt() and 0xFF
                    val r = bytes[i * 4 + 2].toInt() and 0xFF
                    argb[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
                val out = File("build/$name.png")
                out.parentFile.mkdirs()
                val bi = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
                bi.setRGB(0, 0, width, height, argb, 0, width)
                ImageIO.write(bi, "png", out)
            }

            renderFrames(45)
            savePng("hover-first-row-rest")

            // Column center of first card: window x = 20 (outer pad) - 8 (bleed shift) + 8 (contentPad) + ~80 (half card)
            // Find resting left/top border of card 0 along row and column near expected area.
            val bgBlue = blue(4, 4)
            val midRow = 180
            var restLeftX = -1
            for (x in 0 until width / 3) {
                if (abs(blue(x, midRow) - bgBlue) > 15) { restLeftX = x; break }
            }
            assertTrue(restLeftX > 0, "card 0 left edge should be visible")

            val midCol = restLeftX + 70
            var restTopY = -1
            for (y in 20..midRow) {
                if (abs(blue(midCol, y) - bgBlue) > 15) { restTopY = y; break }
            }
            assertTrue(restTopY > 0, "card 0 top edge should be visible, got $restTopY")
            val cardBodyBlue = blue(midCol, restTopY + 80)
            val brightBorderThreshold = cardBodyBlue + 80
            // Outer position should match original grid top padding (40dp at density 1) within 3px
            assertTrue(abs(restTopY - 40f) <= 3f, "hoverBleed must preserve exact outer item position, expected ~40 got $restTopY")

            // Hover inside first card to drive scale -> 1.028.
            // Send an entry Move followed by a >= 2px Move so AurefinPosterCard's scroll-safe hover
            // intent activates deterministically under ImageComposeScene's virtual frame clock.
            scene.sendPointerEvent(PointerEventType.Move, Offset(midCol.toFloat(), (restTopY + 110).toFloat()))
            scene.sendPointerEvent(PointerEventType.Move, Offset(midCol.toFloat() + 6f, (restTopY + 114).toFloat()))
            renderFrames(55)
            savePng("hover-first-row-hover")

            // Find topmost bright hovered primary border pixel along card horizontal center
            var hoverTopY = -1
            for (y in 5..midRow) {
                if (blue(midCol, y) >= brightBorderThreshold) { hoverTopY = y; break }
            }
            assertTrue(hoverTopY > 0, "hovered border should be drawn at top")
            // Hover scale 1.028 must have expanded card top UP above resting top (not sliced at viewport edge)
            assertTrue(
                hoverTopY <= restTopY - 2,
                "hovered card top must expand upward past resting top (bleed working), hoverTopY=$hoverTopY restTopY=$restTopY",
            )

            // Rounded corner intact: on the outermost top border row, pixels near the far-left edge must be
            // EMPTY (transparent background), proving corners were NOT squared off by a flat clip.
            var hoverLeftBorderX = -1
            val leftSampleRow = hoverTopY + 70
            for (x in 0 until width / 3) {
                if (blue(x, leftSampleRow) >= brightBorderThreshold) { hoverLeftBorderX = x; break }
            }
            assertTrue(hoverLeftBorderX > 0, "hovered left border should be drawn")
            var nonBgInLeftCornerZone = 0
            for (x in hoverLeftBorderX..(hoverLeftBorderX + 6)) {
                if (blue(x, hoverTopY) >= brightBorderThreshold - 40) nonBgInLeftCornerZone++
            }
            assertTrue(
                nonBgInLeftCornerZone == 0,
                "top-left rounded corner must be curved, not squared/clipped flat (found $nonBgInLeftCornerZone bright pixels at outer corner zone)",
            )
        } finally {
            scene.close()
        }
    }
}
