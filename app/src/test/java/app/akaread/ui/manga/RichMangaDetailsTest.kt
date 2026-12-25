package app.akaread.ui.manga

import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.database.models.toReadingModeFlag
import app.akaread.data.download.model.Download
import app.akaread.presentation.manga.ChapterDownloadProgress
import app.akaread.presentation.manga.ChapterDownloadStateHolder
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.presentation.manga.ChapterSelectionStateHolder
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.ui.manga.compose.ChapterDateFormatter
import app.akaread.ui.manga.compose.formatChapterVolumeLabel
import app.akaread.ui.manga.compose.formatCompactCount
import app.akaread.ui.manga.compose.formatMangaRating
import app.akaread.ui.manga.compose.formatMangaStats
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.util.lang.relativeDayDifference
import app.akaread.util.lang.textDateFormatFor
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class RichMangaDetailsTest {
    @Test
    fun readingModeMappingCoversAllModesAndOverridesHeuristics() {
        assertEquals(ReadingModeType.LEFT_TO_RIGHT.flagValue, SManga.ReadingMode.LEFT_TO_RIGHT.toReadingModeFlag())
        assertEquals(ReadingModeType.RIGHT_TO_LEFT.flagValue, SManga.ReadingMode.RIGHT_TO_LEFT.toReadingModeFlag())
        assertEquals(ReadingModeType.VERTICAL.flagValue, SManga.ReadingMode.VERTICAL.toReadingModeFlag())
        assertEquals(ReadingModeType.WEBTOON.flagValue, SManga.ReadingMode.WEBTOON.toReadingModeFlag())
        assertEquals(
            ReadingModeType.CONTINUOUS_VERTICAL.flagValue,
            SManga.ReadingMode.CONTINUOUS_VERTICAL.toReadingModeFlag(),
        )

        val mangaWithWebtoonTags =
            MangaImpl().apply {
                favorite = false
                title = "Override Test"
                genre = "Webtoon, Manhwa, Long Strip"
                readingMode = SManga.ReadingMode.RIGHT_TO_LEFT
            }
        assertEquals(ReadingModeType.RIGHT_TO_LEFT.flagValue, mangaWithWebtoonTags.defaultReaderType())

        mangaWithWebtoonTags.readingMode = SManga.ReadingMode.CONTINUOUS_VERTICAL
        assertEquals(ReadingModeType.CONTINUOUS_VERTICAL.flagValue, mangaWithWebtoonTags.defaultReaderType())
    }

    @Test
    fun formatsCompactCountsRatingsAndStatsAcrossBoundaries() {
        assertEquals("0", formatCompactCount(-5L))
        assertEquals("0", formatCompactCount(0L))
        assertEquals("999", formatCompactCount(999L))
        assertEquals("1K", formatCompactCount(1_000L))
        assertEquals("1.2K", formatCompactCount(1_200L))
        assertEquals("1.3K", formatCompactCount(1_250L))
        assertEquals("12.4K", formatCompactCount(12_400L))
        assertEquals("250K", formatCompactCount(250_000L))
        assertEquals("1M", formatCompactCount(999_950L))
        assertEquals("1.5M", formatCompactCount(1_500_000L))
        assertEquals("2.3B", formatCompactCount(2_300_000_000L))

        assertEquals("4.7/5", formatMangaRating(SManga.Rating(value = 4.7, scale = 5.0)))
        assertEquals("4.7/5 (1.2K)", formatMangaRating(SManga.Rating(value = 4.7, scale = 5.0, count = 1_200L)))
        assertEquals("8.5/10 (999)", formatMangaRating(SManga.Rating(value = 8.5, scale = 10.0, count = 999L)))
        assertEquals("87/100", formatMangaRating(SManga.Rating(value = 87.0, scale = 100.0, count = 0L)))
        assertNull(formatMangaRating(SManga.Rating(value = -1.0, scale = 5.0)))
        assertNull(formatMangaRating(SManga.Rating(value = 4.5, scale = 0.0)))
        assertNull(formatMangaRating(SManga.Rating(value = Double.NaN, scale = 5.0)))

        assertNull(formatMangaStats(SManga.Stats()))
        assertEquals(
            "12.4K followers · 250K views",
            formatMangaStats(SManga.Stats(followers = 12_400L, views = 250_000L)),
        )
        assertEquals(
            "0 followers · 1.5M views · 999 likes",
            formatMangaStats(SManga.Stats(followers = 0L, views = 1_500_000L, likes = 999L)),
        )
    }

    @Test
    fun formatChapterVolumeLabelMatchesRegexSemanticsAcrossEdgeCases() {
        fun referenceRegex(
            volume: String?,
            displayedTitle: String,
        ): String? {
            val raw = volume?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val alreadyInTitle =
                if (raw.startsWith("vol", ignoreCase = true) || raw.startsWith("v.", ignoreCase = true)) {
                    displayedTitle.contains(raw, ignoreCase = true)
                } else {
                    Regex("""\b(?:vol\.?|volume)\s*${Regex.escape(raw)}\b""", RegexOption.IGNORE_CASE)
                        .containsMatchIn(displayedTitle)
                }
            if (alreadyInTitle) return null
            return if (raw.first().isDigit()) "Vol. $raw" else raw
        }

        val cases =
            listOf(
                null to "Chapter 1",
                "" to "Chapter 1",
                "   " to "Chapter 1",
                "1" to "Chapter 1",
                "1" to "Vol. 1 Chapter 1",
                "1" to "Vol.1 Chapter 1",
                "1" to "Vol 1 Chapter 1",
                "1" to "Volume 1 Chapter 1",
                "1" to "VOLUME\t 1: Awakening",
                "1" to "Vol. 10 Chapter 1",
                "1" to "Revolve 1 Chapter 1",
                "1" to "Invol 1 Chapter 1",
                "1" to "Title - vol.1",
                "1" to "Title (vol 1)",
                "1" to "Title [volume1]",
                "1a" to "Vol. 1a Extra",
                "1a" to "Vol. 1A Extra",
                "1a" to "Vol. 1ab Extra",
                "2.5" to "Vol. 2.5 Special",
                "2.5" to "Vol. 2.50 Special",
                "1+" to "Vol. 1+",
                "1+" to "Vol. 1+a",
                ".1" to "Vol.1 Chapter 1",
                "ume1" to "Volume1 Chapter 1",
                "Vol. 3" to "Vol. 3 Ch. 12",
                "Vol. 3" to "Chapter 12",
                "V.2" to "Series v.2 Ch. 5",
                "V.2" to "Chapter 5",
                "EX" to "Special Chapter",
                "EX" to "Volume EX Special",
                " 4 " to "Chapter 40",
                " 4 " to "Season 1 Vol. 4 Ch. 40",
            )

        for ((volume, title) in cases) {
            assertEquals(
                "volume=$volume title=$title",
                referenceRegex(volume, title),
                formatChapterVolumeLabel(volume, title),
            )
        }
    }

    @Test
    fun hoistedChapterDateFormatterMatchesRelativeDayDifferenceAndAbsoluteFormat() {
        val utc = ZoneOffset.UTC
        val tzUtc = TimeZone.getTimeZone("UTC")
        val nowInstant = Instant.parse("2026-05-10T12:00:00Z")
        val nowMillis = nowInstant.toEpochMilli()
        val today = LocalDate.of(2026, 5, 10)
        val timestamps =
            listOf(
                0L,
                -100L,
                Instant.parse("2026-05-17T00:00:00Z").toEpochMilli(),
                Instant.parse("2026-05-16T23:59:59Z").toEpochMilli(),
                Instant.parse("2026-05-11T00:00:01Z").toEpochMilli(),
                Instant.parse("2026-05-10T00:00:00Z").toEpochMilli(),
                Instant.parse("2026-05-10T23:59:59Z").toEpochMilli(),
                Instant.parse("2026-05-09T23:59:59Z").toEpochMilli(),
                Instant.parse("2026-05-04T00:00:00Z").toEpochMilli(),
                Instant.parse("2026-05-03T23:59:59Z").toEpochMilli(),
                Instant.parse("2025-01-15T08:30:00Z").toEpochMilli(),
            )

        for (relativeDays in listOf(0, 2, 7)) {
            val df = textDateFormatFor("yyyy-MM-dd", Locale.US).apply { timeZone = tzUtc }
            val formatter =
                ChapterDateFormatter(
                    relativeDays = relativeDays,
                    dateFormat = df,
                    zoneId = utc,
                    today = today,
                    todayText = "Today",
                    formatUpcoming = { d -> "in $d days" },
                    formatPast = { d -> "$d days ago" },
                )
            for (ts in timestamps) {
                val expected =
                    if (ts <= 0L) {
                        null
                    } else {
                        val diff = relativeDayDifference(ts, nowMillis, relativeDays, utc)
                        when {
                            diff == null -> textDateFormatFor("yyyy-MM-dd", Locale.US).apply { timeZone = tzUtc }.format(Date(ts))
                            diff < 0 -> "in ${-diff} days"
                            diff == 0L -> "Today"
                            else -> "$diff days ago"
                        }
                    }
                assertEquals("relativeDays=$relativeDays ts=$ts", expected, formatter.format(ts))
            }
        }
    }

    @Test
    fun presenterIndexingDeleteChaptersAndRemovedSyncMaintainExactParity() {
        val manga = MangaImpl().apply { id = 1L; url = "/m"; title = "Test" }
        val ch1 = ChapterImpl().apply { id = 1L; url = "/1"; name = "Ch 1"; bookmark = false }
        val ch2 = ChapterImpl().apply { id = 2L; url = "/2"; name = "Ch 2"; bookmark = true }
        val ch3 = ChapterImpl().apply { id = 3L; url = "/3"; name = "Ch 3"; bookmark = false }
        val dupCh1 = ChapterImpl().apply { id = 1L; url = "/1-dup"; name = "Ch 1 dup" }

        val item1 = ChapterItem(ch1, manga).apply { status = Download.State.DOWNLOADED }
        val item2 = ChapterItem(ch2, manga).apply { status = Download.State.DOWNLOADED }
        val item3 = ChapterItem(ch3, manga).apply { status = Download.State.NOT_DOWNLOADED }
        val itemDup = ChapterItem(dupCh1, manga)

        val index = indexChaptersById(listOf(item1, item2, item3, itemDup))
        assertSame(item1, index[1L])
        assertSame(item2, index[2L])
        assertNull(index[999L])

        markDeletedChaptersQueued(
            visibleChapters = listOf(item1, item2, item3),
            chaptersToDelete = listOf(item1, item2),
            removeBookmarked = false,
        )
        assertEquals(Download.State.QUEUE, item1.status)
        assertEquals(Download.State.DOWNLOADED, item2.status)
        assertEquals(Download.State.NOT_DOWNLOADED, item3.status)

        markDeletedChaptersQueued(
            visibleChapters = listOf(item1, item2, item3),
            chaptersToDelete = listOf(item2),
            removeBookmarked = true,
        )
        assertEquals(Download.State.QUEUE, item2.status)

        item1.status = Download.State.DOWNLOADED
        item2.status = Download.State.NOT_DOWNLOADED
        item3.status = Download.State.DOWNLOADED
        val removed =
            filterRemovedDownloadedChapters(
                visibleChapters = listOf(item1, item2, item3),
                removedChapters = listOf(ch1, ch2),
            )
        assertEquals(listOf(1L), removed.map { it.id })
    }

    @Test
    fun liveDownloadAndSelectionStateHoldersUpdateTargetedRowsAndPruneStaleEntries() {
        val downloads = ChapterDownloadStateHolder()
        assertEquals(
            ChapterDownloadProgress(ChapterDownloadUiState.NotDownloaded, 0f),
            downloads.stateFor(1L, ChapterDownloadUiState.NotDownloaded, 0f),
        )
        downloads.update(1L, ChapterDownloadUiState.Downloading, 0.42f)
        assertEquals(
            ChapterDownloadProgress(ChapterDownloadUiState.Downloading, 0.42f),
            downloads.stateFor(1L, ChapterDownloadUiState.NotDownloaded, 0f),
        )
        downloads.update(2L, ChapterDownloadUiState.Downloaded, 0f)
        downloads.syncVisible { id ->
            if (id == 1L) ChapterDownloadProgress(ChapterDownloadUiState.Downloaded, 0f) else null
        }
        assertEquals(
            ChapterDownloadProgress(ChapterDownloadUiState.Downloaded, 0f),
            downloads.stateFor(1L, ChapterDownloadUiState.NotDownloaded, 0f),
        )
        assertEquals(
            ChapterDownloadProgress(ChapterDownloadUiState.NotDownloaded, 0f),
            downloads.stateFor(2L, ChapterDownloadUiState.NotDownloaded, 0f),
        )

        val selection = ChapterSelectionStateHolder()
        assertFalse(selection.selectionMode)
        assertFalse(selection.isSelected(1L))
        assertFalse(selection.isSelected(2L))

        selection.updateSelection(setOf(1L))
        assertTrue(selection.selectionMode)
        assertTrue(selection.isSelected(1L))
        assertFalse(selection.isSelected(2L))

        selection.updateSelection(setOf(1L, 2L))
        assertTrue(selection.isSelected(1L))
        assertTrue(selection.isSelected(2L))

        selection.updateSelection(emptySet())
        assertFalse(selection.selectionMode)
        assertFalse(selection.isSelected(1L))
        assertFalse(selection.isSelected(2L))
    }
}
