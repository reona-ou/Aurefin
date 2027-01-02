package dev.aurefin.core.player.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.media3.common.util.Size
import io.github.peerless2012.ass.AssFrame
import io.github.peerless2012.ass.AssRender
import io.github.peerless2012.ass.AssTexType
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.executor.AssExecutor
import kotlin.math.abs

/**
 * Pure vertical span `[top, bottom]` (in render frame pixels) of an ASS glyph/texture element.
 */
data class AssVerticalSpan(
    val top: Float,
    val bottom: Float,
)

/**
 * Classifies each ASS texture element as belonging to a bottom-region dialogue cluster vs.
 * a top/center/full-frame subtitle or positioned typesetting element.
 *
 * Nearby vertical spans (within [clusterGapFraction] of [frameHeight]) are merged into clusters
 * so multi-line bilingual dialogue and its outline/shadow layers move together cleanly, while
 * top translator notes, OP/ED lyrics, center signs, and tall full-frame effects remain anchored.
 */
fun classifyBottomRegionAssIndices(
    spans: List<AssVerticalSpan>,
    frameHeight: Float,
    minClusterTopFraction: Float = 0.50f,
    minClusterBottomFraction: Float = 0.72f,
    clusterGapFraction: Float = 0.045f,
): BooleanArray {
    val result = BooleanArray(spans.size)
    if (spans.isEmpty() || frameHeight <= 0f) return result

    val gapPx = frameHeight * clusterGapFraction
    val minTopPx = frameHeight * minClusterTopFraction
    val minBottomPx = frameHeight * minClusterBottomFraction

    // Sort indices by span top so overlapping/adjacent glyphs merge in a single pass.
    val order = spans.indices.sortedWith(
        compareBy<Int>({ spans[it].top }, { spans[it].bottom }),
    )

    var clusterStartPos = 0
    var clusterTop = spans[order[0]].top
    var clusterBottom = spans[order[0]].bottom

    fun flushCluster(startPos: Int, endPosExclusive: Int, top: Float, bottom: Float) {
        val isBottomCluster = top >= minTopPx && bottom >= minBottomPx
        if (!isBottomCluster) return
        for (p in startPos until endPosExclusive) {
            result[order[p]] = true
        }
    }

    for (pos in 1 until order.size) {
        val span = spans[order[pos]]
        if (span.top <= clusterBottom + gapPx) {
            if (span.bottom > clusterBottom) {
                clusterBottom = span.bottom
            }
        } else {
            flushCluster(clusterStartPos, pos, clusterTop, clusterBottom)
            clusterStartPos = pos
            clusterTop = span.top
            clusterBottom = span.bottom
        }
    }
    flushCluster(clusterStartPos, order.size, clusterTop, clusterBottom)
    return result
}

/**
 * Hardware-accelerated Canvas ASS subtitle overlay driven by libass ([AssHandler]).
 *
 * Unlike shifting the whole view with `translationY`, [setBottomLiftPx] selectively lifts ONLY
 * bottom-region subtitle clusters to clear the player OSD while keeping top notes, OP/ED lyrics,
 * center signs, and full-frame ASS typesetting pinned to their exact video coordinates.
 */
