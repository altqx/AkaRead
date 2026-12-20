package eu.kanade.tachiyomi.ui.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionRangeHelperTest {
    private val ids = listOf(10L, 20L, 30L, 40L, 50L, 60L)

    @Test
    fun `forward and reverse long-press range selection`() {
        var state = SelectionRangeHelper.clear<Long>()

        state = SelectionRangeHelper.toggle(state, ids, 20L, fromLongPress = true)
        assertEquals(setOf(20L), state.selectedIds)
        assertEquals(1, state.anchorStart)
        assertEquals(1, state.anchorEnd)

        state = SelectionRangeHelper.toggle(state, ids, 50L, fromLongPress = true)
        assertEquals(setOf(20L, 30L, 40L, 50L), state.selectedIds)
        assertEquals(1, state.anchorStart)
        assertEquals(4, state.anchorEnd)

        state = SelectionRangeHelper.toggle(state, ids, 10L, fromLongPress = true)
        assertEquals(setOf(10L, 20L, 30L, 40L, 50L), state.selectedIds)
        assertEquals(0, state.anchorStart)
        assertEquals(4, state.anchorEnd)

        val unchanged = SelectionRangeHelper.toggle(state, ids, 30L, fromLongPress = true)
        assertEquals(state, unchanged)
    }

    @Test
    fun `tap toggle updates anchors and ignores unknown ids`() {
        var state = SelectionRangeHelper.toggle(SelectionState(), ids, 20L, fromLongPress = true)
        state = SelectionRangeHelper.toggle(state, ids, 40L, fromLongPress = false)
        assertEquals(setOf(20L, 40L), state.selectedIds)
        assertEquals(1, state.anchorStart)
        assertEquals(3, state.anchorEnd)

        state = SelectionRangeHelper.toggle(state, ids, 20L, fromLongPress = false)
        assertEquals(setOf(40L), state.selectedIds)
        assertEquals(3, state.anchorStart)
        assertEquals(3, state.anchorEnd)

        assertEquals(state, SelectionRangeHelper.toggle(state, ids, 999L, fromLongPress = true))

        state = SelectionRangeHelper.toggle(state, ids, 40L, fromLongPress = false)
        assertTrue(state.isEmpty)
        assertEquals(-1, state.anchorStart)
        assertEquals(-1, state.anchorEnd)
    }

    @Test
    fun `select all add all and invert preserve off-screen selections`() {
        val all = SelectionRangeHelper.selectAll(ids)
        assertEquals(ids.toSet(), all.selectedIds)
        assertEquals(-1, all.anchorStart)
        assertEquals(-1, all.anchorEnd)

        val partialWithHidden = SelectionState(selectedIds = setOf(999L, 20L, 40L))
        val added = SelectionRangeHelper.addAll(partialWithHidden, ids)
        assertEquals(ids.toSet() + 999L, added.selectedIds)

        val inverted = SelectionRangeHelper.invert(partialWithHidden, ids)
        assertEquals(setOf(999L, 10L, 30L, 50L, 60L), inverted.selectedIds)
        assertEquals(-1, inverted.anchorStart)
        assertEquals(-1, inverted.anchorEnd)

        val hiddenOnly = SelectionState(selectedIds = setOf(999L), anchorStart = 2, anchorEnd = 4)
        val afterLongPress = SelectionRangeHelper.toggle(hiddenOnly, ids, 10L, fromLongPress = true)
        assertEquals(setOf(999L, 10L), afterLongPress.selectedIds)
        assertEquals(0, afterLongPress.anchorStart)
        assertEquals(0, afterLongPress.anchorEnd)
    }

    @Test
    fun `slice for bulk download respects option and excludes downloaded or queued chapters`() {
        data class FakeChapter(
            val id: Long,
            val read: Boolean = false,
            val bookmarked: Boolean = false,
            val downloadedOrQueued: Boolean = false,
        )

        val chapters =
            (1L..30L).map { n ->
                FakeChapter(
                    id = n,
                    read = n <= 2L,
                    bookmarked = n in setOf(1L, 4L, 10L),
                    downloadedOrQueued = n in setOf(3L, 4L, 6L),
                )
            }

        fun slice(option: BulkDownloadOption): List<Long> =
            SelectionRangeHelper
                .sliceForBulkDownload(
                    chapters = chapters,
                    option = option,
                    isRead = { it.read },
                    isBookmarked = { it.bookmarked },
                    isDownloadedOrQueued = { it.downloadedOrQueued },
                ).map { it.id }

        assertEquals(listOf(5L), slice(BulkDownloadOption.NEXT_1))
        assertEquals(listOf(5L, 7L, 8L, 9L, 10L), slice(BulkDownloadOption.NEXT_5))
        assertEquals(listOf(5L, 7L, 8L, 9L, 10L, 11L, 12L, 13L, 14L, 15L), slice(BulkDownloadOption.NEXT_10))
        assertEquals(25, slice(BulkDownloadOption.NEXT_25).size)
        assertEquals(listOf(5L) + (7L..30L).toList(), slice(BulkDownloadOption.UNREAD))
        assertEquals(listOf(1L, 10L), slice(BulkDownloadOption.BOOKMARKED))
    }
}
