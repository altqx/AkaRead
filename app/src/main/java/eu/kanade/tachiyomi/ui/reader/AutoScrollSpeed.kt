package eu.kanade.tachiyomi.ui.reader

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object AutoScrollSpeed {
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 3.0f
    const val DEFAULT_SPEED = 1.0f
    const val SPEED_STEP = 0.1f
    const val SLIDER_STEPS = 24
    val SPEED_RANGE: ClosedFloatingPointRange<Float> = MIN_SPEED..MAX_SPEED

    const val BASE_SCREEN_SECONDS = 8.0f
    const val BASE_PAGED_INTERVAL_MS = 8_000L
    const val MIN_PAGED_INTERVAL_MS = 1_000L
    const val MAX_PAGED_INTERVAL_MS = 30_000L
    const val MAX_FRAME_DELTA_SECONDS = 0.25f

    private const val NANOS_PER_SECOND = 1_000_000_000.0

    fun clamp(speed: Float): Float =
        if (speed.isNaN()) {
            DEFAULT_SPEED
        } else {
            speed.coerceIn(MIN_SPEED, MAX_SPEED)
        }

    fun snapToStep(speed: Float): Float {
        val clamped = clamp(speed)
        val steps = ((clamped - MIN_SPEED) / SPEED_STEP).roundToInt()
        return clamp(MIN_SPEED + steps * SPEED_STEP)
    }

    fun pixelsPerSecond(
        speed: Float,
        viewportHeightPx: Int,
    ): Float {
        if (viewportHeightPx <= 0) return 0f
        return viewportHeightPx * clamp(speed) / BASE_SCREEN_SECONDS
    }

    fun frameScrollDeltaPx(
        speed: Float,
        viewportHeightPx: Int,
        deltaNanos: Long,
    ): Float {
        if (viewportHeightPx <= 0 || deltaNanos <= 0L) return 0f
        val deltaSeconds = (deltaNanos / NANOS_PER_SECOND).toFloat().coerceAtMost(MAX_FRAME_DELTA_SECONDS)
        return pixelsPerSecond(speed, viewportHeightPx) * deltaSeconds
    }

    fun accumulateScrollPx(
        carryPx: Float,
        deltaPx: Float,
    ): Pair<Int, Float> {
        val safeCarry = if (carryPx.isFinite()) carryPx else 0f
        val safeDelta = if (deltaPx.isFinite()) deltaPx else 0f
        val total = safeCarry + safeDelta
        val whole = total.toInt()
        return whole to (total - whole)
    }

    fun pagedIntervalMs(speed: Float): Long =
        (BASE_PAGED_INTERVAL_MS / clamp(speed))
            .roundToLong()
            .coerceIn(MIN_PAGED_INTERVAL_MS, MAX_PAGED_INTERVAL_MS)

    fun formatSpeed(speed: Float): String = String.format(Locale.US, "%.1fx", clamp(speed))
}
