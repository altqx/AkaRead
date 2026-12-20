package eu.kanade.tachiyomi.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class DownloadQueueOperationsTest {
    private data class Item(
        val chapterId: Long,
        val mangaId: Long,
        val sourceId: Long,
        val sourceName: String,
        val dateUpload: Long = 0L,
        val chapterNumber: Float = 0f,
    )

    private val s1m1c1 = Item(chapterId = 1, mangaId = 10, sourceId = 100, sourceName = "Alpha", dateUpload = 400L, chapterNumber = 2f)
    private val s2m3c1 = Item(chapterId = 2, mangaId = 30, sourceId = 200, sourceName = "Beta", dateUpload = 100L, chapterNumber = 10f)
    private val s1m2c1 = Item(chapterId = 3, mangaId = 20, sourceId = 100, sourceName = "Alpha", dateUpload = 350L, chapterNumber = 1f)
    private val s1m1c2 = Item(chapterId = 4, mangaId = 10, sourceId = 100, sourceName = "Alpha", dateUpload = 150L, chapterNumber = 3f)
    private val s2m3c2 = Item(chapterId = 5, mangaId = 30, sourceId = 200, sourceName = "Beta", dateUpload = 300L, chapterNumber = 5f)
    private val s3m4c1 = Item(chapterId = 6, mangaId = 40, sourceId = 300, sourceName = "Gamma", dateUpload = 50L, chapterNumber = 1f)

    private val sampleQueue = listOf(s1m1c1, s2m3c1, s1m2c1, s1m1c2, s2m3c2, s3m4c1)

    @Test
    fun groupsDownloadsBySourcePreservingPriorityAndItemOrder() {
        val groups = groupDownloadsBySource(sampleQueue, { it.sourceId }, { it.sourceName })

        assertEquals(listOf(100L, 200L, 300L), groups.map { it.sourceId })
        assertEquals(listOf("Alpha", "Beta", "Gamma"), groups.map { it.sourceName })
        assertEquals(listOf(1L, 3L, 4L), groups[0].items.map { it.chapterId })
        assertEquals(listOf(2L, 5L), groups[1].items.map { it.chapterId })
        assertEquals(listOf(6L), groups[2].items.map { it.chapterId })
        assertEquals(emptyList<DownloadSourceGroup<Item>>(), groupDownloadsBySource(emptyList<Item>(), { it.sourceId }, { it.sourceName }))
    }

    @Test
    fun movesSingleItemToTopOrBottomWithinItsSourceSection() {
        val toTop = moveItemInSourceSection(sampleQueue, s1m2c1, toTop = true) { it.sourceId }
        val toBottom = moveItemInSourceSection(sampleQueue, s1m1c1, toTop = false) { it.sourceId }
        val missing = moveItemInSourceSection(sampleQueue, Item(99, 99, 999, "None"), toTop = true) { it.sourceId }

        assertEquals(listOf(3L, 1L, 4L, 2L, 5L, 6L), toTop.map { it.chapterId })
        assertEquals(listOf(3L, 4L, 1L, 2L, 5L, 6L), toBottom.map { it.chapterId })
        assertSame(sampleQueue, missing)
    }

    @Test
    fun movesAndCancelsSeriesAcrossQueue() {
        val seriesToTop = moveSeriesInQueue(sampleQueue, seriesId = 30L, toTop = true) { it.mangaId }
        val seriesToBottom = moveSeriesInQueue(sampleQueue, seriesId = 10L, toTop = false) { it.mangaId }
        val missingSeries = moveSeriesInQueue(sampleQueue, seriesId = 999L, toTop = true) { it.mangaId }
        val (remaining, removed) = removeSeriesFromQueue(sampleQueue, seriesId = 10L) { it.mangaId }

        assertEquals(listOf(2L, 5L, 1L, 3L, 4L, 6L), seriesToTop.map { it.chapterId })
        assertEquals(listOf(2L, 3L, 5L, 6L, 1L, 4L), seriesToBottom.map { it.chapterId })
        assertSame(sampleQueue, missingSeries)
        assertEquals(listOf(2L, 3L, 5L, 6L), remaining.map { it.chapterId })
        assertEquals(listOf(1L, 4L), removed.map { it.chapterId })
    }

    @Test
    fun sortsWithinEachSourceByUploadDateAndChapterNumber() {
        fun sortedIds(sort: DownloadQueueSort) =
            sortDownloadsWithinSources(
                items = sampleQueue,
                sort = sort,
                sourceId = { it.sourceId },
                dateUpload = { it.dateUpload },
                chapterNumber = { it.chapterNumber },
            ).map { it.chapterId }

        assertEquals(listOf(1L, 3L, 4L, 5L, 2L, 6L), sortedIds(DownloadQueueSort.UploadDateNewest))
        assertEquals(listOf(4L, 3L, 1L, 2L, 5L, 6L), sortedIds(DownloadQueueSort.UploadDateOldest))
        assertEquals(listOf(3L, 1L, 4L, 5L, 2L, 6L), sortedIds(DownloadQueueSort.ChapterNumberAscending))
        assertEquals(listOf(4L, 1L, 3L, 2L, 5L, 6L), sortedIds(DownloadQueueSort.ChapterNumberDescending))
    }

    @Test
    fun reordersSourceSectionsAndClampsItemDragsToOwnSection() {
        val sections = groupDownloadsBySource(sampleQueue, { it.sourceId }, { it.sourceName })

        val movedSections = reorderSourceSections(sections, fromSourceId = 300L, toSourceId = 100L)
        assertEquals(listOf(300L, 100L, 200L), movedSections.map { it.sourceId })
        assertSame(sections, reorderSourceSections(sections, fromSourceId = 100L, toSourceId = 100L))
        assertSame(sections, reorderSourceSections(sections, fromSourceId = 999L, toSourceId = 100L))

        val movedItem = reorderItemWithinSource(sections, fromKey = 4L, toKey = 1L) { it.chapterId }
        assertEquals(listOf(4L, 1L, 3L), movedItem[0].items.map { it.chapterId })
        assertEquals(listOf(2L, 5L), movedItem[1].items.map { it.chapterId })

        val crossSection = reorderItemWithinSource(sections, fromKey = 1L, toKey = 2L) { it.chapterId }
        assertSame(sections, crossSection)
    }

    @Test
    fun reordersByKeysKeepingUnlistedItemsAtEndAndDroppingRemovedKeys() {
        val reordered = reorderItemsByKeys(sampleQueue, listOf(5L, 999L, 3L, 1L)) { it.chapterId }

        assertEquals(listOf(5L, 3L, 1L, 2L, 4L, 6L), reordered.map { it.chapterId })
        assertEquals(emptyList<Item>(), reorderItemsByKeys(emptyList<Item>(), listOf(1L)) { it.chapterId })
    }
}
