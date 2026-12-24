package app.akaread.ui.reader.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class BookCurlRenderConfig(
    val enabled: Boolean = false,
    val isReversed: Boolean = false,
    val isDoublePage: Boolean = false,
    val intensity: Float = 0.55f,
    val paperBacksideColor: Int = Color.rgb(247, 245, 240),
    val pageColorFilter: ColorFilter? = null,
)

/**
 * Hardware-accelerated Apple Books style cylindrical page-curl renderer for [Pager].
 *
 * Uses a 5-pass painter-ordered pipeline with [Canvas.drawBitmapMesh] (hardware-accelerated
 * with per-vertex colors since API 18) and pre-allocated buffers/shaders so active turns
 * incur zero per-frame allocations and idle reading holds zero snapshot memory.
 */
class BookCurlRenderer {
    private val frontVerts = FloatArray(BookCurlGeometry.VERTEX_COUNT * 2)
    private val frontColors = IntArray(BookCurlGeometry.VERTEX_COUNT)
    private val backVerts = FloatArray(BookCurlGeometry.VERTEX_COUNT * 2)
    private val backColors = IntArray(BookCurlGeometry.VERTEX_COUNT)

    private val baseBitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val frontMeshPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val backMeshPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val captureLayerPaint = Paint()

    private val shaderMatrix = Matrix()
    private val clipPath = Path()
    private val srcRect = Rect()
    private val dstRect = Rect()

    private val castShadowGradient =
        LinearGradient(
            0f,
            0f,
            1f,
            0f,
            intArrayOf(
                Color.argb(255, 0, 0, 0),
                Color.argb(115, 0, 0, 0),
                Color.argb(28, 0, 0, 0),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.28f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )

    private val backShadowGradient =
        LinearGradient(
            0f,
            0f,
            1f,
            0f,
            intArrayOf(
                Color.argb(255, 0, 0, 0),
                Color.argb(90, 0, 0, 0),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )

    private val crestSheenGradient =
        LinearGradient(
            0f,
            0f,
            1f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(220, 255, 255, 255),
                Color.argb(90, 255, 255, 255),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.35f, 0.65f, 1f),
            Shader.TileMode.CLAMP,
        )

    private val spineCreaseGradient =
        LinearGradient(
            0f,
            0f,
            1f,
            0f,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(120, 0, 0, 0),
                Color.argb(165, 0, 0, 0),
                Color.argb(120, 0, 0, 0),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.35f, 0.5f, 0.65f, 1f),
            Shader.TileMode.CLAMP,
        )

    private var cachedPaperColor: Int = Int.MIN_VALUE
    private var paperWashColorFilter: ColorMatrixColorFilter? = null

    private var leftBitmap: Bitmap? = null
    private var rightBitmap: Bitmap? = null
    private var leftCanvas: Canvas? = null
    private var rightCanvas: Canvas? = null
    private var capturedLeftKey: Int = Int.MIN_VALUE
    private var capturedRightKey: Int = Int.MIN_VALUE
    private var capturedWidth: Int = 0
    private var capturedHeight: Int = 0

