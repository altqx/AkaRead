package app.akaread.data.database.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaImplTest {
    private fun manga(
        id: Long? = null,
        url: String? = null,
        source: Long = 1L,
    ) = MangaImpl().apply {
        this.id = id
        this.source = source
        if (url != null) this.url = url
    }

    @Test
    fun `placeholders without url compare by id without throwing`() {
        assertTrue(manga(id = 5) == manga(id = 5))
        assertFalse(manga(id = 5) == manga(id = 6))
        assertFalse(manga() == manga())
    }

    @Test
    fun `placeholder is never equal to a real entry`() {
        val placeholder = manga(id = 5)
        val real = manga(id = 5, url = "/series/1")
        assertFalse(placeholder == real)
        assertFalse(real == placeholder)
        assertFalse(listOf(real).contains(placeholder))
    }

    @Test
    fun `real entries compare by url and source`() {
        assertTrue(manga(id = 1, url = "/a") == manga(id = 2, url = "/a"))
        assertFalse(manga(url = "/a", source = 1) == manga(url = "/a", source = 2))
        assertEquals(manga(url = "/a").hashCode(), manga(id = 9, url = "/a").hashCode())
    }

    @Test
    fun `chapter thumbnail flag toggles local override without clobbering other chapter flags`() {
        val otherMasks =
            Manga.CHAPTER_SORT_MASK or
                Manga.CHAPTER_SORT_LOCAL_MASK or
                Manga.CHAPTER_FILTER_LOCAL_MASK or
                Manga.CHAPTER_READ_MASK or
                Manga.CHAPTER_DOWNLOADED_MASK or
                Manga.CHAPTER_BOOKMARKED_MASK or
                Manga.CHAPTER_ACCESS_MASK or
                Manga.CHAPTER_SORTING_MASK or
                Manga.CHAPTER_DISPLAY_MASK
        assertEquals(0, Manga.CHAPTER_THUMBNAIL_MASK and otherMasks)
        assertEquals(0, Manga.CHAPTER_THUMBNAIL_LOCAL_MASK and otherMasks)
        assertEquals(0, Manga.CHAPTER_THUMBNAIL_MASK and Manga.CHAPTER_THUMBNAIL_LOCAL_MASK)

        val entry = manga(url = "/series/1")
        assertFalse(entry.showChapterThumbnails)
        assertFalse(entry.usesLocalChapterThumbnails)
        assertTrue(entry.showChapterThumbnails(defaultShow = true))
        assertFalse(entry.showChapterThumbnails(defaultShow = false))

        val combined =
            Manga.CHAPTER_SORT_ASC or
                Manga.CHAPTER_SORT_LOCAL or
                Manga.CHAPTER_FILTER_LOCAL or
                Manga.CHAPTER_SHOW_UNREAD or
                Manga.CHAPTER_SHOW_DOWNLOADED or
                Manga.CHAPTER_SHOW_BOOKMARKED or
                Manga.CHAPTER_SORTING_UPLOAD_DATE or
                Manga.CHAPTER_DISPLAY_NUMBER
        entry.chapter_flags = combined

        entry.setShowChapterThumbnails(true)
        assertTrue(entry.showChapterThumbnails)
        assertTrue(entry.usesLocalChapterThumbnails)
        assertTrue(entry.showChapterThumbnails(defaultShow = false))
        assertEquals(combined or Manga.CHAPTER_THUMBNAIL_SHOW or Manga.CHAPTER_THUMBNAIL_LOCAL, entry.chapter_flags)
        assertEquals(Manga.CHAPTER_DISPLAY_NUMBER, entry.displayMode)
        assertEquals(Manga.CHAPTER_SORTING_UPLOAD_DATE, entry.sorting)
        assertEquals(Manga.CHAPTER_SHOW_UNREAD, entry.readFilter)
        assertEquals(Manga.CHAPTER_SHOW_DOWNLOADED, entry.downloadedFilter)
        assertEquals(Manga.CHAPTER_SHOW_BOOKMARKED, entry.bookmarkedFilter)
        assertTrue(entry.usesLocalSort)
        assertTrue(entry.usesLocalFilter)

        entry.setShowChapterThumbnails(false)
        assertFalse(entry.showChapterThumbnails)
        assertTrue(entry.usesLocalChapterThumbnails)
        assertFalse(entry.showChapterThumbnails(defaultShow = true))
        assertEquals(combined or Manga.CHAPTER_THUMBNAIL_LOCAL, entry.chapter_flags)

        entry.setShowChapterThumbnails(show = true, defaultShow = true)
        assertFalse(entry.usesLocalChapterThumbnails)
        assertTrue(entry.showChapterThumbnails(defaultShow = true))
        assertFalse(entry.showChapterThumbnails(defaultShow = false))

        entry.setShowChapterThumbnails(show = false, defaultShow = true)
        assertTrue(entry.usesLocalChapterThumbnails)
        assertFalse(entry.showChapterThumbnails(defaultShow = true))

        entry.setChapterThumbnailsToGlobal()
        assertFalse(entry.usesLocalChapterThumbnails)
        assertTrue(entry.showChapterThumbnails(defaultShow = true))

        entry.setShowChapterThumbnails(false)
        entry.setFilterToGlobal()
        assertFalse(entry.usesLocalFilter)
        assertFalse(entry.usesLocalChapterThumbnails)
        assertTrue(entry.showChapterThumbnails(defaultShow = true))

        entry.setShowChapterThumbnails(false)
        entry.chapter_flags =
            Manga.mergeChapterFilterFlags(
                existingFlags = entry.chapter_flags,
                readFilter = Manga.SHOW_ALL,
                downloadedFilter = Manga.SHOW_ALL,
                bookmarkedFilter = Manga.SHOW_ALL,
                hideTitles = false,
                showThumbnails = true,
            )
        assertTrue(entry.showChapterThumbnails)
        assertFalse(entry.usesLocalChapterThumbnails)
    }
}
