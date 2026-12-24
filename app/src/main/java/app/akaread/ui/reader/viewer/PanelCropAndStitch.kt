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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    val DEFAULT_INITIAL_RECT = NormalizedCropRect(0.1f, 0.15f, 0.9f, 0.78f)
    val FULL_PAGE_RECT = NormalizedCropRect(0f, 0f, 1f, 1f)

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
        val currentPxH = (current.height * imgH).coerceAtLeast(imgH * 0.25f)
        var targetPxW = currentPxW
        var targetPxH = targetPxW / aspectRatio
        if (targetPxH > currentPxH * 1.25f) {
            targetPxH = currentPxH
            targetPxW = targetPxH * aspectRatio
        }
        val fitScale = min(1f, min(imgW / targetPxW, imgH / targetPxH))
        val normW = ((targetPxW * fitScale) / imgW).coerceIn(DEFAULT_MIN_SPAN, 1f)
        val normH = ((targetPxH * fitScale) / imgH).coerceIn(DEFAULT_MIN_SPAN, 1f)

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
    ): NormalizedCropRect {
        val span = minSpan.coerceIn(0.01f, 0.9f)
        return when (handle) {
            CropDragHandle.TOP_LEFT ->
                rect.copy(
                    left = (rect.left + dxNorm).coerceIn(0f, rect.right - span),
                    top = (rect.top + dyNorm).coerceIn(0f, rect.bottom - span),
                )
            CropDragHandle.TOP_RIGHT ->
                rect.copy(
                    right = (rect.right + dxNorm).coerceIn(rect.left + span, 1f),
                    top = (rect.top + dyNorm).coerceIn(0f, rect.bottom - span),
                )
            CropDragHandle.BOTTOM_LEFT ->
                rect.copy(
                    left = (rect.left + dxNorm).coerceIn(0f, rect.right - span),
                    bottom = (rect.bottom + dyNorm).coerceIn(rect.top + span, 1f),
                )
            CropDragHandle.BOTTOM_RIGHT ->
                rect.copy(
                    right = (rect.right + dxNorm).coerceIn(rect.left + span, 1f),
                    bottom = (rect.bottom + dyNorm).coerceIn(rect.top + span, 1f),
                )
            CropDragHandle.LEFT_EDGE ->
                rect.copy(left = (rect.left + dxNorm).coerceIn(0f, rect.right - span))
            CropDragHandle.RIGHT_EDGE ->
                rect.copy(right = (rect.right + dxNorm).coerceIn(rect.left + span, 1f))
            CropDragHandle.TOP_EDGE ->
                rect.copy(top = (rect.top + dyNorm).coerceIn(0f, rect.bottom - span))
            CropDragHandle.BOTTOM_EDGE ->
                rect.copy(bottom = (rect.bottom + dyNorm).coerceIn(rect.top + span, 1f))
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
    previewBitmap: Bitmap?,
    originalWidth: Int,
    originalHeight: Int,
    forBookmark: Boolean,
    onConfirm: (NormalizedCropRect) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val touchSlopPx = with(density) { 32.dp.toPx() }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var rect by remember { mutableStateOf(PanelCropAndStitch.DEFAULT_INITIAL_RECT) }
    var activeHandle by remember { mutableStateOf<CropDragHandle?>(null) }
    var newRectOrigin by remember { mutableStateOf<Offset?>(null) }
    val gridAlpha by animateFloatAsState(
        targetValue = if (activeHandle != null) 0.55f else 0.16f,
        animationSpec = tween(durationMillis = 150),
        label = "cropGridAlpha",
    )

    val imageBitmap =
        remember(previewBitmap) {
            previewBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
        }
    val effectiveW =
        when {
            originalWidth > 0 -> originalWidth
            previewBitmap != null && !previewBitmap.isRecycled -> previewBitmap.width
            else -> 0
        }
    val effectiveH =
        when {
            originalHeight > 0 -> originalHeight
            previewBitmap != null && !previewBitmap.isRecycled -> previewBitmap.height
            else -> 0
        }
    val fittedBounds =
        remember(stageSize, effectiveW, effectiveH) {
            PanelCropAndStitch.computeFittedImageBounds(
                containerWidth = stageSize.width.toFloat(),
                containerHeight = stageSize.height.toFloat(),
                imageWidth = effectiveW,
                imageHeight = effectiveH,
            )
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

    val studioBg = androidx.compose.ui.graphics.Color(0xF70A0B0E)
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
            IconButton(onClick = { rect = PanelCropAndStitch.DEFAULT_INITIAL_RECT }) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.reset),
                    tint = androidx.compose.ui.graphics.Color.White,
                )
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .onSizeChanged { stageSize = it }
                    .pointerInput(fittedBounds, touchSlopPx) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val handle =
                                    PanelCropAndStitch.detectDragHandle(
                                        touchX = start.x,
                                        touchY = start.y,
                                        rect = rect,
                                        bounds = fittedBounds,
                                        touchSlopPx = touchSlopPx,
                                    )
                                activeHandle = handle
                                newRectOrigin = if (handle == CropDragHandle.NEW_RECT) start else null
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                if (fittedBounds.width <= 0f || fittedBounds.height <= 0f) return@detectDragGestures
                                val handle = activeHandle ?: return@detectDragGestures
                                if (handle == CropDragHandle.NEW_RECT) {
                                    val origin = newRectOrigin ?: return@detectDragGestures
                                    rect =
                                        PanelCropAndStitch.normalizeCropRect(
                                            x1 = (origin.x - fittedBounds.left) / fittedBounds.width,
                                            y1 = (origin.y - fittedBounds.top) / fittedBounds.height,
                                            x2 = (change.position.x - fittedBounds.left) / fittedBounds.width,
                                            y2 = (change.position.y - fittedBounds.top) / fittedBounds.height,
                                        )
                                } else {
                                    rect =
                                        PanelCropAndStitch.applyHandleDrag(
                                            rect = rect,
                                            handle = handle,
                                            dxNorm = dragAmount.x / fittedBounds.width,
                                            dyNorm = dragAmount.y / fittedBounds.height,
                                        )
                                }
                            },
                            onDragEnd = {
                                activeHandle = null
                                newRectOrigin = null
                            },
                            onDragCancel = {
                                activeHandle = null
                                newRectOrigin = null
                            },
                        )
                    },
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                CircularProgressIndicator(
                    color = accentColor,
                    modifier = Modifier.size(32.dp),
                )
            }

            if (fittedBounds.width > 0f && fittedBounds.height > 0f) {
                ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                    val imgL = fittedBounds.left
                    val imgT = fittedBounds.top
                    val imgR = fittedBounds.right
                    val imgB = fittedBounds.bottom

                    val l = (imgL + rect.left * fittedBounds.width).coerceIn(imgL, imgR)
                    val t = (imgT + rect.top * fittedBounds.height).coerceIn(imgT, imgB)
                    val r = (imgL + rect.right * fittedBounds.width).coerceIn(l, imgR)
                    val b = (imgT + rect.bottom * fittedBounds.height).coerceIn(t, imgB)
                    val w = r - l
                    val h = b - t

                    if (t > imgT) {
                        drawRect(scrimColor, Offset(imgL, imgT), Size(fittedBounds.width, t - imgT))
                    }
                    if (b < imgB) {
                        drawRect(scrimColor, Offset(imgL, b), Size(fittedBounds.width, imgB - b))
                    }
                    if (l > imgL && h > 0f) {
                        drawRect(scrimColor, Offset(imgL, t), Size(l - imgL, h))
                    }
                    if (r < imgR && h > 0f) {
                        drawRect(scrimColor, Offset(r, t), Size(imgR - r, h))
                    }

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
                    val cornerSegments =
                        listOf(
                            Offset(l, t) to Offset(l + arm, t),
                            Offset(l, t) to Offset(l, t + arm),
                            Offset(r, t) to Offset(r - arm, t),
                            Offset(r, t) to Offset(r, t + arm),
                            Offset(l, b) to Offset(l + arm, b),
                            Offset(l, b) to Offset(l, b - arm),
                            Offset(r, b) to Offset(r - arm, b),
                            Offset(r, b) to Offset(r, b - arm),
                        )
                    for ((startPt, endPt) in cornerSegments) {
                        drawLine(borderShadow, startPt, endPt, strokeWidth = handleStroke + 2.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(handleColor, startPt, endPt, strokeWidth = handleStroke, cap = StrokeCap.Round)
                    }

                    val edgePill = min(26.dp.toPx(), min(w, h) * 0.25f)
                    if (edgePill >= 10.dp.toPx()) {
                        val midX = (l + r) * 0.5f
                        val midY = (t + b) * 0.5f
                        val edgeSegments =
                            listOf(
                                Offset(midX - edgePill * 0.5f, t) to Offset(midX + edgePill * 0.5f, t),
                                Offset(midX - edgePill * 0.5f, b) to Offset(midX + edgePill * 0.5f, b),
                                Offset(l, midY - edgePill * 0.5f) to Offset(l, midY + edgePill * 0.5f),
                                Offset(r, midY - edgePill * 0.5f) to Offset(r, midY + edgePill * 0.5f),
                            )
                        for ((startPt, endPt) in edgeSegments) {
                            drawLine(borderShadow, startPt, endPt, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(borderColor, startPt, endPt, strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
