package app.akaread.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class DownloadScheduleCalculatorTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun evaluatesMidnightCrossingWindowBeforeInsideAndAtBoundary() {
        val start = 23 * 60
        val end = 6 * 60

        val beforeWindow = ZonedDateTime.of(2026, 12, 25, 21, 30, 0, 0, utc)
        val beforeState = DownloadScheduleCalculator.evaluate(beforeWindow, start, end)
        assertFalse(beforeState.isInsideWindow)
        assertEquals(TimeUnit.MINUTES.toMillis(90), beforeState.delayUntilStartMs)
        assertEquals(0L, beforeState.remainingWindowMs)

        val exactStart = ZonedDateTime.of(2026, 12, 25, 23, 0, 0, 0, utc)
        val startState = DownloadScheduleCalculator.evaluate(exactStart, start, end)
        assertTrue(startState.isInsideWindow)
        assertEquals(0L, startState.delayUntilStartMs)
        assertEquals(TimeUnit.HOURS.toMillis(7), startState.remainingWindowMs)

        val afterMidnight = ZonedDateTime.of(2026, 12, 26, 2, 15, 0, 0, utc)
        val insideState = DownloadScheduleCalculator.evaluate(afterMidnight, start, end)
        assertTrue(insideState.isInsideWindow)
        assertEquals(TimeUnit.MINUTES.toMillis(3 * 60 + 45), insideState.remainingWindowMs)

        val exactEnd = ZonedDateTime.of(2026, 12, 26, 6, 0, 0, 0, utc)
        val endState = DownloadScheduleCalculator.evaluate(exactEnd, start, end)
        assertFalse(endState.isInsideWindow)
        assertEquals(TimeUnit.HOURS.toMillis(17), endState.delayUntilStartMs)
    }

    @Test
    fun evaluatesSameDayWindowDstTransitionAndDegenerateEqualWindow() {
        val sameDay =
            DownloadScheduleCalculator.evaluate(
                now = ZonedDateTime.of(2026, 6, 10, 3, 0, 0, 0, utc),
                startMinutes = 1 * 60,
                endMinutes = 5 * 60,
            )
        assertTrue(sameDay.isInsideWindow)
        assertEquals(TimeUnit.HOURS.toMillis(2), sameDay.remainingWindowMs)

        val ny = ZoneId.of("America/New_York")
        // Spring forward on 2026-03-08 skips 02:00-03:00, so 01:00 to 04:00 is 2 real hours.
        val dstSpring =
            DownloadScheduleCalculator.evaluate(
                now = ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, ny),
                startMinutes = 1 * 60,
                endMinutes = 4 * 60,
            )
        assertTrue(dstSpring.isInsideWindow)
        assertEquals(TimeUnit.HOURS.toMillis(2), dstSpring.remainingWindowMs)

        val degenerate =
            DownloadScheduleCalculator.evaluate(
                now = ZonedDateTime.of(2026, 6, 10, 12, 0, 0, 0, utc),
                startMinutes = 60,
                endMinutes = 60,
            )
        assertTrue(degenerate.isInsideWindow)
        assertEquals(Long.MAX_VALUE, degenerate.remainingWindowMs)
    }
}
