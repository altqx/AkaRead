package app.akaread.ui.reader.viewer

import kotlin.math.roundToInt

internal data class ContinuousSeekTarget(
    val pageIndex: Int,
    val inPageFraction: Float,
)

internal fun computeContinuousSeekTarget(
    pageCount: Int,
    progress: Float,
): ContinuousSeekTarget {
    val clamped = progress.coerceIn(0f, 1f)
    if (pageCount <= 1) {
        return ContinuousSeekTarget(pageIndex = 0, inPageFraction = clamped)
    }
    if (clamped >= 1f) {
        return ContinuousSeekTarget(pageIndex = pageCount - 1, inPageFraction = 1f)
    }
    val scaled = clamped * pageCount
    val pageIndex = scaled.toInt().coerceIn(0, pageCount - 1)
    val inPageFraction = (scaled - pageIndex).coerceIn(0f, 1f)
    return ContinuousSeekTarget(pageIndex = pageIndex, inPageFraction = inPageFraction)
}

internal fun computeContinuousScrollOffsetPx(
    itemHeightPx: Int,
    viewportHeightPx: Int,
    inPageFraction: Float,
    isLastPage: Boolean,
): Int {
    val safeHeight = itemHeightPx.coerceAtLeast(0)
    val safeViewport = viewportHeightPx.coerceAtLeast(0)
    val maxOffset =
        if (isLastPage) {
            (safeHeight - safeViewport).coerceAtLeast(0)
        } else {
            safeHeight
        }
    return (maxOffset * inPageFraction.coerceIn(0f, 1f)).roundToInt()
}

internal fun computeContinuousChapterProgress(
    pageIndex: Int,
    pageCount: Int,
    scrollOffsetInPagePx: Int,
    itemHeightPx: Int,
    viewportHeightPx: Int,
): Float {
    if (pageCount <= 0) return 0f
    val clampedIndex = pageIndex.coerceIn(0, pageCount - 1)
    val isLastPage = clampedIndex == pageCount - 1
    val denominator =
        if (isLastPage) {
            (itemHeightPx - viewportHeightPx).coerceAtLeast(1)
        } else {
            itemHeightPx.coerceAtLeast(1)
        }
    val inPage = (scrollOffsetInPagePx.toFloat() / denominator.toFloat()).coerceIn(0f, 1f)
    if (pageCount == 1) return inPage
    return ((clampedIndex + inPage) / pageCount.toFloat()).coerceIn(0f, 1f)
}

internal fun computeFineScrubScale(
    perpendicularDistancePx: Float,
    fineThresholdPx: Float,
): Float {
    if (fineThresholdPx <= 0f || perpendicularDistancePx <= fineThresholdPx) return 1f
    val normalized = ((perpendicularDistancePx - fineThresholdPx) / (fineThresholdPx * 2f)).coerceIn(0f, 1f)
    return 1f - normalized * 0.65f
}
