package app.akaread.ui.reader.viewer.webtoon

import app.akaread.ui.reader.viewer.SmartGutterSplitter
import kotlin.math.roundToInt

const val DEFAULT_MAX_STRIP_HEIGHT = 2048
const val DEFAULT_OFFSCREEN_EVICTION_BYTES = 64L * 1024 * 1024
const val ARGB_8888_BYTES_PER_PIXEL = 4

data class StripSlice(
    val top: Int,
    val height: Int,
) {
    val bottom: Int
        get() = top + height
}

data class StripPlan(
    val sourceWidth: Int,
    val sourceHeight: Int,
    val sampleSize: Int,
    val maxStripHeight: Int,
    val slices: List<StripSlice>,
)

fun shouldUseStripedRendering(
    width: Int,
    height: Int,
    isAnimated: Boolean,
    maxStripHeight: Int = DEFAULT_MAX_STRIP_HEIGHT,
): Boolean = !isAnimated && width > 0 && height > 0 && maxStripHeight > 0 && height > maxStripHeight

fun clampMaxStripHeight(
    glMaxTextureSize: Int,
    cap: Int = DEFAULT_MAX_STRIP_HEIGHT,
): Int {
    if (cap <= 0) return DEFAULT_MAX_STRIP_HEIGHT
    if (glMaxTextureSize <= 0) return cap
    return minOf(glMaxTextureSize, cap)
}

fun normalizeSampleSize(sampleSize: Int): Int {
    if (sampleSize <= 1) return 1
    // ca.mpreg.imagedecoder.ImageDecoder requires a positive power-of-two sample size.
    return Integer.highestOneBit(sampleSize)
}

fun computeSampleSize(
    sourceWidth: Int,
    targetWidth: Int,
): Int {
    if (sourceWidth <= 0 || targetWidth <= 0 || sourceWidth <= targetWidth) return 1
    var sampleSize = 1
    while (sourceWidth.toLong() / (sampleSize.toLong() * 2) >= targetWidth) {
        sampleSize *= 2
    }
    return sampleSize
}

fun planStrips(
    width: Int,
    height: Int,
    maxStripHeight: Int = DEFAULT_MAX_STRIP_HEIGHT,
    sampleSize: Int = 1,
): List<StripSlice> {
    if (width <= 0 || height <= 0 || maxStripHeight <= 0) return emptyList()
    val effectiveSampleSize = normalizeSampleSize(sampleSize)
    val sourceStep = (maxStripHeight.toLong() * effectiveSampleSize).coerceAtMost(height.toLong()).toInt()
    val slices = ArrayList<StripSlice>(((height.toLong() + sourceStep - 1) / sourceStep).toInt())
    var top = 0
    while (top < height) {
        val sliceHeight = minOf(sourceStep, height - top)
        slices.add(StripSlice(top = top, height = sliceHeight))
        top += sliceHeight
    }
    return slices
}

fun createStripPlan(
    width: Int,
    height: Int,
    targetWidth: Int,
    maxStripHeight: Int = DEFAULT_MAX_STRIP_HEIGHT,
): StripPlan {
    val sampleSize = computeSampleSize(sourceWidth = width, targetWidth = targetWidth)
    return StripPlan(
        sourceWidth = width,
        sourceHeight = height,
        sampleSize = sampleSize,
        maxStripHeight = maxStripHeight,
        slices = planStrips(width = width, height = height, maxStripHeight = maxStripHeight, sampleSize = sampleSize),
    )
}

fun createSmartStripPlan(
    width: Int,
    height: Int,
    targetWidth: Int,
    rowEnergies: FloatArray,
    maxStripHeight: Int = DEFAULT_MAX_STRIP_HEIGHT,
    searchWindowPx: Int = SmartGutterSplitter.DEFAULT_SEARCH_WINDOW_PX,
): StripPlan {
    val sampleSize = computeSampleSize(sourceWidth = width, targetWidth = targetWidth)
    val slices =
        SmartGutterSplitter.planSmartStrips(
            width = width,
            height = height,
            rowEnergies = rowEnergies,
            maxStripHeight = maxStripHeight,
            sampleSize = sampleSize,
            searchWindowPx = searchWindowPx,
        )
    return StripPlan(
        sourceWidth = width,
        sourceHeight = height,
        sampleSize = sampleSize,
        maxStripHeight = maxStripHeight,
        slices = slices,
    )
}

fun estimateDecodedBytes(
    width: Int,
    height: Int,
    sampleSize: Int = 1,
    bytesPerPixel: Int = ARGB_8888_BYTES_PER_PIXEL,
): Long {
    if (width <= 0 || height <= 0 || bytesPerPixel <= 0) return 0L
    val s = normalizeSampleSize(sampleSize).toLong()
    val decodedWidth = (width.toLong() + s - 1) / s
    val decodedHeight = (height.toLong() + s - 1) / s
    return decodedWidth * decodedHeight * bytesPerPixel
}

fun shouldEvictOffScreen(
    totalBytes: Long,
    thresholdBytes: Long = DEFAULT_OFFSCREEN_EVICTION_BYTES,
): Boolean = totalBytes > thresholdBytes

fun computeScaledHeight(
    viewWidth: Int,
    imageWidth: Int,
    imageHeight: Int,
): Int {
    if (viewWidth <= 0 || imageWidth <= 0 || imageHeight <= 0) return 0
    return (viewWidth.toLong() * imageHeight / imageWidth).toInt()
}

fun visibleStripRange(
    stripHeights: List<Int>,
    imageWidth: Int,
    viewWidth: Int,
    clipTop: Int,
    clipBottom: Int,
): IntRange {
    if (stripHeights.isEmpty() || imageWidth <= 0 || viewWidth <= 0 || clipBottom <= clipTop) {
        return IntRange.EMPTY
    }
    val scale = viewWidth.toFloat() / imageWidth
    var srcTop = 0
    var first = -1
    var last = -1
    for (i in stripHeights.indices) {
        val top = (srcTop * scale).roundToInt()
        srcTop += stripHeights[i]
        val bottom = (srcTop * scale).roundToInt()
        if (bottom <= clipTop) continue
        if (top >= clipBottom) break
        if (first == -1) first = i
        last = i
    }
    return if (first == -1) IntRange.EMPTY else first..last
}
