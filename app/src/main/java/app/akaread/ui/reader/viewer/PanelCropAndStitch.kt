package app.akaread.ui.reader.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.akaread.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float
        get() = (right - left).coerceAtLeast(0f)

    val height: Float
        get() = (bottom - top).coerceAtLeast(0f)
}

data class FittedImageBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float
        get() = left + width

    val bottom: Float
        get() = top + height
}

data class WebtoonStageMetrics(
    val imageWidthPx: Float,
    val imageHeightPx: Float,
    val maxScrollPx: Float,
    val isScrollable: Boolean,
)

enum class CropDragHandle {
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT_EDGE,
    RIGHT_EDGE,
    TOP_EDGE,
    BOTTOM_EDGE,
    MOVE,
    NEW_RECT,
}

data class PixelCropRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int
        get() = (right - left).coerceAtLeast(0)

    val height: Int
        get() = (bottom - top).coerceAtLeast(0)
}

data class StitchPlacement(
    val sourceIndex: Int,
    val destTop: Int,
    val destWidth: Int,
    val destHeight: Int,
)

data class StitchPlan(
    val targetWidth: Int,
    val totalHeight: Int,
    val placements: List<StitchPlacement>,
)

object PanelCropAndStitch {
    const val DEFAULT_MIN_SPAN = 0.05f
    const val DEFAULT_MAX_STRIPS = 3
    const val DEFAULT_MAX_STITCH_HEIGHT = 16384
    const val WEBTOON_ASPECT_THRESHOLD = 1.8f
    val DEFAULT_INITIAL_RECT = NormalizedCropRect(0.1f, 0.15f, 0.9f, 0.78f)
    val FULL_PAGE_RECT = NormalizedCropRect(0f, 0f, 1f, 1f)

    fun isTallStrip(
        imageWidth: Int,
        imageHeight: Int,
        forceWebtoon: Boolean = false,
    ): Boolean {
        if (imageWidth <= 0 || imageHeight <= 0) return forceWebtoon
        return forceWebtoon || (imageHeight.toFloat() / imageWidth.toFloat()) > WEBTOON_ASPECT_THRESHOLD
    }

    fun computeWebtoonStageMetrics(
        stageWidth: Float,
        stageHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
    ): WebtoonStageMetrics {
        if (stageWidth <= 0f || stageHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
            return WebtoonStageMetrics(0f, 0f, 0f, isScrollable = false)
        }
        val renderedHeight = stageWidth * (imageHeight.toFloat() / imageWidth.toFloat())
        val maxScroll = (renderedHeight - stageHeight).coerceAtLeast(0f)
        return WebtoonStageMetrics(
            imageWidthPx = stageWidth,
            imageHeightPx = renderedHeight,
            maxScrollPx = maxScroll,
            isScrollable = maxScroll > 4f,
        )
    }

    fun computeInitialScrollOffsetPx(
        scrollFraction: Float,
        stageHeight: Float,
        totalImageHeightPx: Float,
    ): Float {
        if (stageHeight <= 0f || totalImageHeightPx <= 0f) return 0f
        val maxScroll = (totalImageHeightPx - stageHeight).coerceAtLeast(0f)
        val safeFraction = if (scrollFraction.isFinite()) scrollFraction.coerceIn(0f, 1f) else 0f
        return (safeFraction * maxScroll).coerceIn(0f, maxScroll)
    }

    fun computeVisibleViewportRect(
        scrollOffsetPx: Float,
        stageHeight: Float,
        totalImageHeightPx: Float,
    ): NormalizedCropRect {
        if (stageHeight <= 0f || totalImageHeightPx <= 0f) return FULL_PAGE_RECT
        val visTop = (scrollOffsetPx / totalImageHeightPx).coerceIn(0f, 1f)
        val visBottom = ((scrollOffsetPx + stageHeight) / totalImageHeightPx).coerceIn(visTop, 1f)
        return normalizeCropRect(0f, visTop, 1f, visBottom, minSpan = 0.01f)
    }

    fun computeInitialViewportCropRect(
        scrollOffsetPx: Float,
        stageHeight: Float,
        totalImageHeightPx: Float,
        horizontalMargin: Float = 0.06f,
        verticalMarginFraction: Float = 0.14f,
    ): NormalizedCropRect {
        if (stageHeight <= 0f || totalImageHeightPx <= 0f) return DEFAULT_INITIAL_RECT
        val visTop = (scrollOffsetPx / totalImageHeightPx).coerceIn(0f, 1f)
        val visBottom = ((scrollOffsetPx + stageHeight) / totalImageHeightPx).coerceIn(visTop, 1f)
        val visSpan = (visBottom - visTop).coerceAtLeast(0.02f)
        val inset = visSpan * verticalMarginFraction.coerceIn(0f, 0.35f)
        val minVerticalSpan = min(DEFAULT_MIN_SPAN, visSpan * 0.5f).coerceAtLeast(0.01f)
        val top = (visTop + inset).coerceIn(0f, (1f - minVerticalSpan).coerceAtLeast(0f))
        val bottom = (visBottom - inset).coerceIn((top + minVerticalSpan).coerceAtMost(1f), 1f)
        val hMargin = horizontalMargin.coerceIn(0f, 0.4f)
        return NormalizedCropRect(
            left = hMargin,
            top = top,
            right = (1f - hMargin).coerceAtLeast(hMargin + DEFAULT_MIN_SPAN),
            bottom = bottom,
        )
    }

