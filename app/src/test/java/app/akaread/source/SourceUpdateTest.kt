package app.akaread.source

import eu.kanade.tachiyomi.source.Source

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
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
            assertSame(manga, update.getManga())
            assertEquals(
                chapter.memo,
                update.getChapters()
                    .single()
                    .toChapter()
                    .memo,
            )
        }

    @Test
    fun lazyMangaUpdateResolvesViaSuspendAccessors() =
        runBlocking {
            val chapter = SChapter.create().apply { name = "One"; url = "/1" }
            val manga = SManga.create().apply { title = "Lazy"; url = "/m/1" }
            val source =
                object : Source {
                    override val id = 456L
                    override val name = "LazyTest"

                    override suspend fun getMangaUpdate(
                        manga: SManga,
                        chapters: List<SChapter>,
                        fetchDetails: Boolean,
                        fetchChapters: Boolean,
                    ): SMangaUpdate =
                        SMangaUpdate(
                            fetchManga = { manga },
                            fetchChapters = { listOf(chapter) },
                        )
                }

            val update = source.getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = true)
            assertSame(manga, update.getManga())
            assertEquals(listOf(chapter), update.getChapters())
        }
}
