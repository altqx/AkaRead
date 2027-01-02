package app.akaread.ui.more.stats

import app.akaread.core.model.Chapter
import app.akaread.core.model.ReadingSession
import app.akaread.core.model.Series
import app.akaread.data.analytics.ReadingAnalyticsEngine
import app.akaread.ui.more.stats.compose.RoomRepositorySummary
import app.akaread.ui.more.stats.compose.formatSevenDayTotalText
import app.akaread.ui.more.stats.compose.formatThirtyDayTotalText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StatsAnalyticsWiringTest {
    private val engine = ReadingAnalyticsEngine()
    private val utc = ZoneOffset.UTC

    @Test
    fun mapsSessionsAndRoomSummaryIntoStreaksVelocityPeakHourRollingTotalsAndForecast() {
        val sessions =
            listOf(
                session(seriesId = 1L, chapterId = 10L, date = "2026-03-10", hour = 9, durationMs = 600_000L, pages = 20),
                session(seriesId = 1L, chapterId = 11L, date = "2026-03-11", hour = 21, durationMs = 900_000L, pages = 30),
                session(seriesId = 1L, chapterId = 12L, date = "2026-03-12", hour = 21, durationMs = 900_000L, pages = 30),
                session(seriesId = 2L, chapterId = 20L, date = "2026-03-29", hour = 21, durationMs = 600_000L, pages = 20),
                session(seriesId = 2L, chapterId = 21L, date = "2026-03-30", hour = 22, durationMs = 600_000L, pages = 20),
            )
        val roomSummary =
            RoomRepositorySummary(
                favoriteSeriesCount = 2,
                totalChaptersCount = 40,
                unreadChaptersCount = 5,
                categoryCount = 3,
                historyEntryCount = 12,
                trackedSeriesCount = 2,
                stubSourceCount = 1,
            )

        val summary =
            buildReadingAnalyticsSummary(
                engine = engine,
                sessions = sessions,
                roomSummary = roomSummary,
                seriesGenres =
                    mapOf(
                        1L to listOf("Action", "Fantasy"),
                        2L to listOf("Fantasy", "Slice of Life"),
                    ),
                forecastTarget =
                    CatchUpTarget(
                        seriesId = 2L,
                        seriesTitle = "Dusk Chronicle",
                        remainingChapters = 3,
                        remainingPages = 60,
                    ),
                today = LocalDate.parse("2026-03-30"),
                zoneId = utc,
            )

        assertTrue(summary.hasSessions)
        assertEquals(5, summary.totalSessions)
        assertEquals(2, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertEquals(120.0, summary.pagesPerHour!!, 0.01)
        assertEquals(21, summary.peakHour)
        assertEquals("21:00", summary.peakHourLabel)
        assertEquals(1_200_000L, summary.sevenDayDurationMs)
        assertEquals("20min", summary.sevenDayDurationText)
        assertEquals(40, summary.sevenDayPages)
        assertEquals(2, summary.sevenDayActiveDays)
        assertEquals(3_600_000L, summary.thirtyDayDurationMs)
        assertEquals("1h", summary.thirtyDayDurationText)
        assertEquals(120, summary.thirtyDayPages)
        assertEquals(5, summary.thirtyDayActiveDays)
        assertEquals(2, summary.thirtyDayGoalMetDays)
        assertEquals("Fantasy", summary.topGenre)
        assertEquals("Dusk Chronicle", summary.completionForecastSeriesTitle)
        assertEquals(3, summary.completionForecastChapters)
        assertEquals(1_800_000L, summary.completionForecastDurationMs)
        assertEquals("30min", summary.completionForecastDurationText)
        assertEquals(listOf("Mar 30", "Mar 29", "Mar 12", "Mar 11", "Mar 10"), summary.recentDays.map { it.label })
        assertEquals(roomSummary, summary.roomSummary)
    }

    @Test
    fun handlesEmptyAndZeroDurationSessionsWithoutInvalidVelocityOrPeakHour() {
        val degenerateSessions =
            listOf(
                session(seriesId = 1L, chapterId = 10L, date = "2026-03-30", hour = 10, durationMs = 0L, pages = 0),
            )
        val roomSummary =
            RoomRepositorySummary(
                favoriteSeriesCount = 4,
                totalChaptersCount = 50,
                unreadChaptersCount = 10,
                categoryCount = 2,
                historyEntryCount = 8,
                trackedSeriesCount = 1,
                stubSourceCount = 2,
            )

        val summary =
            buildReadingAnalyticsSummary(
                engine = engine,
                sessions = degenerateSessions,
                roomSummary = roomSummary,
                forecastTarget =
                    CatchUpTarget(
                        seriesId = -1L,
                        seriesTitle = null,
                        remainingChapters = 10,
                    ),
                today = LocalDate.parse("2026-03-30"),
                zoneId = utc,
            )

        assertFalse(summary.hasSessions)
        assertEquals(0, summary.totalSessions)
        assertEquals(0, summary.currentStreakDays)
        assertEquals(0, summary.longestStreakDays)
        assertNull(summary.pagesPerHour)
        assertNull(summary.peakHour)
        assertNull(summary.peakHourLabel)
        assertEquals("0s", summary.sevenDayDurationText)
        assertEquals("0s", summary.thirtyDayDurationText)
        assertTrue(summary.recentDays.isEmpty())
        assertNull(summary.topGenre)
        assertEquals(10, summary.completionForecastChapters)
        assertEquals(6_000_000L, summary.completionForecastDurationMs)
        assertEquals("1h 40min", summary.completionForecastDurationText)
        assertEquals(roomSummary, summary.roomSummary)
    }

    @Test
    fun selectsMostRecentlyReadUnfinishedSeriesAndFallsBackToLibraryUnreadCount() {
        val seriesA = Series(id = 1L, sourceId = 10L, url = "/a", title = "Finished Tale", favorite = true)
        val seriesB = Series(id = 2L, sourceId = 10L, url = "/b", title = "Active Quest", favorite = true)
        val seriesC = Series(id = 3L, sourceId = 10L, url = "/c", title = "Queued Saga", favorite = true)

        val unreadBySeries =
            mapOf(
                1L to emptyList(),
                2L to
                    listOf(
                        Chapter(id = 21L, seriesId = 2L, url = "/b/1", name = "Ch 1", read = false, pagesLeft = 18),
                        Chapter(id = 22L, seriesId = 2L, url = "/b/2", name = "Ch 2", read = false, pagesLeft = 22),
                    ),
                3L to
                    listOf(
                        Chapter(id = 31L, seriesId = 3L, url = "/c/1", name = "Ch 1", read = false, pagesLeft = 0),
                    ),
            )
        val sessions =
            listOf(
                session(seriesId = 3L, chapterId = 30L, date = "2026-03-28", hour = 18, durationMs = 300_000L, pages = 10),
                session(seriesId = 2L, chapterId = 20L, date = "2026-03-29", hour = 20, durationMs = 300_000L, pages = 10),
                session(seriesId = 1L, chapterId = 10L, date = "2026-03-30", hour = 21, durationMs = 300_000L, pages = 10),
            )

        val target = selectCatchUpTarget(listOf(seriesA, seriesB, seriesC), unreadBySeries, sessions)
        assertNotNull(target)
        assertEquals(2L, target!!.seriesId)
        assertEquals("Active Quest", target.seriesTitle)
        assertEquals(2, target.remainingChapters)
        assertEquals(40, target.remainingPages)

        val fallbackTarget = selectCatchUpTarget(listOf(seriesA, seriesB, seriesC), unreadBySeries, emptyList())
        assertNotNull(fallbackTarget)
        assertNull(fallbackTarget!!.seriesTitle)
        assertEquals(3, fallbackTarget.remainingChapters)
        assertNull(fallbackTarget.remainingPages)

        val caughtUpTarget = selectCatchUpTarget(listOf(seriesA), mapOf(1L to emptyList()), sessions)
        assertNull(caughtUpTarget)
    }

    @Test
    fun clampsExtremeVelocityOutliersToEnginePaceBounds() {
        val fastBurst =
            listOf(
                session(seriesId = 1L, chapterId = 1L, date = "2026-03-30", hour = 12, durationMs = 1_000L, pages = 20),
            )
        val slowSession =
            listOf(
                session(seriesId = 1L, chapterId = 1L, date = "2026-03-30", hour = 12, durationMs = 3_600_000L, pages = 1),
            )

        val fastSummary = buildReadingAnalyticsSummary(engine, fastBurst, today = LocalDate.parse("2026-03-30"), zoneId = utc)
        val slowSummary = buildReadingAnalyticsSummary(engine, slowSession, today = LocalDate.parse("2026-03-30"), zoneId = utc)

        assertEquals(ReadingAnalyticsEngine.MAX_PAGES_PER_MINUTE * 60.0, fastSummary.pagesPerHour!!, 0.01)
        assertEquals(ReadingAnalyticsEngine.MIN_PAGES_PER_MINUTE * 60.0, slowSummary.pagesPerHour!!, 0.01)
    }

    @Test
    fun excludesOlderSessionsFromSevenDayPageTotalsAndLabels() {
        val today = LocalDate.parse("2026-03-30")
        val sessions =
            listOf(
                session(
                    seriesId = 1L,
                    chapterId = 10L,
                    date = today.minusDays(15).toString(),
                    hour = 20,
                    durationMs = 900_000L,
                    pages = 45,
                ),
                session(
                    seriesId = 1L,
                    chapterId = 11L,
                    date = today.minusDays(2).toString(),
                    hour = 21,
                    durationMs = 600_000L,
                    pages = 25,
                ),
            )

        val summary =
            buildReadingAnalyticsSummary(
                engine = engine,
                sessions = sessions,
                today = today,
                zoneId = utc,
            )

        assertEquals(25, summary.sevenDayPages)
        assertEquals(600_000L, summary.sevenDayDurationMs)
        assertEquals(70, summary.thirtyDayPages)
        assertEquals(1_500_000L, summary.thirtyDayDurationMs)
        assertEquals("7d: 10min · 25 pg", formatSevenDayTotalText(summary))
        assertEquals("25min · 70 pg", formatThirtyDayTotalText(summary))
    }

    private fun session(
        seriesId: Long,
        chapterId: Long,
        date: String,
        hour: Int,
        durationMs: Long,
        pages: Int,
    ): ReadingSession {
        val startedAt =
            LocalDate
                .parse(date)
                .atTime(hour, 0)
                .toInstant(utc)
                .toEpochMilli()
        return ReadingSession(
            seriesId = seriesId,
            chapterId = chapterId,
            startedAt = startedAt,
            endedAt = startedAt + durationMs,
            durationMs = durationMs,
            pagesTurned = pages,
        )
    }
}