    fun computeFittedImageBounds(
        containerWidth: Float,
        containerHeight: Float,
        imageWidth: Int,
        imageHeight: Int,
    ): FittedImageBounds {
        if (containerWidth <= 0f || containerHeight <= 0f) {
            return FittedImageBounds(0f, 0f, 0f, 0f)
        }
        if (imageWidth <= 0 || imageHeight <= 0) {
            return FittedImageBounds(0f, 0f, containerWidth, containerHeight)
        }
        val imageAspect = imageWidth.toFloat() / imageHeight.toFloat()
        val containerAspect = containerWidth / containerHeight
        return if (imageAspect > containerAspect) {
            val fittedH = containerWidth / imageAspect
            FittedImageBounds(
                left = 0f,
                top = (containerHeight - fittedH) * 0.5f,
                width = containerWidth,
                height = fittedH,
            )
        } else {
            val fittedW = containerHeight * imageAspect
            FittedImageBounds(
                left = (containerWidth - fittedW) * 0.5f,
                top = 0f,
                width = fittedW,
                height = containerHeight,
            )
        }
    }

    fun normalizeCropRect(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        minSpan: Float = DEFAULT_MIN_SPAN,
    ): NormalizedCropRect {
        val safeSpan = minSpan.coerceIn(0.001f, 1f)
        val rawLeft = min(x1, x2).coerceIn(0f, 1f)
        val rawRight = max(x1, x2).coerceIn(0f, 1f)
        val rawTop = min(y1, y2).coerceIn(0f, 1f)
        val rawBottom = max(y1, y2).coerceIn(0f, 1f)

        val (left, right) = enforceSpan(rawLeft, rawRight, safeSpan)
        val (top, bottom) = enforceSpan(rawTop, rawBottom, safeSpan)

        return NormalizedCropRect(left = left, top = top, right = right, bottom = bottom)
    }

    fun applyAspectPreset(
        current: NormalizedCropRect,
        aspectRatio: Float?,
        imageWidth: Int,
        imageHeight: Int,
    ): NormalizedCropRect {
        if (aspectRatio == null || aspectRatio <= 0f) return FULL_PAGE_RECT
        if (imageWidth <= 0 || imageHeight <= 0) return current

        val imgW = imageWidth.toFloat()
        val imgH = imageHeight.toFloat()
        val centerX = (current.left + current.right) * 0.5f
        val centerY = (current.top + current.bottom) * 0.5f

        val currentPxW = (current.width * imgW).coerceAtLeast(imgW * 0.25f)
        val currentPxH = (current.height * imgH).coerceAtLeast(min(imgW, imgH) * 0.25f)
        var targetPxW = currentPxW
        var targetPxH = targetPxW / aspectRatio
        if (targetPxH > currentPxH * 1.25f) {
            targetPxH = currentPxH
            targetPxW = targetPxH * aspectRatio
        }
        val fitScale = min(1f, min(imgW / targetPxW, imgH / targetPxH))
        val minNormH = min(DEFAULT_MIN_SPAN, (imgW / imgH) * DEFAULT_MIN_SPAN).coerceAtLeast(0.005f)
        val normW = ((targetPxW * fitScale) / imgW).coerceIn(DEFAULT_MIN_SPAN, 1f)
        val normH = ((targetPxH * fitScale) / imgH).coerceIn(minNormH, 1f)

        val left = (centerX - normW * 0.5f).coerceIn(0f, (1f - normW).coerceAtLeast(0f))
        val top = (centerY - normH * 0.5f).coerceIn(0f, (1f - normH).coerceAtLeast(0f))
        return NormalizedCropRect(
            left = left,
            top = top,
            right = (left + normW).coerceAtMost(1f),
            bottom = (top + normH).coerceAtMost(1f),
        )
    }

