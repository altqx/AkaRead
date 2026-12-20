package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Draws a tall webtoon page as stacked bitmap strips so it never becomes one oversized GPU texture.
 * Ignores all touch events because the webtoon viewer owns scrolling and zoom gestures.
 */
class WebtoonStripImageView(
    context: Context,
) : View(context) {
    class StripsImage(
        val strips: List<Bitmap>,
        val width: Int = strips.firstOrNull()?.width ?: 0,
        val height: Int = strips.sumOf { it.height },
    ) {
        val totalBytes: Long = strips.sumOf { it.allocationByteCount.toLong() }

        fun recycle() {
            strips.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private var strips: List<Bitmap> = emptyList()
    private var stripHeights: List<Int> = emptyList()
    private var allocatedBytes = 0L
    private var imageWidth = 0
    private var imageHeight = 0

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clipRect = Rect()
    private val dstRect = Rect()

    var colorFilter: ColorFilter?
        get() = paint.colorFilter
        set(value) {
            paint.colorFilter = value
            invalidate()
        }

    var onReload: (() -> Unit)? = null

    private var isReleasedOffScreen = false

    fun setImage(image: StripsImage) {
        releaseStrips()
        isReleasedOffScreen = false
        strips = image.strips
        stripHeights = image.strips.map { it.height }
        allocatedBytes = image.totalBytes
        imageWidth = image.width
        imageHeight = image.height
        requestLayout()
        invalidate()
    }

    fun recycle() {
        releaseStrips()
        isReleasedOffScreen = false
        onReload = null
        imageWidth = 0
        imageHeight = 0
        requestLayout()
    }

    // RecycledViewPool keeps pages attached-free in memory; preserve measured size so scroll offset does not jump.
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (shouldEvictOffScreen(allocatedBytes)) {
            releaseStrips()
            isReleasedOffScreen = true
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isReleasedOffScreen) {
            isReleasedOffScreen = false
            onReload?.invoke()
        }
    }

    private fun releaseStrips() {
        val released = strips
        strips = emptyList()
        stripHeights = emptyList()
        allocatedBytes = 0L
        released.forEach { if (!it.isRecycled) it.recycle() }
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(width, computeScaledHeight(width, imageWidth, imageHeight))
    }

    override fun onDraw(canvas: Canvas) {
        if (imageWidth <= 0 || strips.isEmpty()) return
        canvas.getClipBounds(clipRect)

        val range = visibleStripRange(stripHeights, imageWidth, width, clipRect.top, clipRect.bottom)
        if (range.isEmpty()) return

        var srcTop = 0
        for (i in 0 until range.first) {
            srcTop += stripHeights[i]
        }

        val scale = width.toFloat() / imageWidth
        for (i in range) {
            val strip = strips[i]
            val stripHeight = stripHeights[i]
            val top = (srcTop * scale).roundToInt()
            srcTop += stripHeight
            val bottom = (srcTop * scale).roundToInt()
            if (strip.isRecycled) continue
            dstRect.set(0, top, width, bottom)
            canvas.drawBitmap(strip, null, dstRect, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = false
}
