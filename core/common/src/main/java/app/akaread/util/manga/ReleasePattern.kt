package app.akaread.util.manga

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

sealed interface ReleasePattern {
    fun nextAfter(date: LocalDate): LocalDate

    fun previousBefore(date: LocalDate): LocalDate

    fun nearest(date: LocalDate): LocalDate {
        val before = previousBefore(date.plusDays(1))
        val after = nextAfter(date.minusDays(1))
        return if (before.daysUntil(date) <= date.daysUntil(after)) before else after
    }

    data class EveryDays(
        val days: Int,
        val onSchedule: LocalDate,
    ) : ReleasePattern {
        override fun nextAfter(date: LocalDate): LocalDate = date.plusDays((days - onSchedule.daysUntil(date).mod(days)).toLong())

        override fun previousBefore(date: LocalDate): LocalDate = date.minusDays(((onSchedule.daysUntil(date) - 1).mod(days) + 1).toLong())
    }

    data class Weekdays(
        val days: Set<DayOfWeek>,
    ) : ReleasePattern {
        override fun nextAfter(date: LocalDate): LocalDate =
            generateSequence(date.plusDays(1)) { it.plusDays(1) }
                .first { it.dayOfWeek in days }

        override fun previousBefore(date: LocalDate): LocalDate =
            generateSequence(date.minusDays(1)) { it.minusDays(1) }
                .first { it.dayOfWeek in days }

        override fun nearest(date: LocalDate) = date
    }

    data class Batches(
        val every: Int,
        val onSchedule: LocalDate,
        val length: Int,
    ) : ReleasePattern {
        override fun nextAfter(date: LocalDate): LocalDate {
            val offset = onSchedule.daysUntil(date).mod(every)
            return date.plusDays((if (offset + 1 < length) 1 else every - offset).toLong())
        }

        override fun previousBefore(date: LocalDate): LocalDate {
            val dayBefore = date.minusDays(1)
            val offset = onSchedule.daysUntil(dayBefore).mod(every)
            return dayBefore.minusDays((offset - length + 1).coerceAtLeast(0).toLong())
        }
    }

    sealed interface Monthly : ReleasePattern {
        fun daysIn(firstOfMonth: LocalDate): List<LocalDate>

        override fun nextAfter(date: LocalDate): LocalDate =
            generateSequence(date.firstOfMonth()) { it.plusMonths(1) }
                .flatMap { daysIn(it).sorted() }
                .first { it > date }

        override fun previousBefore(date: LocalDate): LocalDate =
            generateSequence(date.firstOfMonth()) { it.minusMonths(1) }
                .flatMap { daysIn(it).sortedDescending() }
                .first { it < date }
    }

    data class DaysOfMonth(
        val days: Set<Int>,
    ) : Monthly {
        override fun daysIn(firstOfMonth: LocalDate): List<LocalDate> {
            val lastDay = firstOfMonth.lengthOfMonth()
            return days
                .map { firstOfMonth.plusDays((it.coerceAtMost(lastDay) - 1).toLong()) }
                .distinct()
        }
    }

    data class WeekdayOfMonth(
        val week: Int,
        val dayOfWeek: DayOfWeek,
    ) : Monthly {
        override fun daysIn(firstOfMonth: LocalDate): List<LocalDate> {
            if (week == LAST_WEEK) {
                val lastOfMonth = firstOfMonth.lastOfMonth()
                val daysBack = (lastOfMonth.dayOfWeek.value - dayOfWeek.value).mod(7)
                return listOf(lastOfMonth.minusDays(daysBack.toLong()))
            }
            val daysAhead = (dayOfWeek.value - firstOfMonth.dayOfWeek.value).mod(7)
            return listOf(firstOfMonth.plusDays((daysAhead + (week - 1) * 7).toLong()))
        }
    }

