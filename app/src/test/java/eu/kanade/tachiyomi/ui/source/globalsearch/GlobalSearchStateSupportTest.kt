package eu.kanade.tachiyomi.ui.source.globalsearch

import eu.kanade.tachiyomi.data.database.models.MangaImpl
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GlobalSearchStateSupportTest {
    private fun source(
        id: Long,
        name: String,
        lang: String = "en",
    ): CatalogueSource =
        object : CatalogueSource {
            override val id: Long = id
            override val name: String = name
            override val lang: String = lang
            override val supportsLatest: Boolean = false

            override fun getFilterList(): FilterList = FilterList()
        }

    private fun mangaItem(
        id: Long,
        sourceId: Long,
    ) = GlobalSearchMangaItem(
        MangaImpl().apply {
            this.id = id
            this.source = sourceId
            this.url = "/manga/$id"
            this.title = "Title $id"
        },
    )

    @Test
    fun progressAndFilteringTreatErrorsAsCompleteWithoutResults() {
        val withResults = GlobalSearchItem(source(1, "Alpha"), listOf(mangaItem(10, 1)))
        val empty = GlobalSearchItem(source(2, "Beta"), emptyList())
        val errored = GlobalSearchItem(source(3, "Gamma"), results = null, error = IOException("timeout"))
        val loading = GlobalSearchItem(source(4, "Delta"), results = null)

        val items = listOf(withResults, empty, errored, loading)
        assertTrue(withResults.isComplete)
        assertTrue(empty.isComplete)
        assertTrue(errored.isComplete)
        assertFalse(loading.isComplete)

        assertEquals(GlobalSearchProgress(progress = 3, total = 4), computeGlobalSearchProgress(items))
        assertEquals(1, computeGlobalSearchProgress(items).remaining)
        assertEquals(listOf(withResults), filterGlobalSearchItems(items, showOnlyResults = true))
        assertEquals(items, filterGlobalSearchItems(items, showOnlyResults = false))
    }

    @Test
    fun mergeReusesCompletedAndErroredItemsAndSortsResultsBeforeOthers() {
        val pinnedWithResults = source(1, "Zulu")
        val pinnedErrored = source(2, "Alpha")
        val unpinnedEmpty = source(3, "Bravo")
        val unpinnedWithResultsEarly = source(4, "Delta")
        val unpinnedWithResultsLate = source(5, "Charlie")
        val unpinnedLoading = source(6, "Echo")

        val reusedResults = GlobalSearchItem(pinnedWithResults, listOf(mangaItem(1, 1)))
        val reusedError = GlobalSearchItem(pinnedErrored, results = null, error = IOException("503"))
        val reusedEmpty = GlobalSearchItem(unpinnedEmpty, emptyList())
        val reusedEarly = GlobalSearchItem(unpinnedWithResultsEarly, listOf(mangaItem(2, 4)))
        val reusedLate = GlobalSearchItem(unpinnedWithResultsLate, listOf(mangaItem(3, 5)))
        val incompleteCached = GlobalSearchItem(unpinnedLoading, results = null)

        val cache =
            mapOf(
                1L to reusedResults,
                2L to reusedError,
                3L to reusedEmpty,
                4L to reusedEarly,
                5L to reusedLate,
                6L to incompleteCached,
            )
        val pinned = setOf("1", "2")
        val loadTimes = mapOf(1L to 300L, 4L to 100L, 5L to 200L)

        val pinnedOnly =
            mergeGlobalSearchItems(
                sources = listOf(pinnedWithResults, pinnedErrored),
                cachedBySourceId = cache,
                pinnedSourceIds = pinned,
                loadTimes = loadTimes,
                createPlaceholder = { GlobalSearchItem(it, null) },
            )
        assertEquals(listOf(1L, 2L), pinnedOnly.map { it.source.id })
        assertSame(reusedResults, pinnedOnly[0])
        assertSame(reusedError, pinnedOnly[1])
        assertEquals(GlobalSearchProgress(progress = 2, total = 2), computeGlobalSearchProgress(pinnedOnly))

        val expandedAll =
            mergeGlobalSearchItems(
                sources =
                    listOf(
                        pinnedWithResults,
                        pinnedErrored,
                        unpinnedEmpty,
                        unpinnedWithResultsEarly,
                        unpinnedWithResultsLate,
                        unpinnedLoading,
                    ),
                cachedBySourceId = cache,
                pinnedSourceIds = pinned,
                loadTimes = loadTimes,
                createPlaceholder = { GlobalSearchItem(it, null) },
            )
        assertEquals(listOf(1L, 4L, 5L, 2L, 3L, 6L), expandedAll.map { it.source.id })
        assertSame(reusedResults, expandedAll[0])
        assertSame(reusedEarly, expandedAll[1])
        assertSame(reusedLate, expandedAll[2])
        assertSame(reusedError, expandedAll[3])
        assertSame(reusedEmpty, expandedAll[4])
        assertFalse(expandedAll[5].isComplete)
        assertEquals(GlobalSearchProgress(progress = 5, total = 6), computeGlobalSearchProgress(expandedAll))
    }
}