class BottomAwareAssSubtitleView @JvmOverloads constructor(
    context: Context,
    private val assHandler: AssHandler,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private data class RenderedAssSnapshot(
        val frame: AssFrame,
        val bottomMask: BooleanArray,
        val renderWidth: Int,
        val renderHeight: Int,
    )

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
    }
    private val dstRect = RectF()

    private var assExecutor: AssExecutor? = null
    @Volatile
    private var isAttached: Boolean = false
    @Volatile
    private var snapshot: RenderedAssSnapshot? = null
    @Volatile
    private var renderSize: Size = Size.ZERO
    private var bottomLiftPx: Float = 0f

    private val invalidateCallback = Runnable {
        if (isAttachedToWindow) {
            invalidate()
        }
    }

    private val assRenderCallback: (AssFrame?) -> Unit = { frame ->
        if (!isAttached) {
            // View detached while frame was in flight; drop without retaining bitmaps.
        } else if (frame == null) {
            snapshot = null
            post(invalidateCallback)
        } else {
            val currentRenderSize = renderSize
            val rWidth = currentRenderSize.width.takeIf { it > 0 } ?: width
            val rHeight = currentRenderSize.height.takeIf { it > 0 } ?: height
            val existing = snapshot
            if (frame.changed == 0 && existing != null && existing.renderHeight == rHeight) {
                // Identical frame at the same render resolution — skip re-upload and redraw.
            } else {
                val images = frame.images.orEmpty()
                val spans = ArrayList<AssVerticalSpan>(images.size)
                for (tex in images) {
                    tex.bitmap?.prepareToDraw()
                    val h = tex.bitmap?.height ?: tex.h
                    spans.add(AssVerticalSpan(top = tex.y.toFloat(), bottom = (tex.y + h).toFloat()))
                }
                val mask = if (rHeight > 0) {
                    classifyBottomRegionAssIndices(spans = spans, frameHeight = rHeight.toFloat())
                } else {
                    BooleanArray(images.size)
                }
                snapshot = RenderedAssSnapshot(
                    frame = frame,
                    bottomMask = mask,
                    renderWidth = rWidth,
                    renderHeight = rHeight,
                )
                post(invalidateCallback)
            }
        }
    }

    init {
        setWillNotDraw(false)
    }

    fun setBottomLiftPx(liftPx: Float) {
        val clamped = liftPx.coerceAtLeast(0f)
        if (abs(clamped - bottomLiftPx) >= 0.25f || (clamped == 0f && bottomLiftPx != 0f)) {
            bottomLiftPx = clamped
            if (isAttachedToWindow) {
                invalidate()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            renderSize = assHandler.computeRenderSize(w, h)
            assHandler.render?.setFrameSize(renderSize.width, renderSize.height)
            requestRender(assHandler.videoTime)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isAttached = true
        bindRender(assHandler.render)
        assHandler.renderCallback = { render -> bindRender(render) }
        assHandler.videoTimeCallback = { timeMs -> requestRender(timeMs) }
    }

    override fun onDetachedFromWindow() {
        isAttached = false
        assHandler.videoTimeCallback = null
        assHandler.renderCallback = null
        assExecutor?.shutdown()
        assExecutor = null
        removeCallbacks(invalidateCallback)
        snapshot = null
        super.onDetachedFromWindow()
    }

    private fun bindRender(render: AssRender?) {
        assExecutor?.shutdown()
        assExecutor = null
        if (render != null) {
            if (renderSize.width > 0 && renderSize.height > 0) {
                render.setFrameSize(renderSize.width, renderSize.height)
            }
            assExecutor = AssExecutor(render)
            requestRender(assHandler.videoTime)
        }
    }

    private fun requestRender(timeMs: Long) {
        assExecutor?.asyncRenderFrame(timeMs, AssTexType.BITMAP_ALPHA, assRenderCallback)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val current = snapshot ?: return
        val images = current.frame.images ?: return
        if (images.isEmpty()) return

        val scaleX = if (current.renderWidth > 0) width.toFloat() / current.renderWidth else 1f
        val scaleY = if (current.renderHeight > 0) height.toFloat() / current.renderHeight else 1f
        val unitScale = scaleX == 1f && scaleY == 1f
        val lift = bottomLiftPx
        val mask = current.bottomMask

        for (i in images.indices) {
            val tex = images[i]
            val bmp = tex.bitmap ?: continue
            val r = (tex.color shr 24) and 0xFF
            val g = (tex.color shr 16) and 0xFF
            val b = (tex.color shr 8) and 0xFF
            val a = (255 - tex.color) and 0xFF
            paint.color = (a shl 24) or (r shl 16) or (g shl 8) or b

            val shouldLift = lift > 0f && i < mask.size && mask[i]
            val yOffset = if (shouldLift) -lift else 0f

            if (unitScale) {
                canvas.drawBitmap(bmp, tex.x.toFloat(), tex.y.toFloat() + yOffset, paint)
            } else {
                val left = tex.x * scaleX
                val top = tex.y * scaleY + yOffset
                val right = (tex.x + bmp.width) * scaleX
                val bottom = (tex.y + bmp.height) * scaleY + yOffset
                dstRect.set(left, top, right, bottom)
                canvas.drawBitmap(bmp, null, dstRect, paint)
            }
        }
    }
}
