package app.akaread.ui.reader.viewer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.akaread.R
import kotlin.math.ceil
import kotlin.math.floor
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
    onConfirm: (NormalizedCropRect) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var rect by remember { mutableStateOf(NormalizedCropRect(0.15f, 0.2f, 0.85f, 0.7f)) }
    var dragOrigin by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f))
                .onSizeChanged { containerSize = it }
                .pointerInput(containerSize) {
                    detectDragGestures(
                        onDragStart = { start ->
                            dragOrigin = start
                        },
                        onDrag = { change, _ ->
                            val origin = dragOrigin ?: return@detectDragGestures
                            val w = containerSize.width.toFloat()
                            val h = containerSize.height.toFloat()
                            if (w > 0f && h > 0f) {
                                rect =
                                    PanelCropAndStitch.normalizeCropRect(
                                        x1 = origin.x / w,
                                        y1 = origin.y / h,
                                        x2 = change.position.x / w,
                                        y2 = change.position.y / h,
                                    )
                            }
                        },
                        onDragEnd = { dragOrigin = null },
                        onDragCancel = { dragOrigin = null },
                    )
                },
    ) {
        val strokeColor = MaterialTheme.colorScheme.primary
        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
            val left = rect.left * size.width
            val top = rect.top * size.height
            val width = rect.width * size.width
            val height = rect.height * size.height
            drawRect(
                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.14f),
                topLeft = Offset(left, top),
                size = Size(width, height),
            )
            drawRect(
                color = strokeColor,
                topLeft = Offset(left, top),
                size = Size(width, height),
                style = Stroke(width = 2.5.dp.toPx()),
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 20.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                FilledTonalButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(onClick = { onConfirm(rect) }) {
                    Text(stringResource(R.string.crop_and_share_panel))
                }
            }
        }
    }
}
