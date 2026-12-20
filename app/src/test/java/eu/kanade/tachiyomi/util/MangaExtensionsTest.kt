package eu.kanade.tachiyomi.util

import eu.kanade.tachiyomi.data.database.models.Chapter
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
