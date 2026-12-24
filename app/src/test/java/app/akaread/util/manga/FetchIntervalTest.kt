package app.akaread.util.manga

import app.akaread.data.backup.models.BackupManga
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.preference.MANGA_HAS_UNREAD
import app.akaread.data.preference.MANGA_OUTSIDE_RELEASE_PERIOD
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

class FetchIntervalTest {
    private val zone = ZoneOffset.UTC

    private fun epoch(date: LocalDate): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    private fun chapterDates(vararg dates: LocalDate): List<ChapterReleaseDate> =
        dates.map { ChapterReleaseDate(dateUpload = epoch(it), dateFetch = 0L) }

    @Test
    fun detectsEveryDaysWeekdaysDaysOfMonthWeekdayOfMonthAndBatchesPatterns() {
        val weekly =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2026, 1, 1),
                    LocalDate.of(2026, 1, 8),
                    LocalDate.of(2026, 1, 15),
                    LocalDate.of(2026, 1, 22),
                    LocalDate.of(2026, 1, 29),
                ),
                zone = zone,
                today = LocalDate.of(2026, 1, 30),
            )
        assertTrue(weekly.pattern is ReleasePattern.EveryDays)
        assertEquals(7, weekly.interval)
        assertEquals(LocalDate.of(2026, 2, 5), weekly.nextCheck(LocalDate.of(2026, 1, 30)))

        val weekdays =
            ReleaseSchedule.estimate(
                chapterDates(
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
                ),
                zone = zone,
                today = LocalDate.of(2026, 1, 23),
            )
        assertEquals(
            ReleasePattern.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)),
            weekdays.pattern,
        )
        assertEquals(LocalDate.of(2026, 1, 26), weekdays.nextCheck(LocalDate.of(2026, 1, 23)))

        val monthly =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2025, 5, 15),
                    LocalDate.of(2025, 6, 15),
                    LocalDate.of(2025, 7, 15),
                    LocalDate.of(2025, 8, 15),
                    LocalDate.of(2025, 9, 15),
                    LocalDate.of(2025, 10, 15),
                    LocalDate.of(2025, 11, 15),
                    LocalDate.of(2025, 12, 15),
                    LocalDate.of(2026, 1, 15),
                ),
                zone = zone,
                today = LocalDate.of(2026, 1, 20),
            )
        assertEquals(ReleasePattern.DaysOfMonth(setOf(15)), monthly.pattern)
        assertEquals(LocalDate.of(2026, 2, 15), monthly.nextCheck(LocalDate.of(2026, 1, 20)))
        assertEquals(
            LocalDate.of(2026, 2, 28),
            ReleasePattern.DaysOfMonth(setOf(31)).nextAfter(LocalDate.of(2026, 2, 1)),
        )

        val twiceMonthly =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2025, 11, 1),
                    LocalDate.of(2025, 11, 15),
                    LocalDate.of(2025, 12, 1),
                    LocalDate.of(2025, 12, 15),
                    LocalDate.of(2026, 1, 1),
                    LocalDate.of(2026, 1, 15),
                    LocalDate.of(2026, 2, 1),
                    LocalDate.of(2026, 2, 15),
                    LocalDate.of(2026, 3, 1),
                    LocalDate.of(2026, 3, 15),
                ),
                zone = zone,
                today = LocalDate.of(2026, 3, 16),
            )
        assertEquals(ReleasePattern.DaysOfMonth(setOf(1, 15)), twiceMonthly.pattern)
        assertEquals(LocalDate.of(2026, 4, 1), twiceMonthly.nextCheck(LocalDate.of(2026, 3, 16)))

        val secondTuesday =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2025, 5, 13),
                    LocalDate.of(2025, 6, 10),
                    LocalDate.of(2025, 7, 8),
                    LocalDate.of(2025, 8, 12),
                    LocalDate.of(2025, 9, 9),
                    LocalDate.of(2025, 10, 14),
                    LocalDate.of(2025, 11, 11),
                    LocalDate.of(2025, 12, 9),
                    LocalDate.of(2026, 1, 13),
                ),
                zone = zone,
                today = LocalDate.of(2026, 1, 20),
            )
        assertEquals(ReleasePattern.WeekdayOfMonth(2, DayOfWeek.TUESDAY), secondTuesday.pattern)

        val lastFriday =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2025, 5, 30),
                    LocalDate.of(2025, 6, 27),
                    LocalDate.of(2025, 7, 25),
                    LocalDate.of(2025, 8, 29),
                    LocalDate.of(2025, 9, 26),
                    LocalDate.of(2025, 10, 31),
                    LocalDate.of(2025, 11, 28),
                    LocalDate.of(2025, 12, 26),
                    LocalDate.of(2026, 1, 30),
                ),
                zone = zone,
                today = LocalDate.of(2026, 2, 1),
            )
        assertEquals(
            ReleasePattern.WeekdayOfMonth(ReleasePattern.LAST_WEEK, DayOfWeek.FRIDAY),
            lastFriday.pattern,
        )
        assertEquals(LocalDate.of(2026, 2, 27), lastFriday.nextCheck(LocalDate.of(2026, 2, 1)))

        val batches =
            ReleaseSchedule.estimate(
                chapterDates(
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
                ),
                zone = zone,
                today = LocalDate.of(2026, 2, 1),
            )
        assertEquals(ReleasePattern.Batches(14, LocalDate.of(2026, 1, 29), 2), batches.pattern)
        assertEquals(14, batches.interval)
        assertEquals(LocalDate.of(2026, 2, 12), batches.nextCheck(LocalDate.of(2026, 2, 1)))
    }

    @Test
    fun handlesHiatusBackoffPastBreaksAndLatenessTolerance() {
        val hiatus =
            ReleaseSchedule(
                interval = 7,
                lastRelease = LocalDate.of(2026, 1, 1),
                pattern = ReleasePattern.EveryDays(7, LocalDate.of(2026, 1, 1)),
            )
        val hiatusToday = LocalDate.of(2026, 2, 5)
        assertTrue(hiatus.isOnBreak(hiatusToday))
        assertEquals(LocalDate.of(2026, 2, 12), hiatus.nextCheck(hiatusToday))

        val recurringBreak = hiatus.copy(pastBreaks = listOf(42))
        assertFalse(recurringBreak.isOnBreak(hiatusToday))

        val slightlyLate =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2026, 1, 1),
                    LocalDate.of(2026, 1, 8),
                    LocalDate.of(2026, 1, 18),
                    LocalDate.of(2026, 1, 25),
                ),
                zone = zone,
                today = LocalDate.of(2026, 2, 3),
            )
        assertEquals(3, slightlyLate.lateness)
        assertEquals(LocalDate.of(2026, 2, 3), slightlyLate.nextCheck(LocalDate.of(2026, 2, 3)))
    }

    @Test
    fun manualNegativeIntervalOverridesAutoAndAwaitingReleaseKeepsExpectedDate() {
        val today = LocalDate.of(2026, 1, 11)
        val lastUpdate = epoch(LocalDate.of(2026, 1, 10))
        val manual =
            FetchInterval.calculateForDates(
                currentFetchInterval = -3,
                currentNextUpdate = 0L,
                lastUpdate = lastUpdate,
                chapters = chapterDates(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 15)),
                today = today,
                zone = zone,
                foundRelease = false,
            )
        assertEquals(-3, manual.fetchInterval)
        assertEquals(epoch(LocalDate.of(2026, 1, 13)), manual.nextUpdate)

        val manualAfterRelease =
            FetchInterval.calculateForDates(
                currentFetchInterval = -3,
                currentNextUpdate = 0L,
                lastUpdate = lastUpdate,
                chapters = emptyList(),
                today = today,
                zone = zone,
                foundRelease = true,
            )
        assertEquals(-3, manualAfterRelease.fetchInterval)
        assertEquals(epoch(LocalDate.of(2026, 1, 14)), manualAfterRelease.nextUpdate)

        val expected = epoch(LocalDate.of(2026, 1, 12))
        val awaiting =
            FetchInterval.calculateForDates(
                currentFetchInterval = 7,
                currentNextUpdate = expected,
                lastUpdate = epoch(LocalDate.of(2026, 1, 5)),
                chapters =
                    chapterDates(
                        LocalDate.of(2025, 12, 22),
                        LocalDate.of(2025, 12, 29),
                        LocalDate.of(2026, 1, 5),
                    ),
                today = today,
                zone = zone,
                window = FetchInterval.getWindow(today, zone),
                foundRelease = false,
            )
        assertEquals(expected, awaiting.nextUpdate)

        val monthlyCapped =
            ReleaseSchedule.estimate(
                chapterDates(
                    LocalDate.of(2025, 5, 15),
                    LocalDate.of(2025, 6, 15),
                    LocalDate.of(2025, 7, 15),
                    LocalDate.of(2025, 8, 15),
                    LocalDate.of(2025, 9, 15),
                    LocalDate.of(2025, 10, 15),
                    LocalDate.of(2025, 11, 15),
                    LocalDate.of(2025, 12, 15),
                    LocalDate.of(2026, 1, 15),
                ),
                zone = zone,
                today = LocalDate.of(2026, 1, 16),
            )
        assertEquals(
            LocalDate.of(2026, 1, 16).plusDays(FetchInterval.MAX_INTERVAL.toLong()),
            monthlyCapped.nextCheck(LocalDate.of(2026, 1, 16)),
        )
    }

    @Test
    fun outsideReleasePeriodSkipsOnlyWhenRestrictedAndRespectsExcludedScanlators() {
        val today = LocalDate.of(2026, 5, 10)
        val upperBound = FetchInterval.getWindow(today, zone).last

        assertFalse(FetchInterval.shouldSkipForReleasePeriod(setOf(MANGA_OUTSIDE_RELEASE_PERIOD), 0L, upperBound))
        assertFalse(
            FetchInterval.shouldSkipForReleasePeriod(
                setOf(MANGA_OUTSIDE_RELEASE_PERIOD),
                epoch(today.plusDays(1)),
                upperBound,
            ),
        )
        assertTrue(
            FetchInterval.shouldSkipForReleasePeriod(
                setOf(MANGA_OUTSIDE_RELEASE_PERIOD),
                epoch(today.plusDays(2)),
                upperBound,
            ),
        )
        assertFalse(
            FetchInterval.shouldSkipForReleasePeriod(
                setOf(MANGA_HAS_UNREAD),
                epoch(today.plusDays(5)),
                upperBound,
            ),
        )

        val manga =
            MangaImpl().apply {
                id = 1L
                filtered_scanlators = "Ignored Group"
            }
        val chapters =
            listOf(
                ChapterImpl().apply {
                    scanlator = "Main"
                    date_upload = epoch(LocalDate.of(2026, 4, 1))
                },
                ChapterImpl().apply {
                    scanlator = "Main"
                    date_upload = epoch(LocalDate.of(2026, 4, 15))
                },
                ChapterImpl().apply {
                    scanlator = "Main"
                    date_upload = epoch(LocalDate.of(2026, 4, 29))
                },
                ChapterImpl().apply {
                    scanlator = "Ignored Group"
                    date_upload = epoch(LocalDate.of(2026, 4, 30))
                },
                ChapterImpl().apply {
                    scanlator = "Ignored Group"
                    date_upload = epoch(LocalDate.of(2026, 5, 1))
                },
            )
        val result = FetchInterval.calculate(manga, chapters, today = LocalDate.of(2026, 5, 2), zone = zone)
        assertEquals(14, result.fetchInterval)
        assertEquals(epoch(LocalDate.of(2026, 5, 13)), result.nextUpdate)
    }

    @Test
    fun backupMangaProtoRoundtripsFetchIntervalAndNextUpdateWhilePreservingExcludedScanlators() {
        val nextUpdateEpoch = epoch(LocalDate.of(2026, 6, 15))
        val original =
            BackupManga(
                source = 42L,
                url = "/series/smart-updates",
                title = "Smart Updates",
                excludedScanlators = listOf("Bad Group"),
                memo = """{"note":"ok"}""",
                fetchInterval = -5,
                nextUpdate = nextUpdateEpoch,
            )
        val restored = ProtoBuf.decodeFromByteArray<BackupManga>(ProtoBuf.encodeToByteArray(original))
        assertEquals(original, restored)
        assertEquals(listOf("Bad Group"), restored.excludedScanlators)
        assertEquals(-5, restored.fetchInterval)
        assertEquals(nextUpdateEpoch, restored.nextUpdate)

        val manga = restored.getMangaImpl()
        assertEquals(-5, manga.fetch_interval)
        assertEquals(nextUpdateEpoch, manga.next_update)
    }

    @Test
    fun keepsLateReleasesAwaitingWithinGraceWindowAndReconcilesMissingOrStaleSchedules() {
        val expected = epoch(LocalDate.of(2026, 1, 12))
        val history =
            chapterDates(
                LocalDate.of(2025, 12, 22),
                LocalDate.of(2025, 12, 29),
                LocalDate.of(2026, 1, 5),
            )
        val twoDaysLate = LocalDate.of(2026, 1, 14)
        val stillAwaiting =
            FetchInterval.calculateForDates(
                currentFetchInterval = 7,
                currentNextUpdate = expected,
                lastUpdate = epoch(LocalDate.of(2026, 1, 5)),
                chapters = history,
                today = twoDaysLate,
                zone = zone,
                window = FetchInterval.getWindow(twoDaysLate, zone),
                foundRelease = false,
            )
        assertEquals(expected, stillAwaiting.nextUpdate)

        val fourDaysLate = LocalDate.of(2026, 1, 16)
        val rolledForward =
            FetchInterval.calculateForDates(
                currentFetchInterval = 7,
                currentNextUpdate = expected,
                lastUpdate = epoch(LocalDate.of(2026, 1, 5)),
                chapters = history,
                today = fourDaysLate,
                zone = zone,
                window = FetchInterval.getWindow(fourDaysLate, zone),
                foundRelease = false,
            )
        assertTrue(rolledForward.nextUpdate > expected)

        assertTrue(
            FetchInterval.shouldReconcileSchedule(
                id = 1L,
                favorite = true,
                status = SManga.ONGOING,
                updateStrategy = UpdateStrategy.ALWAYS_UPDATE,
                nextUpdate = 0L,
                lastUpdate = 0L,
            ),
        )
        assertTrue(
            FetchInterval.shouldReconcileSchedule(
                id = 2L,
                favorite = true,
                status = SManga.ONGOING,
                updateStrategy = UpdateStrategy.ALWAYS_UPDATE,
                nextUpdate = epoch(LocalDate.of(2026, 1, 10)),
                lastUpdate = epoch(LocalDate.of(2026, 1, 12)),
            ),
        )
        assertFalse(
            FetchInterval.shouldReconcileSchedule(
                id = 3L,
                favorite = true,
                status = SManga.ONGOING,
                updateStrategy = UpdateStrategy.ALWAYS_UPDATE,
                nextUpdate = epoch(LocalDate.of(2026, 1, 10)),
                lastUpdate = epoch(LocalDate.of(2026, 1, 3)),
            ),
        )
        assertFalse(
            FetchInterval.shouldReconcileSchedule(
                id = 4L,
                favorite = true,
                status = SManga.CANCELLED,
                updateStrategy = UpdateStrategy.ALWAYS_UPDATE,
                nextUpdate = 0L,
                lastUpdate = 0L,
            ),
        )
    }
}
