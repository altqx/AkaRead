package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.source.model.toChapter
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
    fun `extension nan number and volume are inferred from the name while real labels are kept`() {
        fun fromExtension(
            name: String,
            number: String,
            volume: String? = null,
        ) = SChapter
            .create()
            .apply {
                url = "/$name"
                this.name = name
                chapter_number = -1f
                this.number = number
                this.volume = volume
            }.toChapter()
        val manga =
            MangaImpl().apply {
                url = "/manga"
                title = "Manga"
            }
        val chapters =
            listOf(
                fromExtension("Vol.2 Ch.3", number = "nan", volume = "nan"),
                fromExtension("Ch.2", number = "nan"),
                fromExtension("Ch.1", number = "EX", volume = "1"),
            )

        assignChapterNumbers(manga, chapters)

        assertEquals(listOf(3f, 2f, -1f), chapters.map { it.chapter_number })
        assertEquals(listOf("3", "2", "EX"), chapters.map(ChapterUtil::preferredChapterNumberLabel))
        assertEquals(listOf("2", null, "1"), chapters.map(ChapterUtil::getVolumeLabel))

        val unnumbered = listOf(fromExtension("Notice", number = "nan"))
        assignChapterNumbers(manga, unnumbered)
        assertEquals(null, ChapterUtil.preferredChapterNumberLabel(unnumbered.single()))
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

    @Test
    fun `planChapterSync minimizes source_order writes for append, prepend, reorder, metadata edit, and duplicate rows`() {
        fun ch(
            url: String,
            order: Int,
            name: String = "Ch $url",
        ) = ChapterImpl().apply {
            this.url = url
            this.name = name
            this.source_order = order
            this.chapter_number = url.removePrefix("/").toFloatOrNull() ?: 1f
        }

        // 1. Append 1 new chapter: 0 metadata updates, 0 source_order fixes
        val dbAppend = listOf(ch("/1", 0), ch("/2", 1), ch("/3", 2))
        val srcAppend = listOf(ch("/1", 0), ch("/2", 1), ch("/3", 2), ch("/4", 3))
        val appendPlan = planChapterSync(dbAppend, srcAppend)
        assertEquals(listOf("/4"), appendPlan.toAdd.map { it.url })
        assertTrue(appendPlan.toChange.isEmpty())
        assertTrue(appendPlan.toFixSourceOrder.isEmpty())
        assertTrue(appendPlan.toDelete.isEmpty())

        // 2. Prepend 1 new chapter: 0 full-row toChange, only shifted existing rows in toFixSourceOrder
        val dbPrepend = listOf(ch("/1", 0), ch("/2", 1), ch("/3", 2))
        val srcPrepend = listOf(ch("/4", 0), ch("/1", 1), ch("/2", 2), ch("/3", 3))
        val prependPlan = planChapterSync(dbPrepend, srcPrepend)
        assertEquals(listOf("/4"), prependPlan.toAdd.map { it.url })
        assertTrue(prependPlan.toChange.isEmpty())
        assertEquals(listOf("/1", "/2", "/3"), prependPlan.toFixSourceOrder.map { it.url })
        assertEquals(listOf(1, 2, 3), dbPrepend.map { it.source_order })

        // 3. Reorder 2 chapters: only the 2 moved rows in toFixSourceOrder
        val dbReorder = listOf(ch("/1", 0), ch("/2", 1), ch("/3", 2), ch("/4", 3))
        val srcReorder = listOf(ch("/1", 0), ch("/3", 1), ch("/2", 2), ch("/4", 3))
        val reorderPlan = planChapterSync(dbReorder, srcReorder)
        assertTrue(reorderPlan.toAdd.isEmpty())
        assertTrue(reorderPlan.toChange.isEmpty())
        assertEquals(listOf("/3", "/2"), reorderPlan.toFixSourceOrder.map { it.url })

        // 4. Metadata edit + source_order change on same row: written via toChange only (not duplicated in toFixSourceOrder)
        val dbMeta = listOf(ch("/1", 0, "Old"), ch("/2", 1))
        val srcMeta = listOf(ch("/2", 0), ch("/1", 1, "Renamed"))
        val renamed = mutableListOf<String>()
        val metaPlan = planChapterSync(dbMeta, srcMeta) { db, _ -> renamed += db.url }
        assertEquals(listOf("/1"), renamed)
        assertEquals(listOf("/1"), metaPlan.toChange.map { it.url })
        assertEquals(1, dbMeta[0].source_order)
        assertEquals("Renamed", dbMeta[0].name)
        assertEquals(listOf("/2"), metaPlan.toFixSourceOrder.map { it.url })

        // 5. Legacy duplicate DB rows sharing a URL still receive source_order repair
        val dbDupPrimary = ch("/1", 0)
        val dbDupExtra = ch("/1", 99)
        val srcDup = listOf(ch("/1", 0))
        val dupPlan = planChapterSync(listOf(dbDupPrimary, dbDupExtra), srcDup)
        assertTrue(dupPlan.toChange.isEmpty())
        assertEquals(listOf("/1"), dupPlan.toFixSourceOrder.map { it.url })

        // 6. No-op sync produces empty plan
        val dbSame = listOf(ch("/1", 0), ch("/2", 1))
        val srcSame = listOf(ch("/1", 0), ch("/2", 1))
        val noopPlan = planChapterSync(dbSame, srcSame)
        assertTrue(noopPlan.toAdd.isEmpty() && noopPlan.toChange.isEmpty() && noopPlan.toFixSourceOrder.isEmpty() && noopPlan.toDelete.isEmpty())
    }
}
