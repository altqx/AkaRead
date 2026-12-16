package eu.kanade.tachiyomi.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadSelectionTest {
    @Test
    fun limitsSourcesAndChaptersWhilePreservingQueueOrder() {
        val queue = listOf(11, 21, 31, 12, 13, 22, 32)

        fun select(
            sources: Int,
            chapters: Int,
        ) = queue.asSequence().selectDownloads(sources, chapters) { it / 10L }

        assertEquals(listOf(11, 21, 12, 22), select(2, 2))
        assertEquals(listOf(11, 21), select(2, 1))
        assertEquals(listOf(11, 12), select(0, 2))
        assertEquals(listOf(11, 21, 31), select(10, 1))
    }

    @Test
    fun stopsScanningWhenTheActiveSlotsAreFull() {
        var visited = 0
        val queue = (0 until 100_000).asSequence().onEach { visited++ }
        val selected = queue.selectDownloads(5, 2) { it % 5L }

        assertEquals((0 until 10).toList(), selected)
        assertEquals(10, visited)
    }
}
