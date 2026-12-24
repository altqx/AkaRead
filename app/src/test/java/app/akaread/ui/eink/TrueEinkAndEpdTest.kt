package app.akaread.ui.eink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrueEinkAndEpdTest {
    private class FakeEpdBridge(
        override val name: String = "fake_epd",
        private val available: Boolean = true,
    ) : EpdHardwareBridge {
        val appliedModes = mutableListOf<EpdWaveformMode>()
        var fullRefreshCount = 0

        override fun isAvailable(): Boolean = available

        override fun applyWaveform(
            view: Any?,
            mode: EpdWaveformMode,
        ): Boolean {
            appliedModes += mode
            return true
        }

        override fun triggerFullRefresh(view: Any?): Boolean {
            fullRefreshCount++
            return true
        }
    }

    private class FakeFrontlightBridge(
        override val name: String = "fake_frontlight",
        private val available: Boolean = true,
    ) : FrontlightHardwareBridge {
        var lastBrightness: Int? = null
        var lastWarmth: Int? = null

        override fun isAvailable(): Boolean = available

        override fun setBrightness(
            context: Any?,
            levelPercent: Int,
        ): Boolean {
            lastBrightness = levelPercent
            return true
        }

        override fun setWarmth(
            context: Any?,
            levelPercent: Int,
        ): Boolean {
            lastWarmth = levelPercent
            return true
        }
    }

    @Test
    fun epdWaveformMappingAndCadenceAndJvmFallback() {
        val bridge = FakeEpdBridge()
        val controller =
            EpdWaveformController(
                bridges = listOf(bridge),
                preferRegalForPageTurns = false,
                panWaveformMode = EpdWaveformMode.A2,
                fullRefreshEveryNPages = 3,
            )

        assertEquals(EpdWaveformMode.GC16, controller.resolveWaveform(EpdAction.PAGE_TURN))
        assertEquals(EpdWaveformMode.DU, controller.resolveWaveform(EpdAction.MICRO_HUD_TICK))
        assertEquals(EpdWaveformMode.A2, controller.resolveWaveform(EpdAction.PINCH_OR_PAN_START))
        assertEquals(EpdWaveformMode.GC16, controller.resolveWaveform(EpdAction.PINCH_OR_PAN_END))
        assertEquals(EpdWaveformMode.GC16, controller.resolveWaveform(EpdAction.FULL_REFRESH))

        controller.preferRegalForPageTurns = true
        controller.panWaveformMode = EpdWaveformMode.ANIMATION
        assertEquals(EpdWaveformMode.REGAL, controller.resolveWaveform(EpdAction.PAGE_TURN))
        assertEquals(EpdWaveformMode.ANIMATION, controller.resolveWaveform(EpdAction.PINCH_OR_PAN_START))

        val r1 = controller.dispatch(EpdAction.PAGE_TURN)
        val r2 = controller.dispatch(EpdAction.PAGE_TURN)
        val r3 = controller.dispatch(EpdAction.PAGE_TURN)
        assertFalse(r1.triggeredFullRefresh)
        assertFalse(r2.triggeredFullRefresh)
        assertTrue(r3.triggeredFullRefresh)
        assertEquals(0, controller.pageTurnsSinceFullRefresh)
        assertEquals(1, bridge.fullRefreshCount)
        assertEquals(listOf(EpdWaveformMode.REGAL, EpdWaveformMode.REGAL), bridge.appliedModes)

        val hudTick = controller.dispatch(EpdAction.MICRO_HUD_TICK)
        assertEquals(EpdWaveformMode.DU, hudTick.waveformMode)
        assertFalse(hudTick.triggeredFullRefresh)
        assertTrue(hudTick.appliedToHardware)

        val panStart = controller.dispatch(EpdAction.PINCH_OR_PAN_START)
        val panEnd = controller.dispatch(EpdAction.PINCH_OR_PAN_END)
        assertEquals(EpdWaveformMode.ANIMATION, panStart.waveformMode)
        assertEquals(EpdWaveformMode.GC16, panEnd.waveformMode)

        val jvmController = EpdWaveformController()
        assertNull(jvmController.activeBridge())
        val fallback = jvmController.dispatch(EpdAction.PAGE_TURN)
        assertFalse(fallback.appliedToHardware)
        assertNull(fallback.bridgeName)
        assertEquals(EpdWaveformMode.GC16, fallback.waveformMode)
    }

    @Test
    fun deferredPanGuardThrottlesAndFlushesOnSettle() {
        var clock = 1_000L
        val guard =
            DeferredPanGuard(
                minRedrawIntervalMs = 100L,
                minDeltaPx = 20f,
                clockMs = { clock },
            )

        val start = guard.onPanStart()
        assertFalse(start.shouldRedraw)
        assertEquals(EpdAction.PINCH_OR_PAN_START, start.epdAction)

        clock += 50L
        val tooSoon = guard.onPanDelta(dx = 30f, dy = 0f)
        assertFalse(tooSoon.shouldRedraw)

        clock += 60L
        val flushed = guard.onPanDelta(dx = 5f, dy = 0f)
        assertTrue(flushed.shouldRedraw)
        assertEquals(35f, flushed.flushDx, 0.001f)
        assertEquals(0f, flushed.flushDy, 0.001f)

        clock += 150L
        val tooSmall = guard.onPanDelta(dx = 6f, dy = 8f)
        assertFalse(tooSmall.shouldRedraw)

        clock += 20L
        val settle = guard.onPanEnd()
        assertTrue(settle.shouldRedraw)
        assertEquals(6f, settle.flushDx, 0.001f)
        assertEquals(8f, settle.flushDy, 0.001f)
        assertEquals(EpdAction.PINCH_OR_PAN_END, settle.epdAction)
    }

    @Test
    fun frontlightEdgeSwipeDeltaAndClampingAndFallback() {
        val bridge = FakeFrontlightBridge()
        val controller =
            FrontlightController(
                bridges = listOf(bridge),
                initialBrightness = 50,
                initialWarmth = 40,
            )

        assertEquals(FrontlightEdge.LEFT, controller.detectEdge(touchX = 20f, viewportWidth = 1000f))
        assertEquals(FrontlightEdge.RIGHT, controller.detectEdge(touchX = 950f, viewportWidth = 1000f))
        assertNull(controller.detectEdge(touchX = 500f, viewportWidth = 1000f))

        val brighter = controller.applyEdgeSwipe(FrontlightEdge.LEFT, deltaY = -250f, viewportHeight = 1000f)
        assertEquals(75, brighter.brightnessPercent)
        assertEquals(40, brighter.warmthPercent)
        assertEquals(75, bridge.lastBrightness)
        assertTrue(brighter.appliedToHardware)

        val clampedMax = controller.applyEdgeSwipe(FrontlightEdge.LEFT, deltaY = -1000f, viewportHeight = 1000f)
        assertEquals(100, clampedMax.brightnessPercent)

        val cooler = controller.applyEdgeSwipe(FrontlightEdge.RIGHT, deltaY = 600f, viewportHeight = 1000f)
        assertEquals(0, cooler.warmthPercent)
        assertEquals(0, bridge.lastWarmth)

        val jvmController = FrontlightController(initialBrightness = 120, initialWarmth = -10)
        assertEquals(100, jvmController.current.brightnessPercent)
        assertEquals(0, jvmController.current.warmthPercent)
        assertNull(jvmController.activeBridge())
        val noop = jvmController.setWarmth(35)
        assertEquals(35, noop.warmthPercent)
        assertFalse(noop.appliedToHardware)
    }

    @Test
    fun paginatedLibraryMathClampingAndAlphaJump() {
        val controller = PaginatedLibraryController(totalItems = 25, columns = 3, rowsPerPage = 3)
        assertEquals(9, controller.current.pageSize)
        assertEquals(3, controller.current.totalPages)
        assertEquals(0..8, controller.current.sliceRange)
        assertFalse(controller.current.hasPrevious)
        assertTrue(controller.current.hasNext)

        val page1 = controller.nextPage()
        assertEquals(1, page1.currentPage)
        assertEquals(9..17, page1.sliceRange)

        val page2 = controller.nextPage()
        assertEquals(2, page2.currentPage)
        assertEquals(18..24, page2.sliceRange)
        assertFalse(page2.hasNext)

        assertEquals(2, controller.nextPage().currentPage)
        assertEquals(0, controller.jumpToPage(-5).currentPage)
        assertEquals(2, controller.jumpToPage(99).currentPage)

        val titles =
            listOf(
                "007 File",
                "Akira",
                "Berserk",
                "Chainsaw Man",
                "Dorohedoro",
                "Eden",
                "Frieren",
                "Gantz",
                "Hellsing",
                "Inuyasha",
                "JoJo",
                "Kingdom",
                "Monster",
                "Naruto",
                "One Piece",
            )
        controller.configure(totalItems = titles.size, columns = 2, rowsPerPage = 2)
        assertEquals(4, controller.current.pageSize)
        assertEquals(4, controller.current.totalPages)

        val jumpedM = controller.jumpToLetter('m', titles)
        assertEquals(3, jumpedM.currentPage)
        assertEquals(listOf("Monster", "Naruto", "One Piece"), controller.slice(titles))

        val jumpedHash = controller.jumpToLetter('#', titles)
        assertEquals(0, jumpedHash.currentPage)
        assertEquals(listOf("007 File", "Akira", "Berserk", "Chainsaw Man"), controller.slice(titles))

        val unmatched = controller.jumpToLetter('Z', titles)
        assertEquals(0, unmatched.currentPage)
    }

    @Test
    fun trueEinkUiPolicyEnforcesHighContrastZeroElevationAndTypographyFloor() {
        val disabled = TrueEinkUiPolicy.create(enabled = false)
        assertFalse(disabled.enabled)
        assertTrue(disabled.blurEnabled)
        assertTrue(disabled.animationsEnabled)
        assertEquals(11f, disabled.resolveFontSizeSp(11f), 0.001f)

        val enabled = TrueEinkUiPolicy.create(enabled = true, boldTypography = true)
        assertTrue(enabled.enabled)
        assertFalse(enabled.blurEnabled)
        assertFalse(enabled.ripplesEnabled)
        assertFalse(enabled.animationsEnabled)
        assertFalse(enabled.windowTransitionsEnabled)
        assertEquals(0f, enabled.tonalElevationDp, 0.001f)
        assertEquals(0f, enabled.dialogDimAmount, 0.001f)
        assertEquals(0xFFFFFFFFL, enabled.backgroundArgb)
        assertEquals(0xFF000000L, enabled.inkArgb)
        assertEquals(1.5f, enabled.borderWidthDp, 0.001f)
        assertEquals(14f, enabled.minFontSizeSp, 0.001f)
        assertTrue(enabled.boldTypography)
        assertEquals(14f, enabled.resolveFontSizeSp(10f), 0.001f)
        assertEquals(14f, enabled.resolveFontSizeSp(14f), 0.001f)
        assertEquals(18f, enabled.resolveFontSizeSp(18f), 0.001f)
    }
}
