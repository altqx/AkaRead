package app.akaread.ui.reader.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.hypot

data class LoupePlacement(
    val centerX: Float,
    val centerY: Float,
    val sourceX: Float,
    val sourceY: Float,
    val radiusPx: Float,
    val magnification: Float,
)

class MagnifyingLoupeController(
    magnification: Float = DEFAULT_MAGNIFICATION,
    private val radiusPx: Float = DEFAULT_RADIUS_PX,
    private val thumbOffsetPx: Float = DEFAULT_THUMB_OFFSET_PX,
    private val edgeMarginPx: Float = DEFAULT_EDGE_MARGIN_PX,
) {
    var magnification: Float = clampMagnification(magnification)
        set(value) {
            field = clampMagnification(value)
            currentPlacement = currentPlacement?.copy(magnification = field)
        }

    var currentPlacement: LoupePlacement? = null
        private set

    val isActive: Boolean
        get() = currentPlacement != null

    fun activate(
        touchX: Float,
        touchY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): LoupePlacement? {
        val placement =
            computeLoupePlacement(
                touchX = touchX,
                touchY = touchY,
                viewportWidth = viewportWidth,
                viewportHeight = viewportHeight,
                radiusPx = radiusPx,
                magnification = magnification,
                thumbOffsetPx = thumbOffsetPx,
                edgeMarginPx = edgeMarginPx,
            )
        currentPlacement = placement
        return placement
    }

    fun move(
        touchX: Float,
        touchY: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): LoupePlacement? {
        if (!isActive) return null
        return activate(touchX, touchY, viewportWidth, viewportHeight)
    }

    fun dismiss() {
        currentPlacement = null
    }

    companion object {
        const val MIN_MAGNIFICATION = 2.0f
        const val MAX_MAGNIFICATION = 3.0f
        const val DEFAULT_MAGNIFICATION = 2.5f
        const val DEFAULT_RADIUS_PX = 160f
        const val DEFAULT_THUMB_OFFSET_PX = 210f
        const val DEFAULT_EDGE_MARGIN_PX = 24f

        fun clampMagnification(value: Float): Float =
            if (!value.isFinite()) DEFAULT_MAGNIFICATION else value.coerceIn(MIN_MAGNIFICATION, MAX_MAGNIFICATION)

        fun computeLoupePlacement(
            touchX: Float,
            touchY: Float,
            viewportWidth: Float,
            viewportHeight: Float,
            radiusPx: Float = DEFAULT_RADIUS_PX,
            magnification: Float = DEFAULT_MAGNIFICATION,
            thumbOffsetPx: Float = DEFAULT_THUMB_OFFSET_PX,
            edgeMarginPx: Float = DEFAULT_EDGE_MARGIN_PX,
        ): LoupePlacement? {
            if (viewportWidth <= 0f || viewportHeight <= 0f || radiusPx <= 0f) return null
            if (!touchX.isFinite() || !touchY.isFinite()) return null

            val effectiveRadius = radiusPx.coerceAtMost(minOf(viewportWidth, viewportHeight) / 2f)
            val safeMargin = edgeMarginPx.coerceAtLeast(0f).coerceAtMost(
                ((minOf(viewportWidth, viewportHeight) - effectiveRadius * 2f) / 2f).coerceAtLeast(0f),
            )
            val minCenterX = safeMargin + effectiveRadius
            val maxCenterX = (viewportWidth - safeMargin - effectiveRadius).coerceAtLeast(minCenterX)
            val minCenterY = safeMargin + effectiveRadius
            val maxCenterY = (viewportHeight - safeMargin - effectiveRadius).coerceAtLeast(minCenterY)

            val sourceX = touchX.coerceIn(0f, viewportWidth)
            val sourceY = touchY.coerceIn(0f, viewportHeight)
            val offset = thumbOffsetPx.coerceAtLeast(effectiveRadius)

            var centerX = sourceX.coerceIn(minCenterX, maxCenterX)
            var centerY = sourceY - offset

            if (centerY < minCenterY) {
                val belowY = sourceY + offset
                if (belowY <= maxCenterY) {
                    centerY = belowY
                } else {
                    centerY = minCenterY
                    val lateralShift = offset
                    val rightCandidate = sourceX + lateralShift
                    val leftCandidate = sourceX - lateralShift
                    centerX =
                        when {
                            rightCandidate <= maxCenterX -> rightCandidate
                            leftCandidate >= minCenterX -> leftCandidate
                            else -> centerX
                        }
                }
            }

            centerX = centerX.coerceIn(minCenterX, maxCenterX)
            centerY = centerY.coerceIn(minCenterY, maxCenterY)

            if (hypot((centerX - sourceX).toDouble(), (centerY - sourceY).toDouble()) < effectiveRadius * 0.75) {
                val shiftedRight = sourceX + offset
                val shiftedLeft = sourceX - offset
                if (shiftedRight <= maxCenterX) {
                    centerX = shiftedRight
                } else if (shiftedLeft >= minCenterX) {
                    centerX = shiftedLeft
                }
            }

            return LoupePlacement(
                centerX = centerX,
                centerY = centerY,
                sourceX = sourceX,
                sourceY = sourceY,
                radiusPx = effectiveRadius,
                magnification = clampMagnification(magnification),
            )
        }
    }
}