    fun drawCurl(
        canvas: Canvas,
        scrollX: Int,
        scrollY: Int,
        viewportWidth: Int,
        viewportHeight: Int,
        leftView: View,
        rightView: View,
        leftKey: Int,
        rightKey: Int,
        positionOffset: Float,
        tiltRadians: Float,
        config: BookCurlRenderConfig,
    ): Boolean {
        if (viewportWidth <= 0 || viewportHeight <= 0) return false
        if (!captureSnapshots(leftView, rightView, leftKey, rightKey, viewportWidth, viewportHeight, config.pageColorFilter)) {
            return false
        }
        val leftBmp = leftBitmap ?: return false
        val rightBmp = rightBitmap ?: return false

        val progress = if (config.isReversed) 1f - positionOffset else positionOffset
        val fromBmp = if (config.isReversed) rightBmp else leftBmp
        val toBmp = if (config.isReversed) leftBmp else rightBmp

        val frame =
            BookCurlGeometry.computeFrame(
                progress = progress,
                width = viewportWidth.toFloat(),
                height = viewportHeight.toFloat(),
                isDoublePage = config.isDoublePage,
                isReversed = config.isReversed,
                intensity = config.intensity,
                tiltRadians = tiltRadians,
            )

        BookCurlGeometry.fillFrontMesh(frame, frontVerts, frontColors)
        val drawBack = BookCurlGeometry.hasVisibleBackside(frame)
        if (drawBack) {
            BookCurlGeometry.fillBackMesh(frame, backVerts, backColors)
        }

        val w = viewportWidth
        val h = viewportHeight

        canvas.save()
        canvas.translate(scrollX.toFloat(), scrollY.toFloat())
        canvas.clipRect(0, 0, w, h)

        // Pass 1: Underlying / stationary base
        if (config.isDoublePage) {
            val mid = w / 2
            if (!config.isReversed) {
                drawBitmapRegion(canvas, fromBmp, 0, mid, h)
                drawBitmapRegion(canvas, toBmp, mid, w, h)
            } else {
                drawBitmapRegion(canvas, toBmp, 0, mid, h)
                drawBitmapRegion(canvas, fromBmp, mid, w, h)
            }
        } else {
            drawBitmapRegion(canvas, toBmp, 0, w, h)
        }

        // Pass 2: Cast drop shadow onto revealed underlying page
        if (frame.castShadowAlpha > 0.005f && frame.castShadowWidthPx > 1f) {
            drawTiltedGradientBand(
                canvas = canvas,
                frame = frame,
                startScreenX = frame.crestScreenX,
                bandWidth = frame.castShadowWidthPx,
                directionSign = frame.peelSign,
                gradient = castShadowGradient,
                alpha = frame.castShadowAlpha,
                clipHalfOnly = config.isDoublePage,
                clipToTurningSide = true,
            )
        }

        // Pass 3: Front face of curling leaf
        frontMeshPaint.colorFilter = null
        canvas.save()
        if (config.isDoublePage) {
            if (!config.isReversed) {
                canvas.clipRect(frame.spineX, 0f, frame.width, frame.height)
            } else {
                canvas.clipRect(0f, 0f, frame.spineX, frame.height)
            }
        }
        canvas.drawBitmapMesh(
            fromBmp,
            BookCurlGeometry.MESH_COLS,
            BookCurlGeometry.MESH_ROWS,
            frontVerts,
            0,
            frontColors,
            0,
            frontMeshPaint,
        )
        canvas.restore()

        // Pass 4: Trailing shadow beneath the turned-over back flap
        if (drawBack && frame.backShadowAlpha > 0.005f && frame.backShadowWidthPx > 1f) {
            drawTiltedGradientBand(
                canvas = canvas,
                frame = frame,
                startScreenX = frame.trailScreenX,
                bandWidth = frame.backShadowWidthPx,
                directionSign = -frame.peelSign,
                gradient = backShadowGradient,
                alpha = frame.backShadowAlpha,
                clipHalfOnly = false,
                clipToTurningSide = false,
            )
        }

        // Pass 5: Backside of curling leaf + crest specular sheen
        if (drawBack) {
            val backBmp = if (config.isDoublePage) toBmp else fromBmp
            backMeshPaint.colorFilter =
                if (config.isDoublePage) {
                    null
                } else {
                    getOrCreatePaperWashFilter(config.paperBacksideColor)
                }

            canvas.save()
            applyBacksideClipPath(canvas, frame)
            canvas.drawBitmapMesh(
                backBmp,
                BookCurlGeometry.MESH_COLS,
                BookCurlGeometry.MESH_ROWS,
                backVerts,
                0,
                backColors,
                0,
                backMeshPaint,
            )

            if (frame.crestSheenAlpha > 0.005f && frame.radius > 2f) {
                val sheenWidth = (frame.radius * 1.15f).coerceAtLeast(4f)
                drawTiltedGradientBand(
                    canvas = canvas,
                    frame = frame,
                    startScreenX = frame.crestScreenX,
                    bandWidth = sheenWidth,
                    directionSign = -frame.peelSign,
                    gradient = crestSheenGradient,
                    alpha = frame.crestSheenAlpha,
                    clipHalfOnly = false,
                    clipToTurningSide = false,
                    paint = sheenPaint,
                )
            }
            canvas.restore()
        }

        // Subtle binding crease shadow along the center spine in double-page mode
        if (config.isDoublePage && frame.intensity > 0.02f) {
            val creaseWidth = (frame.width * 0.018f).coerceIn(6f, 24f)
            val left = frame.spineX - creaseWidth * 0.5f
            shaderMatrix.reset()
            shaderMatrix.setScale(creaseWidth, 1f)
            shaderMatrix.postTranslate(left, 0f)
            spineCreaseGradient.setLocalMatrix(shaderMatrix)
            spinePaint.shader = spineCreaseGradient
            spinePaint.alpha = (frame.intensity * 130f).roundToInt().coerceIn(0, 180)
            canvas.drawRect(left, 0f, left + creaseWidth, frame.height, spinePaint)
        }

        canvas.restore()
        return true
    }

