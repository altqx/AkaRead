package app.akaread.appwidget

import app.akaread.data.database.models.MangaImpl
import app.akaread.ui.recents.UpNextEntry
import app.akaread.ui.recents.UpNextReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueReadingSnapshotTest {
    @Test
    fun mapsUpNextEntriesAndRoundtripsSpecialCharacters() {
        val expectedTitle = "葬送のフリーレン\tLine\nBreak"
        val manga =
            MangaImpl().apply {
                id = 42L
                source = 99L
                favorite = true
                title = expectedTitle
                thumbnail_url = "https://example.invalid/cover.jpg"
            }
        val upNext =
            listOf(
                UpNextEntry(
                    seriesId = 42L,
                    seriesTitle = expectedTitle,
                    coverModel = manga,
                    chapterId = 777L,
                    chapterName = "Ch. 130",
                    chapterNumber = 130f,
                    lastPageRead = 9,
                    pagesLeft = 11,
                    unreadCount = 3,
                    reason = UpNextReason.MID_CHAPTER_RESUME,
                    score = 1_700_000_000_000L,
                    lastActivityMs = 1_700_000_000_000L,
                ),
            )

        val entries = ContinueReadingSnapshotCodec.fromUpNextEntries(upNext)
        val encoded = ContinueReadingSnapshotCodec.encode(entries)
        val decoded = ContinueReadingSnapshotCodec.decode(encoded)

        assertEquals(entries, decoded)
        val first = decoded.single()
        assertEquals(10, first.currentPageNumber)
        assertEquals(0.45f, first.progressFraction, 0.0001f)
        assertEquals(99L, first.toCoverManga().source)
        assertEquals("https://example.invalid/cover.jpg", first.toCoverManga().thumbnail_url)
    }

    @Test
    fun malformedJsonAndMemoryBudgetStayBounded() {
        assertTrue(ContinueReadingSnapshotCodec.decode("not-json").isEmpty())
        assertTrue(ContinueReadingSnapshotCodec.decode(null).isEmpty())

        val lowDpiCap = ContinueReadingSnapshotCodec.maxCoversForMemoryBudget(112, 168)
        val highDpiCap = ContinueReadingSnapshotCodec.maxCoversForMemoryBudget(448, 672)
        assertTrue(lowDpiCap > highDpiCap)
        assertEquals(1, ContinueReadingSnapshotCodec.maxCoversForMemoryBudget(2000, 2000))
        assertEquals(1, ContinueReadingSnapshotCodec.maxCoversForMemoryBudget(0, 0))
    }
}
