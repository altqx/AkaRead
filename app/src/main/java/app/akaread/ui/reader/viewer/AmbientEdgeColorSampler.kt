package app.akaread.ui.reader.viewer

import android.graphics.Bitmap
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

object AmbientEdgeColorSampler {
    private const val QUANT_SHIFT = 3
    private const val BUCKET_COUNT = 1 shl 15
    private const val MIN_ALPHA = 128
    private const val MAX_EDGE_SAMPLES = 96
    private const val MAX_BORDER_DEPTH = 3

    fun isEnabled(
        readerTheme: Int,
        ambientPreferenceEnabled: Boolean,
    ): Boolean =
        ambientPreferenceEnabled ||
            ReaderBackgroundColor.fromPreference(readerTheme) == ReaderBackgroundColor.AMBIENT_EDGE

    fun sampleEdgeColor(
        pixels: IntArray,
        width: Int,
        height: Int,
        fallbackColor: Int = 0xFFFFFFFF.toInt(),
    ): Int {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return fallbackColor
        }
        val accumulator = ModeBucketAccumulator()
        samplePerimeter(width, height) { x, y ->
            accumulator.addArgb(pixels[y * width + x])
        }
        return accumulator.resolve(fallbackColor)
    }

    fun sampleRgbaBuffer(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        fallbackColor: Int = 0xFFFFFFFF.toInt(),
    ): Int {
        if (width <= 0 || height <= 0) return fallbackColor
        val requiredBytes = width.toLong() * height.toLong() * 4L
        if (buffer.remaining().toLong() < requiredBytes) return fallbackColor

        val view = buffer.duplicate()
        val base = view.position()
        val accumulator = ModeBucketAccumulator()
        samplePerimeter(width, height) { x, y ->
            val offset = base + (y * width + x) * 4
            val r = view.get(offset).toInt() and 0xFF
            val g = view.get(offset + 1).toInt() and 0xFF
            val b = view.get(offset + 2).toInt() and 0xFF
            val a = view.get(offset + 3).toInt() and 0xFF
            accumulator.addRgba(r, g, b, a)
        }
        return accumulator.resolve(fallbackColor)
    }

    fun sampleEdgeColor(
        bitmap: Bitmap?,
        fallbackColor: Int = 0xFFFFFFFF.toInt(),
    ): Int {
        if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return fallbackColor
        }
        val width = bitmap.width
        val height = bitmap.height
        val depth = borderDepth(width, height)
        val accumulator = ModeBucketAccumulator()

        val rowBuffer = IntArray(width)
        val xStep = sampleStep(width)
        for (y in 0 until depth) {
            bitmap.getPixels(rowBuffer, 0, width, 0, y, width, 1)
            var x = 0
            while (x < width) {
                accumulator.addArgb(rowBuffer[x])
                x += xStep
            }
            val bottomY = height - 1 - y
            if (bottomY > y) {
                bitmap.getPixels(rowBuffer, 0, width, 0, bottomY, width, 1)
                var bx = 0
                while (bx < width) {
                    accumulator.addArgb(rowBuffer[bx])
                    bx += xStep
                }
            }
        }

        val innerHeight = height - depth * 2
        if (innerHeight > 0) {
            val colBuffer = IntArray(innerHeight)
            val yStep = sampleStep(innerHeight)
            for (x in 0 until depth) {
                bitmap.getPixels(colBuffer, 0, 1, x, depth, 1, innerHeight)
                var iy = 0
                while (iy < innerHeight) {
                    accumulator.addArgb(colBuffer[iy])
                    iy += yStep
                }
                val rightX = width - 1 - x
                if (rightX > x) {
                    bitmap.getPixels(colBuffer, 0, 1, rightX, depth, 1, innerHeight)
                    var riy = 0
                    while (riy < innerHeight) {
                        accumulator.addArgb(colBuffer[riy])
                        riy += yStep
                    }
                }
            }
        }

        return accumulator.resolve(fallbackColor)
    }

    private fun borderDepth(
        width: Int,
        height: Int,
    ): Int = (min(width, height) / 40).coerceIn(1, min(MAX_BORDER_DEPTH, min(width, height)))

    private fun sampleStep(length: Int): Int = max(1, length / MAX_EDGE_SAMPLES)

    private inline fun samplePerimeter(
        width: Int,
        height: Int,
        visit: (x: Int, y: Int) -> Unit,
    ) {
        val depth = borderDepth(width, height)
        val xStep = sampleStep(width)
        val yStep = sampleStep(height)

        for (d in 0 until depth) {
            val topY = d
            val bottomY = height - 1 - d
            var x = 0
            while (x < width) {
                visit(x, topY)
                if (bottomY > topY) {
                    visit(x, bottomY)
                }
                x += xStep
            }
        }

        val yStart = depth
        val yEnd = height - depth
        if (yStart < yEnd) {
            for (d in 0 until depth) {
                val leftX = d
                val rightX = width - 1 - d
                var y = yStart
                while (y < yEnd) {
                    visit(leftX, y)
                    if (rightX > leftX) {
                        visit(rightX, y)
                    }
                    y += yStep
                }
            }
        }
    }

    private class ModeBucketAccumulator {
        private val counts = HashMap<Int, Int>()
        private val rSums = HashMap<Int, Long>()
        private val gSums = HashMap<Int, Long>()
        private val bSums = HashMap<Int, Long>()

        fun addArgb(argb: Int) {
            val a = (argb ushr 24) and 0xFF
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            addRgba(r, g, b, a)
        }

        fun addRgba(
            r: Int,
            g: Int,
            b: Int,
            a: Int,
        ) {
            if (a < MIN_ALPHA) return
            val bucket =
                (((r ushr QUANT_SHIFT) shl 10) or ((g ushr QUANT_SHIFT) shl 5) or (b ushr QUANT_SHIFT)) and
                    (BUCKET_COUNT - 1)
            counts[bucket] = (counts[bucket] ?: 0) + 1
            rSums[bucket] = (rSums[bucket] ?: 0L) + r
            gSums[bucket] = (gSums[bucket] ?: 0L) + g
            bSums[bucket] = (bSums[bucket] ?: 0L) + b
        }

        fun resolve(fallbackColor: Int): Int {
            var bestBucket = -1
            var bestCount = 0
            for ((bucket, count) in counts) {
                if (count > bestCount || (count == bestCount && bucket > bestBucket)) {
                    bestCount = count
                    bestBucket = bucket
                }
            }
            if (bestBucket < 0 || bestCount <= 0) return fallbackColor
            val avgR = ((rSums[bestBucket] ?: 0L) / bestCount).toInt().coerceIn(0, 255)
            val avgG = ((gSums[bestBucket] ?: 0L) / bestCount).toInt().coerceIn(0, 255)
            val avgB = ((bSums[bestBucket] ?: 0L) / bestCount).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (avgR shl 16) or (avgG shl 8) or avgB
        }
    }
}
