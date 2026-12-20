package app.akaread.source

import eu.kanade.tachiyomi.source.Source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.source.model.toChapter
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SourceUpdateTest {
    @Test
    fun fallbackRequestsOnlyTheMissingDataAndPreservesChapterMemo() =
        runBlocking {
            val chapter =
                SChapter.create().apply {
                    name = "One"
                    url = "/1"
                    memo = buildJsonObject { put("pageCount", 3) }
                }
            val source =
                object : Source {
                    override val id = 123L
                    override val name = "Test"

                    override suspend fun getMangaDetails(manga: SManga): SManga = error("Unexpected details call")

                    override suspend fun getChapterList(manga: SManga) = listOf(chapter)
                }
            val manga = SManga.create()
            val update = source.getMangaUpdate(manga, emptyList(), fetchDetails = false, fetchChapters = true)
            assertSame(manga, update.manga)
            assertEquals(
                chapter.memo,
                update.chapters
                    .single()
                    .toChapter()
                    .memo,
            )
        }
}