    companion object {
        const val LAST_WEEK = -1

        private const val MIN_RELEASES = 4
        private const val MAX_WEEKDAYS = 3
        private const val COVERAGE = 0.8
        private const val DAY_OF_MONTH_TOLERANCE = 3
        private val MONTHLY_GAPS = 26..35
        private val TWICE_MONTHLY_GAPS = 12..18

        private const val BATCH_HISTORY = 40
        private const val BATCH_GAP = 2
        private const val BATCHES = 6
        private const val MIN_BATCHES = 3

        fun detect(
            days: List<LocalDate>,
            history: List<LocalDate>,
            medianGap: Int,
        ): ReleasePattern? {
            if (days.size < MIN_RELEASES) return null
            return batches(history) ?: when (medianGap) {
                in MONTHLY_GAPS -> monthly(days)
                in TWICE_MONTHLY_GAPS -> twiceMonthly(days)
                else -> weekdays(days, medianGap)
            }
        }

        private fun monthly(days: List<LocalDate>): ReleasePattern? {
            val daysOfMonth = days.map { it.dayOfMonth }
            return when {
                daysOfMonth.all { it >= 28 } &&
                    days.count { it.dayOfMonth == it.lengthOfMonth() } >= days.size * COVERAGE ->
                    DaysOfMonth(setOf(31))
                daysOfMonth.max() - daysOfMonth.min() <= DAY_OF_MONTH_TOLERANCE ->
                    DaysOfMonth(setOf(daysOfMonth.median()))
                else -> weekdayOfMonth(days)
            }
        }

        private fun weekdayOfMonth(days: List<LocalDate>): ReleasePattern? {
            val dayOfWeek = days.mostCommon { it.dayOfWeek } ?: return null
            val week = days.mostCommon { (it.dayOfMonth - 1) / 7 + 1 }?.takeIf { it < 5 }
            if (week != null) return WeekdayOfMonth(week, dayOfWeek)
            val isLastWeek = days.count { it.dayOfMonth + 7 > it.lengthOfMonth() } >= days.size * COVERAGE
            return if (isLastWeek) WeekdayOfMonth(LAST_WEEK, dayOfWeek) else null
        }

        private fun twiceMonthly(days: List<LocalDate>): ReleasePattern? {
            val daysOfMonth = days.map { it.dayOfMonth }.sorted()
            val split = (1 until daysOfMonth.size).maxBy { daysOfMonth[it] - daysOfMonth[it - 1] }
            val halves = listOf(daysOfMonth.subList(0, split), daysOfMonth.subList(split, daysOfMonth.size))
            if (halves.any { it.size < 2 || it.last() - it.first() > DAY_OF_MONTH_TOLERANCE }) return null
            return DaysOfMonth(halves.map { it.median() }.toSet())
        }

        private fun weekdays(
            days: List<LocalDate>,
            medianGap: Int,
        ): ReleasePattern? {
            val byFrequency =
                days
                    .groupingBy { it.dayOfWeek }
                    .eachCount()
                    .entries
                    .sortedByDescending { it.value }
            val weekdays = mutableSetOf<DayOfWeek>()
            var covered = 0
            for ((dayOfWeek, count) in byFrequency) {
                if (covered >= days.size * COVERAGE) break
                weekdays += dayOfWeek
                covered += count
            }
            if (weekdays.size !in 2..MAX_WEEKDAYS || covered < days.size * COVERAGE) return null
            if (medianGap > 7 / weekdays.size + 1) return null
            return Weekdays(weekdays)
        }

        private fun batches(history: List<LocalDate>): ReleasePattern? {
            val runs = mutableListOf<MutableList<LocalDate>>()
            for (day in history.take(BATCH_HISTORY).asReversed()) {
                val run = runs.lastOrNull()
                if (run != null && run.last().daysUntil(day) <= BATCH_GAP) {
                    run += day
                } else {
                    runs += mutableListOf(day)
                }
            }
            val recent = runs.takeLast(BATCHES)
            if (recent.size < MIN_BATCHES || recent.count { it.size > 1 } * 2 < recent.size) return null

            val gaps = recent.zipWithNext { older, newer -> older.first().daysUntil(newer.first()) }
            val every = gaps.median()
            val length = recent.map { it.first().daysUntil(it.last()) + 1 }.median()
            if (every < length * 2 || gaps.any { abs(it - every) > every / 4 }) return null
            return Batches(every, recent.last().first(), length)
        }

        private fun List<Int>.median(): Int = sorted()[(size - 1) / 2]

        private fun <T> List<LocalDate>.mostCommon(selector: (LocalDate) -> T): T? {
            val (key, count) = groupingBy(selector).eachCount().maxBy { it.value }
            return key.takeIf { count >= size * COVERAGE }
        }
    }
}

fun LocalDate.daysUntil(other: LocalDate): Int = ChronoUnit.DAYS.between(this, other).toInt()

private fun LocalDate.firstOfMonth(): LocalDate = withDayOfMonth(1)

private fun LocalDate.lastOfMonth(): LocalDate = withDayOfMonth(lengthOfMonth())
