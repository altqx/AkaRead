package eu.kanade.tachiyomi.util.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class DateExtensionsTest {
    @Test
    fun relativeDayDifferenceRespectsOffShortAndLongCutoffs() {
        val today = LocalDate.of(2026, 5, 10)

        assertNull(relativeDayDifference(today, today, relativeDays = 0))
        assertNull(relativeDayDifference(today.minusDays(1), today, relativeDays = 0))

        assertEquals(0L, relativeDayDifference(today, today, relativeDays = 2))
        assertEquals(1L, relativeDayDifference(today.minusDays(1), today, relativeDays = 2))
        assertNull(relativeDayDifference(today.minusDays(2), today, relativeDays = 2))
        assertEquals(-1L, relativeDayDifference(today.plusDays(1), today, relativeDays = 2))
        assertNull(relativeDayDifference(today.plusDays(2), today, relativeDays = 2))

        assertEquals(0L, relativeDayDifference(today, today, relativeDays = 7))
        assertEquals(6L, relativeDayDifference(today.minusDays(6), today, relativeDays = 7))
        assertNull(relativeDayDifference(today.minusDays(7), today, relativeDays = 7))
        assertEquals(-6L, relativeDayDifference(today.plusDays(6), today, relativeDays = 7))
        assertNull(relativeDayDifference(today.plusDays(7), today, relativeDays = 7))
    }

    @Test
    fun relativeDayDifferenceUsesCalendarDaysInGivenZone() {
        val nowMillis = Instant.parse("2026-05-10T01:00:00Z").toEpochMilli()
        val previousUtcDay = Instant.parse("2026-05-09T23:00:00Z").toEpochMilli()
        val twoUtcDaysAgo = Instant.parse("2026-05-08T23:59:59Z").toEpochMilli()

        assertEquals(1L, relativeDayDifference(previousUtcDay, nowMillis, relativeDays = 2, zoneId = ZoneOffset.UTC))
        assertNull(relativeDayDifference(twoUtcDaysAgo, nowMillis, relativeDays = 2, zoneId = ZoneOffset.UTC))
        assertEquals(2L, relativeDayDifference(twoUtcDaysAgo, nowMillis, relativeDays = 7, zoneId = ZoneOffset.UTC))
    }

    @Test
    fun absoluteDateAndTimeFormattersRespectPatternsAndTimeModes() {
        val utc = TimeZone.getTimeZone("UTC")
        val instant = Instant.parse("2026-05-10T14:05:00Z")
        val date = Date.from(instant)

        assertEquals(
            "2026-05-10",
            formatAbsoluteDate(instant.toEpochMilli(), pattern = "yyyy-MM-dd", locale = Locale.US, zoneId = ZoneOffset.UTC),
        )
        assertEquals(
            "10 May 2026",
            formatAbsoluteDate(instant.toEpochMilli(), pattern = "dd MMM yyyy", locale = Locale.US, zoneId = ZoneOffset.UTC),
        )

        assertNull(resolveUse24Hour(isFollowLanguage = true, isFollowSystem = false, is24HourSystem = true, force24Hour = false))
        assertEquals(true, resolveUse24Hour(isFollowLanguage = false, isFollowSystem = true, is24HourSystem = true, force24Hour = false))
        assertEquals(false, resolveUse24Hour(isFollowLanguage = false, isFollowSystem = true, is24HourSystem = false, force24Hour = true))
        assertEquals(true, resolveUse24Hour(isFollowLanguage = false, isFollowSystem = false, is24HourSystem = false, force24Hour = true))
        assertEquals(false, resolveUse24Hour(isFollowLanguage = false, isFollowSystem = false, is24HourSystem = true, force24Hour = false))

        val dateFormat = textDateFormatFor("yyyy-MM-dd", Locale.US).apply { timeZone = utc }
        val time24 = textTimeFormatFor(use24Hours = true, locale = Locale.US, bestPattern = "B").apply { timeZone = utc }
        val time12 = textTimeFormatFor(use24Hours = false, locale = Locale.US).apply { timeZone = utc }

        assertEquals("2026-05-10 14:05", date.toTimestampString(dateFormat, time24))
        assertEquals("2026-05-10 2:05 PM", date.toTimestampString(dateFormat, time12))
    }
}
