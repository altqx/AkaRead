package eu.kanade.tachiyomi.util.chapter

import eu.kanade.tachiyomi.data.database.models.ChapterImpl
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.database.models.MangaImpl
import eu.kanade.tachiyomi.data.metadata.ComicInfoPublishingStatus
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.ui.library.search.FieldQueryNode
import eu.kanade.tachiyomi.ui.library.search.MangaField
import eu.kanade.tachiyomi.ui.library.search.QueryNode
import eu.kanade.tachiyomi.ui.library.search.matchesStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterAlphabetSortAndFlagsTest {
    private fun chapter(name: String) =
        ChapterImpl().apply {
            url = "/ch/$name"
            this.name = name
        }

    private fun mangaWithOrder(
        sorting: Int,
        descending: Boolean,
    ) = MangaImpl().apply {
        url = "/manga/1"
        title = "Test"
        setChapterOrder(sorting, if (descending) Manga.CHAPTER_SORT_DESC else Manga.CHAPTER_SORT_ASC)
    }

    @Test
    fun `alphabetical chapter sort uses case-insensitive natural order asc and desc`() {
        val chapters =
            listOf(
                chapter("chapter 10"),
                chapter("Chapter 2"),
                chapter("Bonus"),
                chapter("chapter 1"),
                chapter("alpha"),
            )

        val ascManga = mangaWithOrder(Manga.CHAPTER_SORTING_ALPHABET, descending = false)
        val asc =
            chapters
                .sortedWith(ChapterSort.sortComparator<ChapterImpl>(ascManga.sorting, ascManga.sortDescending))
                .map { it.name }
        assertEquals(
            listOf("alpha", "Bonus", "chapter 1", "Chapter 2", "chapter 10"),
            asc,
        )

        val descManga = mangaWithOrder(Manga.CHAPTER_SORTING_ALPHABET, descending = true)
        val desc =
            chapters
                .sortedWith(ChapterSort.sortComparator<ChapterImpl>(descManga.sorting, descManga.sortDescending))
                .map { it.name }
        assertEquals(
            listOf("chapter 10", "Chapter 2", "chapter 1", "Bonus", "alpha"),
            desc,
        )
    }

    @Test
    fun `chapter sorting mask contains all distinct modes and is disjoint from other masks`() {
        val sortingValues =
            listOf(
                Manga.CHAPTER_SORTING_SOURCE,
                Manga.CHAPTER_SORTING_NUMBER,
                Manga.CHAPTER_SORTING_UPLOAD_DATE,
                Manga.CHAPTER_SORTING_ALPHABET,
            )
        assertEquals(sortingValues.size, sortingValues.toSet().size)
        sortingValues.forEach { mode ->
            assertEquals(mode, mode and Manga.CHAPTER_SORTING_MASK)
        }

        val otherMasks =
            listOf(
                Manga.CHAPTER_SORT_MASK,
                Manga.CHAPTER_SORT_LOCAL_MASK,
                Manga.CHAPTER_FILTER_LOCAL_MASK,
                Manga.CHAPTER_READ_MASK,
                Manga.CHAPTER_DOWNLOADED_MASK,
                Manga.CHAPTER_BOOKMARKED_MASK,
                Manga.CHAPTER_DISPLAY_MASK,
                Manga.CHAPTER_THUMBNAIL_MASK,
            )
        otherMasks.forEach { mask ->
            assertEquals(0, Manga.CHAPTER_SORTING_MASK and mask)
        }
    }

    @Test
    fun `bulk chapter flag merges update only targeted bits and preserve thumbnails and unrelated flags`() {
        val existing =
            Manga.CHAPTER_SHOW_UNREAD or
                Manga.CHAPTER_SHOW_DOWNLOADED or
                Manga.CHAPTER_SHOW_BOOKMARKED or
                Manga.CHAPTER_FILTER_LOCAL or
                Manga.CHAPTER_DISPLAY_NUMBER or
                Manga.CHAPTER_THUMBNAIL_SHOW or
                Manga.CHAPTER_SORTING_NUMBER or
                Manga.CHAPTER_SORT_ASC or
                Manga.CHAPTER_SORT_LOCAL

        val afterSortMerge =
            MangaImpl().apply {
                chapter_flags = Manga.mergeChapterSortFlags(existing, Manga.CHAPTER_SORTING_ALPHABET, descending = true)
            }
        assertEquals(Manga.CHAPTER_SORTING_ALPHABET, afterSortMerge.sorting)
        assertTrue(afterSortMerge.sortDescending)
        assertFalse(afterSortMerge.usesLocalSort)
        assertTrue(afterSortMerge.usesLocalFilter)
        assertEquals(Manga.CHAPTER_SHOW_UNREAD, afterSortMerge.readFilter)
        assertEquals(Manga.CHAPTER_SHOW_DOWNLOADED, afterSortMerge.downloadedFilter)
        assertEquals(Manga.CHAPTER_SHOW_BOOKMARKED, afterSortMerge.bookmarkedFilter)
        assertEquals(Manga.CHAPTER_DISPLAY_NUMBER, afterSortMerge.displayMode)
        assertTrue(afterSortMerge.showChapterThumbnails)

        val afterFilterMerge =
            MangaImpl().apply {
                chapter_flags =
                    Manga.mergeChapterFilterFlags(
                        existingFlags = existing,
                        readFilter = Manga.CHAPTER_SHOW_READ,
                        downloadedFilter = Manga.SHOW_ALL,
                        bookmarkedFilter = Manga.CHAPTER_SHOW_NOT_BOOKMARKED,
                        hideTitles = false,
                    )
            }
        assertEquals(Manga.CHAPTER_SHOW_READ, afterFilterMerge.readFilter)
        assertEquals(Manga.SHOW_ALL, afterFilterMerge.downloadedFilter)
        assertEquals(Manga.CHAPTER_SHOW_NOT_BOOKMARKED, afterFilterMerge.bookmarkedFilter)
        assertEquals(Manga.CHAPTER_DISPLAY_NAME, afterFilterMerge.displayMode)
        assertFalse(afterFilterMerge.usesLocalFilter)
        assertTrue(afterFilterMerge.usesLocalSort)
        assertEquals(Manga.CHAPTER_SORTING_NUMBER, afterFilterMerge.sorting)
        assertFalse(afterFilterMerge.sortDescending)
        assertTrue(afterFilterMerge.showChapterThumbnails)
    }

    @Test
    fun `dropped and upcoming statuses map cleanly across SManga, ComicInfo, and library search`() {
        assertEquals(7, SManga.DROPPED)
        assertEquals(8, SManga.UPCOMING)

        assertEquals("Dropped", ComicInfoPublishingStatus.toComicInfoValue(SManga.DROPPED))
        assertEquals("Upcoming", ComicInfoPublishingStatus.toComicInfoValue(SManga.UPCOMING))
        assertEquals(SManga.DROPPED, ComicInfoPublishingStatus.toSMangaValue("dropped"))
        assertEquals(SManga.UPCOMING, ComicInfoPublishingStatus.toSMangaValue(" Upcoming "))

        assertEquals(FieldQueryNode(MangaField.STATUS, "dropped", false), QueryNode.from("status:dropped"))
        assertEquals(FieldQueryNode(MangaField.STATUS, "upcoming", false), QueryNode.from("status:upcoming"))
        assertTrue(matchesStatus(SManga.DROPPED, "drop"))
        assertTrue(matchesStatus(SManga.UPCOMING, "upcom"))
        assertFalse(matchesStatus(SManga.DROPPED, "upcoming"))
        assertFalse(matchesStatus(SManga.UPCOMING, "dropped"))
    }
}
