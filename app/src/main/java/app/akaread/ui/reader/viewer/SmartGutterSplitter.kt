package app.akaread.ui.reader.viewer

import app.akaread.ui.reader.viewer.webtoon.DEFAULT_MAX_STRIP_HEIGHT
import app.akaread.ui.reader.viewer.webtoon.StripSlice
import app.akaread.ui.reader.viewer.webtoon.normalizeSampleSize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object SmartGutterSplitter {
    const val DEFAULT_SEARCH_WINDOW_PX = 256
    const val DEFAULT_MIN_STRIP_HEIGHT = 128

    fun computeRowEnergies(
        argbPixels: IntArray,
        width: Int,
        height: Int,
    ): FloatArray {
        if (width <= 0 || height <= 0 || argbPixels.size < width * height) return FloatArray(0)

        val luma = IntArray(width * height)
        for (i in 0 until width * height) {
            val px = argbPixels[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            luma[i] = (77 * r + 150 * g + 29 * b) ushr 8
        }
        return computeRowEnergiesFromLuma(luma, width, height)
    }

    fun computeRowEnergiesFromLuma(
        luma: IntArray,
        width: Int,
        height: Int,
    ): FloatArray {
        if (width <= 0 || height <= 0 || luma.size < width * height) return FloatArray(0)
        val energies = FloatArray(height)
        for (y in 0 until height) {
            val rowOffset = y * width
            var sum = 0L
            for (x in 0 until width) {
                sum += luma[rowOffset + x]
            }
            val mean = sum.toFloat() / width.toFloat()

            var varianceSum = 0f
            var edgeSum = 0f
            val prevOffset = max(0, y - 1) * width
            val nextOffset = min(height - 1, y + 1) * width

            for (x in 0 until width) {
                val cur = luma[rowOffset + x]
                val diff = cur - mean
                varianceSum += diff * diff

                val left = luma[rowOffset + max(0, x - 1)]
                val right = luma[rowOffset + min(width - 1, x + 1)]
                val gx = abs(right - left)
                val gy = abs(luma[nextOffset + x] - luma[prevOffset + x])
                edgeSum += (gx + gy)
            }

            val rowVariance = varianceSum / width.toFloat()
            val sobelEdgeEnergy = edgeSum / width.toFloat()
            energies[y] = rowVariance + sobelEdgeEnergy
        }
        return energies
    }

    fun findBestGutterRow(
        rowEnergies: FloatArray,
        targetY: Int,
        searchWindowPx: Int = DEFAULT_SEARCH_WINDOW_PX,
        minY: Int = 1,
        maxY: Int = rowEnergies.lastIndex,
    ): Int {
        if (rowEnergies.isEmpty()) return targetY.coerceAtLeast(1)
        val clampedMin = minY.coerceIn(0, rowEnergies.lastIndex)
        val clampedMax = maxY.coerceIn(clampedMin, rowEnergies.lastIndex)
        val start = max(clampedMin, targetY - searchWindowPx.coerceAtLeast(0))
        val end = min(clampedMax, targetY + searchWindowPx.coerceAtLeast(0))

        var bestY = targetY.coerceIn(start, end)
        var bestScore = Float.POSITIVE_INFINITY
        var bestDistance = Int.MAX_VALUE

        for (y in start..end) {
            val prev = rowEnergies[max(0, y - 1)]
            val cur = rowEnergies[y]
            val next = rowEnergies[min(rowEnergies.lastIndex, y + 1)]
            val smoothed = (prev + cur * 2f + next) * 0.25f
            val dist = abs(y - targetY)
            if (smoothed < bestScore - 1e-4f || (abs(smoothed - bestScore) <= 1e-4f && dist < bestDistance)) {
                bestScore = smoothed
                bestDistance = dist
                bestY = y
            }
        }
        return bestY
    }

    fun planSmartStrips(
        width: Int,
        height: Int,
        rowEnergies: FloatArray,
        maxStripHeight: Int = DEFAULT_MAX_STRIP_HEIGHT,
        sampleSize: Int = 1,
        searchWindowPx: Int = DEFAULT_SEARCH_WINDOW_PX,
        minStripHeight: Int = DEFAULT_MIN_STRIP_HEIGHT,
    ): List<StripSlice> {
        if (width <= 0 || height <= 0 || maxStripHeight <= 0) return emptyList()
        val effectiveSampleSize = normalizeSampleSize(sampleSize)
        val sourceStep = (maxStripHeight.toLong() * effectiveSampleSize).coerceAtMost(height.toLong()).toInt()
        if (rowEnergies.size < height || height <= sourceStep) {
            val slices = ArrayList<StripSlice>()
            var top = 0
            while (top < height) {
                val sliceHeight = min(sourceStep, height - top)
                slices.add(StripSlice(top = top, height = sliceHeight))
                top += sliceHeight
            }
            return slices
        }

        val effectiveMinStep = min(minStripHeight.coerceAtLeast(1), sourceStep)
        val slices = ArrayList<StripSlice>()
        var top = 0
        while (top < height) {
            val maxBottom = min(top + sourceStep, height)
            if (maxBottom >= height) {
                slices.add(StripSlice(top = top, height = height - top))
                break
            }
            val searchMin = max(top + effectiveMinStep, maxBottom - searchWindowPx.coerceAtLeast(0))
            val splitY =
                findBestGutterRow(
                    rowEnergies = rowEnergies,
                    targetY = maxBottom,
                    searchWindowPx = searchWindowPx,
                    minY = searchMin,
                    maxY = maxBottom,
                ).coerceIn(top + 1, maxBottom)
            slices.add(StripSlice(top = top, height = splitY - top))
            top = splitY
        }
        return slices
    }
}
