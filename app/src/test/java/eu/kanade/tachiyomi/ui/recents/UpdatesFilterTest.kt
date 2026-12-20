package eu.kanade.tachiyomi.ui.recents

import eu.kanade.tachiyomi.data.preference.ChapterSwipeAction
import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesFilterTest {
    @Test
    fun `default filter matches all chapters and reports inactive`() {
        val filter = UpdatesFilterState.DEFAULT
        assertFalse(filter.isActive)
        assertTrue(matchesUpdatesFilter(filter, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
        assertTrue(matchesUpdatesFilter(filter, isDownloaded = true, read = true, lastPageRead = 12, bookmarked = true))
    }

    @Test
    fun `individual tri-state filters include and exclude accurately`() {
        val dlInclude = UpdatesFilterState(downloaded = TriStateFilterState.INCLUDE)
        val dlExclude = UpdatesFilterState(downloaded = TriStateFilterState.EXCLUDE)
        assertTrue(dlInclude.isActive)
        assertTrue(matchesUpdatesFilter(dlInclude, isDownloaded = true, read = false, lastPageRead = 0, bookmarked = false))
        assertFalse(matchesUpdatesFilter(dlInclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
        assertFalse(matchesUpdatesFilter(dlExclude, isDownloaded = true, read = false, lastPageRead = 0, bookmarked = false))
        assertTrue(matchesUpdatesFilter(dlExclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))

        val unreadInclude = UpdatesFilterState(unread = TriStateFilterState.INCLUDE)
        val unreadExclude = UpdatesFilterState(unread = TriStateFilterState.EXCLUDE)
        assertTrue(matchesUpdatesFilter(unreadInclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
        assertFalse(matchesUpdatesFilter(unreadInclude, isDownloaded = false, read = true, lastPageRead = 0, bookmarked = false))
        assertTrue(matchesUpdatesFilter(unreadExclude, isDownloaded = false, read = true, lastPageRead = 0, bookmarked = false))
        assertFalse(matchesUpdatesFilter(unreadExclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))

        val startedInclude = UpdatesFilterState(started = TriStateFilterState.INCLUDE)
        val startedExclude = UpdatesFilterState(started = TriStateFilterState.EXCLUDE)
        assertTrue(matchesUpdatesFilter(startedInclude, isDownloaded = false, read = false, lastPageRead = 3, bookmarked = false))
        assertFalse(matchesUpdatesFilter(startedInclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
        assertFalse(matchesUpdatesFilter(startedInclude, isDownloaded = false, read = true, lastPageRead = 3, bookmarked = false))
        assertFalse(matchesUpdatesFilter(startedExclude, isDownloaded = false, read = false, lastPageRead = 3, bookmarked = false))
        assertTrue(matchesUpdatesFilter(startedExclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
        assertTrue(matchesUpdatesFilter(startedExclude, isDownloaded = false, read = true, lastPageRead = 3, bookmarked = false))

        val bookmarkInclude = UpdatesFilterState(bookmarked = TriStateFilterState.INCLUDE)
        val bookmarkExclude = UpdatesFilterState(bookmarked = TriStateFilterState.EXCLUDE)
        assertTrue(matchesUpdatesFilter(bookmarkInclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = true))
        assertFalse(matchesUpdatesFilter(bookmarkInclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
        assertFalse(matchesUpdatesFilter(bookmarkExclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = true))
        assertTrue(matchesUpdatesFilter(bookmarkExclude, isDownloaded = false, read = false, lastPageRead = 0, bookmarked = false))
    }

    @Test
    fun `combined tri-state filters intersect and handle conflicts`() {
        val unstartedUnreadDownloads =
            UpdatesFilterState(
                downloaded = TriStateFilterState.INCLUDE,
                unread = TriStateFilterState.INCLUDE,
                started = TriStateFilterState.EXCLUDE,
                bookmarked = TriStateFilterState.EXCLUDE,
            )
        assertTrue(unstartedUnreadDownloads.isActive)
        assertTrue(
            matchesUpdatesFilter(
                unstartedUnreadDownloads,
                isDownloaded = true,
                read = false,
                lastPageRead = 0,
                bookmarked = false,
            ),
        )
        assertFalse(
            matchesUpdatesFilter(
                unstartedUnreadDownloads,
                isDownloaded = true,
                read = false,
                lastPageRead = 5,
                bookmarked = false,
            ),
        )
        assertFalse(
            matchesUpdatesFilter(
                unstartedUnreadDownloads,
                isDownloaded = false,
                read = false,
                lastPageRead = 0,
                bookmarked = false,
            ),
        )
        assertFalse(
            matchesUpdatesFilter(
                unstartedUnreadDownloads,
                isDownloaded = true,
                read = false,
                lastPageRead = 0,
                bookmarked = true,
            ),
        )

        val readAndStarted =
            UpdatesFilterState(
                unread = TriStateFilterState.EXCLUDE,
                started = TriStateFilterState.INCLUDE,
            )
        assertFalse(matchesUpdatesFilter(readAndStarted, isDownloaded = true, read = true, lastPageRead = 10, bookmarked = true))
        assertFalse(matchesUpdatesFilter(readAndStarted, isDownloaded = true, read = false, lastPageRead = 10, bookmarked = true))
    }

    @Test
    fun `tri-state cycles cleanly and falls back on unknown raw values`() {
        assertEquals(TriStateFilterState.INCLUDE, TriStateFilterState.IGNORE.next())
        assertEquals(TriStateFilterState.EXCLUDE, TriStateFilterState.INCLUDE.next())
        assertEquals(TriStateFilterState.IGNORE, TriStateFilterState.EXCLUDE.next())
        assertEquals(TriStateFilterState.IGNORE, TriStateFilterState.fromRawValue(0))
        assertEquals(TriStateFilterState.INCLUDE, TriStateFilterState.fromRawValue(1))
        assertEquals(TriStateFilterState.EXCLUDE, TriStateFilterState.fromRawValue(2))
        assertEquals(TriStateFilterState.IGNORE, TriStateFilterState.fromRawValue(99))
    }

    @Test
    fun `chapter swipe actions preserve defaults and roundtrip names safely`() {
        assertEquals(ChapterSwipeAction.ToggleBookmark, ChapterSwipeAction.DEFAULT_TO_END)
        assertEquals(ChapterSwipeAction.ToggleRead, ChapterSwipeAction.DEFAULT_TO_START)
        assertEquals(
            listOf(
                ChapterSwipeAction.Disabled,
                ChapterSwipeAction.ToggleBookmark,
                ChapterSwipeAction.ToggleRead,
                ChapterSwipeAction.Download,
            ),
            ChapterSwipeAction.entries,
        )

        ChapterSwipeAction.entries.forEach { action ->
            assertEquals(action, ChapterSwipeAction.fromPreferenceValue(action.name))
            assertEquals(action, ChapterSwipeAction.fromPreferenceValue(action.name.lowercase()))
        }

        assertEquals(ChapterSwipeAction.Disabled, ChapterSwipeAction.fromPreferenceValue(null))
        assertEquals(ChapterSwipeAction.Disabled, ChapterSwipeAction.fromPreferenceValue("unknown"))
        assertEquals(
            ChapterSwipeAction.ToggleRead,
            ChapterSwipeAction.fromPreferenceValue("invalid", default = ChapterSwipeAction.ToggleRead),
        )
    }
}
