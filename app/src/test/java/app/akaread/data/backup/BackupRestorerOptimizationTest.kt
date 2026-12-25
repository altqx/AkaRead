package app.akaread.data.backup

import app.akaread.data.backup.models.BackupCategory
import app.akaread.data.database.models.CategoryImpl
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.data.library.CustomMangaManager
import eu.kanade.tachiyomi.source.model.SChapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupRestorerOptimizationTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun hasRestoredChapterChangesSkipsIdenticalChaptersAndDetectsAnyPersistedFieldDelta() {
        fun sampleChapter() =
            ChapterImpl().apply {
                id = 10L
                manga_id = 1L
                url = "/ch/1"
                name = "Ch 1"
                read = true
                bookmark = false
                last_page_read = 12
                pages_left = 3
                chapter_number = 1.5f
                memo = JsonObject(mapOf("a" to JsonPrimitive(1)))
                thumbnail = SChapter.Thumbnail("https://cdn.example/1.jpg", 1.25)
                hasMusic = false
                contentAccess = SChapter.ContentAccess.Open
                volume = "2"
                language = "en"
                note = "ok"
                stats = SChapter.Stats(views = 10L, likes = 2L)
                last_page_scroll_fraction = 0.25f
            }

        val base = sampleChapter()
        assertFalse(BackupRestorer.hasRestoredChapterChanges(sampleChapter(), base))

        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { read = false }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { bookmark = true }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { last_page_read = 13 }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { pages_left = 0 }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { chapter_number = 2f }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { memo = JsonObject(emptyMap()) }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { thumbnail = SChapter.Thumbnail("https://cdn.example/1.jpg", 1.5) }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { hasMusic = true }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { contentAccess = SChapter.ContentAccess.Locked }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { volume = "3" }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { language = "ja" }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { note = "updated" }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { stats = SChapter.Stats(views = 11L, likes = 2L) }, base))
        assertTrue(BackupRestorer.hasRestoredChapterChanges(sampleChapter().apply { last_page_scroll_fraction = 0.5f }, base))
    }

    @Test
    fun buildCategoryOrderMapPreservesFirstOrderAndFirstDbNameSemantics() {
        val backupCats =
            listOf(
                BackupCategory(name = "Action", order = 0),
                BackupCategory(name = "IgnoredDupOrder", order = 0),
                BackupCategory(name = "MissingInDb", order = 1),
                BackupCategory(name = "Drama", order = 2),
            )
        val dbActionFirst = CategoryImpl().apply { id = 11; name = "Action" }
        val dbActionSecond = CategoryImpl().apply { id = 12; name = "Action" }
        val dbDrama = CategoryImpl().apply { id = 22; name = "Drama" }

        val map = BackupRestorer.buildCategoryOrderMap(backupCats, listOf(dbActionFirst, dbActionSecond, dbDrama))
        assertEquals(11, map[0]?.id)
        assertNull(map[1])
        assertEquals(22, map[2]?.id)
    }

    @Test
    fun shouldEmitRestoreProgressThrottlesIntermediateUpdatesTo500ms() {
        assertTrue(BackupRestorer.shouldEmitRestoreProgress(progress = 1, amount = 100, nowMs = 100L, lastEmitMs = null))
        assertTrue(BackupRestorer.shouldEmitRestoreProgress(progress = 1, amount = 100, nowMs = 120L, lastEmitMs = 100L))
        assertFalse(BackupRestorer.shouldEmitRestoreProgress(progress = 2, amount = 100, nowMs = 599L, lastEmitMs = 100L))
        assertTrue(BackupRestorer.shouldEmitRestoreProgress(progress = 2, amount = 100, nowMs = 600L, lastEmitMs = 100L))
        assertTrue(BackupRestorer.shouldEmitRestoreProgress(progress = 100, amount = 100, nowMs = 605L, lastEmitMs = 600L))
    }

    @Test
    fun customMangaManagerBatchedSaveRoundtripsAndPersistsDeletion() =
        runBlocking {
            val file = File(tempFolder.root, "edits.json")
            val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val manager1 = CustomMangaManager(editFile = file, ioScope = scope1, preload = false)

            manager1.saveMangaInfos(emptyList())
            manager1.awaitPendingSaves()
            assertFalse(file.exists())

            manager1.saveMangaInfos(
                listOf(
                    CustomMangaManager.MangaJson(id = 1L, title = "Custom One", author = "Auth 1", genre = arrayOf("Action", "Sci-Fi")),
                    CustomMangaManager.MangaJson(id = 2L, title = "Custom Two", status = 2),
                ),
            )
            manager1.awaitPendingSaves()
            assertTrue(file.exists())

            val m1 = MangaImpl().apply { id = 1L }
            val m2 = MangaImpl().apply { id = 2L }
            assertEquals("Custom One", manager1.getManga(m1)?.title)
            assertEquals("Custom Two", manager1.getManga(m2)?.title)

            manager1.saveMangaInfos(listOf(CustomMangaManager.MangaJson(id = 2L)))
            manager1.awaitPendingSaves()
            assertNull(manager1.getManga(m2))
            scope1.cancel()

            val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val manager2 = CustomMangaManager(editFile = file, ioScope = scope2, preload = false)
            assertEquals("Custom One", manager2.getManga(m1)?.title)
            assertEquals("Auth 1", manager2.getManga(m1)?.author)
            assertNull(manager2.getManga(m2))
            scope2.cancel()
        }
}
