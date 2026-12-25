package app.akaread.ui.library

import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryCollapseAndBulkEditTest {
    @Test
    fun partitionsStandardAndDynamicCollapsedCategoriesPreservingExactOrderAndCounts() {
        data class Entry(
            val id: Long,
            val catId: Int,
            val label: String,
        )

        val entries =
            listOf(
                Entry(1L, 0, "A"),
                Entry(2L, 1, "B"),
                Entry(3L, 2, "C"),
                Entry(4L, 1, "D"),
                Entry(5L, 0, "E"),
                Entry(6L, 2, "F"),
                Entry(7L, 3, "G"),
            )

        val collapsed = setOf(1, 2, 99)
        val result = partitionCollapsedItems(entries, collapsed) { it.catId }

        assertEquals(listOf(1L, 5L, 7L), result.visibleItems.map { it.id })
        assertEquals(listOf(2L, 4L), result.hiddenByCategory[1]?.map { it.id })
        assertEquals(listOf(3L, 6L), result.hiddenByCategory[2]?.map { it.id })
        assertNull(result.hiddenByCategory[99])

        val uncollapsed = partitionCollapsedItems(entries, emptySet()) { it.catId }
        assertEquals(entries, uncollapsed.visibleItems)
        assertTrue(uncollapsed.hiddenByCategory.isEmpty())

        val dynamicHeaders = 600
        val dynamicEntries =
            buildList {
                for (i in 0 until 1_800) {
                    add(Entry(i.toLong(), i % dynamicHeaders, "Tag${i % dynamicHeaders}"))
                }
            }
        val collapsedDynamic = (0 until dynamicHeaders step 2).toSet()
        val dynResult = partitionCollapsedItems(dynamicEntries, collapsedDynamic) { it.catId }
        assertEquals(900, dynResult.visibleItems.size)
        assertEquals(300, dynResult.hiddenByCategory.size)
        assertEquals(listOf(0L, 600L, 1200L), dynResult.hiddenByCategory[0]?.map { it.id })
        assertTrue(dynResult.visibleItems.all { it.catId !in collapsedDynamic })
    }

    @Test
    fun computesBulkEditStatePreservingFirstDisplayCaseOrderAndCustomFlags() {
        assertEquals(
            BulkEditState(null, null, emptyList(), emptyList()),
            computeBulkEditState(emptyList(), { Manga.TYPE_MANGA }, { null }),
        )

        val m1 =
            manga(
                id = 1L,
                status = SManga.ONGOING,
                genre = "Action, Sci-Fi, action, MyCustom, SharedCustom, OnlyOne",
                originalGenre = "Action, Sci-Fi, SourceOnly",
            )
        val m2 =
            manga(
                id = 2L,
                status = SManga.ONGOING,
                genre = "SCI-FI, ACTION, sharedcustom, Other",
                originalGenre = "sci-fi, Action, SourceOnly",
            )
        val m3 =
            manga(
                id = 3L,
                status = SManga.ONGOING,
                genre = "Action, Sci-Fi, SHAREDCUSTOM",
                originalGenre = "Action, Sci-Fi, SourceOnly",
            )

        val customByManga =
            mapOf(
                1L to arrayOf("Action", "Sci-Fi", "MyCustom", "SharedCustom"),
                2L to arrayOf("SCI-FI", "ACTION", "sharedcustom"),
                3L to arrayOf("Action", "Sci-Fi", "SHAREDCUSTOM"),
            )

        val state =
            computeBulkEditState(
                mangas = listOf(m1, m2, m3),
                resolveSeriesType = { Manga.TYPE_MANGA },
                customGenresForManga = { customByManga[it.id] },
            )

        assertEquals(SManga.ONGOING, state.commonStatus)
        assertEquals(Manga.TYPE_MANGA, state.commonSeriesType)
        assertEquals(
            listOf(
                BulkSharedTag("Action", isCustom = false, removable = true),
                BulkSharedTag("Sci-Fi", isCustom = false, removable = true),
                BulkSharedTag("SharedCustom", isCustom = true, removable = true),
            ),
            state.sharedTags,
        )
        assertEquals(
            listOf(
                BulkSharedTag("Action", isCustom = false, removable = true),
                BulkSharedTag("Sci-Fi", isCustom = false, removable = true),
                BulkSharedTag("SourceOnly", isCustom = false, removable = true),
            ),
            state.sourceSharedTags,
        )

        val partialCustom =
            computeBulkEditState(
                mangas = listOf(m1, m2, m3),
                resolveSeriesType = { if (it.id == 2L) Manga.TYPE_MANHWA else Manga.TYPE_MANGA },
                customGenresForManga = { if (it.id == 2L) null else customByManga[it.id] },
            )
        assertNull(partialCustom.commonSeriesType)
        assertEquals(
            listOf(false, false, false),
            partialCustom.sharedTags.map { it.isCustom },
        )

        val disjoint =
            computeBulkEditState(
                mangas =
                    listOf(
                        manga(10L, SManga.ONGOING, "Action, Comedy", null),
                        manga(11L, SManga.COMPLETED, "Horror, Drama", null),
                    ),
                resolveSeriesType = { Manga.TYPE_MANGA },
                customGenresForManga = { null },
            )
        assertNull(disjoint.commonStatus)
        assertTrue(disjoint.sharedTags.isEmpty())
        assertTrue(disjoint.sourceSharedTags.isEmpty())
    }

    private fun manga(
        id: Long,
        status: Int,
        genre: String?,
        originalGenre: String?,
    ): Manga =
        object : MangaImpl() {
            override val originalGenre: String?
                get() = originalGenre ?: super.originalGenre
        }.apply {
            this.id = id
            this.favorite = false
            this.title = "Series $id"
            this.status = status
            this.genre = genre
        }
}