    fun invalidateSnapshots() {
        capturedLeftKey = Int.MIN_VALUE
        capturedRightKey = Int.MIN_VALUE
    }

    fun release() {
        invalidateSnapshots()
        leftBitmap?.let { if (!it.isRecycled) it.recycle() }
        rightBitmap?.let { if (!it.isRecycled) it.recycle() }
        leftBitmap = null
        rightBitmap = null
        leftCanvas = null
        rightCanvas = null
        capturedWidth = 0
        capturedHeight = 0
    }

    private fun drawBitmapRegion(
        canvas: Canvas,
        bitmap: Bitmap,
        leftPx: Int,
        rightPx: Int,
        viewportHeight: Int,
    ) {
        val sx = bitmap.width.toFloat() / capturedWidth.coerceAtLeast(1)
        srcRect.set(
            (leftPx * sx).roundToInt().coerceIn(0, bitmap.width),
            0,
            (rightPx * sx).roundToInt().coerceIn(0, bitmap.width),
            bitmap.height,
        )
        dstRect.set(leftPx, 0, rightPx, viewportHeight)
        canvas.drawBitmap(bitmap, srcRect, dstRect, baseBitmapPaint)
    }

    private fun applyBacksideClipPath(
        canvas: Canvas,
        frame: BookCurlFrame,
    ) {
        val w = frame.width
        val h = frame.height
        val anchorY = h * 0.5f
        val tanTilt = tan(frame.tiltRadians)
        val topX = frame.crestScreenX - frame.peelSign * (-anchorY * tanTilt)
        val botX = frame.crestScreenX - frame.peelSign * ((h - anchorY) * tanTilt)

        clipPath.reset()
        if (!frame.isReversed) {
            clipPath.moveTo(0f, 0f)
            clipPath.lineTo(topX, 0f)
            clipPath.lineTo(botX, h)
            clipPath.lineTo(0f, h)
        } else {
            clipPath.moveTo(topX, 0f)
            clipPath.lineTo(w, 0f)
            clipPath.lineTo(w, h)
            clipPath.lineTo(botX, h)
        }
        clipPath.close()
        canvas.clipPath(clipPath)
    }

    private fun drawTiltedGradientBand(
        canvas: Canvas,
        frame: BookCurlFrame,
        startScreenX: Float,
        bandWidth: Float,
        directionSign: Float,
        gradient: LinearGradient,
        alpha: Float,
        clipHalfOnly: Boolean,
        clipToTurningSide: Boolean,
        paint: Paint = shadowPaint,
    ) {
        val w = frame.width
        val h = frame.height
        val cosTilt = cos(frame.tiltRadians)
        val sinTilt = sin(frame.tiltRadians)
        val anchorY = h * 0.5f

        canvas.save()
        if (clipHalfOnly) {
            val isRightSide = if (clipToTurningSide) !frame.isReversed else frame.isReversed
            if (isRightSide) {
                canvas.clipRect(frame.spineX, 0f, w, h)
            } else {
                canvas.clipRect(0f, 0f, frame.spineX, h)
            }
        }
        val angleDeg = Math.toDegrees((frame.peelSign * frame.tiltRadians).toDouble()).toFloat()
        canvas.rotate(angleDeg, startScreenX, anchorY)

        val x0 = startScreenX
        val x1 = startScreenX + directionSign * bandWidth
        shaderMatrix.reset()
        shaderMatrix.setScale(x1 - x0, 1f)
        shaderMatrix.postTranslate(x0, 0f)
        gradient.setLocalMatrix(shaderMatrix)
        paint.shader = gradient
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()

        val margin = abs(sinTilt) * w + h * 0.25f + (1f - cosTilt) * h
        val left = min(x0, x1)
        val right = if (x0 < x1) x1 else x0
        canvas.drawRect(left, -margin, right, h + margin, paint)
        canvas.restore()
    }

