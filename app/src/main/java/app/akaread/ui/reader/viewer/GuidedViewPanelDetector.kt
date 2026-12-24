package app.akaread.ui.reader.viewer

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class PanelReadingDirection {
    RTL,
    LTR,
}

data class PanelRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int
        get() = (right - left).coerceAtLeast(0)

    val height: Int
        get() = (bottom - top).coerceAtLeast(0)

    val area: Long
        get() = width.toLong() * height.toLong()

    val centerX: Float
        get() = (left + right) * 0.5f

    val centerY: Float
        get() = (top + bottom) * 0.5f
}

data class GuidedViewConfig(
    val minPanelAreaRatio: Float = 0.02f,
    val minGutterThicknessPx: Int = 4,
    val backgroundTolerance: Int = 24,
    val maxGutterNonBgRatio: Float = 0.02f,
    val maxRecursionDepth: Int = 6,
    val readingDirection: PanelReadingDirection = PanelReadingDirection.RTL,
)

data class EinkPanelMask(
    val activePanel: PanelRect,
    val pageWidth: Int,
    val pageHeight: Int,
    val maskRegions: List<PanelRect>,
)

object GuidedViewPanelDetector {
    fun detectPanels(
        argbPixels: IntArray,
        width: Int,
        height: Int,
        config: GuidedViewConfig = GuidedViewConfig(),
    ): List<PanelRect> {
        if (width <= 0 || height <= 0 || argbPixels.size < width * height) return emptyList()
        val luma = IntArray(width * height)
        for (i in 0 until width * height) {
            val px = argbPixels[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            luma[i] = (77 * r + 150 * g + 29 * b) ushr 8
        }
        return detectPanelsFromLuma(luma, width, height, config)
    }

    fun detectPanelsFromLuma(
        luma: IntArray,
        width: Int,
        height: Int,
        config: GuidedViewConfig = GuidedViewConfig(),
    ): List<PanelRect> {
        if (width <= 0 || height <= 0 || luma.size < width * height) return emptyList()
        val bgLuma = estimatePerimeterBackgroundLuma(luma, width, height)
        val rawPanels = mutableListOf<PanelRect>()
        val root =
            trimRegion(luma, width, PanelRect(0, 0, width, height), bgLuma, config)
                ?: return listOf(PanelRect(0, 0, width, height))

        xyCut(luma, width, root, bgLuma, config, depth = 0, out = rawPanels)

        val minArea = (width.toLong() * height.toLong() * config.minPanelAreaRatio.coerceAtLeast(0f)).toLong()
        val filtered = rawPanels.filter { it.width > 0 && it.height > 0 && it.area >= minArea }
        val finalPanels = if (filtered.isNotEmpty()) filtered else listOf(root)
        return sortReadingOrder(finalPanels, config.readingDirection)
    }

    fun sortReadingOrder(
        panels: List<PanelRect>,
        direction: PanelReadingDirection,
    ): List<PanelRect> {
        if (panels.size <= 1) return panels

        val sortedByTop = panels.sortedWith(compareBy<PanelRect> { it.top }.thenBy { it.left })
        val bands = mutableListOf<MutableList<PanelRect>>()
        for (panel in sortedByTop) {
            val matchingBand =
                bands.firstOrNull { band ->
                    val bandTop = band.minOf { it.top }
                    val bandBottom = band.maxOf { it.bottom }
                    val overlap = min(bandBottom, panel.bottom) - max(bandTop, panel.top)
                    val minHeight = min(bandBottom - bandTop, panel.height).coerceAtLeast(1)
                    overlap >= minHeight * 0.5f
                }
            if (matchingBand != null) {
                matchingBand.add(panel)
            } else {
                bands.add(mutableListOf(panel))
            }
        }

        bands.sortBy { band -> band.minOf { it.top } }
        val ordered = ArrayList<PanelRect>(panels.size)
        for (band in bands) {
            when (direction) {
                PanelReadingDirection.RTL -> band.sortWith(compareByDescending<PanelRect> { it.right }.thenBy { it.top })
                PanelReadingDirection.LTR -> band.sortWith(compareBy<PanelRect> { it.left }.thenBy { it.top })
            }
            ordered.addAll(band)
        }
        return ordered
    }

    fun buildEinkPanelMask(
        activePanel: PanelRect,
        pageWidth: Int,
        pageHeight: Int,
    ): EinkPanelMask {
        val clamped =
            PanelRect(
                left = activePanel.left.coerceIn(0, pageWidth),
                top = activePanel.top.coerceIn(0, pageHeight),
                right = activePanel.right.coerceIn(0, pageWidth),
                bottom = activePanel.bottom.coerceIn(0, pageHeight),
            )
        val regions = mutableListOf<PanelRect>()
        if (clamped.top > 0) {
            regions.add(PanelRect(0, 0, pageWidth, clamped.top))
        }
        if (clamped.bottom < pageHeight) {
            regions.add(PanelRect(0, clamped.bottom, pageWidth, pageHeight))
        }
        if (clamped.left > 0 && clamped.bottom > clamped.top) {
            regions.add(PanelRect(0, clamped.top, clamped.left, clamped.bottom))
        }
        if (clamped.right < pageWidth && clamped.bottom > clamped.top) {
            regions.add(PanelRect(clamped.right, clamped.top, pageWidth, clamped.bottom))
        }
        return EinkPanelMask(
            activePanel = clamped,
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            maskRegions = regions,
        )
    }

    private fun xyCut(
        luma: IntArray,
        stride: Int,
        region: PanelRect,
        bgLuma: Int,
        config: GuidedViewConfig,
        depth: Int,
        out: MutableList<PanelRect>,
    ) {
        if (depth >= config.maxRecursionDepth || region.width <= config.minGutterThicknessPx || region.height <= config.minGutterThicknessPx) {
            out.add(region)
            return
        }

        val horizontalCuts = findHorizontalGutters(luma, stride, region, bgLuma, config)
        if (horizontalCuts.isNotEmpty()) {
            var curTop = region.top
            for ((cutStart, cutEnd) in horizontalCuts) {
                if (cutStart > curTop) {
                    trimRegion(luma, stride, PanelRect(region.left, curTop, region.right, cutStart), bgLuma, config)?.let { sub ->
                        xyCut(luma, stride, sub, bgLuma, config, depth + 1, out)
                    }
                }
                curTop = cutEnd
            }
            if (curTop < region.bottom) {
                trimRegion(luma, stride, PanelRect(region.left, curTop, region.right, region.bottom), bgLuma, config)?.let { sub ->
                    xyCut(luma, stride, sub, bgLuma, config, depth + 1, out)
                }
            }
            return
        }

        val verticalCuts = findVerticalGutters(luma, stride, region, bgLuma, config)
        if (verticalCuts.isNotEmpty()) {
            var curLeft = region.left
            for ((cutStart, cutEnd) in verticalCuts) {
                if (cutStart > curLeft) {
                    trimRegion(luma, stride, PanelRect(curLeft, region.top, cutStart, region.bottom), bgLuma, config)?.let { sub ->
                        xyCut(luma, stride, sub, bgLuma, config, depth + 1, out)
                    }
                }
                curLeft = cutEnd
            }
            if (curLeft < region.right) {
                trimRegion(luma, stride, PanelRect(curLeft, region.top, region.right, region.bottom), bgLuma, config)?.let { sub ->
                    xyCut(luma, stride, sub, bgLuma, config, depth + 1, out)
                }
            }
            return
        }

        out.add(region)
    }

    private fun findHorizontalGutters(
        luma: IntArray,
        stride: Int,
        region: PanelRect,
        bgLuma: Int,
        config: GuidedViewConfig,
    ): List<Pair<Int, Int>> {
        val cuts = mutableListOf<Pair<Int, Int>>()
        var runStart = -1
        for (y in region.top until region.bottom) {
            if (isRowGutter(luma, stride, y, region.left, region.right, bgLuma, config)) {
                if (runStart == -1) runStart = y
            } else if (runStart != -1) {
                if (runStart > region.top && y - runStart >= config.minGutterThicknessPx) {
                    cuts.add(runStart to y)
                }
                runStart = -1
            }
        }
        return cuts
    }

    private fun findVerticalGutters(
        luma: IntArray,
        stride: Int,
        region: PanelRect,
        bgLuma: Int,
        config: GuidedViewConfig,
    ): List<Pair<Int, Int>> {
        val cuts = mutableListOf<Pair<Int, Int>>()
        var runStart = -1
        for (x in region.left until region.right) {
            if (isColumnGutter(luma, stride, x, region.top, region.bottom, bgLuma, config)) {
                if (runStart == -1) runStart = x
            } else if (runStart != -1) {
                if (runStart > region.left && x - runStart >= config.minGutterThicknessPx) {
                    cuts.add(runStart to x)
                }
                runStart = -1
            }
        }
        return cuts
    }

    private fun trimRegion(
        luma: IntArray,
        stride: Int,
        region: PanelRect,
        bgLuma: Int,
        config: GuidedViewConfig,
    ): PanelRect? {
        var top = region.top
        var bottom = region.bottom
        var left = region.left
        var right = region.right

        while (top < bottom && isRowGutter(luma, stride, top, left, right, bgLuma, config)) top++
        while (bottom > top && isRowGutter(luma, stride, bottom - 1, left, right, bgLuma, config)) bottom--
        if (top >= bottom) return null

        while (left < right && isColumnGutter(luma, stride, left, top, bottom, bgLuma, config)) left++
        while (right > left && isColumnGutter(luma, stride, right - 1, top, bottom, bgLuma, config)) right--
        if (left >= right) return null

        return PanelRect(left, top, right, bottom)
    }

    private fun isRowGutter(
        luma: IntArray,
        stride: Int,
        y: Int,
        left: Int,
        right: Int,
        bgLuma: Int,
        config: GuidedViewConfig,
    ): Boolean {
        val width = right - left
        if (width <= 0) return true
        val maxNonBg = (width * config.maxGutterNonBgRatio).toInt()
        var nonBg = 0
        val rowOffset = y * stride
        for (x in left until right) {
            if (abs(luma[rowOffset + x] - bgLuma) > config.backgroundTolerance) {
                nonBg++
                if (nonBg > maxNonBg) return false
            }
        }
        return true
    }

    private fun isColumnGutter(
        luma: IntArray,
        stride: Int,
        x: Int,
        top: Int,
        bottom: Int,
        bgLuma: Int,
        config: GuidedViewConfig,
    ): Boolean {
        val height = bottom - top
        if (height <= 0) return true
        val maxNonBg = (height * config.maxGutterNonBgRatio).toInt()
        var nonBg = 0
        for (y in top until bottom) {
            if (abs(luma[y * stride + x] - bgLuma) > config.backgroundTolerance) {
                nonBg++
                if (nonBg > maxNonBg) return false
            }
        }
        return true
    }

    private fun estimatePerimeterBackgroundLuma(
        luma: IntArray,
        width: Int,
        height: Int,
    ): Int {
        val histogram = IntArray(256)
        for (x in 0 until width) {
            histogram[luma[x]]++
            histogram[luma[(height - 1) * width + x]]++
        }
        for (y in 1 until height - 1) {
            histogram[luma[y * width]]++
            histogram[luma[y * width + (width - 1)]]++
        }
        var bestBin = 255
        var bestCount = -1
        for (i in histogram.indices) {
            if (histogram[i] > bestCount) {
                bestCount = histogram[i]
                bestBin = i
            }
        }
        return bestBin
    }
}
