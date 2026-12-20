package eu.kanade.tachiyomi.util

import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.presentation.recents.RecentChapterUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsViewTab
import eu.kanade.tachiyomi.presentation.recents.shouldShowInlineAddToLibrary
import eu.kanade.tachiyomi.util.manga.matchDuplicateLibraryMangas
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateMangaMatcherTest {
    @Test
    fun matchesAllFavoriteDuplicatesIgnoringCaseTrimAndSelfIdInDeterministicOrder() {
        val target = manga(id = 10L, source = 2L, title = "  Solo Leveling  ", favorite = false)
        val candidates =
            listOf(
                manga(id = 20L, source = 5L, title = "solo leveling", favorite = true),
                manga(id = 10L, source = 2L, title = "Solo Leveling", favorite = true),
                manga(id = 15L, source = 1L, title = "SOLO LEVELING ", favorite = true),
                manga(id = 12L, source = 1L, title = " Solo Leveling", favorite = true),
                manga(id = 30L, source = 3L, title = "Solo Leveling", favorite = false),
                manga(id = 40L, source = 4L, title = "Solo Leveling: Ragnarok", favorite = true),
                manga(id = 50L, source = 2L, title = "solo leveling", favorite = true),
            )

        val matched = matchDuplicateLibraryMangas(target = target, candidates = candidates)
        assertEquals(listOf(12L, 15L, 50L, 20L), matched.map { it.id })
    }

    @Test
    fun returnsEmptyForBlankTitleOrUnsavedSelfOnlyMatch() {
        val blankTarget = manga(id = 1L, source = 1L, title = "   ", favorite = false)
        val candidates = listOf(manga(id = 2L, source = 2L, title = "", favorite = true))
        assertTrue(matchDuplicateLibraryMangas(blankTarget, candidates).isEmpty())

        val unsavedTarget = manga(id = null, source = 1L, title = "Dandadan", favorite = false)
        val savedMatch = manga(id = 7L, source = 3L, title = "dandadan", favorite = true)
        assertEquals(listOf(7L), matchDuplicateLibraryMangas(unsavedTarget, listOf(savedMatch)).map { it.id })
    }

    @Test
    fun showsInlineAddToLibraryOnlyForEligibleNonFavoriteRecentRows() {
        val nonFavorite =
            RecentChapterUiState(
                id = 101L,
                mangaId = 10L,
                coverModel = null,
                titleText = "Series",
                isFavorite = false,
            )
        val favorite = nonFavorite.copy(isFavorite = true)
        val placeholder = nonFavorite.copy(isPlaceholder = true)
        val withoutMangaId = nonFavorite.copy(mangaId = null)

        assertTrue(shouldShowInlineAddToLibrary(nonFavorite, RecentsViewTab.History, selectionMode = false))
        assertTrue(shouldShowInlineAddToLibrary(nonFavorite, RecentsViewTab.GroupedAll, selectionMode = false))
        assertTrue(shouldShowInlineAddToLibrary(nonFavorite, RecentsViewTab.UngroupedAll, selectionMode = false))

        assertFalse(shouldShowInlineAddToLibrary(nonFavorite, RecentsViewTab.Updates, selectionMode = false))
        assertFalse(shouldShowInlineAddToLibrary(nonFavorite, RecentsViewTab.History, selectionMode = true))
        assertFalse(shouldShowInlineAddToLibrary(favorite, RecentsViewTab.History, selectionMode = false))
        assertFalse(shouldShowInlineAddToLibrary(placeholder, RecentsViewTab.History, selectionMode = false))
        assertFalse(shouldShowInlineAddToLibrary(withoutMangaId, RecentsViewTab.History, selectionMode = false))
    }

    private fun manga(
        id: Long?,
        source: Long,
        title: String,
        favorite: Boolean,
    ): Manga =
        Manga.create("/manga-$id", title, source).apply {
            this.id = id
            this.favorite = favorite
        }
}
