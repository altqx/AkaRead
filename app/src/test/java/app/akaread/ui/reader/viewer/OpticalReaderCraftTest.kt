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

        assertTrue(AmbientEdgeColorSampler.isEnabled(ReaderBackgroundColor.SMART_PAGE.prefValue))
        assertFalse(AmbientEdgeColorSampler.isEnabled(ReaderBackgroundColor.SMART_THEME.prefValue))
        assertFalse(AmbientEdgeColorSampler.isEnabled(ReaderBackgroundColor.BLACK.prefValue))
        assertEquals(ReaderBackgroundColor.SMART_PAGE, ReaderBackgroundColor.fromPreference(5))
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
    fun bookFoldFlipMathAndSpreadPairingAnimateTurnsWithoutStaticRestOverlay() {
        val atRest =
            BookFoldFlipMath.compute(
                position = 0f,
                width = 1200f,
                height = 1800f,
                isDoublePage = true,
                isReversed = false,
                isVertical = false,
                intensity = 0.8f,
            )
        assertTrue(atRest.visible)
        assertEquals(0f, atRest.rotationY, 0.001f)
        assertEquals(0f, atRest.translationX, 0.001f)
        assertEquals(0f, atRest.foldShadeFactor, 0.0001f)

        val singleLtrTurn =
            BookFoldFlipMath.compute(
                position = -0.5f,
                width = 1200f,
                height = 1800f,
                isDoublePage = false,
                isReversed = false,
                isVertical = false,
                intensity = 0.8f,
            )
        assertTrue(singleLtrTurn.visible)
        assertTrue(singleLtrTurn.isOnTop)
        assertEquals(0f, singleLtrTurn.pivotX, 0.01f)
        assertEquals(-45f, singleLtrTurn.rotationY, 0.01f)
        assertEquals(600f, singleLtrTurn.translationX, 0.01f)
        assertTrue(singleLtrTurn.foldShadeFactor > 0f)

        val singleRtlTurn =
            BookFoldFlipMath.compute(
                position = 0.5f,
                width = 1200f,
                height = 1800f,
                isDoublePage = false,
                isReversed = true,
                isVertical = false,
                intensity = 0.8f,
            )
        assertTrue(singleRtlTurn.visible)
        assertTrue(singleRtlTurn.isOnTop)
        assertEquals(1200f, singleRtlTurn.pivotX, 0.01f)
        assertEquals(45f, singleRtlTurn.rotationY, 0.01f)

        val singleRtlUnderlying =
            BookFoldFlipMath.compute(
                position = -0.5f,
                width = 1200f,
                height = 1800f,
                isDoublePage = false,
                isReversed = true,
                isVertical = false,
                intensity = 0.8f,
            )
        assertTrue(singleRtlUnderlying.visible)
        assertFalse(singleRtlUnderlying.isOnTop)
        assertEquals(0f, singleRtlUnderlying.rotationY, 0.01f)
        assertTrue(singleRtlUnderlying.foldShadeFactor > 0f)

        val doubleSpreadMidTurn =
            BookFoldFlipMath.compute(
                position = -0.25f,
                width = 1200f,
                height = 1800f,
                isDoublePage = true,
                isReversed = false,
                isVertical = false,
                intensity = 0.8f,
            )
        assertTrue(doubleSpreadMidTurn.visible)
        assertTrue(doubleSpreadMidTurn.isOnTop)
        assertEquals(600f, doubleSpreadMidTurn.pivotX, 0.01f)
        assertEquals(-45f, doubleSpreadMidTurn.rotationY, 0.01f)

        val doubleSpreadBackface =
            BookFoldFlipMath.compute(
                position = -0.6f,
                width = 1200f,
                height = 1800f,
                isDoublePage = true,
                isReversed = false,
                isVertical = false,
                intensity = 0.8f,
            )
        assertFalse(doubleSpreadBackface.visible)
        assertFalse(doubleSpreadBackface.isOnTop)
        assertEquals(0f, doubleSpreadBackface.alpha, 0.001f)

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

        val fittedPortrait =
            PanelCropAndStitch.computeFittedImageBounds(
                containerWidth = 1000f,
                containerHeight = 1000f,
                imageWidth = 500,
                imageHeight = 1000,
            )
        assertEquals(250f, fittedPortrait.left, 0.01f)
        assertEquals(0f, fittedPortrait.top, 0.01f)
        assertEquals(500f, fittedPortrait.width, 0.01f)
        assertEquals(1000f, fittedPortrait.height, 0.01f)

        val baseRect = NormalizedCropRect(0.2f, 0.2f, 0.8f, 0.8f)
        assertEquals(
            CropDragHandle.TOP_LEFT,
            PanelCropAndStitch.detectDragHandle(350f, 200f, baseRect, fittedPortrait, touchSlopPx = 32f),
        )
        assertEquals(
            CropDragHandle.BOTTOM_RIGHT,
            PanelCropAndStitch.detectDragHandle(650f, 800f, baseRect, fittedPortrait, touchSlopPx = 32f),
        )
        assertEquals(
            CropDragHandle.LEFT_EDGE,
            PanelCropAndStitch.detectDragHandle(350f, 500f, baseRect, fittedPortrait, touchSlopPx = 32f),
        )
        assertEquals(
            CropDragHandle.MOVE,
            PanelCropAndStitch.detectDragHandle(500f, 500f, baseRect, fittedPortrait, touchSlopPx = 32f),
        )
        assertEquals(
            CropDragHandle.NEW_RECT,
            PanelCropAndStitch.detectDragHandle(270f, 50f, baseRect, fittedPortrait, touchSlopPx = 32f),
        )

        val movedClamped = PanelCropAndStitch.applyHandleDrag(baseRect, CropDragHandle.MOVE, dxNorm = 0.5f, dyNorm = -0.5f)
        assertEquals(0.4f, movedClamped.left, 0.0001f)
        assertEquals(1f, movedClamped.right, 0.0001f)
        assertEquals(0f, movedClamped.top, 0.0001f)
        assertEquals(0.6f, movedClamped.bottom, 0.0001f)

        val resizedMin = PanelCropAndStitch.applyHandleDrag(baseRect, CropDragHandle.LEFT_EDGE, dxNorm = 0.9f, dyNorm = 0f, minSpan = 0.1f)
        assertEquals(0.7f, resizedMin.left, 0.0001f)
        assertEquals(0.8f, resizedMin.right, 0.0001f)

        val squarePreset = PanelCropAndStitch.applyAspectPreset(baseRect, aspectRatio = 1f, imageWidth = 800, imageHeight = 1600)
        val squarePx = PanelCropAndStitch.clampPixelCropRect(squarePreset, 800, 1600)!!
        assertTrue(abs(squarePx.width - squarePx.height) <= 2)
        assertEquals(PanelCropAndStitch.FULL_PAGE_RECT, PanelCropAndStitch.applyAspectPreset(baseRect, null, 800, 1600))

        assertTrue(PanelCropAndStitch.isTallStrip(800, 6000))
        assertFalse(PanelCropAndStitch.isTallStrip(1000, 1400))
        val wtMetrics =
            PanelCropAndStitch.computeWebtoonStageMetrics(
                stageWidth = 1000f,
                stageHeight = 1600f,
                imageWidth = 800,
                imageHeight = 6400,
            )
        assertTrue(wtMetrics.isScrollable)
        assertEquals(8000f, wtMetrics.imageHeightPx, 0.1f)
        assertEquals(6400f, wtMetrics.maxScrollPx, 0.1f)

        val initialScroll =
            PanelCropAndStitch.computeInitialScrollOffsetPx(
                scrollFraction = 0.5f,
                stageHeight = 1600f,
                totalImageHeightPx = 8000f,
            )
        assertEquals(3200f, initialScroll, 0.1f)

        val visibleViewport =
            PanelCropAndStitch.computeVisibleViewportRect(
                scrollOffsetPx = initialScroll,
                stageHeight = 1600f,
                totalImageHeightPx = 8000f,
            )
        assertEquals(0f, visibleViewport.left, 0.0001f)
        assertEquals(1f, visibleViewport.right, 0.0001f)
        assertEquals(0.4f, visibleViewport.top, 0.001f)
        assertEquals(0.6f, visibleViewport.bottom, 0.001f)

        val initialWtRect =
            PanelCropAndStitch.computeInitialViewportCropRect(
                scrollOffsetPx = initialScroll,
                stageHeight = 1600f,
                totalImageHeightPx = 8000f,
            )
        assertTrue(initialWtRect.top > visibleViewport.top)
        assertTrue(initialWtRect.bottom < visibleViewport.bottom)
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

    @Test
    fun bookCurlGeometryPreservesEndpointFlatnessArcLengthAndDoublePageLanding() {
        val w = 1000f
        val h = 1600f
        val cols = BookCurlGeometry.MESH_COLS
        val rows = BookCurlGeometry.MESH_ROWS
        val frontVerts = FloatArray(BookCurlGeometry.VERTEX_COUNT * 2)
        val frontColors = IntArray(BookCurlGeometry.VERTEX_COUNT)
        val backVerts = FloatArray(BookCurlGeometry.VERTEX_COUNT * 2)
        val backColors = IntArray(BookCurlGeometry.VERTEX_COUNT)

        // Endpoint t = 0: completely flat front, zero shadow, no backside
        val atZero =
            BookCurlGeometry.computeFrame(
                progress = 0f,
                width = w,
                height = h,
                isDoublePage = false,
                isReversed = false,
                intensity = 0.8f,
            )
        assertEquals(0f, atZero.castShadowAlpha, 0.0001f)
        assertFalse(BookCurlGeometry.hasVisibleBackside(atZero))
        BookCurlGeometry.fillFrontMesh(atZero, frontVerts, frontColors)
        for (c in 0..cols) {
            val expectedX = (c.toFloat() / cols) * w
            assertEquals(expectedX, frontVerts[c * 2], 0.01f)
            assertEquals(0f, frontVerts[c * 2 + 1], 0.01f)
        }

        // Single-page mid-curl: front vertices never leak past crest silhouette, backside mirrors back
        val midLtr =
            BookCurlGeometry.computeFrame(
                progress = 0.45f,
                width = w,
                height = h,
                isDoublePage = false,
                isReversed = false,
                intensity = 0.7f,
            )
        assertTrue(midLtr.castShadowAlpha > 0f)
        assertTrue(BookCurlGeometry.hasVisibleBackside(midLtr))
        BookCurlGeometry.fillFrontMesh(midLtr, frontVerts, frontColors)
        for (i in 0 until BookCurlGeometry.VERTEX_COUNT) {
            assertTrue("Front vertex $i exceeded crest", frontVerts[i * 2] <= midLtr.crestScreenX + 0.05f)
        }

        // R2L mid-curl: front vertices never leak left of crest silhouette
        val midRtl =
            BookCurlGeometry.computeFrame(
                progress = 0.45f,
                width = w,
                height = h,
                isDoublePage = false,
                isReversed = true,
                intensity = 0.7f,
            )
        BookCurlGeometry.fillFrontMesh(midRtl, frontVerts, frontColors)
        for (i in 0 until BookCurlGeometry.VERTEX_COUNT) {
            assertTrue("R2L front vertex $i leaked past crest", frontVerts[i * 2] >= midRtl.crestScreenX - 0.05f)
        }

        // Inextensibility check: 3D arc length across cylindrical bend matches flat paper length
        val sampleSteps = 200
        val arcSpan = (kotlin.math.PI * midLtr.radius).toFloat()
        val prev = FloatArray(3)
        val curr = FloatArray(3)
        BookCurlGeometry.deformPoint(midLtr, midLtr.foldU, h * 0.5f, prev)
        var measuredArc = 0f
        for (s in 1..sampleSteps) {
            val u = midLtr.foldU + arcSpan * (s.toFloat() / sampleSteps)
            BookCurlGeometry.deformPoint(midLtr, u, h * 0.5f, curr)
            val dx = curr[0] - prev[0]
            val dz = curr[2] - prev[2]
            measuredArc += kotlin.math.hypot(dx.toDouble(), dz.toDouble()).toFloat()
            prev[0] = curr[0]
            prev[1] = curr[1]
            prev[2] = curr[2]
        }
        assertEquals(arcSpan, measuredArc, arcSpan * 0.01f)

        // Double-page L2R at t = 1: incoming left half of toBitmap lands 1:1 pixel-exact (screenX == texX)
        val doubleEndLtr =
            BookCurlGeometry.computeFrame(
                progress = 1f,
                width = w,
                height = h,
                isDoublePage = true,
                isReversed = false,
                intensity = 0.8f,
            )
        assertEquals(0f, doubleEndLtr.castShadowAlpha, 0.0001f)
        BookCurlGeometry.fillBackMesh(doubleEndLtr, backVerts, backColors)
        val halfCols = cols / 2
        for (c in 0..halfCols) {
            val texX = (c.toFloat() / cols) * w
            val actualX = backVerts[c * 2]
            assertEquals("Double-page L2R column $c must land pixel-exact", texX, actualX, 15f)
        }

        // Double-page R2L at t = 1: incoming right half of toBitmap lands 1:1 pixel-exact
        val doubleEndRtl =
            BookCurlGeometry.computeFrame(
                progress = 1f,
                width = w,
                height = h,
                isDoublePage = true,
                isReversed = true,
                intensity = 0.8f,
            )
        BookCurlGeometry.fillBackMesh(doubleEndRtl, backVerts, backColors)
        for (c in halfCols..cols) {
            val texX = (c.toFloat() / cols) * w
            val actualX = backVerts[c * 2]
            assertEquals("Double-page R2L column $c must land pixel-exact", texX, actualX, 15f)
        }

        // NaN & zero-dimension guard
        val bad =
            BookCurlGeometry.computeFrame(
                progress = Float.NaN,
                width = 0f,
                height = -10f,
                isDoublePage = false,
                isReversed = false,
                intensity = Float.POSITIVE_INFINITY,
                tiltRadians = Float.NaN,
            )
        assertTrue(bad.radius.isFinite() && bad.foldU.isFinite() && bad.tiltRadians == 0f)
        assertEquals(0f, BookCurlGeometry.computeTiltRadiansFromDrag(Float.NaN, h), 0.0001f)
    }

    @Test
    fun bookCurlFindsTurningPagesWhenPagerOriginIsNotAdapterPositionZero() {
        val pageWidth = 1080
        val openedPageLeft = 0
        val previousPageLeft = -pageWidth

        assertEquals(openedPageLeft, BookCurlGeometry.leadingPageLeft(270, 0.25f, pageWidth))
        assertEquals(previousPageLeft, BookCurlGeometry.leadingPageLeft(-270, 0.75f, pageWidth))
        assertEquals(5 * pageWidth, BookCurlGeometry.leadingPageLeft(5 * pageWidth + 540, 0.5f, pageWidth))
    }
}