class MagnifyingLoupeOverlayView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : View(context, attrs, defStyleAttr) {
        private var snapshot: Bitmap? = null
        private var shader: BitmapShader? = null
        private var placement: LoupePlacement? = null
        private val shaderMatrix = Matrix()

        private val lensPaint =
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        private val shadowPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(96, 0, 0, 0)
                style = Paint.Style.FILL
            }

        private val borderPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(230, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 3f * resources.displayMetrics.density
            }

        private val innerBorderPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 0, 0, 0)
                style = Paint.Style.STROKE
                strokeWidth = 1f * resources.displayMetrics.density
            }

        private val reticlePaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(160, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = 1.25f * resources.displayMetrics.density
            }

        fun updateSnapshot(sourceBitmap: Bitmap?) {
            snapshot?.let { if (!it.isRecycled && it !== sourceBitmap) it.recycle() }
            snapshot = sourceBitmap
            shader =
                sourceBitmap?.let { bmp ->
                    BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                }
            lensPaint.shader = shader
            invalidate()
        }

        fun updatePlacement(newPlacement: LoupePlacement?) {
            placement = newPlacement
            visibility = if (newPlacement != null) VISIBLE else GONE
            invalidate()
        }

        fun clear() {
            placement = null
            visibility = GONE
            lensPaint.shader = null
            shader = null
            snapshot?.let { if (!it.isRecycled) it.recycle() }
            snapshot = null
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val active = placement ?: return
            val activeShader = shader ?: return

            shaderMatrix.reset()
            shaderMatrix.postTranslate(-active.sourceX, -active.sourceY)
            shaderMatrix.postScale(active.magnification, active.magnification)
            shaderMatrix.postTranslate(active.centerX, active.centerY)
            activeShader.setLocalMatrix(shaderMatrix)

            val density = resources.displayMetrics.density
            canvas.drawCircle(active.centerX, active.centerY + 4f * density, active.radiusPx + 2f * density, shadowPaint)
            canvas.drawCircle(active.centerX, active.centerY, active.radiusPx, lensPaint)
            canvas.drawCircle(active.centerX, active.centerY, active.radiusPx, borderPaint)
            canvas.drawCircle(active.centerX, active.centerY, active.radiusPx - 2f * density, innerBorderPaint)

            val tick = 6f * density
            canvas.drawLine(active.centerX - tick, active.centerY, active.centerX + tick, active.centerY, reticlePaint)
            canvas.drawLine(active.centerX, active.centerY - tick, active.centerX, active.centerY + tick, reticlePaint)
        }

        override fun onDetachedFromWindow() {
            clear()
            super.onDetachedFromWindow()
        }
    }