    private fun captureSnapshots(
        leftView: View,
        rightView: View,
        leftKey: Int,
        rightKey: Int,
        viewportWidth: Int,
        viewportHeight: Int,
        colorFilter: ColorFilter?,
    ): Boolean {
        val scale = computeCaptureScale(viewportWidth, viewportHeight)
        val bmpW = (viewportWidth * scale).roundToInt().coerceAtLeast(1)
        val bmpH = (viewportHeight * scale).roundToInt().coerceAtLeast(1)

        val sizeChanged =
            capturedWidth != viewportWidth ||
                capturedHeight != viewportHeight ||
                leftBitmap?.width != bmpW ||
                leftBitmap?.height != bmpH ||
                rightBitmap?.width != bmpW ||
                rightBitmap?.height != bmpH

        if (sizeChanged) {
            release()
            val allocOk =
                runCatching {
                    leftBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    rightBitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    leftCanvas = Canvas(leftBitmap!!)
                    rightCanvas = Canvas(rightBitmap!!)
                }.isSuccess
            if (!allocOk) {
                release()
                return false
            }
            capturedWidth = viewportWidth
            capturedHeight = viewportHeight
        }

        val leftOk =
            if (capturedLeftKey != leftKey) {
                captureViewInto(leftView, leftBitmap!!, leftCanvas!!, scale, colorFilter).also { ok ->
                    if (ok) capturedLeftKey = leftKey
                }
            } else {
                true
            }
        val rightOk =
            if (capturedRightKey != rightKey) {
                captureViewInto(rightView, rightBitmap!!, rightCanvas!!, scale, colorFilter).also { ok ->
                    if (ok) capturedRightKey = rightKey
                }
            } else {
                true
            }
        return leftOk && rightOk
    }

    private fun captureViewInto(
        view: View,
        bitmap: Bitmap,
        targetCanvas: Canvas,
        scale: Float,
        colorFilter: ColorFilter?,
    ): Boolean =
        runCatching {
            bitmap.eraseColor(Color.TRANSPARENT)
            val saveCount = targetCanvas.save()
            if (colorFilter != null) {
                captureLayerPaint.colorFilter = colorFilter
                targetCanvas.saveLayer(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), captureLayerPaint)
            }
            targetCanvas.scale(scale, scale)
            view.draw(targetCanvas)
            targetCanvas.restoreToCount(saveCount)
        }.isSuccess

    private fun getOrCreatePaperWashFilter(paperColor: Int): ColorMatrixColorFilter {
        val existing = paperWashColorFilter
        if (existing != null && cachedPaperColor == paperColor) return existing
        cachedPaperColor = paperColor

        // Blend ~80% paper tint over ~20% ghosted mirrored artwork (Apple Books single-sided curl look).
        val contentWeight = 0.20f
        val paperWeight = 1f - contentWeight
        val r = Color.red(paperColor) * paperWeight
        val g = Color.green(paperColor) * paperWeight
        val b = Color.blue(paperColor) * paperWeight
        val matrix =
            ColorMatrix(
                floatArrayOf(
                    contentWeight, 0f, 0f, 0f, r,
                    0f, contentWeight, 0f, 0f, g,
                    0f, 0f, contentWeight, 0f, b,
                    0f, 0f, 0f, 1f, 0f,
                ),
            )
        return ColorMatrixColorFilter(matrix).also { paperWashColorFilter = it }
    }

    companion object {
        private const val MAX_CAPTURE_EDGE = 1600f

        private fun computeCaptureScale(
            width: Int,
            height: Int,
        ): Float {
            val longest = maxOf(width, height).toFloat()
            return if (longest > MAX_CAPTURE_EDGE) MAX_CAPTURE_EDGE / longest else 1f
        }

        private fun abs(value: Float): Float = if (value < 0f) -value else value
    }
}
