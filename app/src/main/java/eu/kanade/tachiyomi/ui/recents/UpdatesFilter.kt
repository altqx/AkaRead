package eu.kanade.tachiyomi.ui.recents

import eu.kanade.tachiyomi.presentation.browse.TriStateFilterState

data class UpdatesFilterState(
    val downloaded: TriStateFilterState = TriStateFilterState.IGNORE,
    val unread: TriStateFilterState = TriStateFilterState.IGNORE,
    val started: TriStateFilterState = TriStateFilterState.IGNORE,
    val bookmarked: TriStateFilterState = TriStateFilterState.IGNORE,
) {
    val isActive: Boolean
        get() =
            downloaded != TriStateFilterState.IGNORE ||
                unread != TriStateFilterState.IGNORE ||
                started != TriStateFilterState.IGNORE ||
                bookmarked != TriStateFilterState.IGNORE

    companion object {
        val DEFAULT = UpdatesFilterState()
    }
}

fun matchesTriState(
    state: TriStateFilterState,
    value: Boolean,
): Boolean =
    when (state) {
        TriStateFilterState.IGNORE -> true
        TriStateFilterState.INCLUDE -> value
        TriStateFilterState.EXCLUDE -> !value
    }

fun matchesUpdatesFilter(
    filter: UpdatesFilterState,
    isDownloaded: Boolean,
    read: Boolean,
    lastPageRead: Int,
    bookmarked: Boolean,
): Boolean =
    matchesTriState(filter.downloaded, isDownloaded) &&
        matchesTriState(filter.unread, !read) &&
        matchesTriState(filter.started, lastPageRead > 0 && !read) &&
        matchesTriState(filter.bookmarked, bookmarked)
