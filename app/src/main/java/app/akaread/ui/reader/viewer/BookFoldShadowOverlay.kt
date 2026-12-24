package app.akaread.ui.reader.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

data class BookFoldShadowSpec(
    val enabled: Boolean,
    val intensity: Float,
    val spreadGapPx: Int,
    val spineCenterX: Float,
    val shadowHalfWidthPx: Float,
    val stops: List<Pair<Float, Float>>,
) {
    val leftEdgePx: Float
        get() = (spineCenterX - shadowHalfWidthPx).coerceAtLeast(0f)

    val widthPx: Float
        get() = shadowHalfWidthPx * 2f
}

object BookFoldShadowGeometry {
    private const val MIN_HALF_WIDTH_PX = 18f
    private const val MAX_HALF_WIDTH_PX = 128f
    private const val VIEWPORT_HALF_WIDTH_RATIO = 0.045f
    private const val MAX_CENTER_ALPHA = 0.65f

    fun compute(
        viewportWidthPx: Float,
        spreadGapPx: Int,
        intensity: Float,
        hasDualSpread: Boolean,
    ): BookFoldShadowSpec {
        val clampedIntensity = if (intensity.isFinite()) intensity.coerceIn(0f, 1f) else 0f
        val clampedGap = spreadGapPx.coerceAtLeast(0)
        if (!hasDualSpread || viewportWidthPx <= 0f || clampedIntensity <= 0f) {
            return BookFoldShadowSpec(
                enabled = false,
                intensity = clampedIntensity,
                spreadGapPx = clampedGap,
                spineCenterX = (viewportWidthPx / 2f).coerceAtLeast(0f),
                shadowHalfWidthPx = 0f,
                stops = emptyList(),
            )
        }

        val spineCenterX = viewportWidthPx / 2f
        val baseHalfWidth = (viewportWidthPx * VIEWPORT_HALF_WIDTH_RATIO + clampedGap / 2f)
            .coerceIn(MIN_HALF_WIDTH_PX, MAX_HALF_WIDTH_PX)
            .coerceAtMost(spineCenterX)

        val peak = MAX_CENTER_ALPHA * clampedIntensity
        val stops =
            listOf(
                0.00f to 0.00f,
                0.18f to peak * 0.10f,
                0.34f to peak * 0.32f,
                0.45f to peak * 0.72f,
                0.50f to peak,
                0.55f to peak * 0.72f,
                0.66f to peak * 0.32f,
                0.82f to peak * 0.10f,
                1.00f to 0.00f,
            )

        return BookFoldShadowSpec(
            enabled = true,
            intensity = clampedIntensity,
            spreadGapPx = clampedGap,
            spineCenterX = spineCenterX,
            shadowHalfWidthPx = baseHalfWidth,
            stops = stops,
        )
    }
}

object SpreadPairingHelper {
    fun pairSpreadPages(
        pageCount: Int,
        lonePageIndices: Set<Int> = emptySet(),
        virtualBlankPageAtStart: Boolean = false,
    ): List<Pair<Int, Int?>> {
        if (pageCount <= 0) return emptyList()
        val result = mutableListOf<Pair<Int, Int?>>()
        var index = 0
        if (virtualBlankPageAtStart && index < pageCount) {
            result.add(index to null)
            index++
        }
        while (index < pageCount) {
            if (index in lonePageIndices) {
                result.add(index to null)
                index++
                continue
            }
            val next = index + 1
            if (next < pageCount && next !in lonePageIndices) {
                result.add(index to next)
                index += 2
            } else {
                result.add(index to null)
                index++
            }
        }
        return result
    }

    fun effectiveSpreadGapPx(
        hingeGapPx: Int,
        configuredSpreadGapPx: Int,
    ): Int = maxOf(hingeGapPx.coerceAtLeast(0), configuredSpreadGapPx.coerceAtLeast(0))
}

@Composable
fun BookFoldShadowOverlay(
    enabled: Boolean,
    intensity: Float,
    spreadGapPx: Int,
    hasDualSpread: Boolean,
    gutterColor: Color = Color.Black,
    drawGutterStrip: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (!enabled || !hasDualSpread || intensity <= 0f) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val spec =
            BookFoldShadowGeometry.compute(
                viewportWidthPx = size.width,
                spreadGapPx = spreadGapPx,
                intensity = intensity,
                hasDualSpread = hasDualSpread,
            )
        if (!spec.enabled || spec.widthPx <= 0f) return@Canvas

        if (drawGutterStrip && spec.spreadGapPx > 0) {
            val gapWidth = spec.spreadGapPx.toFloat().coerceAtMost(size.width * 0.15f)
            drawRect(
                color = gutterColor,
                topLeft = Offset(spec.spineCenterX - gapWidth / 2f, 0f),
                size = Size(gapWidth, size.height),
            )
        }

        val colorStops =
            spec.stops
                .map { (pos, alpha) -> pos to Color.Black.copy(alpha = alpha) }
                .toTypedArray()

        val startX = spec.leftEdgePx
        val endX = (spec.spineCenterX + spec.shadowHalfWidthPx).coerceAtMost(size.width)
        if (endX > startX) {
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        colorStops = colorStops,
                        startX = startX,
                        endX = endX,
                    ),
                topLeft = Offset(startX, 0f),
                size = Size(endX - startX, size.height),
            )
        }
    }
}
