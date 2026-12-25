package app.akaread.data.download

import app.akaread.core.database.dao.SeriesStorageBreakdownRow
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.source.LocalSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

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

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun debounceAfterFirstEmitsInitialImmediatelyAndCoalescesBurst() =
        runTest {
            val upstream = MutableSharedFlow<Int>(extraBufferCapacity = 128)
            val observed = mutableListOf<Int>()
            val job =
                launch {
                    upstream
                        .debounceAfterFirst(500.milliseconds)
                        .collect { observed += it }
                }
            runCurrent()

            upstream.emit(0)
            runCurrent()
            assertEquals(listOf(0), observed)

            for (i in 1..100) {
                upstream.emit(i)
                advanceTimeBy(10)
            }
            runCurrent()
            assertEquals(listOf(0), observed)

            advanceTimeBy(500)
            runCurrent()
            assertEquals(listOf(0, 100), observed)

            job.cancel()
        }

    @Test
    fun buildOfflineSeriesItemsUsesBatchedChaptersAndPreloadedBreakdown() {
        val remoteManga =
            MangaImpl().apply {
                id = 1L
                source = 10L
                title = "Remote Series"
            }
        val localManga =
            MangaImpl().apply {
                id = 2L
                source = LocalSource.ID
                title = "Local Series"
            }
        val ch1 =
            ChapterImpl().apply {
                id = 101L
                manga_id = 1L
                name = "Ch 1"
                read = true
                last_page_read = 20
                source_order = 0
                chapter_number = 1f
            }
        val ch2 =
            ChapterImpl().apply {
                id = 102L
                manga_id = 1L
                name = "Ch 2"
                read = false
                last_page_read = 5
                source_order = 1
                chapter_number = 2f
            }
        val ch3 =
            ChapterImpl().apply {
                id = 201L
                manga_id = 2L
                name = "Local 1"
                read = false
                last_page_read = 0
                source_order = 0
                chapter_number = 1f
            }

        val breakdown =
            mapOf(
                1L to
                    SeriesStorageBreakdownRow(
                        mangaId = 1L,
                        sourceId = 10L,
                        sourceDir = "Src",
                        mangaDir = "Remote Series",
                        title = "Remote Series",
                        thumbnailUrl = null,
                        favorite = true,
                        chapterCount = 1,
                        totalBytes = 12_345L,
                        totalPages = 20,
                    ),
            )

        val items =
            buildOfflineSeriesItems(
                relevantMangas = listOf(remoteManga, localManga),
                breakdownByMangaId = breakdown,
                chaptersByMangaId = mapOf(1L to listOf(ch1, ch2), 2L to listOf(ch3)),
                historyByChapterId = mapOf(102L to 9_000L),
                isChapterDownloaded = { ch, _ -> ch.id == 102L },
            )

        assertEquals(2, items.size)
        val remote = items.first { it.mangaId == 1L }
        assertEquals(1, remote.downloadedChapterCount)
        assertEquals(12_345L, remote.totalBytes)
        assertEquals(102L, remote.resumeChapterId)
        assertEquals(9_000L, remote.lastReadAt)

        val local = items.first { it.mangaId == 2L }
        assertEquals(1, local.downloadedChapterCount)
        assertEquals(201L, local.resumeChapterId)
        assertEquals(true, local.isLocal)
    }
}
