package app.akaread.util.chapter

import app.akaread.data.database.models.ChapterImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterTrackSyncTest {
    private fun chapter(
        url: String,
        number: Float,
        read: Boolean,
    ) = ChapterImpl().apply {
        this.url = url
        this.name = "Ch $number"
        this.chapter_number = number
        this.read = read
    }

    @Test
    fun `unrecognized unread chapters do not block continuous progress or wipe remote track`() {
        val chapters =
            listOf(
                chapter("/extra", -1f, read = false),
                chapter("/ch1", 1f, read = true),
                chapter("/ch2", 2f, read = true),
                chapter("/ch3", 3f, read = true),
                chapter("/ch4", 4f, read = false),
            )

        val advance = resolveTwoWayTrackSync(chapters, remoteLastChapterRead = 2f)
        assertEquals(emptyList<String>(), advance.chaptersToMarkRead.map { it.url })
        assertEquals(3f, advance.remoteLastChapterRead)

        val keepRemoteWhenAhead = resolveTwoWayTrackSync(chapters, remoteLastChapterRead = 10f)
        assertEquals(listOf("/ch4"), keepRemoteWhenAhead.chaptersToMarkRead.map { it.url })
        assertNull(keepRemoteWhenAhead.remoteLastChapterRead)
    }

    @Test
    fun `empty or unrecognized chapter lists and behind local state never downgrade remote progress`() {
        val emptyResult = resolveTwoWayTrackSync(emptyList(), remoteLastChapterRead = 12f)
        assertEquals(emptyList<String>(), emptyResult.chaptersToMarkRead.map { it.url })
        assertNull(emptyResult.remoteLastChapterRead)

        val onlyUnrecognized =
            resolveTwoWayTrackSync(
                listOf(chapter("/extra-1", -1f, read = false), chapter("/extra-2", -1f, read = true)),
                remoteLastChapterRead = 5f,
            )
        assertEquals(emptyList<String>(), onlyUnrecognized.chaptersToMarkRead.map { it.url })
        assertNull(onlyUnrecognized.remoteLastChapterRead)

        val remoteAtOneUnreadLocal =
            resolveTwoWayTrackSync(
                listOf(chapter("/ch1", 1f, read = false), chapter("/ch2", 2f, read = false)),
                remoteLastChapterRead = 1f,
            )
        assertEquals(emptyList<String>(), remoteAtOneUnreadLocal.chaptersToMarkRead.map { it.url })
        assertNull(remoteAtOneUnreadLocal.remoteLastChapterRead)
    }

    @Test
    fun `pulling remote progress fills gap and advances remote when local continues further`() {
        val chapters =
            listOf(
                chapter("/extra", -1f, read = false),
                chapter("/ch1", 1f, read = false),
                chapter("/ch2", 2f, read = false),
                chapter("/ch3", 3f, read = true),
                chapter("/ch4", 4f, read = true),
            )

        val result = resolveTwoWayTrackSync(chapters, remoteLastChapterRead = 2f)
        assertEquals(listOf("/ch1", "/ch2"), result.chaptersToMarkRead.map { it.url })
        assertEquals(4f, result.remoteLastChapterRead)
    }
}