    fun detectDragHandle(
        touchX: Float,
        touchY: Float,
        rect: NormalizedCropRect,
        bounds: FittedImageBounds,
        touchSlopPx: Float,
    ): CropDragHandle {
        if (bounds.width <= 0f || bounds.height <= 0f) return CropDragHandle.NEW_RECT
        val l = bounds.left + rect.left * bounds.width
        val t = bounds.top + rect.top * bounds.height
        val r = bounds.left + rect.right * bounds.width
        val b = bounds.top + rect.bottom * bounds.height
        val radius = touchSlopPx.coerceAtLeast(16f)

        val corners =
            listOf(
                CropDragHandle.TOP_LEFT to hypot((touchX - l).toDouble(), (touchY - t).toDouble()),
                CropDragHandle.TOP_RIGHT to hypot((touchX - r).toDouble(), (touchY - t).toDouble()),
                CropDragHandle.BOTTOM_LEFT to hypot((touchX - l).toDouble(), (touchY - b).toDouble()),
                CropDragHandle.BOTTOM_RIGHT to hypot((touchX - r).toDouble(), (touchY - b).toDouble()),
            )
        val nearestCorner = corners.minByOrNull { it.second }
        if (nearestCorner != null && nearestCorner.second <= radius) {
            return nearestCorner.first
        }

        val nearLeft = abs(touchX - l) <= radius && touchY in (t - radius)..(b + radius)
        val nearRight = abs(touchX - r) <= radius && touchY in (t - radius)..(b + radius)
        val nearTop = abs(touchY - t) <= radius && touchX in (l - radius)..(r + radius)
        val nearBottom = abs(touchY - b) <= radius && touchX in (l - radius)..(r + radius)

        return when {
            nearLeft && (!nearRight || abs(touchX - l) <= abs(touchX - r)) -> CropDragHandle.LEFT_EDGE
            nearRight -> CropDragHandle.RIGHT_EDGE
            nearTop && (!nearBottom || abs(touchY - t) <= abs(touchY - b)) -> CropDragHandle.TOP_EDGE
            nearBottom -> CropDragHandle.BOTTOM_EDGE
            touchX in l..r && touchY in t..b -> CropDragHandle.MOVE
            else -> CropDragHandle.NEW_RECT
        }
    }

    fun applyHandleDrag(
        rect: NormalizedCropRect,
        handle: CropDragHandle,
        dxNorm: Float,
        dyNorm: Float,
        minSpan: Float = DEFAULT_MIN_SPAN,
        minVerticalSpan: Float = minSpan,
    ): NormalizedCropRect {
        val hSpan = minSpan.coerceIn(0.01f, 0.9f)
        val vSpan = minVerticalSpan.coerceIn(0.005f, 0.9f)
        return when (handle) {
            CropDragHandle.TOP_LEFT ->
                rect.copy(
                    left = (rect.left + dxNorm).coerceIn(0f, rect.right - hSpan),
                    top = (rect.top + dyNorm).coerceIn(0f, rect.bottom - vSpan),
                )
            CropDragHandle.TOP_RIGHT ->
                rect.copy(
                    right = (rect.right + dxNorm).coerceIn(rect.left + hSpan, 1f),
                    top = (rect.top + dyNorm).coerceIn(0f, rect.bottom - vSpan),
                )
            CropDragHandle.BOTTOM_LEFT ->
                rect.copy(
                    left = (rect.left + dxNorm).coerceIn(0f, rect.right - hSpan),
                    bottom = (rect.bottom + dyNorm).coerceIn(rect.top + vSpan, 1f),
                )
            CropDragHandle.BOTTOM_RIGHT ->
                rect.copy(
                    right = (rect.right + dxNorm).coerceIn(rect.left + hSpan, 1f),
                    bottom = (rect.bottom + dyNorm).coerceIn(rect.top + vSpan, 1f),
                )
            CropDragHandle.LEFT_EDGE ->
                rect.copy(left = (rect.left + dxNorm).coerceIn(0f, rect.right - hSpan))
            CropDragHandle.RIGHT_EDGE ->
                rect.copy(right = (rect.right + dxNorm).coerceIn(rect.left + hSpan, 1f))
            CropDragHandle.TOP_EDGE ->
                rect.copy(top = (rect.top + dyNorm).coerceIn(0f, rect.bottom - vSpan))
            CropDragHandle.BOTTOM_EDGE ->
                rect.copy(bottom = (rect.bottom + dyNorm).coerceIn(rect.top + vSpan, 1f))
            CropDragHandle.MOVE -> {
                val w = rect.width
                val h = rect.height
                val newLeft = (rect.left + dxNorm).coerceIn(0f, (1f - w).coerceAtLeast(0f))
                val newTop = (rect.top + dyNorm).coerceIn(0f, (1f - h).coerceAtLeast(0f))
                NormalizedCropRect(
                    left = newLeft,
                    top = newTop,
                    right = (newLeft + w).coerceAtMost(1f),
                    bottom = (newTop + h).coerceAtMost(1f),
                )
            }
            CropDragHandle.NEW_RECT -> rect
        }
    }

