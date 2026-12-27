package dev.aurefin.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.designsystem.AurefinTheme
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class)
class LibraryShortcutCardRenderTest {

    @Test
    fun pressedAndFocusedCardRendersFullInsetBorderWithoutCornerClipping() {
        val width = 480
        val height = 200
        val library = CachedLibraryView(
            id = "lib-anime",
            serverId = "srv-1",
            name = "ANIME",
            collectionType = "tvshows",
            imageTag = null,
            sortOrder = 0,
        )

        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
        val bitmap = Bitmap().apply { allocPixels(info) }
        var bytes = ByteArray(width * height * 4)

        val scene = ImageComposeScene(width = width, height = height) {
            AurefinTheme(darkTheme = true) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(40.dp),
                ) {
                    LibraryShortcutCard(library = library, onClick = {})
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

            renderFrames(45)
            // First click grants keyboard focus; second press holds pressed=true (corner -> 12dp, scale -> 0.958)
            val cx = width / 2f
            val cy = height / 2f
            scene.sendPointerEvent(PointerEventType.Press, Offset(cx, cy))
            renderFrames(2)
            scene.sendPointerEvent(PointerEventType.Release, Offset(cx, cy))
            renderFrames(4)
            scene.sendPointerEvent(PointerEventType.Press, Offset(cx, cy))
            renderFrames(60)

            // Export pressed+focused preview PNG for visual inspection
            val argb = IntArray(width * height)
            for (i in argb.indices) {
                val b = bytes[i * 4].toInt() and 0xFF
                val g = bytes[i * 4 + 1].toInt() and 0xFF
                val r = bytes[i * 4 + 2].toInt() and 0xFF
                val a = bytes[i * 4 + 3].toInt() and 0xFF
                argb[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            val out = File("build/library-shortcut-pressed.png")
            out.parentFile.mkdirs()
            val bi = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
            bi.setRGB(0, 0, width, height, argb, 0, width)
            ImageIO.write(bi, "png", out)

            // Background blue channel is ~24; primary focus border blue is ~255.
            // Under pressScale=0.958 the outermost pixel is subpixel-antialiased with background, so assert
            // that the full-strength stroke (blue >= 230) exists within 4px inside the outer boundary on
            // all four straight edges (a half-clipped outer-half-only stroke cannot satisfy this).
            fun maxBlueAlongRow(y: Int, xStart: Int, xEnd: Int): Int {
                var best = 0
                for (x in minOf(xStart, xEnd)..maxOf(xStart, xEnd)) {
                    val b = bytes[(y * width + x) * 4].toInt() and 0xFF
                    if (b > best) best = b
                }
                return best
            }

            fun maxBlueAlongCol(x: Int, yStart: Int, yEnd: Int): Int {
                var best = 0
                for (y in minOf(yStart, yEnd)..maxOf(yStart, yEnd)) {
                    val b = bytes[(y * width + x) * 4].toInt() and 0xFF
                    if (b > best) best = b
                }
                return best
            }

            val rowMid = cy.roundToInt()
            val colMid = cx.roundToInt()

            var leftOuterX = -1
            for (x in 0 until width / 2) {
                if (maxBlueAlongRow(rowMid, x, x) > 160) {
                    leftOuterX = x
                    break
                }
            }
            var rightOuterX = -1
            for (x in width - 1 downTo width / 2) {
                if (maxBlueAlongRow(rowMid, x, x) > 160) {
                    rightOuterX = x
                    break
                }
            }
            var topOuterY = -1
            for (y in 0 until height / 2) {
                if (maxBlueAlongCol(colMid, y, y) > 160) {
                    topOuterY = y
                    break
                }
            }
            var bottomOuterY = -1
            for (y in height - 1 downTo height / 2) {
                if (maxBlueAlongCol(colMid, y, y) > 160) {
                    bottomOuterY = y
                    break
                }
            }

            assertTrue(leftOuterX > 0, "left focus ring must be drawn")
            assertTrue(rightOuterX in (leftOuterX + 40) until width, "right focus ring must be drawn")
            assertTrue(topOuterY > 0 && bottomOuterY > topOuterY + 20, "top and bottom focus rings must be drawn")

            assertTrue(maxBlueAlongRow(rowMid, leftOuterX, leftOuterX + 4) >= 230, "left ring stroke clipped")
            assertTrue(maxBlueAlongRow(rowMid, rightOuterX, rightOuterX - 4) >= 230, "right ring stroke clipped")
            assertTrue(maxBlueAlongCol(colMid, topOuterY, topOuterY + 4) >= 230, "top ring stroke clipped")
            assertTrue(maxBlueAlongCol(colMid, bottomOuterY, bottomOuterY - 4) >= 230, "bottom ring stroke clipped")
        } finally {
            scene.close()
        }
    }
}
