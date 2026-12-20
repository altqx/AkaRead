package eu.kanade.tachiyomi.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoScrollSpeedTest {
    @Test
    fun clampAndSnapRespectSpeedBoundsAndStep() {
        assertEquals(AutoScrollSpeed.DEFAULT_SPEED, AutoScrollSpeed.clamp(Float.NaN), 0.0001f)
        assertEquals(AutoScrollSpeed.MIN_SPEED, AutoScrollSpeed.clamp(0f), 0.0001f)
        assertEquals(AutoScrollSpeed.MIN_SPEED, AutoScrollSpeed.clamp(Float.NEGATIVE_INFINITY), 0.0001f)
        assertEquals(AutoScrollSpeed.MAX_SPEED, AutoScrollSpeed.clamp(10f), 0.0001f)
        assertEquals(AutoScrollSpeed.MAX_SPEED, AutoScrollSpeed.clamp(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(1.5f, AutoScrollSpeed.clamp(1.5f), 0.0001f)

        assertEquals(1.2f, AutoScrollSpeed.snapToStep(1.24f), 0.0001f)
        assertEquals(1.3f, AutoScrollSpeed.snapToStep(1.26f), 0.0001f)
        assertEquals(AutoScrollSpeed.MIN_SPEED, AutoScrollSpeed.snapToStep(0.1f), 0.0001f)
        assertEquals(AutoScrollSpeed.MAX_SPEED, AutoScrollSpeed.snapToStep(4.0f), 0.0001f)
    }

    @Test
    fun pixelsPerSecondMatchesMihonScaleAndGuardsViewport() {
        assertEquals(0f, AutoScrollSpeed.pixelsPerSecond(1.0f, 0), 0.0001f)
        assertEquals(0f, AutoScrollSpeed.pixelsPerSecond(1.0f, -100), 0.0001f)

        assertEquals(300f, AutoScrollSpeed.pixelsPerSecond(1.0f, 2400), 0.01f)
        assertEquals(150f, AutoScrollSpeed.pixelsPerSecond(0.5f, 2400), 0.01f)
        assertEquals(900f, AutoScrollSpeed.pixelsPerSecond(3.0f, 2400), 0.01f)
        assertEquals(150f, AutoScrollSpeed.pixelsPerSecond(0.1f, 2400), 0.01f)
        assertEquals(900f, AutoScrollSpeed.pixelsPerSecond(5.0f, 2400), 0.01f)
    }

    @Test
    fun frameScrollDeltaIsRefreshRateIndependentAndCapsStalls() {
        assertEquals(0f, AutoScrollSpeed.frameScrollDeltaPx(1.0f, 2400, 0L), 0.0001f)
        assertEquals(0f, AutoScrollSpeed.frameScrollDeltaPx(1.0f, 2400, -16_666_666L), 0.0001f)
        assertEquals(0f, AutoScrollSpeed.frameScrollDeltaPx(1.0f, 0, 16_666_666L), 0.0001f)

        val delta60Hz = AutoScrollSpeed.frameScrollDeltaPx(1.0f, 2400, 16_666_667L) * 60
        val delta120Hz = AutoScrollSpeed.frameScrollDeltaPx(1.0f, 2400, 8_333_333L) * 120
        assertEquals(300f, delta60Hz, 0.5f)
        assertEquals(300f, delta120Hz, 0.5f)
        assertEquals(delta60Hz, delta120Hz, 0.5f)

        val cappedDelta = AutoScrollSpeed.frameScrollDeltaPx(1.0f, 2400, 5_000_000_000L)
        assertEquals(300f * AutoScrollSpeed.MAX_FRAME_DELTA_SECONDS, cappedDelta, 0.01f)
    }

    @Test
    fun accumulateScrollPxPreservesSubPixelProgress() {
        var carry = 0f
        var totalScrolled = 0
        repeat(120) {
            val (whole, nextCarry) = AutoScrollSpeed.accumulateScrollPx(carry, 0.4f)
            totalScrolled += whole
            carry = nextCarry
        }
        assertEquals(48, totalScrolled)
        assertEquals(0f, carry, 0.001f)

        val (sanitizedWhole, sanitizedCarry) = AutoScrollSpeed.accumulateScrollPx(Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(0, sanitizedWhole)
        assertEquals(0f, sanitizedCarry, 0.0001f)
    }

    @Test
    fun pagedIntervalMsMatchesSpeedAndClampsBounds() {
        assertEquals(8_000L, AutoScrollSpeed.pagedIntervalMs(1.0f))
        assertEquals(16_000L, AutoScrollSpeed.pagedIntervalMs(0.5f))
        assertEquals(4_000L, AutoScrollSpeed.pagedIntervalMs(2.0f))
        assertEquals(2_667L, AutoScrollSpeed.pagedIntervalMs(3.0f))
        assertEquals(8_000L, AutoScrollSpeed.pagedIntervalMs(Float.NaN))
        assertEquals(16_000L, AutoScrollSpeed.pagedIntervalMs(0.1f))
        assertEquals(2_667L, AutoScrollSpeed.pagedIntervalMs(10.0f))
    }

    @Test
    fun formatSpeedFormatsClampedValueToOneDecimal() {
        assertEquals("0.5x", AutoScrollSpeed.formatSpeed(0.1f))
        assertEquals("1.0x", AutoScrollSpeed.formatSpeed(Float.NaN))
        assertEquals("1.5x", AutoScrollSpeed.formatSpeed(1.5f))
        assertEquals("3.0x", AutoScrollSpeed.formatSpeed(5.0f))
    }
}
