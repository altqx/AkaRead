package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import eu.kanade.tachiyomi.source.model.SChapter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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

    @Test
    fun `source sync detects and copies all 1_7 chapter metadata fields`() {
        val dbChapter =
            ChapterImpl().apply {
                url = "/ch/12a"
                name = "Ch 12a"
                chapter_number = 12f
                scanlator = "Old Group"
                thumbnail = SChapter.Thumbnail("https://cdn.example/thumb.jpg", 1.0)
            }
        val sourceChapter =
            ChapterImpl().apply {
                url = "/ch/12a"
                name = "Ch 12a"
                chapter_number = 12f
                scanlator = "Old Group"
                thumbnail = SChapter.Thumbnail("https://cdn.example/thumb.jpg", 1.0)
            }

        assertFalse(shouldUpdateDbChapter(dbChapter, sourceChapter))

        sourceChapter.thumbnail = SChapter.Thumbnail("https://cdn.example/thumb.jpg", 1.75)
        assertTrue(shouldUpdateDbChapter(dbChapter, sourceChapter))
        applySourceChapterMetadata(dbChapter, sourceChapter)
        assertEquals(1.75, dbChapter.thumbnail!!.aspectRatio, 0.0001)
        assertFalse(shouldUpdateDbChapter(dbChapter, sourceChapter))

        sourceChapter.volume = "2"
        sourceChapter.number = "12a"
        sourceChapter.scanlators = listOf("Group A", "Group B")
        sourceChapter.language = "en"
        sourceChapter.note = "Fixed translation"
        sourceChapter.stats = SChapter.Stats(views = 500L, likes = 40L)
        sourceChapter.hasMusic = true
        sourceChapter.contentAccess = SChapter.ContentAccess.Locked
        sourceChapter.memo = JsonObject(mapOf("k" to JsonPrimitive("v")))

        assertTrue(shouldUpdateDbChapter(dbChapter, sourceChapter))
        applySourceChapterMetadata(dbChapter, sourceChapter)

        assertEquals("2", dbChapter.volume)
        assertEquals("12a", dbChapter.number)
        assertEquals(-1f, dbChapter.chapter_number, 0.0001f)
        assertEquals("Group A & Group B", dbChapter.scanlator)
        assertEquals("en", dbChapter.language)
        assertEquals("Fixed translation", dbChapter.note)
        assertEquals(SChapter.Stats(views = 500L, likes = 40L), dbChapter.stats)
        assertTrue(dbChapter.hasMusic)
        assertEquals(SChapter.ContentAccess.Locked, dbChapter.contentAccess)
        assertEquals(JsonObject(mapOf("k" to JsonPrimitive("v"))), dbChapter.memo)
        assertFalse(shouldUpdateDbChapter(dbChapter, sourceChapter))
    }
}
