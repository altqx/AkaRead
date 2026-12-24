package app.akaread.data.analytics

import app.akaread.core.model.ReadingSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToLong

data class DailyActivity(
    val date: LocalDate,
    val durationMs: Long,
    val pagesTurned: Int,
    val sessionCount: Int,
    val activeDay: Boolean,
)

data class HourlyBucket(
    val hour: Int,
    val durationMs: Long,
    val pagesTurned: Int,
    val sessionCount: Int,
)

data class RollingGoalSummary(
    val windowDays: Int,
    val dailyGoalMs: Long,
    val activeDaysInWindow: Int,
    val goalMetDaysInWindow: Int,
    val totalDurationInWindowMs: Long,
    val totalPagesInWindow: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
)

data class CatchUpEstimate(
    val seriesId: Long,
    val remainingChapters: Int,
    val estimatedRemainingPages: Int,
    val pagesPerMinute: Double,
    val estimatedDurationMs: Long,
    val usedSeriesPace: Boolean,
)

data class GenreStat(
    val genre: String,
    val durationMs: Long,
    val pagesTurned: Int,
)

data class PeriodReviewSummary(
    val startDate: LocalDate,
    val endDateInclusive: LocalDate,
    val totalDurationMs: Long,
    val totalPagesTurned: Int,
    val distinctChaptersRead: Int,
    val distinctSeriesRead: Int,
    val activeDays: Int,
    val longestStreakDays: Int,
    val peakHour: Int?,
    val topGenres: List<GenreStat>,
)

