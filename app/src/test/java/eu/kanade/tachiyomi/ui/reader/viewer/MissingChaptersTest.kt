package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.data.database.models.Chapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissingChaptersTest {
    private fun chapter(
        number: Float,
        title: String = "Chapter $number",
    ) = Chapter.create().apply {
        chapter_number = number
        name = title
    }

    @Test
    fun handlesDuplicateReleasesAndExtras() {
        val chapters = listOf(chapter(1f), chapter(1.5f), chapter(4f), chapter(4f), chapter(-1f))
        val gaps = chapterGaps(chapters, chapters.size, descending = false)
        assertEquals(listOf(ChapterGap(2, 2, 2, 3)), gaps)
        assertFalse(hasMissingChapters(chapter(5f, "Bonus"), chapter(1f)))
        assertTrue(isChapterNumberOutlier(chapter(175f), chapter(38f), chapter(174f)))
    }

    @Test
    fun countsMergedRangesOnceEvenWhenTheyOverlap() {
        val first = chapter(1f, "#001-#004,#006")
        assertEquals(1f, calculateChapterDifference(chapter(8f, "#008,#007"), first))
        assertFalse(hasMissingChapters(chapter(8f, "#008-#003"), first))
    }

    @Test
    fun hiddenChaptersAreNotReportedAsMissing() {
        val shown = listOf(chapter(5f), chapter(3f), chapter(1f))
        assertTrue(chapterGaps(shown, totalChapters = 5, descending = true).isEmpty())
        assertEquals(2, chapterGaps(shown, totalChapters = 3, descending = true).size)
    }

    @Test
    fun handlesMissingOpeningChaptersInBothDirections() {
        val chapters = listOf(chapter(3f), chapter(4f))
        assertEquals(ChapterGap(0, 2, 1, 2), chapterGaps(chapters, 2, false).single())
        assertEquals(ChapterGap(2, 2, 1, 2), chapterGaps(chapters.reversed(), 2, true).single())
    }

    @Test
    fun handlesVeryLargeMergedRangesWithoutEnumeratingChapters() {
        val first = chapter(1f, "#1-#1000000000")
        assertFalse(hasMissingChapters(chapter(1_000_000_000f), first))
    }
}
