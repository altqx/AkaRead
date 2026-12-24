package app.akaread.data.analytics

import app.akaread.core.model.ReadingSession
import app.akaread.ui.reader.OutlierClampedSessionTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ReadingAnalyticsTest {
    private val engine = ReadingAnalyticsEngine()
    private val utc = ZoneOffset.UTC

    @Test
    fun outlierClampedTrackerIgnoresFastScrubbingCapsSleepSpikesAndFlushesInFiftyTurnBatches() {
        var mono = 1_000L
        var wall = 1_700_000_000_000L
        val batchFlushes = mutableListOf<ReadingSession>()
        val tracker =
            OutlierClampedSessionTracker(
                monotonicClockMs = { mono },
                wallClockMs = { wall },
                onBatchFlush = { batchFlushes.add(it) },
            )

        tracker.startChapter(
            seriesId = 10L,
            chapterId = 100L,
            initialPageIndex = 0,
            isSeriesCompleted = false,
            freezeFinishedSeries = false,
        )

        mono += 4_999L
        wall += 4_999L
        assertNull(tracker.onPageSelected(1))

        mono += 10_000L
        wall += 10_000L
        assertNull(tracker.onPageSelected(2))

        mono += 600_000L
        wall += 600_000L
        assertNull(tracker.onPageSelected(3))

        mono += 20_000L
        wall += 20_000L
        val firstFlush = tracker.flush(keepRunning = false)
        assertNotNull(firstFlush)
        assertEquals(10L, firstFlush!!.seriesId)
        assertEquals(100L, firstFlush.chapterId)
        assertEquals(10_000L + 120_000L + 20_000L, firstFlush.durationMs)
        assertEquals(3, firstFlush.pagesTurned)
        assertTrue(batchFlushes.isEmpty())

        tracker.startChapter(
            seriesId = 10L,
            chapterId = 101L,
            initialPageIndex = 0,
            isSeriesCompleted = false,
            freezeFinishedSeries = false,
        )
        for (page in 1..50) {
            mono += 6_000L
            wall += 6_000L
            val maybeBatch = tracker.onPageSelected(page)
            if (page < 50) {
                assertNull(maybeBatch)
            } else {
                assertNotNull(maybeBatch)
                assertEquals(50, maybeBatch!!.pagesTurned)
                assertEquals(50 * 6_000L, maybeBatch.durationMs)
            }
        }
        assertEquals(1, batchFlushes.size)

        mono += 15_000L
        wall += 15_000L
        val trailing = tracker.flush(keepRunning = false)
        assertNotNull(trailing)
        assertEquals(1, trailing!!.pagesTurned)
        assertEquals(15_000L, trailing.durationMs)
    }

    @Test
    fun outlierClampedTrackerRespectsFreezeFinishedSeriesAndIncognito() {
        var mono = 5_000L
        var wall = 1_700_000_100_000L
        val tracker = OutlierClampedSessionTracker(monotonicClockMs = { mono }, wallClockMs = { wall })

        tracker.startChapter(
            seriesId = 1L,
            chapterId = 11L,
            initialPageIndex = 0,
            isSeriesCompleted = true,
            freezeFinishedSeries = true,
        )
        mono += 30_000L
        wall += 30_000L
        tracker.onPageSelected(1)
        mono += 30_000L
        wall += 30_000L
        assertNull(tracker.flush())

        tracker.startChapter(
            seriesId = 1L,
            chapterId = 11L,
            initialPageIndex = 0,
            isSeriesCompleted = true,
            freezeFinishedSeries = false,
        )
        mono += 30_000L
        wall += 30_000L
        tracker.onPageSelected(1)
        val unfreezed = tracker.flush()
        assertNotNull(unfreezed)
        assertEquals(30_000L, unfreezed!!.durationMs)
        assertEquals(1, unfreezed.pagesTurned)

        tracker.startChapter(
            seriesId = 2L,
            chapterId = 22L,
            initialPageIndex = 0,
            isSeriesCompleted = false,
            freezeFinishedSeries = true,
            incognito = true,
        )
        mono += 40_000L
        wall += 40_000L
        tracker.onPageSelected(1)
        assertNull(tracker.flush())
    }

    @Test
    fun buildsHeatmapHourlyTimelineAndRolling30DayGoalsWithOneMinuteStreakThreshold() {
        val sessions =
            listOf(
                session(seriesId = 1L, chapterId = 10L, date = "2026-03-01", hour = 9, durationMs = 120_000L, pages = 6),
                session(seriesId = 1L, chapterId = 11L, date = "2026-03-02", hour = 9, durationMs = 180_000L, pages = 8),
                session(seriesId = 1L, chapterId = 12L, date = "2026-03-03", hour = 21, durationMs = 900_000L, pages = 30),
                session(seriesId = 1L, chapterId = 13L, date = "2026-03-04", hour = 21, durationMs = 300_000L, pages = 10),
                session(seriesId = 2L, chapterId = 20L, date = "2026-03-28", hour = 22, durationMs = 45_000L, pages = 2),
                session(seriesId = 2L, chapterId = 21L, date = "2026-03-29", hour = 22, durationMs = 60_000L, pages = 3),
                session(seriesId = 2L, chapterId = 22L, date = "2026-03-30", hour = 22, durationMs = 960_000L, pages = 32),
            )

        val heatmap = engine.buildDailyHeatmap(sessions, utc)
        assertEquals(7, heatmap.size)
        assertFalse(heatmap.getValue(LocalDate.parse("2026-03-28")).activeDay)
        assertTrue(heatmap.getValue(LocalDate.parse("2026-03-29")).activeDay)
        assertEquals(960_000L, heatmap.getValue(LocalDate.parse("2026-03-30")).durationMs)

        val hourly = engine.buildHourlyTimeline(sessions, utc)
        assertEquals(24, hourly.size)
        assertEquals(300_000L, hourly[9].durationMs)
        assertEquals(1_200_000L, hourly[21].durationMs)
        assertEquals(1_065_000L, hourly[22].durationMs)
        assertEquals(0L, hourly[3].durationMs)

        val goals =
            engine.computeRollingGoals(
                sessions = sessions,
                today = LocalDate.parse("2026-03-30"),
                dailyGoalMs = 900_000L,
                windowDays = 30,
                zoneId = utc,
            )
        assertEquals(6, goals.activeDaysInWindow)
        assertEquals(2, goals.goalMetDaysInWindow)
        assertEquals(2, goals.currentStreakDays)
        assertEquals(4, goals.longestStreakDays)
        assertEquals(91, goals.totalPagesInWindow)
    }

    @Test
    fun estimatesPersonalCatchUpTimeFromSeriesPaceWithGlobalAndDefaultFallbacks() {
        val sessions =
            listOf(
                session(seriesId = 1L, chapterId = 10L, date = "2026-03-10", hour = 20, durationMs = 600_000L, pages = 40),
                session(seriesId = 2L, chapterId = 20L, date = "2026-03-11", hour = 20, durationMs = 600_000L, pages = 20),
            )

        val seriesEta =
            engine.estimateCatchUpTime(
                seriesId = 1L,
                remainingChapters = 5,
                remainingPages = 80,
                sessions = sessions,
            )
        assertTrue(seriesEta.usedSeriesPace)
        assertEquals(4.0, seriesEta.pagesPerMinute, 0.001)
        assertEquals(20L * 60_000L, seriesEta.estimatedDurationMs)

        val globalFallbackEta =
            engine.estimateCatchUpTime(
                seriesId = 99L,
                remainingChapters = 3,
                remainingPages = null,
                sessions = sessions,
                defaultPagesPerChapter = 20,
            )
        assertFalse(globalFallbackEta.usedSeriesPace)
        assertEquals(60, globalFallbackEta.estimatedRemainingPages)
        assertEquals(3.0, globalFallbackEta.pagesPerMinute, 0.001)
        assertEquals(20L * 60_000L, globalFallbackEta.estimatedDurationMs)

        val caughtUp =
            engine.estimateCatchUpTime(
                seriesId = 1L,
                remainingChapters = 0,
                remainingPages = 0,
                sessions = sessions,
            )
        assertEquals(0L, caughtUp.estimatedDurationMs)
    }

    @Test
    fun buildsPeriodReviewAndExportsPrivacySafeCsvWithoutTitlesOrUrls() {
        val sessions =
            listOf(
                session(seriesId = 1L, chapterId = 10L, date = "2026-01-10", hour = 21, durationMs = 600_000L, pages = 20),
                session(seriesId = 1L, chapterId = 11L, date = "2026-01-11", hour = 21, durationMs = 900_000L, pages = 30),
                session(seriesId = 2L, chapterId = 20L, date = "2026-01-11", hour = 23, durationMs = 300_000L, pages = 10),
                session(seriesId = 2L, chapterId = 21L, date = "2025-12-31", hour = 18, durationMs = 600_000L, pages = 20),
            )

        val review =
            engine.buildPeriodReview(
                sessions = sessions,
                startDate = LocalDate.parse("2026-01-01"),
                endDateInclusive = LocalDate.parse("2026-12-31"),
                seriesGenres =
                    mapOf(
                        1L to listOf("Action", "Fantasy"),
                        2L to listOf("Fantasy", "Mystery"),
                    ),
                zoneId = utc,
            )
        assertEquals(1_800_000L, review.totalDurationMs)
        assertEquals(60, review.totalPagesTurned)
        assertEquals(3, review.distinctChaptersRead)
        assertEquals(2, review.distinctSeriesRead)
        assertEquals(2, review.activeDays)
        assertEquals(2, review.longestStreakDays)
        assertEquals(21, review.peakHour)
        assertEquals(listOf("Fantasy", "Action", "Mystery"), review.topGenres.map { it.genre })
        assertEquals(1_800_000L, review.topGenres.first().durationMs)

        val csv =
            engine.exportPrivacySafeCsv(
                sessions = sessions,
                dailyGoalMs = 900_000L,
                zoneId = utc,
            )
        val lines = csv.trim().lines()
        assertEquals(ReadingAnalyticsEngine.PRIVACY_SAFE_CSV_HEADER, lines[0])
        assertEquals("2025-12-31,600000,10.00,20,1,true,false", lines[1])
        assertEquals("2026-01-10,600000,10.00,20,1,true,false", lines[2])
        assertEquals("2026-01-11,1200000,20.00,40,2,true,true", lines[3])
        assertFalse(csv.contains("http://"))
        assertFalse(csv.contains("https://"))
        assertFalse(csv.contains("title", ignoreCase = true))
        assertFalse(csv.contains("series_id", ignoreCase = true))
        assertFalse(csv.contains("chapter_id", ignoreCase = true))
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
