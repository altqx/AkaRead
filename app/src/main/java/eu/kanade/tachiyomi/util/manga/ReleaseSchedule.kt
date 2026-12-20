package eu.kanade.tachiyomi.util.manga

import eu.kanade.tachiyomi.data.database.models.Chapter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class ChapterReleaseDate(
    val dateUpload: Long,
    val dateFetch: Long,
)

data class ReleaseSchedule(
    val interval: Int,
    val lastRelease: LocalDate?,
    val pattern: ReleasePattern,
    val lateness: Int = 0,
    val backsOff: Boolean = true,
    val pastBreaks: List<Int> = emptyList(),
) {
    fun isOnBreak(today: LocalDate): Boolean {
        val anchor = lastRelease ?: return false
        val daysSinceRelease = anchor.daysUntil(today)
        return backsOff &&
            daysSinceRelease > interval * HIATUS_CYCLES &&
            pastBreaks.none { daysSinceRelease in it - interval..it + interval }
    }

    fun nextCheck(today: LocalDate): LocalDate {
        val anchor = lastRelease ?: today
        val daysSinceRelease = anchor.daysUntil(today)
        if (isOnBreak(today)) {
            val backedOff = backOff(daysSinceRelease)
            val next = anchor.plusDays((ceilDiv(daysSinceRelease, backedOff) * backedOff).toLong())
            val breakEnd =
                pastBreaks
                    .map { anchor.plusDays((it - interval).toLong()) }
                    .filter { it > today }
                    .minOrNull()
            return minOf(next, breakEnd ?: next)
        }

        val due = pattern.nextAfter(pattern.nearest(anchor))
        if (today in due..due.plusDays(lateness.toLong())) return today
        return generateSequence(due, pattern::nextAfter).first { it >= today }.cappedFrom(today)
    }

    fun nextCheckAfterRelease(today: LocalDate): LocalDate {
        val release = lastRelease?.coerceAtMost(today) ?: today
        val next = pattern.nextAfter(pattern.nearest(release))
        return generateSequence(next, pattern::nextAfter).first { it > today }.cappedFrom(today)
    }

    private fun LocalDate.cappedFrom(today: LocalDate): LocalDate = coerceAtMost(today.plusDays(FetchInterval.MAX_INTERVAL.toLong()))

    private fun backOff(daysSinceRelease: Int): Int {
        var backedOff = interval
        while (backedOff < FetchInterval.MAX_INTERVAL && daysSinceRelease > backedOff * HIATUS_CYCLES) {
            backedOff *= 2
        }
        return backedOff.coerceAtMost(FetchInterval.MAX_INTERVAL)
    }

    private fun ceilDiv(
        a: Int,
        b: Int,
    ): Int = -Math.floorDiv(-a, b)

    companion object {
        const val DEFAULT_INTERVAL = 7
        private const val HIATUS_CYCLES = 4
        private const val MIN_RELEASES = 3
        private const val FEW_CHAPTERS = 8
        private const val FEW_CHAPTERS_RELEASES = 3
        private const val RECENT_RELEASES = 10
        private const val PHASE_RELEASES = 5

        fun fixed(
            interval: Int,
            lastRelease: LocalDate,
        ): ReleaseSchedule {
            val pattern = ReleasePattern.EveryDays(interval, onSchedule = lastRelease)
            return ReleaseSchedule(interval, lastRelease, pattern, backsOff = false)
        }

        fun estimateFromChapters(
            chapters: List<Chapter>,
            zone: ZoneId,
            today: LocalDate,
        ): ReleaseSchedule = estimate(chapters.map { ChapterReleaseDate(it.date_upload, it.date_fetch) }, zone, today)

        fun estimate(
            chapters: List<ChapterReleaseDate>,
            zone: ZoneId,
            today: LocalDate,
        ): ReleaseSchedule {
            val recentReleases = if (chapters.size <= FEW_CHAPTERS) FEW_CHAPTERS_RELEASES else RECENT_RELEASES
            val latestPlausibleDay = today.plusDays(1)

            fun releaseDays(dates: Sequence<Long>): List<LocalDate> =
                dates
                    .filter { it > 0L }
                    .map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                    .filter { it <= latestPlausibleDay }
                    .distinct()
                    .sortedDescending()
                    .toList()

            val uploadDays = releaseDays(chapters.asSequence().map { it.dateUpload })
            val fetchDays = releaseDays(chapters.asSequence().map { it.dateFetch })
            val history =
                uploadDays.takeIf { it.size >= MIN_RELEASES }
                    ?: fetchDays.takeIf { it.size >= MIN_RELEASES }
                    ?: run {
                        val lastRelease = uploadDays.firstOrNull() ?: fetchDays.firstOrNull()
                        val pattern = ReleasePattern.EveryDays(DEFAULT_INTERVAL, onSchedule = lastRelease ?: today)
                        return ReleaseSchedule(DEFAULT_INTERVAL, lastRelease, pattern)
                    }
            val days = history.take(recentReleases)

            val gaps = days.zipWithNext { newer, older -> older.daysUntil(newer) }.sorted()
            val medianGap = gaps[(gaps.size - 1) / 2]
            val detected = ReleasePattern.detect(days, history, medianGap)
            val interval =
                ((detected as? ReleasePattern.Batches)?.every ?: medianGap)
                    .coerceIn(1, FetchInterval.MAX_INTERVAL)
            return ReleaseSchedule(
                interval = interval,
                lastRelease = days.first(),
                pattern =
                    detected
                        ?: ReleasePattern.EveryDays(
                            interval,
                            onSchedule = medianPhase(days.take(PHASE_RELEASES), interval),
                        ),
                lateness = (gaps.last() - interval).coerceIn(0, interval / 2),
                pastBreaks =
                    history
                        .zipWithNext { newer, older -> older.daysUntil(newer) }
                        .filter { it > interval * HIATUS_CYCLES },
            )
        }

        private fun medianPhase(
            days: List<LocalDate>,
            interval: Int,
        ): LocalDate {
            fun offset(
                from: LocalDate,
                to: LocalDate,
            ) = from.daysUntil(to).mod(interval).let { minOf(it, interval - it) }
            val phase = days.minBy { candidate -> days.sumOf { offset(candidate, it) } }
            val onPhase = days.count { offset(phase, it) == 0 }
            return if (onPhase * 5 >= days.size * 3) phase else days.first()
        }
    }
}
