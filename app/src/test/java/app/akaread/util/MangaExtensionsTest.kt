package app.akaread.util

import app.akaread.core.database.entity.MangaCategoryEntity
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.widget.TriStateCheckBox
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaExtensionsTest {
    @Test
    fun filtersReadAndDuplicateReadChaptersWhenUnreadOnlyIsEnabled() {
        val chapters =
            listOf(
                chapter(url = "/ch-1-read", number = 1f, read = true),
                chapter(url = "/ch-2-dup-read", number = 2f, read = false),
                chapter(url = "/ch-3-unread", number = 3f, read = false),
                chapter(url = "/ch-unrecognized", number = -1f, read = false),
                chapter(url = "/ch-unrecognized-read", number = -1f, read = true),
            )

        assertEquals(
            chapters.map(Chapter::url),
            filterUnreadNewChapters(
                newChapters = chapters,
                unreadOnly = false,
                readChapterNumbers = setOf(2f, -1f),
            ).map(Chapter::url),
        )

        assertEquals(
            listOf("/ch-3-unread", "/ch-unrecognized"),
            filterUnreadNewChapters(
                newChapters = chapters,
                unreadOnly = true,
                readChapterNumbers = setOf(2f, -1f),
            ).map(Chapter::url),
        )
    }

    @Test
    fun batchesMoveCategoriesBySqliteChunkSizeAndResolvesCommonMixedAndUncheckedStates() =
        runBlocking {
            val categories =
                listOf(
                    category(1, "Common"),
                    category(2, "Mixed"),
                    category(3, "None"),
                    category(4, "DuplicateRowOnlyOneManga"),
                )

            var zeroChunks = 0
            val zeroPairs =
                loadMangaCategoryPairsBatched(emptyList()) {
                    zeroChunks++
                    emptyList()
                }
            assertEquals(0, zeroChunks)
            assertArrayEquals(
                Array(4) { TriStateCheckBox.State.UNCHECKED },
                computeCategoryTriStates(emptyList(), categories, zeroPairs),
            )

            var oneChunks = 0
            val onePairs =
                loadMangaCategoryPairsBatched(listOf(10L)) { chunk ->
                    oneChunks++
                    assertEquals(listOf(10L), chunk)
                    listOf(MangaCategoryEntity(id = 1, mangaId = 10L, categoryId = 2))
                }
            assertEquals(1, oneChunks)
            assertArrayEquals(
                arrayOf(
                    TriStateCheckBox.State.UNCHECKED,
                    TriStateCheckBox.State.CHECKED,
                    TriStateCheckBox.State.UNCHECKED,
                    TriStateCheckBox.State.UNCHECKED,
                ),
                computeCategoryTriStates(listOf(10L), categories, onePairs),
            )

            val ids500 = (1L..500L).toList()
            val chunkSizes500 = mutableListOf<Int>()
            val pairs500 =
                loadMangaCategoryPairsBatched(ids500) { chunk ->
                    chunkSizes500.add(chunk.size)
                    buildList {
                        for (id in chunk) {
                            add(MangaCategoryEntity(mangaId = id, categoryId = 1))
                            if (id % 2L == 0L) add(MangaCategoryEntity(mangaId = id, categoryId = 2))
                            add(MangaCategoryEntity(mangaId = id, categoryId = 999))
                        }
                        add(MangaCategoryEntity(mangaId = 1L, categoryId = 4))
                        add(MangaCategoryEntity(mangaId = 1L, categoryId = 4))
                    }
                }
            assertEquals(listOf(500), chunkSizes500)
            assertArrayEquals(
                arrayOf(
                    TriStateCheckBox.State.CHECKED,
                    TriStateCheckBox.State.IGNORE,
                    TriStateCheckBox.State.UNCHECKED,
                    TriStateCheckBox.State.IGNORE,
                ),
                computeCategoryTriStates(ids500, categories, pairs500),
            )

            val ids1500 = (1L..1_500L).toList()
            val chunkSizes1500 = mutableListOf<Int>()
            val pairs1500 =
                loadMangaCategoryPairsBatched(ids1500) { chunk ->
                    chunkSizes1500.add(chunk.size)
                    buildList {
                        for (id in chunk) {
                            add(MangaCategoryEntity(mangaId = id, categoryId = 1))
                            if (id == 1_500L) add(MangaCategoryEntity(mangaId = id, categoryId = 2))
                        }
                    }
                }
            assertEquals(listOf(500, 500, 500), chunkSizes1500)
            assertArrayEquals(
                arrayOf(
                    TriStateCheckBox.State.CHECKED,
                    TriStateCheckBox.State.IGNORE,
                    TriStateCheckBox.State.UNCHECKED,
                    TriStateCheckBox.State.UNCHECKED,
                ),
                computeCategoryTriStates(ids1500, categories, pairs1500),
            )

            val withNull =
                computeCategoryTriStates(
                    mangaIds = listOf(1L, null),
                    categories = categories,
                    mangaCategoryPairs = listOf(1L to 1),
                )
            assertArrayEquals(
                arrayOf(
                    TriStateCheckBox.State.IGNORE,
                    TriStateCheckBox.State.UNCHECKED,
                    TriStateCheckBox.State.UNCHECKED,
                    TriStateCheckBox.State.UNCHECKED,
                ),
                withNull,
            )
        }

    private fun category(
        id: Int,
        name: String,
    ): Category =
        Category.create(name).apply {
            this.id = id
        }

    private fun chapter(
        url: String,
        number: Float,
        read: Boolean,
    ): Chapter =
        Chapter.create().apply {
            this.url = url
            name = url
            chapter_number = number
            this.read = read
        }
}
