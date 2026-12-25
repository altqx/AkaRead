package app.akaread.data.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateNotificationHelperTest {
    @Test
    fun shortCriticalTextStaysWithinSevenCharactersAcrossScales() {
        assertEquals("1/9", LiveUpdateNotificationHelper.formatShortCriticalText(1, 9, false))
        assertEquals("12/48", LiveUpdateNotificationHelper.formatShortCriticalText(12, 48, false))
        assertEquals("99/999", LiveUpdateNotificationHelper.formatShortCriticalText(99, 999, false))
        assertEquals("100/999", LiveUpdateNotificationHelper.formatShortCriticalText(100, 999, false))
        // Exceeds 7 chars ("999/1000"), so switches to compact percentage.
        assertEquals("99%", LiveUpdateNotificationHelper.formatShortCriticalText(999, 1000, false))
        assertEquals("100%", LiveUpdateNotificationHelper.formatShortCriticalText(1500, 1000, false))
        assertEquals("0/10", LiveUpdateNotificationHelper.formatShortCriticalText(-5, 10, false))

        assertNull(LiveUpdateNotificationHelper.formatShortCriticalText(0, 0, false))
        assertNull(LiveUpdateNotificationHelper.formatShortCriticalText(5, 10, true))

        val samples = listOf(1 to 5, 42 to 120, 500 to 1200, 12345 to 99999)
        samples.forEach { (current, total) ->
            val formatted = LiveUpdateNotificationHelper.formatShortCriticalText(current, total, false)!!
            assertTrue(
                "Expected '$formatted' <= 7 chars",
                formatted.length <= LiveUpdateNotificationHelper.MAX_SHORT_CRITICAL_TEXT_LENGTH,
            )
        }
    }

    @Test
    fun progressSpecNormalizesBoundsAndGuaranteesPositiveSegmentLength() {
        val indeterminate = LiveUpdateNotificationHelper.buildProgressSpec(current = -1, total = 0, indeterminate = false)
        assertTrue(indeterminate.indeterminate)
        assertEquals(0, indeterminate.current)
        assertEquals(1, indeterminate.segmentLength)
        assertNull(indeterminate.shortCriticalText)

        val determinate = LiveUpdateNotificationHelper.buildProgressSpec(current = 18, total = 12, indeterminate = false)
        assertFalse(determinate.indeterminate)
        assertEquals(12, determinate.current)
        assertEquals(12, determinate.total)
        assertEquals(12, determinate.segmentLength)
        assertEquals("12/12", determinate.shortCriticalText)
    }
}
