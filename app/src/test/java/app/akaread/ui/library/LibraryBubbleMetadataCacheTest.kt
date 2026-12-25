package app.akaread.ui.library

import app.akaread.data.database.models.ChapterImpl
import app.akaread.ui.source.globalsearch.GlobalSearchChapterSummary
import app.akaread.ui.source.globalsearch.GlobalSearchChapterSummaryCache
import app.akaread.ui.source.globalsearch.summarizeGlobalSearchChapters
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryBubbleMetadataCacheTest {
    @Test
    fun fastScrollLookupsNeverQueryDatabaseAndOnlyActiveSortLoadsOffMain() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val fetchCalls = AtomicInteger(0)
            val readCalls = AtomicInteger(0)
            val categoryCalls = AtomicInteger(0)

            val cache =
                LibraryBubbleMetadataCache(
                    loadLastFetchedByMangaId = { ids ->
                        fetchCalls.incrementAndGet()
                        ids.associateWith { it * 1_000L }
                    },
                    loadLastReadByMangaId = { ids ->
                        readCalls.incrementAndGet()
                        ids.associateWith { it * 2_000L }
                    },
                    loadPrimaryCategoryByMangaId = {
                        categoryCalls.incrementAndGet()
                        mapOf(1L to "Action", 2L to "Fantasy")
                    },
                    scope = TestScope(dispatcher),
                    ioDispatcher = dispatcher,
                )

            val mangaIds = listOf(1L, 2L, 3L)
            cache.onDatasetChanged(
                mangaIds = mangaIds,
                sortModes = setOf(LibrarySort.DateFetched),
                hasDynamicCategory = false,
            )

            assertEquals(0, fetchCalls.get())
            assertNull(cache.lastFetched(1L))

            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, fetchCalls.get())
            assertEquals(0, readCalls.get())
            assertEquals(0, categoryCalls.get())

            repeat(500) { step ->
                val id = mangaIds[step % mangaIds.size]
                cache.ensureLoadedForSort(LibrarySort.DateFetched, isDynamicCategory = false) { mangaIds }
                assertEquals(id * 1_000L, cache.lastFetched(id))
            }
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, fetchCalls.get())

            repeat(10) {
                cache.ensureLoadedForSort(LibrarySort.LastRead, isDynamicCategory = false) { mangaIds }
                cache.ensureLoadedForSort(LibrarySort.DragAndDrop, isDynamicCategory = true) { mangaIds }
            }
            assertEquals(0, readCalls.get())
            assertEquals(0, categoryCalls.get())

            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, readCalls.get())
            assertEquals(1, categoryCalls.get())
            assertEquals(4_000L, cache.lastRead(2L))
            assertEquals("Action", cache.primaryCategoryName(1L))
            assertEquals("Fantasy", cache.primaryCategoryName(2L))
        }

    @Test
    fun globalSearchChapterSummaryAndBoundedCacheTrackLatestAndEvictLru() {
        assertEquals(
            GlobalSearchChapterSummary(chapterCount = 0, latestChapter = -1f),
            summarizeGlobalSearchChapters(emptyList()),
        )

        val chapters =
            listOf(
                ChapterImpl().apply { chapter_number = 1.5f },
                ChapterImpl().apply { chapter_number = 42f },
                ChapterImpl().apply { chapter_number = 12f },
            )
        assertEquals(
            GlobalSearchChapterSummary(chapterCount = 3, latestChapter = 42f),
            summarizeGlobalSearchChapters(chapters),
        )

        val cache = GlobalSearchChapterSummaryCache(maxEntries = 2)
        cache[1L] = GlobalSearchChapterSummary(1, 1f)
        cache[2L] = GlobalSearchChapterSummary(2, 2f)
        assertEquals(1, cache[1L]?.chapterCount)
        cache[3L] = GlobalSearchChapterSummary(3, 3f)
        assertNull(cache[2L])
        assertEquals(1, cache[1L]?.chapterCount)
        assertEquals(3, cache[3L]?.chapterCount)
    }
}