    fun clampPixelCropRect(
        normalized: NormalizedCropRect,
        imageWidth: Int,
        imageHeight: Int,
    ): PixelCropRect? {
        if (imageWidth <= 0 || imageHeight <= 0) return null
        val left = floor(normalized.left.coerceIn(0f, 1f) * imageWidth).toInt().coerceIn(0, imageWidth - 1)
        val top = floor(normalized.top.coerceIn(0f, 1f) * imageHeight).toInt().coerceIn(0, imageHeight - 1)
        val right = ceil(normalized.right.coerceIn(0f, 1f) * imageWidth).toInt().coerceIn(left + 1, imageWidth)
        val bottom = ceil(normalized.bottom.coerceIn(0f, 1f) * imageHeight).toInt().coerceIn(top + 1, imageHeight)
        return PixelCropRect(left = left, top = top, right = right, bottom = bottom)
    }

    fun computeVerticalStitchPlan(
        stripSizes: List<Pair<Int, Int>>,
        maxStrips: Int = DEFAULT_MAX_STRIPS,
        maxOutputHeight: Int = DEFAULT_MAX_STITCH_HEIGHT,
    ): StitchPlan? {
        if (maxStrips <= 0 || maxOutputHeight <= 0) return null
        val valid =
            stripSizes
                .mapIndexedNotNull { idx, (w, h) -> if (w > 0 && h > 0) Triple(idx, w, h) else null }
                .take(maxStrips)
        if (valid.isEmpty()) return null

        val rawTargetWidth = valid.maxOf { it.second }
        val scaledHeights =
            valid.map { (_, w, h) ->
                ((h.toDouble() * rawTargetWidth.toDouble()) / w.toDouble()).roundToInt().coerceAtLeast(1)
            }
        val rawTotalHeight = scaledHeights.sum()

        val downscale =
            if (rawTotalHeight > maxOutputHeight) {
                maxOutputHeight.toDouble() / rawTotalHeight.toDouble()
            } else {
                1.0
            }

        val finalWidth = (rawTargetWidth * downscale).roundToInt().coerceAtLeast(1)
        var cursorY = 0
        val placements =
            valid.mapIndexed { i, (sourceIdx, _, _) ->
                val h = (scaledHeights[i] * downscale).roundToInt().coerceAtLeast(1)
                StitchPlacement(
                    sourceIndex = sourceIdx,
                    destTop = cursorY,
                    destWidth = finalWidth,
                    destHeight = h,
                ).also { cursorY += h }
            }

        return StitchPlan(
            targetWidth = finalWidth,
            totalHeight = cursorY,
            placements = placements,
        )
    }

    fun cropBitmap(
        source: Bitmap,
        rect: NormalizedCropRect,
    ): Bitmap? {
        if (source.isRecycled) return null
        val pixelRect = clampPixelCropRect(rect, source.width, source.height) ?: return null
        return Bitmap.createBitmap(
            source,
            pixelRect.left,
            pixelRect.top,
            pixelRect.width,
            pixelRect.height,
        )
    }

