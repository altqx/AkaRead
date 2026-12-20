package app.akaread.util.manga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class ReleasePatternTest {
    @Test
    fun everyDaysNavigatesAndTieBreaksNearest() {
        val weekly = ReleasePattern.EveryDays(days = 7, onSchedule = LocalDate.of(2026, 1, 1))
        assertEquals(LocalDate.of(2026, 1, 8), weekly.nextAfter(LocalDate.of(2026, 1, 1)))
        assertEquals(LocalDate.of(2025, 12, 25), weekly.previousBefore(LocalDate.of(2026, 1, 1)))
        assertEquals(LocalDate.of(2026, 1, 8), weekly.nextAfter(LocalDate.of(2026, 1, 3)))
        assertEquals(LocalDate.of(2026, 1, 1), weekly.previousBefore(LocalDate.of(2026, 1, 3)))
        assertEquals(LocalDate.of(2026, 1, 8), weekly.nearest(LocalDate.of(2026, 1, 8)))
        assertEquals(LocalDate.of(2026, 1, 1), weekly.nearest(LocalDate.of(2026, 1, 4)))
        assertEquals(LocalDate.of(2026, 1, 8), weekly.nearest(LocalDate.of(2026, 1, 5)))

        val sixDay = ReleasePattern.EveryDays(days = 6, onSchedule = LocalDate.of(2026, 1, 1))
        assertEquals(LocalDate.of(2026, 1, 1), sixDay.nearest(LocalDate.of(2026, 1, 4)))

        assertEquals(7, LocalDate.of(2026, 1, 1).daysUntil(LocalDate.of(2026, 1, 8)))
        assertEquals(-7, LocalDate.of(2026, 1, 8).daysUntil(LocalDate.of(2026, 1, 1)))
        assertEquals(0, LocalDate.of(2026, 1, 1).daysUntil(LocalDate.of(2026, 1, 1)))
    }

    @Test
    fun detectsAndNavigatesWeekdays() {
        val monThu =
            listOf(
                LocalDate.of(2025, 12, 22),
                LocalDate.of(2025, 12, 25),
                LocalDate.of(2025, 12, 29),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 5),
                LocalDate.of(2026, 1, 8),
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 19),
                LocalDate.of(2026, 1, 22),
            )
        val detected = ReleasePattern.detect(monThu, monThu.asReversed(), medianGap = 3)
        assertEquals(ReleasePattern.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)), detected)
        assertEquals(LocalDate.of(2026, 1, 26), detected!!.nextAfter(LocalDate.of(2026, 1, 22)))
        assertEquals(LocalDate.of(2026, 1, 19), detected.previousBefore(LocalDate.of(2026, 1, 22)))
        assertEquals(LocalDate.of(2026, 1, 23), detected.nearest(LocalDate.of(2026, 1, 23)))

        assertNull(ReleasePattern.detect(monThu, monThu.asReversed(), medianGap = 5))

        val singleWeekday =
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 8),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 22),
                LocalDate.of(2026, 1, 29),
            )
        assertNull(ReleasePattern.detect(singleWeekday, singleWeekday.asReversed(), medianGap = 7))
    }

    @Test
    fun detectsAndNavigatesDaysOfMonth() {
        val monthly =
            listOf(
                LocalDate.of(2025, 8, 14),
                LocalDate.of(2025, 9, 15),
                LocalDate.of(2025, 10, 16),
                LocalDate.of(2025, 11, 15),
                LocalDate.of(2025, 12, 17),
                LocalDate.of(2026, 1, 15),
            )
        assertEquals(
            ReleasePattern.DaysOfMonth(setOf(15)),
            ReleasePattern.detect(monthly, monthly.asReversed(), medianGap = 30),
        )

        val twiceMonthly =
            listOf(
                LocalDate.of(2025, 11, 1),
                LocalDate.of(2025, 11, 15),
                LocalDate.of(2025, 12, 1),
                LocalDate.of(2025, 12, 15),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 2, 1),
                LocalDate.of(2026, 2, 15),
            )
        val detectedTwice = ReleasePattern.detect(twiceMonthly, twiceMonthly.asReversed(), medianGap = 14)
        assertEquals(ReleasePattern.DaysOfMonth(setOf(1, 15)), detectedTwice)
        assertEquals(LocalDate.of(2026, 1, 1), detectedTwice!!.nextAfter(LocalDate.of(2025, 12, 15)))
        assertEquals(LocalDate.of(2025, 12, 15), detectedTwice.previousBefore(LocalDate.of(2026, 1, 1)))

        assertEquals(
            listOf(LocalDate.of(2026, 2, 28)),
            ReleasePattern.DaysOfMonth(setOf(29, 31)).daysIn(LocalDate.of(2026, 2, 1)),
        )
        assertEquals(
            LocalDate.of(2024, 2, 29),
            ReleasePattern.DaysOfMonth(setOf(31)).nextAfter(LocalDate.of(2024, 1, 31)),
        )
        assertEquals(
            LocalDate.of(2026, 2, 28),
            ReleasePattern.DaysOfMonth(setOf(31)).previousBefore(LocalDate.of(2026, 3, 1)),
        )
    }

    @Test
    fun detectsAndNavigatesWeekdayOfMonth() {
        val secondTuesday =
            listOf(
                LocalDate.of(2025, 5, 13),
                LocalDate.of(2025, 6, 10),
                LocalDate.of(2025, 7, 8),
                LocalDate.of(2025, 8, 12),
                LocalDate.of(2025, 9, 9),
                LocalDate.of(2025, 10, 14),
                LocalDate.of(2025, 11, 11),
                LocalDate.of(2025, 12, 9),
                LocalDate.of(2026, 1, 13),
            )
        val detectedSecond = ReleasePattern.detect(secondTuesday, secondTuesday.asReversed(), medianGap = 28)
        assertEquals(ReleasePattern.WeekdayOfMonth(2, DayOfWeek.TUESDAY), detectedSecond)
        assertEquals(LocalDate.of(2026, 2, 10), detectedSecond!!.nextAfter(LocalDate.of(2026, 1, 13)))
        assertEquals(LocalDate.of(2025, 12, 9), detectedSecond.previousBefore(LocalDate.of(2026, 1, 13)))

        val lastFriday =
            listOf(
                LocalDate.of(2025, 5, 30),
                LocalDate.of(2025, 6, 27),
                LocalDate.of(2025, 7, 25),
                LocalDate.of(2025, 8, 29),
                LocalDate.of(2025, 9, 26),
                LocalDate.of(2025, 10, 31),
                LocalDate.of(2025, 11, 28),
                LocalDate.of(2025, 12, 26),
                LocalDate.of(2026, 1, 30),
            )
        val detectedLast = ReleasePattern.detect(lastFriday, lastFriday.asReversed(), medianGap = 28)
        assertEquals(ReleasePattern.WeekdayOfMonth(ReleasePattern.LAST_WEEK, DayOfWeek.FRIDAY), detectedLast)
        assertEquals(LocalDate.of(2026, 2, 27), detectedLast!!.nextAfter(LocalDate.of(2026, 1, 30)))
        assertEquals(LocalDate.of(2026, 1, 30), detectedLast.previousBefore(LocalDate.of(2026, 2, 27)))
        assertEquals(LocalDate.of(2026, 2, 27), detectedLast.nearest(LocalDate.of(2026, 2, 20)))
    }

    @Test
    fun detectsAndNavigatesBatches() {
        val releases =
            listOf(
                LocalDate.of(2025, 12, 4),
                LocalDate.of(2025, 12, 5),
                LocalDate.of(2025, 12, 18),
                LocalDate.of(2025, 12, 19),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 16),
                LocalDate.of(2026, 1, 29),
                LocalDate.of(2026, 1, 30),
            )
        val detected = ReleasePattern.detect(releases, releases.asReversed(), medianGap = 14)
        assertEquals(ReleasePattern.Batches(every = 14, onSchedule = LocalDate.of(2026, 1, 29), length = 2), detected)
        assertEquals(LocalDate.of(2026, 1, 30), detected!!.nextAfter(LocalDate.of(2026, 1, 29)))
        assertEquals(LocalDate.of(2026, 2, 12), detected.nextAfter(LocalDate.of(2026, 1, 30)))
        assertEquals(LocalDate.of(2026, 1, 29), detected.previousBefore(LocalDate.of(2026, 1, 30)))
        assertEquals(LocalDate.of(2026, 1, 16), detected.previousBefore(LocalDate.of(2026, 1, 29)))
        assertEquals(LocalDate.of(2026, 1, 30), detected.previousBefore(LocalDate.of(2026, 2, 5)))
    }

    @Test
    fun returnsNullForEmptyTooShortOrIrregularInputs() {
        assertNull(ReleasePattern.detect(emptyList(), emptyList(), medianGap = 7))

        val tooShort =
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 8),
                LocalDate.of(2026, 1, 15),
            )
        assertNull(ReleasePattern.detect(tooShort, tooShort.asReversed(), medianGap = 7))

        val irregularWeekdays =
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 3),
                LocalDate.of(2026, 1, 6),
                LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 18),
                LocalDate.of(2026, 1, 21),
            )
        assertNull(ReleasePattern.detect(irregularWeekdays, irregularWeekdays.asReversed(), medianGap = 3))

        val irregularMonthly =
            listOf(
                LocalDate.of(2025, 5, 2),
                LocalDate.of(2025, 6, 10),
                LocalDate.of(2025, 7, 19),
                LocalDate.of(2025, 8, 25),
                LocalDate.of(2025, 9, 5),
                LocalDate.of(2025, 10, 14),
            )
        assertNull(ReleasePattern.detect(irregularMonthly, irregularMonthly.asReversed(), medianGap = 30))

        val irregularTwiceMonthly =
            listOf(
                LocalDate.of(2025, 11, 1),
                LocalDate.of(2025, 11, 10),
                LocalDate.of(2025, 12, 1),
                LocalDate.of(2025, 12, 18),
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 12),
            )
        assertNull(ReleasePattern.detect(irregularTwiceMonthly, irregularTwiceMonthly.asReversed(), medianGap = 14))

        val tooDenseBatches =
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 3),
                LocalDate.of(2026, 1, 6),
                LocalDate.of(2026, 1, 7),
                LocalDate.of(2026, 1, 8),
                LocalDate.of(2026, 1, 11),
                LocalDate.of(2026, 1, 12),
                LocalDate.of(2026, 1, 13),
            )
        assertNull(ReleasePattern.detect(tooDenseBatches, tooDenseBatches.asReversed(), medianGap = 14))

        val jitteryBatches =
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 11),
                LocalDate.of(2026, 1, 30),
                LocalDate.of(2026, 1, 31),
            )
        assertNull(ReleasePattern.detect(jitteryBatches, jitteryBatches.asReversed(), medianGap = 14))

        val fewMultidayBatches =
            listOf(
                LocalDate.of(2026, 1, 1),
                LocalDate.of(2026, 1, 2),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2026, 1, 29),
            )
        assertNull(ReleasePattern.detect(fewMultidayBatches, fewMultidayBatches.asReversed(), medianGap = 14))
    }
}
