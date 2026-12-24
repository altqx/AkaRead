package app.akaread.ui.eink

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PaginatedLibraryState(
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val totalItems: Int = 0,
    val columns: Int = 1,
    val rowsPerPage: Int = 1,
    val pageSize: Int = 1,
    val startIndex: Int = 0,
    val endIndexExclusive: Int = 0,
) {
    val hasPrevious: Boolean
        get() = currentPage > 0

    val hasNext: Boolean
        get() = currentPage < totalPages - 1

    val sliceRange: IntRange
        get() = if (endIndexExclusive <= startIndex) IntRange.EMPTY else startIndex until endIndexExclusive
}

class PaginatedLibraryController(
    totalItems: Int = 0,
    columns: Int = 3,
    rowsPerPage: Int = 4,
) {
    private val _state = MutableStateFlow(computeState(totalItems, columns, rowsPerPage, requestedPage = 0))
    val state: StateFlow<PaginatedLibraryState> = _state.asStateFlow()

    val current: PaginatedLibraryState
        get() = _state.value

    fun configure(
        totalItems: Int,
        columns: Int,
        rowsPerPage: Int,
    ): PaginatedLibraryState {
        val updated = computeState(totalItems, columns, rowsPerPage, requestedPage = _state.value.currentPage)
        _state.value = updated
        return updated
    }

    fun nextPage(): PaginatedLibraryState = jumpToPage(_state.value.currentPage + 1)

    fun previousPage(): PaginatedLibraryState = jumpToPage(_state.value.currentPage - 1)

    fun jumpToPage(page: Int): PaginatedLibraryState {
        val cur = _state.value
        val updated = computeState(cur.totalItems, cur.columns, cur.rowsPerPage, requestedPage = page)
        _state.value = updated
        return updated
    }

    fun jumpToLetter(
        letter: Char,
        sortedTitles: List<String>,
    ): PaginatedLibraryState {
        if (sortedTitles.isEmpty()) return _state.value
        val cur = _state.value
        val effectiveTotal = sortedTitles.size
        val targetIndex = findIndexForLetter(letter, sortedTitles)
        if (targetIndex < 0) return _state.value
        val targetPage = targetIndex / cur.pageSize
        val updated = computeState(effectiveTotal, cur.columns, cur.rowsPerPage, requestedPage = targetPage)
        _state.value = updated
        return updated
    }

    fun <T> slice(items: List<T>): List<T> {
        val cur = _state.value
        if (items.isEmpty() || cur.startIndex >= items.size) return emptyList()
        val end = cur.endIndexExclusive.coerceAtMost(items.size)
        if (end <= cur.startIndex) return emptyList()
        return items.subList(cur.startIndex, end)
    }

    companion object {
        fun findIndexForLetter(
            letter: Char,
            sortedTitles: List<String>,
        ): Int {
            val normalized = letter.uppercaseChar()
            if (normalized == '#') {
                return sortedTitles.indexOfFirst { title ->
                    val first = title.trimStart().firstOrNull()
                    first != null && !first.isLetter()
                }
            }
            if (!normalized.isLetter()) return -1
            return sortedTitles.indexOfFirst { title ->
                val first = title.trimStart().firstOrNull()
                first != null && first.uppercaseChar() == normalized
            }
        }

        fun computeState(
            totalItems: Int,
            columns: Int,
            rowsPerPage: Int,
            requestedPage: Int,
        ): PaginatedLibraryState {
            val safeTotal = totalItems.coerceAtLeast(0)
            val safeColumns = columns.coerceAtLeast(1)
            val safeRows = rowsPerPage.coerceAtLeast(1)
            val pageSize = safeColumns * safeRows
            val totalPages = if (safeTotal == 0) 1 else (safeTotal + pageSize - 1) / pageSize
            val clampedPage = requestedPage.coerceIn(0, totalPages - 1)
            val start = if (safeTotal == 0) 0 else clampedPage * pageSize
            val end = if (safeTotal == 0) 0 else (start + pageSize).coerceAtMost(safeTotal)
            return PaginatedLibraryState(
                currentPage = clampedPage,
                totalPages = totalPages,
                totalItems = safeTotal,
                columns = safeColumns,
                rowsPerPage = safeRows,
                pageSize = pageSize,
                startIndex = start,
                endIndexExclusive = end,
            )
        }
    }
}
