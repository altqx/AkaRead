package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.Manga
import app.akaread.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.sign
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ChapterSortTest {
    private val fixedNow = Instant.fromEpochSeconds(1_750_000_000L)

    private fun chapter(
        id: Long,
        name: String,
        number: Float,
        sourceOrder: Int,
        dateUpload: Long = 1_000L * id,
        read: Boolean = false,
        access: SChapter.ContentAccess = SChapter.ContentAccess.Open,
    ) = ChapterImpl().apply {
        this.id = id
        this.url = "/ch/$id"
        this.name = name
        this.chapter_number = number
        this.source_order = sourceOrder
        this.date_upload = dateUpload
        this.read = read
        this.contentAccess = access
    }

    @Test
    fun `findNextUnreadChapter matches stable sortedWith find across all sort modes, ties, and access states`() {
        val chapters =
            listOf(
                chapter(1L, "Chapter 10", 10f, sourceOrder = 0, dateUpload = 5000L, read = false),
                chapter(2L, "Chapter 1.11", 1.11f, sourceOrder = 5, dateUpload = 2000L, read = false),
                chapter(3L, "Chapter 1.2", 1.2f, sourceOrder = 4, dateUpload = 3000L, read = false),
                chapter(4L, "Chapter 1.2 alt", 1.2f, sourceOrder = 3, dateUpload = 3000L, read = false),
                chapter(5L, "Chapter 0.5 locked", 0.5f, sourceOrder = 10, dateUpload = 100L, access = SChapter.ContentAccess.Locked),
                chapter(
                    6L,
                    "Chapter 0.6 scheduled",
                    0.6f,
                    sourceOrder = 9,
                    dateUpload = 200L,
                    access = SChapter.ContentAccess.Scheduled(fixedNow + 2.hours),
                ),
                chapter(
                    7L,
                    "Chapter 0.7 read",
                    0.7f,
                    sourceOrder = 8,
                    dateUpload = 300L,
                    read = true,
                ),
                chapter(
                    8L,
                    "Chapter 2 expired",
                    2f,
                    sourceOrder = 6,
                    dateUpload = 1500L,
                    access = SChapter.ContentAccess.Scheduled(fixedNow - 5.minutes),
                ),
                chapter(9L, "Chapter 1.2 unlocked", 1.2f, sourceOrder = 2, dateUpload = 3000L, access = SChapter.ContentAccess.Unlocked),
            )

        val modes =
            listOf(
                Manga.CHAPTER_SORTING_SOURCE,
                Manga.CHAPTER_SORTING_NUMBER,
                Manga.CHAPTER_SORTING_UPLOAD_DATE,
                Manga.CHAPTER_SORTING_ALPHABET,
            )

        for (mode in modes) {
            for (desc in listOf(false, true)) {
                val comp = ChapterSort.sortComparator<ChapterImpl>(mode, desc)
                val expected = chapters.sortedWith(comp).find { !it.read && !it.isRestricted(fixedNow) }
                val actual = findNextUnreadChapter(chapters, comp, fixedNow)
                assertEquals("mode=$mode desc=$desc", expected?.id, actual?.id)
            }
        }

        // Verify natural decimal ordering keeps 1.2 before 1.11 and preserves first tie (id 3 over id 4/9)
        val numberAsc = ChapterSort.sortComparator<ChapterImpl>(Manga.CHAPTER_SORTING_NUMBER, false)
        assertEquals(3L, findNextUnreadChapter(chapters, numberAsc, fixedNow)?.id)

        // All read or restricted returns null
        val allIneligible =
            listOf(
                chapter(10L, "Read", 1f, 0, read = true),
                chapter(11L, "Locked", 2f, 1, access = SChapter.ContentAccess.Locked),
                chapter(12L, "Scheduled", 3f, 2, access = SChapter.ContentAccess.Scheduled(fixedNow + 1.hours)),
            )
        assertNull(findNextUnreadChapter(allIneligible, numberAsc, fixedNow))
        assertNull(findNextUnreadChapter(emptyList(), numberAsc, fixedNow))
    }

    @Test
    fun `compareChapterNumbersNatural has exact pairwise sign parity with natural string comparison`() {
        val samples =
            floatArrayOf(
                -2f,
                -1f,
                -0.5f,
                -0.0f,
                0.0f,
                0.0001f,
                0.00099f,
                0.001f,
                0.5f,
                0.99999994f,
                1.0f,
                1.05f,
                1.1f,
                1.10f,
                1.11f,
                1.2f,
                1.9f,
                2.0f,
                9.5f,
                10.0f,
                99.99f,
                999.99994f,
                1000.0f,
                9_999_999.0f,
                10_000_000.0f,
                Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY,
                Float.NaN,
            )

        for (a in samples) {
            for (b in samples) {
                val expected = a.toString().compareToCaseInsensitiveNaturalOrder(b.toString()).sign
                val actual = compareChapterNumbersNatural(a, b).sign
                assertEquals("pair ($a, $b)", expected, actual)
            }
        }
    }
}