class ReadingAnalyticsEngine {
    fun buildDailyHeatmap(
        sessions: List<ReadingSession>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Map<LocalDate, DailyActivity> {
        if (sessions.isEmpty()) return emptyMap()

        val grouped = sortedMapOf<LocalDate, MutableList<ReadingSession>>()
        for (session in sessions) {
            if (session.durationMs <= 0L && session.pagesTurned <= 0) continue
            val date = Instant.ofEpochMilli(session.startedAt).atZone(zoneId).toLocalDate()
            grouped.getOrPut(date) { mutableListOf() }.add(session)
        }

        val result = LinkedHashMap<LocalDate, DailyActivity>(grouped.size)
        for ((date, daySessions) in grouped) {
            val totalDuration = daySessions.sumOf { it.durationMs.coerceAtLeast(0L) }
            val totalPages = daySessions.sumOf { it.pagesTurned.coerceAtLeast(0) }
            result[date] =
                DailyActivity(
                    date = date,
                    durationMs = totalDuration,
                    pagesTurned = totalPages,
                    sessionCount = daySessions.size,
                    activeDay = totalDuration >= ACTIVE_DAY_THRESHOLD_MS,
                )
        }
        return result
    }

    fun buildHourlyTimeline(
        sessions: List<ReadingSession>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<HourlyBucket> {
        val durations = LongArray(HOURS_PER_DAY)
        val pages = IntArray(HOURS_PER_DAY)
        val counts = IntArray(HOURS_PER_DAY)

        for (session in sessions) {
            if (session.durationMs <= 0L && session.pagesTurned <= 0) continue
            val hour = Instant.ofEpochMilli(session.startedAt).atZone(zoneId).hour
            durations[hour] += session.durationMs.coerceAtLeast(0L)
            pages[hour] += session.pagesTurned.coerceAtLeast(0)
            counts[hour] += 1
        }

        return List(HOURS_PER_DAY) { hour ->
            HourlyBucket(
                hour = hour,
                durationMs = durations[hour],
                pagesTurned = pages[hour],
                sessionCount = counts[hour],
            )
        }
    }

    fun computeRollingGoals(
        sessions: List<ReadingSession>,
        today: LocalDate,
        dailyGoalMs: Long = DEFAULT_DAILY_GOAL_MS,
        windowDays: Int = DEFAULT_ROLLING_WINDOW_DAYS,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): RollingGoalSummary {
        val safeWindowDays = windowDays.coerceAtLeast(1)
        val heatmap = buildDailyHeatmap(sessions, zoneId)
        val windowStart = today.minusDays((safeWindowDays - 1).toLong())

        var activeDaysInWindow = 0
        var goalMetDaysInWindow = 0
        var totalDurationInWindowMs = 0L
        var totalPagesInWindow = 0

        for ((date, activity) in heatmap) {
            if (!date.isBefore(windowStart) && !date.isAfter(today)) {
                totalDurationInWindowMs += activity.durationMs
                totalPagesInWindow += activity.pagesTurned
                if (activity.activeDay) {
                    activeDaysInWindow += 1
                }
                if (dailyGoalMs > 0L && activity.durationMs >= dailyGoalMs) {
                    goalMetDaysInWindow += 1
                }
            }
        }

        val activeDates = heatmap.values.filter { it.activeDay }.map { it.date }.toSortedSet()
        val currentStreak = computeCurrentStreak(activeDates, today)
        val longestStreak = computeLongestStreak(activeDates)

        return RollingGoalSummary(
            windowDays = safeWindowDays,
            dailyGoalMs = dailyGoalMs,
            activeDaysInWindow = activeDaysInWindow,
            goalMetDaysInWindow = goalMetDaysInWindow,
            totalDurationInWindowMs = totalDurationInWindowMs,
            totalPagesInWindow = totalPagesInWindow,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
        )
    }

    fun estimateCatchUpTime(
        seriesId: Long,
        remainingChapters: Int,
        remainingPages: Int? = null,
        sessions: List<ReadingSession>,
        defaultPagesPerChapter: Int = DEFAULT_PAGES_PER_CHAPTER,
        defaultPagesPerMinute: Double = DEFAULT_PAGES_PER_MINUTE,
    ): CatchUpEstimate {
        val safeChapters = remainingChapters.coerceAtLeast(0)
        val estimatedPages =
            when {
                remainingPages != null && remainingPages > 0 -> remainingPages
                safeChapters > 0 -> safeChapters * defaultPagesPerChapter.coerceAtLeast(1)
                else -> 0
            }

        val seriesPace = computeClampedPace(sessions.filter { it.seriesId == seriesId })
        val globalPace = if (seriesPace == null) computeClampedPace(sessions) else null
        val pace =
            (seriesPace ?: globalPace ?: defaultPagesPerMinute)
                .coerceIn(MIN_PAGES_PER_MINUTE, MAX_PAGES_PER_MINUTE)

        val estimatedDurationMs =
            if (estimatedPages <= 0) {
                0L
            } else {
                ((estimatedPages.toDouble() / pace) * MS_PER_MINUTE).roundToLong()
            }

        return CatchUpEstimate(
            seriesId = seriesId,
            remainingChapters = safeChapters,
            estimatedRemainingPages = estimatedPages,
            pagesPerMinute = pace,
            estimatedDurationMs = estimatedDurationMs,
            usedSeriesPace = seriesPace != null,
        )
    }

    fun buildPeriodReview(
        sessions: List<ReadingSession>,
        startDate: LocalDate,
        endDateInclusive: LocalDate,
        seriesGenres: Map<Long, List<String>> = emptyMap(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): PeriodReviewSummary {
        val filtered =
            sessions.filter { session ->
                if (session.durationMs <= 0L && session.pagesTurned <= 0) return@filter false
                val date = Instant.ofEpochMilli(session.startedAt).atZone(zoneId).toLocalDate()
                !date.isBefore(startDate) && !date.isAfter(endDateInclusive)
            }

        val heatmap = buildDailyHeatmap(filtered, zoneId)
        val activeDates = heatmap.values.filter { it.activeDay }.map { it.date }.toSortedSet()
        val hourly = buildHourlyTimeline(filtered, zoneId)
        val peakHour = hourly.filter { it.durationMs > 0L }.maxByOrNull { it.durationMs }?.hour

        val genreDurations = LinkedHashMap<String, Long>()
        val genrePages = LinkedHashMap<String, Int>()
        for (session in filtered) {
            val genres = seriesGenres[session.seriesId].orEmpty()
            for (rawGenre in genres) {
                val genre = rawGenre.trim()
                if (genre.isEmpty()) continue
                genreDurations[genre] = (genreDurations[genre] ?: 0L) + session.durationMs.coerceAtLeast(0L)
                genrePages[genre] = (genrePages[genre] ?: 0) + session.pagesTurned.coerceAtLeast(0)
            }
        }

        val topGenres =
            genreDurations.entries
                .map { (genre, duration) ->
                    GenreStat(
                        genre = genre,
                        durationMs = duration,
                        pagesTurned = genrePages[genre] ?: 0,
                    )
                }.sortedWith(compareByDescending<GenreStat> { it.durationMs }.thenBy { it.genre })

        return PeriodReviewSummary(
            startDate = startDate,
            endDateInclusive = endDateInclusive,
            totalDurationMs = filtered.sumOf { it.durationMs.coerceAtLeast(0L) },
            totalPagesTurned = filtered.sumOf { it.pagesTurned.coerceAtLeast(0) },
            distinctChaptersRead = filtered.map { it.chapterId }.distinct().size,
            distinctSeriesRead = filtered.map { it.seriesId }.distinct().size,
            activeDays = activeDates.size,
            longestStreakDays = computeLongestStreak(activeDates),
            peakHour = peakHour,
            topGenres = topGenres,
        )
    }

    fun exportPrivacySafeCsv(
        sessions: List<ReadingSession>,
        dailyGoalMs: Long = DEFAULT_DAILY_GOAL_MS,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val heatmap = buildDailyHeatmap(sessions, zoneId)
        return buildString {
            append(PRIVACY_SAFE_CSV_HEADER)
            append('\n')
            for ((date, activity) in heatmap) {
                val durationMinutes = String.format(Locale.US, "%.2f", activity.durationMs / MS_PER_MINUTE)
                val goalMet = dailyGoalMs > 0L && activity.durationMs >= dailyGoalMs
                append(date.toString())
                append(',')
                append(activity.durationMs)
                append(',')
                append(durationMinutes)
                append(',')
                append(activity.pagesTurned)
                append(',')
                append(activity.sessionCount)
                append(',')
                append(activity.activeDay)
                append(',')
                append(goalMet)
                append('\n')
            }
        }
    }

    private fun computeClampedPace(sessions: List<ReadingSession>): Double? {
        val totalDurationMs = sessions.sumOf { it.durationMs.coerceAtLeast(0L) }
        val totalPages = sessions.sumOf { it.pagesTurned.coerceAtLeast(0) }
        if (totalDurationMs < MIN_PACE_SAMPLE_DURATION_MS || totalPages < MIN_PACE_SAMPLE_PAGES) {
            return null
        }
        val minutes = totalDurationMs / MS_PER_MINUTE
        return (totalPages.toDouble() / minutes).coerceIn(MIN_PAGES_PER_MINUTE, MAX_PAGES_PER_MINUTE)
    }

    private fun computeCurrentStreak(
        activeDates: Set<LocalDate>,
        today: LocalDate,
    ): Int {
        var cursor =
            when {
                today in activeDates -> today
                today.minusDays(1) in activeDates -> today.minusDays(1)
                else -> return 0
            }
        var streak = 0
        while (cursor in activeDates) {
            streak += 1
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun computeLongestStreak(activeDates: Collection<LocalDate>): Int {
        if (activeDates.isEmpty()) return 0
        val sorted = activeDates.sorted()
        var longest = 1
        var current = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1].plusDays(1)) {
                current += 1
                if (current > longest) longest = current
            } else if (sorted[i] != sorted[i - 1]) {
                current = 1
            }
        }
        return longest
    }

    companion object {
        const val ACTIVE_DAY_THRESHOLD_MS: Long = 60_000L
        const val DEFAULT_DAILY_GOAL_MS: Long = 15L * 60_000L
        const val DEFAULT_ROLLING_WINDOW_DAYS: Int = 30
        const val DEFAULT_PAGES_PER_CHAPTER: Int = 20
        const val DEFAULT_PAGES_PER_MINUTE: Double = 2.0
        const val MIN_PAGES_PER_MINUTE: Double = 0.2
        const val MAX_PAGES_PER_MINUTE: Double = 20.0
        const val PRIVACY_SAFE_CSV_HEADER: String =
            "date,duration_ms,duration_minutes,pages_turned,sessions,active_day,goal_met"

        private const val HOURS_PER_DAY = 24
        private const val MS_PER_MINUTE = 60_000.0
        private const val MIN_PACE_SAMPLE_DURATION_MS = 60_000L
        private const val MIN_PACE_SAMPLE_PAGES = 5
    }
}
