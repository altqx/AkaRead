package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterSourceSyncTest {
    private fun chapter(
        url: String,
        number: Float,
        read: Boolean = false,
        dateFetch: Long = 0L,
    ) = ChapterImpl().apply {
        this.url = url
        this.name = "Ch $number"
        this.chapter_number = number
        this.read = read
        this.date_fetch = dateFetch
    }

    @Test
    fun `re-uploaded chapter with new url is excluded from deleted list and keeps read state and fetch date`() {
        val deletedReUploaded = chapter("/old/ch-5", 5f, read = true, dateFetch = 1_000L)
        val deletedRemoved = chapter("/old/ch-6", 6f, read = false, dateFetch = 2_000L)
        val deletedUnrecognized = chapter("/old/extra", -1f, read = false, dateFetch = 3_000L)
        val toDelete = listOf(deletedReUploaded, deletedRemoved, deletedUnrecognized)

        val addedNew = chapter("/new/ch-7", 7f)
        val addedReUploaded = chapter("/new/ch-5", 5f)
        val addedUnrecognized = chapter("/new/extra", -1f)
        val toAdd = listOf(addedNew, addedReUploaded, addedUnrecognized)

        val reAdded = reconcileReAddedChapters(toAdd, toDelete, nowStart = 10_000L)

        assertEquals(setOf(addedReUploaded), reAdded)
        assertTrue(addedReUploaded.read)
        assertEquals(1_000L, addedReUploaded.date_fetch)
        assertFalse(addedNew.read)
        assertFalse(addedUnrecognized.read)

        val remainingDeleted = filterDeletedNotReAdded(toDelete, reAdded)
        assertEquals(
            listOf("/old/ch-6", "/old/extra"),
            remainingDeleted.map { it.url },
        )
    }

    @Test
    fun `unrecognized re-added entries do not suppress deletion of other unrecognized chapters`() {
        val deletedA = chapter("/old/extra-a", -1f)
        val deletedB = chapter("/old/ch-1", 1f)
        val unrecognizedReAdded = listOf(chapter("/new/extra-a", -1f))

        val remaining = filterDeletedNotReAdded(listOf(deletedA, deletedB), unrecognizedReAdded)
        assertEquals(listOf("/old/extra-a", "/old/ch-1"), remaining.map { it.url })
    }
}
