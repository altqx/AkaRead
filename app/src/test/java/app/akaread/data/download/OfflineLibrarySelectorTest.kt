package app.akaread.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineLibrarySelectorTest {
    @Test
    fun selectsResumeChapterByRecentlyReadUnfinishedThenPartialThenFirstUnreadThenFirst() {
        val chapters =
            listOf(
                OfflineChapterCandidate(1L, "Ch 1", read = true, lastPageRead = 20, sourceOrder = 0, chapterNumber = 1f, lastReadAt = 500L),
                OfflineChapterCandidate(2L, "Ch 2", read = false, lastPageRead = 8, sourceOrder = 1, chapterNumber = 2f, lastReadAt = 200L),
                OfflineChapterCandidate(3L, "Ch 3", read = false, lastPageRead = 4, sourceOrder = 2, chapterNumber = 3f, lastReadAt = 900L),
                OfflineChapterCandidate(4L, "Ch 4", read = false, lastPageRead = 0, sourceOrder = 3, chapterNumber = 4f, lastReadAt = 0L),
            )
        assertEquals(3L, OfflineResumeSelector.selectResumeChapter(chapters)?.chapterId)

        val unreadOnly =
            listOf(
                OfflineChapterCandidate(1L, "Ch 1", read = true, lastPageRead = 20, sourceOrder = 0, chapterNumber = 1f, lastReadAt = 500L),
                OfflineChapterCandidate(2L, "Ch 2", read = false, lastPageRead = 0, sourceOrder = 1, chapterNumber = 2f, lastReadAt = 0L),
                OfflineChapterCandidate(3L, "Ch 3", read = false, lastPageRead = 0, sourceOrder = 2, chapterNumber = 3f, lastReadAt = 0L),
            )
        assertEquals(2L, OfflineResumeSelector.selectResumeChapter(unreadOnly)?.chapterId)

        val allRead =
            listOf(
                OfflineChapterCandidate(1L, "Ch 1", read = true, lastPageRead = 20, sourceOrder = 0, chapterNumber = 1f, lastReadAt = 500L),
                OfflineChapterCandidate(2L, "Ch 2", read = true, lastPageRead = 18, sourceOrder = 1, chapterNumber = 2f, lastReadAt = 600L),
            )
        assertEquals(1L, OfflineResumeSelector.selectResumeChapter(allRead)?.chapterId)
    }

    @Test
    fun filtersAndSortsOfflineSeriesByTitleChaptersStorageAndRecency() {
        val items =
            listOf(
                OfflineSeriesItem(1L, 10L, "Zeta", null, 5, 500L, 100L, 11L, "Ch 1", false),
                OfflineSeriesItem(2L, 10L, "Alpha", null, 20, 200L, 300L, 21L, "Ch 2", false),
                OfflineSeriesItem(3L, 0L, "Alpha Side", null, 2, 900L, 200L, 31L, "Ch 1", true),
            )

        assertEquals(listOf(2L, 3L, 1L), OfflineResumeSelector.sortItems(items, OfflineLibrarySort.TITLE).map { it.mangaId })
        assertEquals(listOf(2L, 1L, 3L), OfflineResumeSelector.sortItems(items, OfflineLibrarySort.CHAPTER_COUNT).map { it.mangaId })
        assertEquals(listOf(3L, 1L, 2L), OfflineResumeSelector.sortItems(items, OfflineLibrarySort.STORAGE_SIZE).map { it.mangaId })
        assertEquals(listOf(2L, 3L, 1L), OfflineResumeSelector.sortItems(items, OfflineLibrarySort.LAST_READ).map { it.mangaId })
        assertEquals(
            listOf(2L, 3L),
            OfflineResumeSelector.sortItems(items, OfflineLibrarySort.TITLE, query = "alpha").map { it.mangaId },
        )
    }
}
