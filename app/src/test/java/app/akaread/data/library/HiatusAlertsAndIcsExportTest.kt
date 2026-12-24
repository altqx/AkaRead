package app.akaread.data.library

import app.akaread.data.export.ReleaseScheduleCalendarEvent
import app.akaread.data.export.ReleaseScheduleIcsExporter
import app.akaread.presentation.recents.UpcomingDateGroupUiState
import app.akaread.presentation.recents.UpcomingMangaUiState
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

class HiatusAlertsAndIcsExportTest {
    private val nowMs = Instant.parse("2026-12-24T12:00:00Z").toEpochMilli()

    @Test
    fun detectsHiatusReturnOnlyWhenNewChaptersArrive() {
        val thirtyDaysAgo = nowMs - TimeUnit.DAYS.toMillis(30)

        assertEquals(
            listOf(
                LibraryStatusAlert.HiatusReturn(
                    newChaptersCount = 2,
                    dormantDays = 30L,
                    wasOnHiatus = true,
                ),
            ),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ON_HIATUS,
                newStatus = SManga.ONGOING,
                newChaptersCount = 2,
                previousLatestUploadMs = thirtyDaysAgo,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            emptyList<LibraryStatusAlert>(),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ON_HIATUS,
                newStatus = SManga.ON_HIATUS,
                newChaptersCount = 0,
                previousLatestUploadMs = thirtyDaysAgo,
                nowMs = nowMs,
            ),
        )
    }

    @Test
    fun detectsDormancyReturnBeyondThresholdAndIgnoresRecentReleases() {
        val sixtyOneDaysAgo = nowMs - TimeUnit.DAYS.toMillis(61)
        val sixtyDaysAgo = nowMs - TimeUnit.DAYS.toMillis(60)
        val thirtyDaysAgo = nowMs - TimeUnit.DAYS.toMillis(30)

        assertEquals(
            listOf(
                LibraryStatusAlert.HiatusReturn(
                    newChaptersCount = 1,
                    dormantDays = 61L,
                    wasOnHiatus = false,
                ),
            ),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ONGOING,
                newStatus = SManga.ONGOING,
                newChaptersCount = 1,
                previousLatestUploadMs = sixtyOneDaysAgo,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            emptyList<LibraryStatusAlert>(),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ONGOING,
                newStatus = SManga.ONGOING,
                newChaptersCount = 1,
                previousLatestUploadMs = sixtyDaysAgo,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            emptyList<LibraryStatusAlert>(),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ONGOING,
                newStatus = SManga.ONGOING,
                newChaptersCount = 1,
                previousLatestUploadMs = thirtyDaysAgo,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            emptyList<LibraryStatusAlert>(),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.COMPLETED,
                newStatus = SManga.COMPLETED,
                newChaptersCount = 1,
                previousLatestUploadMs = sixtyOneDaysAgo,
                nowMs = nowMs,
            ),
        )
    }

    @Test
    fun detectsSeriesCompletedCancelledAndSuppressesDuplicates() {
        assertEquals(
            listOf(LibraryStatusAlert.SeriesCompleted(previousStatus = SManga.ONGOING)),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ONGOING,
                newStatus = SManga.COMPLETED,
                newChaptersCount = 0,
                previousLatestUploadMs = null,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            listOf(LibraryStatusAlert.SeriesCompleted(previousStatus = SManga.UNKNOWN)),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.UNKNOWN,
                newStatus = SManga.COMPLETED,
                newChaptersCount = 0,
                previousLatestUploadMs = null,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            listOf(
                LibraryStatusAlert.HiatusReturn(
                    newChaptersCount = 1,
                    dormantDays = 90L,
                    wasOnHiatus = true,
                ),
                LibraryStatusAlert.SeriesCompleted(previousStatus = SManga.ON_HIATUS),
            ),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ON_HIATUS,
                newStatus = SManga.COMPLETED,
                newChaptersCount = 1,
                previousLatestUploadMs = nowMs - TimeUnit.DAYS.toMillis(90),
                nowMs = nowMs,
            ),
        )

        assertEquals(
            listOf(LibraryStatusAlert.SeriesCancelled(previousStatus = SManga.ONGOING)),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.ONGOING,
                newStatus = SManga.CANCELLED,
                newChaptersCount = 0,
                previousLatestUploadMs = null,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            emptyList<LibraryStatusAlert>(),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.COMPLETED,
                newStatus = SManga.COMPLETED,
                newChaptersCount = 0,
                previousLatestUploadMs = null,
                nowMs = nowMs,
            ),
        )

        assertEquals(
            emptyList<LibraryStatusAlert>(),
            LibraryStatusTransitionDetector.detect(
                previousStatus = SManga.CANCELLED,
                newStatus = SManga.CANCELLED,
                newChaptersCount = 0,
                previousLatestUploadMs = null,
                nowMs = nowMs,
            ),
        )
    }

    @Test
    fun escapesRfc5545TextAndFoldsLinesAt75OctetsWithoutSplittingUtf8() {
        val escaped = ReleaseScheduleIcsExporter.escapeText("Arc 1, Part 2; Path\\A\r\nLine 2\nLine 3")
        assertEquals("""Arc 1\, Part 2\; Path\\A\nLine 2\nLine 3""", escaped)

        val asciiLong = "SUMMARY:" + "A".repeat(160)
        val foldedAscii = ReleaseScheduleIcsExporter.foldLine(asciiLong)
        val asciiPhysicalLines = foldedAscii.split("\r\n")
        assertTrue(asciiPhysicalLines.size >= 3)
        assertTrue(asciiPhysicalLines.all { it.toByteArray(Charsets.UTF_8).size <= 75 })
        assertTrue(asciiPhysicalLines.drop(1).all { it.startsWith(" ") })
        assertEquals(asciiLong, foldedAscii.replace("\r\n ", ""))

        val cjkAndEmojiLong = "SUMMARY:" + "葬送のフリーレン📖".repeat(12)
        val foldedUtf8 = ReleaseScheduleIcsExporter.foldLine(cjkAndEmojiLong)
        val utf8PhysicalLines = foldedUtf8.split("\r\n")
        assertTrue(utf8PhysicalLines.size >= 3)
        assertTrue(utf8PhysicalLines.all { it.toByteArray(Charsets.UTF_8).size <= 75 })
        assertTrue(utf8PhysicalLines.drop(1).all { it.startsWith(" ") })
        assertFalse(foldedUtf8.contains('\uFFFD'))
        assertEquals(cjkAndEmojiLong, foldedUtf8.replace("\r\n ", ""))
    }

    @Test
    fun generatesMultiEventRfc5545CalendarWithCrlfAndDeterministicUids() {
        val now = Instant.parse("2026-12-24T16:30:45Z")
        val events =
            listOf(
                ReleaseScheduleCalendarEvent(
                    seriesId = 42L,
                    title = "Kagurabachi, Vol. 5; Special\\Edition",
                    releaseDate = LocalDate.of(2026, 12, 28),
                    sourceName = "MangaPlus",
                    scheduleLabel = "Every 7 days",
                ),
                ReleaseScheduleCalendarEvent(
                    seriesId = 7L,
                    title = "Frieren: Beyond Journey's End",
                    releaseDate = LocalDate.of(2026, 12, 25),
                    sourceName = "Viz",
                    scheduleLabel = "Every 14 days",
                ),
            )

        val ics = ReleaseScheduleIcsExporter.buildCalendar(events, now)

        assertTrue(ics.endsWith("\r\n"))
        assertFalse(ics.replace("\r\n", "").contains('\n'))
        assertFalse(ics.replace("\r\n", "").contains('\r'))

        val physicalLines = ics.dropLast(2).split("\r\n")
        assertTrue(physicalLines.all { it.toByteArray(Charsets.UTF_8).size <= 75 })

        val unfolded = ics.replace("\r\n ", "")
        val logicalLines = unfolded.dropLast(2).split("\r\n")
        assertEquals("BEGIN:VCALENDAR", logicalLines.first())
        assertEquals("END:VCALENDAR", logicalLines.last())
        assertTrue(logicalLines.contains("VERSION:2.0"))
        assertTrue(logicalLines.contains("CALSCALE:GREGORIAN"))
        assertEquals(2, logicalLines.count { it == "BEGIN:VEVENT" })
        assertEquals(2, logicalLines.count { it == "END:VEVENT" })

        val firstUidIndex = logicalLines.indexOf("UID:akaread-release-7-20261225@akaread.app")
        val secondUidIndex = logicalLines.indexOf("UID:akaread-release-42-20261228@akaread.app")
        assertTrue(firstUidIndex in 1 until secondUidIndex)
        assertTrue(logicalLines.contains("DTSTAMP:20261224T163045Z"))
        assertTrue(logicalLines.contains("DTSTART;VALUE=DATE:20261225"))
        assertTrue(logicalLines.contains("DTEND;VALUE=DATE:20261226"))
        assertTrue(logicalLines.contains("DTSTART;VALUE=DATE:20261228"))
        assertTrue(logicalLines.contains("DTEND;VALUE=DATE:20261229"))
        assertTrue(logicalLines.contains("""SUMMARY:Kagurabachi\, Vol. 5\; Special\\Edition"""))
        assertTrue(
            logicalLines.contains(
                """DESCRIPTION:Expected release for Kagurabachi\, Vol. 5\; Special\\Edition\nSource: MangaPlus\nRelease Schedule: Every 7 days""",
            ),
        )
        assertEquals(ics, ReleaseScheduleIcsExporter.buildCalendar(events.reversed(), now))

        val mapped =
            ReleaseScheduleIcsExporter.fromUpcomingGroups(
                listOf(
                    UpcomingDateGroupUiState(
                        dateKey = "2026-12-25",
                        headerText = "Tomorrow",
                        items =
                            listOf(
                                UpcomingMangaUiState(
                                    mangaId = 7L,
                                    title = "Frieren: Beyond Journey's End",
                                    coverModel = null,
                                    subtitleText = "Viz • Every 14 days",
                                    expectedDateText = "Fri, Dec 25",
                                    expectedDate = LocalDate.of(2026, 12, 25),
                                ),
                            ),
                    ),
                ),
            )
        assertEquals(listOf(events[1]), mapped)
    }
}