    fun stitchBitmapsVertically(
        bitmaps: List<Bitmap>,
        backgroundColor: Int = Color.BLACK,
        maxStrips: Int = DEFAULT_MAX_STRIPS,
        maxOutputHeight: Int = DEFAULT_MAX_STITCH_HEIGHT,
    ): Bitmap? {
        val active = bitmaps.filter { !it.isRecycled && it.width > 0 && it.height > 0 }
        val plan = computeVerticalStitchPlan(active.map { it.width to it.height }, maxStrips, maxOutputHeight) ?: return null
        val result = Bitmap.createBitmap(plan.targetWidth, plan.totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        canvas.drawColor(backgroundColor)
        for (placement in plan.placements) {
            val bmp = active[placement.sourceIndex]
            val src = Rect(0, 0, bmp.width, bmp.height)
            val dst = Rect(0, placement.destTop, placement.destWidth, placement.destTop + placement.destHeight)
            canvas.drawBitmap(bmp, src, dst, null)
        }
        return result
    }

    private fun enforceSpan(
        start: Float,
        end: Float,
        minSpan: Float,
    ): Pair<Float, Float> {
        if (end - start >= minSpan) return start to end
        val center = (start + end) / 2f
        val half = minSpan / 2f
        return when {
            center - half < 0f -> 0f to minSpan
            center + half > 1f -> (1f - minSpan) to 1f
            else -> (center - half) to (center + half)
        }
    }
}

@Composable
fun PanelMarqueeCropOverlay(
    previewTiles: List<Bitmap>,
    originalWidth: Int,
    originalHeight: Int,
    isWebtoon: Boolean,
    initialScrollFraction: Float,
    forBookmark: Boolean,
    onConfirm: (NormalizedCropRect) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val touchSlopPx = with(density) { 32.dp.toPx() }
    val autoScrollEdgePx = with(density) { 48.dp.toPx() }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var rect by remember { mutableStateOf(PanelCropAndStitch.DEFAULT_INITIAL_RECT) }
    var scrollOffsetPx by remember { mutableFloatStateOf(0f) }
    var initializedWebtoonStage by remember(previewTiles, originalWidth, originalHeight) { mutableStateOf(false) }
    var activeHandle by remember { mutableStateOf<CropDragHandle?>(null) }
    var isScrollingStrip by remember { mutableStateOf(false) }
    var newRectOrigin by remember { mutableStateOf<Offset?>(null) }
    val gridAlpha by animateFloatAsState(
        targetValue = if (activeHandle != null) 0.55f else 0.16f,
        animationSpec = tween(durationMillis = 150),
        label = "cropGridAlpha",
    )

    val imageTiles =
        remember(previewTiles) {
            previewTiles
                .filter { !it.isRecycled && it.width > 0 && it.height > 0 }
                .map { it.asImageBitmap() }
        }
    val effectiveW =
        when {
            originalWidth > 0 -> originalWidth
            imageTiles.isNotEmpty() -> imageTiles.first().width
            else -> 0
        }
    val effectiveH =
        when {
            originalHeight > 0 -> originalHeight
            imageTiles.isNotEmpty() -> imageTiles.sumOf { it.height }
            else -> 0
        }

    val preferWebtoonLayout = PanelCropAndStitch.isTallStrip(effectiveW, effectiveH, forceWebtoon = isWebtoon)
    val webtoonMetrics =
        remember(stageSize, effectiveW, effectiveH, preferWebtoonLayout) {
            if (preferWebtoonLayout) {
                PanelCropAndStitch.computeWebtoonStageMetrics(
                    stageWidth = stageSize.width.toFloat(),
                    stageHeight = stageSize.height.toFloat(),
                    imageWidth = effectiveW,
                    imageHeight = effectiveH,
                )
            } else {
                WebtoonStageMetrics(0f, 0f, 0f, isScrollable = false)
            }
        }
    val scrollableWebtoon = preferWebtoonLayout && webtoonMetrics.isScrollable

    LaunchedEffect(scrollableWebtoon, stageSize, webtoonMetrics.imageHeightPx, initialScrollFraction) {
        if (scrollableWebtoon && !initializedWebtoonStage && stageSize.height > 0 && webtoonMetrics.imageHeightPx > 0f) {
            val initialScroll =
                PanelCropAndStitch.computeInitialScrollOffsetPx(
                    scrollFraction = initialScrollFraction,
                    stageHeight = stageSize.height.toFloat(),
                    totalImageHeightPx = webtoonMetrics.imageHeightPx,
                )
            scrollOffsetPx = initialScroll
            rect =
                PanelCropAndStitch.computeInitialViewportCropRect(
                    scrollOffsetPx = initialScroll,
                    stageHeight = stageSize.height.toFloat(),
                    totalImageHeightPx = webtoonMetrics.imageHeightPx,
                )
            initializedWebtoonStage = true
        }
    }

    val activeImageBounds =
        if (scrollableWebtoon) {
            FittedImageBounds(
                left = 0f,
                top = -scrollOffsetPx,
                width = webtoonMetrics.imageWidthPx,
                height = webtoonMetrics.imageHeightPx,
            )
        } else {
            PanelCropAndStitch.computeFittedImageBounds(
                containerWidth = stageSize.width.toFloat(),
                containerHeight = stageSize.height.toFloat(),
                imageWidth = effectiveW,
                imageHeight = effectiveH,
            )
        }

    val minVerticalSpan =
        if (scrollableWebtoon && webtoonMetrics.imageHeightPx > 0f) {
            (with(density) { 44.dp.toPx() } / webtoonMetrics.imageHeightPx).coerceIn(0.005f, PanelCropAndStitch.DEFAULT_MIN_SPAN)
        } else {
            PanelCropAndStitch.DEFAULT_MIN_SPAN
        }

    val pixelReadout =
        remember(rect, effectiveW, effectiveH) {
            val px = PanelCropAndStitch.clampPixelCropRect(rect, effectiveW, effectiveH)
            if (px != null) {
                "${px.width} × ${px.height} px"
            } else {
                val pctW = (rect.width * 100f).roundToInt().coerceIn(1, 100)
                val pctH = (rect.height * 100f).roundToInt().coerceIn(1, 100)
                "$pctW% × $pctH%"
            }
        }

    val studioBg = androidx.compose.ui.graphics.Color(0xFF0A0B0E)
    val scrimColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.66f)
    val borderColor = androidx.compose.ui.graphics.Color.White
    val borderShadow = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f)
    val accentColor = MaterialTheme.colorScheme.primary

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(studioBg),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(android.R.string.cancel),
                    tint = androidx.compose.ui.graphics.Color.White,
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.page_bookmark_crop_panel),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = androidx.compose.ui.graphics.Color.White,
                )
                Text(
                    text = pixelReadout,
                    style = MaterialTheme.typography.labelSmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f),
                )
            }
            IconButton(
                onClick = {
                    rect =
                        if (scrollableWebtoon) {
                            PanelCropAndStitch.computeInitialViewportCropRect(
                                scrollOffsetPx = scrollOffsetPx,
                                stageHeight = stageSize.height.toFloat(),
                                totalImageHeightPx = webtoonMetrics.imageHeightPx,
                            )
                        } else {
                            PanelCropAndStitch.DEFAULT_INITIAL_RECT
                        }
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.reset),
                    tint = androidx.compose.ui.graphics.Color.White,
                )
            }
        }

        Box(
            contentAlignment = if (scrollableWebtoon) Alignment.TopCenter else Alignment.Center,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (scrollableWebtoon) 6.dp else 20.dp, vertical = 8.dp)
                    .clipToBounds()
                    .onSizeChanged { stageSize = it }
                    .pointerInput(scrollableWebtoon, webtoonMetrics, stageSize, effectiveW, effectiveH, touchSlopPx, minVerticalSpan) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val bounds =
                                    if (scrollableWebtoon) {
                                        FittedImageBounds(
                                            left = 0f,
                                            top = -scrollOffsetPx,
                                            width = webtoonMetrics.imageWidthPx,
                                            height = webtoonMetrics.imageHeightPx,
                                        )
                                    } else {
                                        PanelCropAndStitch.computeFittedImageBounds(
                                            containerWidth = stageSize.width.toFloat(),
                                            containerHeight = stageSize.height.toFloat(),
                                            imageWidth = effectiveW,
                                            imageHeight = effectiveH,
                                        )
                                    }
                                val handle =
                                    PanelCropAndStitch.detectDragHandle(
                                        touchX = start.x,
                                        touchY = start.y,
                                        rect = rect,
                                        bounds = bounds,
                                        touchSlopPx = touchSlopPx,
                                    )
                                if (scrollableWebtoon && handle == CropDragHandle.NEW_RECT) {
                                    isScrollingStrip = true
                                    activeHandle = null
                                    newRectOrigin = null
                                } else {
                                    isScrollingStrip = false
                                    activeHandle = handle
                                    newRectOrigin = if (handle == CropDragHandle.NEW_RECT) start else null
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (isScrollingStrip && scrollableWebtoon) {
                                    scrollOffsetPx =
                                        (scrollOffsetPx - dragAmount.y)
                                            .coerceIn(0f, webtoonMetrics.maxScrollPx)
                                    return@detectDragGestures
                                }
                                val bounds =
                                    if (scrollableWebtoon) {
                                        FittedImageBounds(
                                            left = 0f,
                                            top = -scrollOffsetPx,
                                            width = webtoonMetrics.imageWidthPx,
                                            height = webtoonMetrics.imageHeightPx,
                                        )
                                    } else {
                                        PanelCropAndStitch.computeFittedImageBounds(
                                            containerWidth = stageSize.width.toFloat(),
                                            containerHeight = stageSize.height.toFloat(),
                                            imageWidth = effectiveW,
                                            imageHeight = effectiveH,
                                        )
                                    }
                                if (bounds.width <= 0f || bounds.height <= 0f) return@detectDragGestures
                                val handle = activeHandle ?: return@detectDragGestures
                                if (handle == CropDragHandle.NEW_RECT) {
                                    val origin = newRectOrigin ?: return@detectDragGestures
                                    rect =
                                        PanelCropAndStitch.normalizeCropRect(
                                            x1 = (origin.x - bounds.left) / bounds.width,
                                            y1 = (origin.y - bounds.top) / bounds.height,
                                            x2 = (change.position.x - bounds.left) / bounds.width,
                                            y2 = (change.position.y - bounds.top) / bounds.height,
                                        )
                                } else {
                                    var scrollDeltaPx = 0f
                                    if (scrollableWebtoon && stageSize.height > 0) {
                                        val touchY = change.position.y
                                        val stageH = stageSize.height.toFloat()
                                        if (touchY > stageH - autoScrollEdgePx && dragAmount.y > 0f) {
                                            val prev = scrollOffsetPx
                                            scrollOffsetPx = (prev + dragAmount.y * 1.4f).coerceIn(0f, webtoonMetrics.maxScrollPx)
                                            scrollDeltaPx = scrollOffsetPx - prev
                                        } else if (touchY < autoScrollEdgePx && dragAmount.y < 0f) {
                                            val prev = scrollOffsetPx
                                            scrollOffsetPx = (prev + dragAmount.y * 1.4f).coerceIn(0f, webtoonMetrics.maxScrollPx)
                                            scrollDeltaPx = scrollOffsetPx - prev
                                        }
                                    }
                                    rect =
                                        PanelCropAndStitch.applyHandleDrag(
                                            rect = rect,
                                            handle = handle,
                                            dxNorm = dragAmount.x / bounds.width,
                                            dyNorm = (dragAmount.y + scrollDeltaPx) / bounds.height,
                                            minVerticalSpan = minVerticalSpan,
                                        )
                                }
                            },
                            onDragEnd = {
                                activeHandle = null
                                isScrollingStrip = false
                                newRectOrigin = null
                            },
                            onDragCancel = {
                                activeHandle = null
                                isScrollingStrip = false
                                newRectOrigin = null
                            },
                        )
                    },
        ) {
            if (imageTiles.isNotEmpty()) {
                if (scrollableWebtoon) {
                    val totalTilePxHeight = imageTiles.sumOf { it.height }.coerceAtLeast(1)
                    ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                        val drawWidth = webtoonMetrics.imageWidthPx.roundToInt().coerceAtLeast(1)
                        val stageH = size.height
                        var tileTopF = -scrollOffsetPx
                        for (tile in imageTiles) {
                            val tileH = webtoonMetrics.imageHeightPx * (tile.height.toFloat() / totalTilePxHeight)
                            val tileBottomF = tileTopF + tileH
                            if (tileBottomF >= -2f && tileTopF <= stageH + 2f) {
                                val dstTop = floor(tileTopF).toInt()
                                val dstBottom = ceil(tileBottomF).toInt()
                                val dstHeight = (dstBottom - dstTop).coerceAtLeast(1)
                                drawImage(
                                    image = tile,
                                    dstOffset = IntOffset(0, dstTop),
                                    dstSize = IntSize(drawWidth, dstHeight),
                                )
                            }
                            tileTopF = tileBottomF
                        }
                    }
                } else {
                    Image(
                        bitmap = imageTiles.first(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                CircularProgressIndicator(
                    color = accentColor,
                    modifier = Modifier.size(32.dp),
                )
            }

            if (activeImageBounds.width > 0f && activeImageBounds.height > 0f) {
                ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                    val stageW = size.width
                    val stageH = size.height
                    val imgL = activeImageBounds.left.coerceIn(0f, stageW)
                    val imgR = activeImageBounds.right.coerceIn(imgL, stageW)
                    val imgT = activeImageBounds.top.coerceIn(0f, stageH)
                    val imgB = activeImageBounds.bottom.coerceIn(imgT, stageH)

                    val rawL = activeImageBounds.left + rect.left * activeImageBounds.width
                    val rawT = activeImageBounds.top + rect.top * activeImageBounds.height
                    val rawR = activeImageBounds.left + rect.right * activeImageBounds.width
                    val rawB = activeImageBounds.top + rect.bottom * activeImageBounds.height

                    val l = rawL.coerceIn(imgL, imgR)
                    val t = rawT.coerceIn(imgT, imgB)
                    val r = rawR.coerceIn(l, imgR)
                    val b = rawB.coerceIn(t, imgB)
                    val w = r - l
                    val h = b - t
                    val imgSpanW = imgR - imgL

                    if (t > imgT) {
                        drawRect(scrimColor, Offset(imgL, imgT), Size(imgSpanW, t - imgT))
                    }
                    if (b < imgB) {
                        drawRect(scrimColor, Offset(imgL, b), Size(imgSpanW, imgB - b))
                    }
                    if (l > imgL && h > 0f) {
                        drawRect(scrimColor, Offset(imgL, t), Size(l - imgL, h))
                    }
                    if (r < imgR && h > 0f) {
                        drawRect(scrimColor, Offset(r, t), Size(imgR - r, h))
                    }

                    if (w > 2f && h > 2f) {
                        val gridStroke = 0.85.dp.toPx()
                        val gridColor = borderColor.copy(alpha = gridAlpha)
                        if (w > 24f && h > 24f) {
                            for (i in 1..2) {
                                val x = l + w * (i / 3f)
                                val y = t + h * (i / 3f)
                                drawLine(gridColor, Offset(x, t), Offset(x, b), strokeWidth = gridStroke)
                                drawLine(gridColor, Offset(l, y), Offset(r, y), strokeWidth = gridStroke)
                            }
                        }

                        drawRect(
                            color = borderShadow,
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            style = Stroke(width = 2.5.dp.toPx()),
                        )
                        drawRect(
                            color = borderColor,
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            style = Stroke(width = 1.25.dp.toPx()),
                        )

                        val arm = min(22.dp.toPx(), min(w, h) * 0.35f).coerceAtLeast(8.dp.toPx())
                        val handleStroke = 3.5.dp.toPx()
                        val handleColor = if (activeHandle != null) accentColor else borderColor
                        val showTopHandles = rawT >= -touchSlopPx && rawT <= stageH + touchSlopPx
                        val showBottomHandles = rawB >= -touchSlopPx && rawB <= stageH + touchSlopPx
                        val cornerSegments =
                            buildList {
                                if (showTopHandles) {
                                    add(Offset(l, t) to Offset(l + arm, t))
                                    add(Offset(l, t) to Offset(l, t + arm))
                                    add(Offset(r, t) to Offset(r - arm, t))
                                    add(Offset(r, t) to Offset(r, t + arm))
                                }
                                if (showBottomHandles) {
                                    add(Offset(l, b) to Offset(l + arm, b))
                                    add(Offset(l, b) to Offset(l, b - arm))
                                    add(Offset(r, b) to Offset(r - arm, b))
                                    add(Offset(r, b) to Offset(r, b - arm))
                                }
                            }
                        for ((startPt, endPt) in cornerSegments) {
                            drawLine(borderShadow, startPt, endPt, strokeWidth = handleStroke + 2.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(handleColor, startPt, endPt, strokeWidth = handleStroke, cap = StrokeCap.Round)
                        }

                        val edgePill = min(26.dp.toPx(), min(w, h) * 0.25f)
                        if (edgePill >= 10.dp.toPx()) {
                            val midX = (l + r) * 0.5f
                            val midY = (t + b) * 0.5f
                            val edgeSegments =
                                buildList {
                                    if (showTopHandles) {
                                        add(Offset(midX - edgePill * 0.5f, t) to Offset(midX + edgePill * 0.5f, t))
                                    }
                                    if (showBottomHandles) {
                                        add(Offset(midX - edgePill * 0.5f, b) to Offset(midX + edgePill * 0.5f, b))
                                    }
                                    add(Offset(l, midY - edgePill * 0.5f) to Offset(l, midY + edgePill * 0.5f))
                                    add(Offset(r, midY - edgePill * 0.5f) to Offset(r, midY + edgePill * 0.5f))
                                }
                            for ((startPt, endPt) in edgeSegments) {
                                drawLine(borderShadow, startPt, endPt, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(borderColor, startPt, endPt, strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }
                    }

                    if (scrollableWebtoon && webtoonMetrics.maxScrollPx > 0f && stageH > 40f) {
                        val trackPad = 6.dp.toPx()
                        val trackW = 3.dp.toPx()
                        val trackH = (stageH - trackPad * 2f).coerceAtLeast(24f)
                        val thumbFrac = (stageH / webtoonMetrics.imageHeightPx).coerceIn(0.08f, 1f)
                        val thumbH = (trackH * thumbFrac).coerceAtLeast(24.dp.toPx())
                        val scrollFrac = (scrollOffsetPx / webtoonMetrics.maxScrollPx).coerceIn(0f, 1f)
                        val thumbY = trackPad + (trackH - thumbH) * scrollFrac
                        val thumbX = stageW - trackW - 2.dp.toPx()
                        drawRoundRect(
                            color = borderColor.copy(alpha = 0.2f),
                            topLeft = Offset(thumbX, trackPad),
                            size = Size(trackW, trackH),
                            cornerRadius = CornerRadius(trackW, trackW),
                        )
                        drawRoundRect(
                            color = borderColor.copy(alpha = 0.72f),
                            topLeft = Offset(thumbX, thumbY),
                            size = Size(trackW, thumbH),
                            cornerRadius = CornerRadius(trackW, trackW),
                        )
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            if (scrollableWebtoon) {
                Text(
                    text = stringResource(R.string.crop_webtoon_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.65f),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (scrollableWebtoon) {
                    CropAspectPresetChip(
                        label = stringResource(R.string.crop_preset_view),
                        onClick = {
                            rect =
                                PanelCropAndStitch.computeVisibleViewportRect(
                                    scrollOffsetPx = scrollOffsetPx,
                                    stageHeight = stageSize.height.toFloat(),
                                    totalImageHeightPx = webtoonMetrics.imageHeightPx,
                                )
                        },
                    )
                }
                CropAspectPresetChip(
                    label = stringResource(R.string.crop_preset_full),
                    onClick = { rect = PanelCropAndStitch.FULL_PAGE_RECT },
                )
                CropAspectPresetChip(
                    label = "1:1",
                    onClick = { rect = PanelCropAndStitch.applyAspectPreset(rect, 1f, effectiveW, effectiveH) },
                )
                CropAspectPresetChip(
                    label = "4:3",
                    onClick = { rect = PanelCropAndStitch.applyAspectPreset(rect, 4f / 3f, effectiveW, effectiveH) },
                )
                CropAspectPresetChip(
                    label = "16:9",
                    onClick = { rect = PanelCropAndStitch.applyAspectPreset(rect, 16f / 9f, effectiveW, effectiveH) },
                )
            }

            Button(
                onClick = { onConfirm(rect) },
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = if (forBookmark) Icons.Filled.Check else Icons.Filled.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text =
                        stringResource(
                            if (forBookmark) R.string.crop_save_bookmark else R.string.crop_and_share_panel,
                        ),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun CropAspectPresetChip(
    label: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.1f),
        border = BorderStroke(0.75.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.22f)),
        modifier =
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}
