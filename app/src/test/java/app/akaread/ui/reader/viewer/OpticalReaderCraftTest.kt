package app.akaread.ui.reader.viewer

import android.view.KeyEvent
import app.akaread.ui.main.MainKeyboardAction
import app.akaread.ui.main.resolveMainKeyboardAction
import app.akaread.ui.reader.ReaderDesktopKeyAction
import app.akaread.ui.reader.resolveReaderDesktopKeyAction
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import kotlin.math.abs

class OpticalReaderCraftTest {
    private fun argb(
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
    ): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun buildBorderedBuffer(
        width: Int,
        height: Int,
        borderColor: Int,
        interiorColorFn: (x: Int, y: Int) -> Int,
        borderWidth: Int = 4,
    ): IntArray {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val isBorder =
                    x < borderWidth || x >= width - borderWidth || y < borderWidth || y >= height - borderWidth
                pixels[y * width + x] = if (isBorder) borderColor else interiorColorFn(x, y)
            }
        }
        return pixels
    }

    @Test
    fun ambientEdgeSamplerSelectsPerimeterModeOverNoisyInteriorAndOutliers() {
        val w = 100
        val h = 140
        val white = argb(255, 255, 255)
        val cream = argb(245, 235, 214)
        val night = argb(20, 22, 28)

        val whitePixels =
            buildBorderedBuffer(w, h, white, interiorColorFn = { x, y ->
                argb((x * 7) % 256, (y * 11) % 256, ((x + y) * 5) % 256)
            })
        assertEquals(white, AmbientEdgeColorSampler.sampleEdgeColor(whitePixels, w, h))

        val creamPixels =
            buildBorderedBuffer(w, h, cream, interiorColorFn = { x, y ->
                if ((x + y) % 2 == 0) argb(10, 10, 10) else argb(220, 30, 60)
            })
        for (x in 0 until 10) {
            creamPixels[x] = argb(0, 0, 0)
        }
        assertEquals(cream, AmbientEdgeColorSampler.sampleEdgeColor(creamPixels, w, h))

        val nightPixels =
            buildBorderedBuffer(w, h, night, interiorColorFn = { _, _ -> white })
        assertEquals(night, AmbientEdgeColorSampler.sampleEdgeColor(nightPixels, w, h))

        val rgbaBuffer = ByteBuffer.allocate(w * h * 4)
        for (px in creamPixels) {
            rgbaBuffer.put(((px ushr 16) and 0xFF).toByte())
            rgbaBuffer.put(((px ushr 8) and 0xFF).toByte())
            rgbaBuffer.put((px and 0xFF).toByte())
            rgbaBuffer.put(((px ushr 24) and 0xFF).toByte())
        }
        rgbaBuffer.flip()
        val initialPos = rgbaBuffer.position()
        val initialLimit = rgbaBuffer.limit()
        assertEquals(cream, AmbientEdgeColorSampler.sampleRgbaBuffer(rgbaBuffer, w, h))
        assertEquals(initialPos, rgbaBuffer.position())
        assertEquals(initialLimit, rgbaBuffer.limit())

        val fallback = argb(42, 43, 44)
        val transparentPixels = IntArray(40 * 40) { argb(200, 100, 50, a = 0) }
        assertEquals(fallback, AmbientEdgeColorSampler.sampleEdgeColor(transparentPixels, 40, 40, fallback))
        assertEquals(fallback, AmbientEdgeColorSampler.sampleEdgeColor(IntArray(0), 0, 0, fallback))
        assertEquals(fallback, AmbientEdgeColorSampler.sampleRgbaBuffer(ByteBuffer.allocate(4), 10, 10, fallback))

        assertTrue(AmbientEdgeColorSampler.isEnabled(ReaderBackgroundColor.AMBIENT_EDGE.prefValue, false))
        assertTrue(AmbientEdgeColorSampler.isEnabled(ReaderBackgroundColor.BLACK.prefValue, true))
        assertFalse(AmbientEdgeColorSampler.isEnabled(ReaderBackgroundColor.BLACK.prefValue, false))
    }

    @Test
    fun magnifyingLoupeOffsetsFromThumbClampsToViewportAndEnforcesZoomRange() {
        val vw = 1080f
        val vh = 1920f
        val radius = 150f
        val offset = 210f
        val margin = 24f

        val center =
            MagnifyingLoupeController.computeLoupePlacement(
                touchX = 540f,
                touchY = 960f,
                viewportWidth = vw,
                viewportHeight = vh,
                radiusPx = radius,
                magnification = 2.5f,
                thumbOffsetPx = offset,
                edgeMarginPx = margin,
            )!!
        assertEquals(540f, center.centerX, 0.01f)
        assertEquals(750f, center.centerY, 0.01f)
        assertEquals(2.5f, center.magnification, 0.01f)

        val topEdge =
            MagnifyingLoupeController.computeLoupePlacement(
                touchX = 540f,
                touchY = 80f,
                viewportWidth = vw,
                viewportHeight = vh,
                radiusPx = radius,
                magnification = 4.5f,
                thumbOffsetPx = offset,
                edgeMarginPx = margin,
            )!!
        assertTrue("Loupe near top edge should flip below finger", topEdge.centerY > topEdge.sourceY)
        assertTrue(topEdge.centerY - topEdge.radiusPx >= margin - 0.01f)
        assertTrue(topEdge.centerY + topEdge.radiusPx <= vh - margin + 0.01f)
        assertEquals(MagnifyingLoupeController.MAX_MAGNIFICATION, topEdge.magnification, 0.001f)

        val topLeftCorner =
            MagnifyingLoupeController.computeLoupePlacement(
                touchX = 10f,
                touchY = 20f,
                viewportWidth = vw,
                viewportHeight = vh,
                radiusPx = radius,
                magnification = 1.2f,
                thumbOffsetPx = offset,
                edgeMarginPx = margin,
            )!!
        assertTrue(topLeftCorner.centerX - topLeftCorner.radiusPx >= margin - 0.01f)
        assertTrue(topLeftCorner.centerY - topLeftCorner.radiusPx >= margin - 0.01f)
        assertEquals(MagnifyingLoupeController.MIN_MAGNIFICATION, topLeftCorner.magnification, 0.001f)

        val controller = MagnifyingLoupeController(magnification = Float.NaN)
        assertEquals(MagnifyingLoupeController.DEFAULT_MAGNIFICATION, controller.magnification, 0.001f)
        assertFalse(controller.isActive)
        assertNull(controller.move(100f, 100f, vw, vh))

        assertNotNull(controller.activate(400f, 800f, vw, vh))
        assertTrue(controller.isActive)
        val moved = controller.move(420f, 820f, vw, vh)
        assertNotNull(moved)
        assertEquals(420f, moved!!.sourceX, 0.01f)
        controller.dismiss()
        assertFalse(controller.isActive)
    }

    @Test
    fun bookFoldShadowGeometryAndSpreadPairingEnforceSpineSymmetryAndBlankShift() {
        val disabled = BookFoldShadowGeometry.compute(1200f, 0, 0.6f, hasDualSpread = false)
        assertFalse(disabled.enabled)
        assertTrue(disabled.stops.isEmpty())

        val zeroIntensity = BookFoldShadowGeometry.compute(1200f, 16, 0f, hasDualSpread = true)
        assertFalse(zeroIntensity.enabled)

        val normal = BookFoldShadowGeometry.compute(1200f, spreadGapPx = 0, intensity = 0.8f, hasDualSpread = true)
        val gapped = BookFoldShadowGeometry.compute(1200f, spreadGapPx = 32, intensity = 0.8f, hasDualSpread = true)
        assertTrue(normal.enabled)
        assertEquals(600f, normal.spineCenterX, 0.01f)
        assertTrue("Spread gap should widen shadow band", gapped.shadowHalfWidthPx > normal.shadowHalfWidthPx)
        assertEquals(0f, normal.stops.first().second, 0.0001f)
        assertEquals(0f, normal.stops.last().second, 0.0001f)
        val centerStop = normal.stops.first { abs(it.first - 0.5f) < 0.001f }
        assertTrue(normal.stops.all { it.second <= centerStop.second + 1e-6f })
        for (i in 0 until normal.stops.size / 2) {
            assertEquals(normal.stops[i].second, normal.stops[normal.stops.lastIndex - i].second, 1e-5f)
        }

        assertEquals(
            listOf(0 to 1, 2 to 3, 4 to null),
            SpreadPairingHelper.pairSpreadPages(pageCount = 5, virtualBlankPageAtStart = false),
        )
        assertEquals(
            listOf(0 to null, 1 to 2, 3 to 4),
            SpreadPairingHelper.pairSpreadPages(pageCount = 5, virtualBlankPageAtStart = true),
        )
        assertEquals(
            listOf(0 to null, 1 to null, 2 to 3, 4 to null),
            SpreadPairingHelper.pairSpreadPages(
                pageCount = 5,
                lonePageIndices = setOf(1),
                virtualBlankPageAtStart = false,
            ),
        )
        assertEquals(
            listOf(0 to null, 1 to null, 2 to 3, 4 to 5),
            SpreadPairingHelper.pairSpreadPages(
                pageCount = 6,
                lonePageIndices = setOf(1),
                virtualBlankPageAtStart = true,
            ),
        )
        assertEquals(24, SpreadPairingHelper.effectiveSpreadGapPx(hingeGapPx = 12, configuredSpreadGapPx = 24))
        assertEquals(30, SpreadPairingHelper.effectiveSpreadGapPx(hingeGapPx = 30, configuredSpreadGapPx = 10))
    }

    @Test
    fun readerBackJumpStackEnforcesPushDedupPopAndCapacityCap() {
        val stack = ReaderBackJumpStack(maxEntries = 3)
        assertTrue(stack.isEmpty)
        assertNull(stack.pop())

        val p0 = ReaderJumpPoint(chapterId = 10L, pageIndex = 2)
        val p1 = ReaderJumpPoint(chapterId = 10L, pageIndex = 15)
        val p2 = ReaderJumpPoint(chapterId = 11L, pageIndex = 0)
        val p3 = ReaderJumpPoint(chapterId = 12L, pageIndex = 7)
        val p4 = ReaderJumpPoint(chapterId = 13L, pageIndex = 1)

        assertFalse(stack.recordJump(from = p0, to = p0))
        assertFalse(stack.recordJump(from = ReaderJumpPoint(10L, -1), to = p1))
        assertTrue(stack.recordJump(from = p0, to = p1))
        assertFalse("Consecutive duplicate origin must be ignored", stack.recordJump(from = p0, to = p2))
        assertEquals(1, stack.size)

        assertTrue(stack.recordJump(from = p1, to = p2))
        assertTrue(stack.recordJump(from = p2, to = p3))
        assertEquals(3, stack.size)

        assertTrue(stack.recordJump(from = p3, to = p4))
        assertEquals(3, stack.size)
        assertEquals(p3, stack.peek())
        assertEquals(p3, stack.pop())
        assertEquals(p2, stack.pop())
        assertEquals(p1, stack.pop())
        assertNull("Oldest entry p0 should have been evicted", stack.pop())
        assertTrue(stack.isEmpty)
    }

    @Test
    fun readerMicroStatusBarComputesBatteryThresholdSessionNotchAndEta() {
        assertTrue(ReaderMicroStatusMath.shouldShowBattery(25, thresholdPercent = 25))
        assertTrue(ReaderMicroStatusMath.shouldShowBattery(10, thresholdPercent = 25))
        assertTrue(ReaderMicroStatusMath.shouldShowBattery(0, thresholdPercent = 25))
        assertFalse(ReaderMicroStatusMath.shouldShowBattery(26, thresholdPercent = 25))
        assertFalse(ReaderMicroStatusMath.shouldShowBattery(98, thresholdPercent = 25))
        assertFalse(ReaderMicroStatusMath.shouldShowBattery(null, thresholdPercent = 25))
        assertFalse(ReaderMicroStatusMath.shouldShowBattery(-5, thresholdPercent = 25))
        assertFalse(ReaderMicroStatusMath.shouldShowBattery(105, thresholdPercent = 25))

        assertNull(ReaderMicroStatusMath.computeSessionNotchFraction(0, totalPages = 1))
        assertNull(ReaderMicroStatusMath.computeSessionNotchFraction(5, totalPages = 5))
        assertEquals(0f, ReaderMicroStatusMath.computeSessionNotchFraction(0, totalPages = 21)!!, 0.001f)
        assertEquals(0.5f, ReaderMicroStatusMath.computeSessionNotchFraction(10, totalPages = 21)!!, 0.001f)
        assertEquals(1f, ReaderMicroStatusMath.computeSessionNotchFraction(20, totalPages = 21)!!, 0.001f)

        assertEquals(0.5f, ReaderMicroStatusMath.computeProgressFraction(10, totalPages = 21), 0.001f)
        assertEquals(1f, ReaderMicroStatusMath.computeProgressFraction(0, totalPages = 1), 0.001f)

        assertEquals(3, ReaderMicroStatusMath.estimateMinutesRemaining(currentPageIndex = 8, totalPages = 21, secondsPerPage = 15f))
        assertEquals(0, ReaderMicroStatusMath.estimateMinutesRemaining(currentPageIndex = 20, totalPages = 21, secondsPerPage = 15f))
        assertEquals("<1m", ReaderMicroStatusMath.formatEtaLabel(0))
        assertEquals("4m", ReaderMicroStatusMath.formatEtaLabel(4))
        assertEquals("1h", ReaderMicroStatusMath.formatEtaLabel(60))
        assertEquals("1h 15m", ReaderMicroStatusMath.formatEtaLabel(75))
    }

    @Test
    fun panelCropAndStitchClampsRectsAndComputesProportionalVerticalStitchPlan() {
        val inverted = PanelCropAndStitch.normalizeCropRect(x1 = 0.8f, y1 = 0.9f, x2 = 0.2f, y2 = 0.1f)
        assertEquals(0.2f, inverted.left, 0.0001f)
        assertEquals(0.1f, inverted.top, 0.0001f)
        assertEquals(0.8f, inverted.right, 0.0001f)
        assertEquals(0.9f, inverted.bottom, 0.0001f)

        val tinyEdge = PanelCropAndStitch.normalizeCropRect(x1 = -0.2f, y1 = 1.3f, x2 = -0.1f, y2 = 1.4f, minSpan = 0.05f)
        assertEquals(0f, tinyEdge.left, 0.0001f)
        assertEquals(0.05f, tinyEdge.right, 0.0001f)
        assertEquals(0.95f, tinyEdge.top, 0.0001f)
        assertEquals(1f, tinyEdge.bottom, 0.0001f)

        val pxRect = PanelCropAndStitch.clampPixelCropRect(inverted, imageWidth = 1000, imageHeight = 2000)!!
        assertEquals(200, pxRect.left)
        assertEquals(200, pxRect.top)
        assertEquals(800, pxRect.right)
        assertEquals(1800, pxRect.bottom)
        assertNull(PanelCropAndStitch.clampPixelCropRect(inverted, imageWidth = 0, imageHeight = 100))

        val plan =
            PanelCropAndStitch.computeVerticalStitchPlan(
                stripSizes = listOf(800 to 1200, 400 to 600, 800 to 1000, 800 to 900),
                maxStrips = 3,
                maxOutputHeight = 10000,
            )!!
        assertEquals(800, plan.targetWidth)
        assertEquals(3, plan.placements.size)
        assertEquals(3400, plan.totalHeight)
        assertEquals(0, plan.placements[0].destTop)
        assertEquals(1200, plan.placements[0].destHeight)
        assertEquals(1200, plan.placements[1].destTop)
        assertEquals(1200, plan.placements[1].destHeight)
        assertEquals(2400, plan.placements[2].destTop)
        assertEquals(1000, plan.placements[2].destHeight)

        val capped =
            PanelCropAndStitch.computeVerticalStitchPlan(
                stripSizes = listOf(1000 to 6000, 1000 to 6000),
                maxStrips = 3,
                maxOutputHeight = 6000,
            )!!
        assertEquals(500, capped.targetWidth)
        assertEquals(6000, capped.totalHeight)
        assertNull(PanelCropAndStitch.computeVerticalStitchPlan(listOf(0 to 100, -1 to 50)))
    }

    @Test
    fun desktopShortcutsClassifyTabSwitchSearchAndEscapeWithModifierGuards() {
        assertEquals(MainKeyboardAction.TAB_1, resolveMainKeyboardAction(KeyEvent.KEYCODE_1, isCtrlPressed = true))
        assertEquals(MainKeyboardAction.TAB_2, resolveMainKeyboardAction(KeyEvent.KEYCODE_2, isCtrlPressed = true))
        assertEquals(MainKeyboardAction.TAB_3, resolveMainKeyboardAction(KeyEvent.KEYCODE_3, isCtrlPressed = true))
        assertEquals(MainKeyboardAction.TAB_4, resolveMainKeyboardAction(KeyEvent.KEYCODE_4, isCtrlPressed = true))
        assertNull(resolveMainKeyboardAction(KeyEvent.KEYCODE_1, isCtrlPressed = false))
        assertNull(resolveMainKeyboardAction(KeyEvent.KEYCODE_1, isCtrlPressed = true, isAltPressed = true))

        assertEquals(MainKeyboardAction.SEARCH, resolveMainKeyboardAction(KeyEvent.KEYCODE_SLASH, isCtrlPressed = false))
        assertNull(
            resolveMainKeyboardAction(
                KeyEvent.KEYCODE_SLASH,
                isCtrlPressed = false,
                isTextInputFocused = true,
            ),
        )
        assertEquals(MainKeyboardAction.ESCAPE, resolveMainKeyboardAction(KeyEvent.KEYCODE_ESCAPE, isCtrlPressed = false))

        assertEquals(ReaderDesktopKeyAction.OPEN_CHAPTERS, resolveReaderDesktopKeyAction(KeyEvent.KEYCODE_SLASH))
        assertEquals(ReaderDesktopKeyAction.ESCAPE, resolveReaderDesktopKeyAction(KeyEvent.KEYCODE_ESCAPE))
        assertNull(resolveReaderDesktopKeyAction(KeyEvent.KEYCODE_SLASH, isCtrlPressed = true))
    }
}
