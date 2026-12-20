package eu.kanade.tachiyomi.ui.base

data class SelectionState<T>(
    val selectedIds: Set<T> = emptySet(),
    val anchorStart: Int = -1,
    val anchorEnd: Int = -1,
) {
    val isEmpty: Boolean get() = selectedIds.isEmpty()
    val isNotEmpty: Boolean get() = selectedIds.isNotEmpty()
    val size: Int get() = selectedIds.size
}

enum class BulkDownloadOption(
    val count: Int?,
) {
    NEXT_1(1),
    NEXT_5(5),
    NEXT_10(10),
    NEXT_25(25),
    UNREAD(null),
    BOOKMARKED(null),
}

object SelectionRangeHelper {
    fun <T> toggle(
        current: SelectionState<T>,
        orderedIds: List<T>,
        targetId: T,
        fromLongPress: Boolean = false,
    ): SelectionState<T> {
        val index = orderedIds.indexOf(targetId)
        if (index < 0) return current

        val wasSelected = targetId in current.selectedIds
        val shouldSelect = if (fromLongPress) true else !wasSelected
        if (wasSelected == shouldSelect) return current

        val visibleHasSelection = orderedIds.any { it in current.selectedIds }
        val next = current.selectedIds.toMutableSet()
        if (shouldSelect) next.add(targetId) else next.remove(targetId)

        var start = current.anchorStart
        var end = current.anchorEnd

        if (shouldSelect && fromLongPress) {
            if (!visibleHasSelection || start < 0 || end < 0) {
                start = index
                end = index
            } else {
                val range =
                    when {
                        index < start -> {
                            val fill = (index + 1) until start
                            start = index
                            fill
                        }
                        index > end -> {
                            val fill = (end + 1) until index
                            end = index
                            fill
                        }
                        else -> IntRange.EMPTY
                    }
                for (i in range) {
                    next.add(orderedIds[i])
                }
            }
        } else if (shouldSelect) {
            if (start < 0 || index < start) start = index
            if (end < 0 || index > end) end = index
        } else {
            if (next.none { it in orderedIds }) {
                start = -1
                end = -1
            } else {
                if (index == start) {
                    start = orderedIds.indexOfFirst { it in next }
                }
                if (index == end) {
                    end = orderedIds.indexOfLast { it in next }
                }
            }
        }

        return SelectionState(
            selectedIds = next,
            anchorStart = start,
            anchorEnd = end,
        )
    }

    fun <T> selectAll(orderedIds: List<T>): SelectionState<T> =
        SelectionState(
            selectedIds = orderedIds.toSet(),
            anchorStart = -1,
            anchorEnd = -1,
        )

    fun <T> addAll(
        current: SelectionState<T>,
        orderedIds: List<T>,
    ): SelectionState<T> =
        SelectionState(
            selectedIds = current.selectedIds + orderedIds,
            anchorStart = -1,
            anchorEnd = -1,
        )

    fun <T> invert(
        current: SelectionState<T>,
        orderedIds: List<T>,
    ): SelectionState<T> {
        val visibleSet = orderedIds.toSet()
        val preserved = current.selectedIds - visibleSet
        val invertedVisible = orderedIds.filterNot { it in current.selectedIds }
        return SelectionState(
            selectedIds = preserved + invertedVisible,
            anchorStart = -1,
            anchorEnd = -1,
        )
    }

    fun <T> clear(): SelectionState<T> = SelectionState()

    fun <C> sliceForBulkDownload(
        chapters: List<C>,
        option: BulkDownloadOption,
        isRead: (C) -> Boolean,
        isBookmarked: (C) -> Boolean,
        isDownloadedOrQueued: (C) -> Boolean,
    ): List<C> {
        val eligible = chapters.filterNot(isDownloadedOrQueued)
        return when (option) {
            BulkDownloadOption.NEXT_1,
            BulkDownloadOption.NEXT_5,
            BulkDownloadOption.NEXT_10,
            BulkDownloadOption.NEXT_25,
            -> {
                val limit = option.count ?: return emptyList()
                eligible.filterNot(isRead).take(limit)
            }
            BulkDownloadOption.UNREAD -> eligible.filterNot(isRead)
            BulkDownloadOption.BOOKMARKED -> eligible.filter(isBookmarked)
        }
    }
}
