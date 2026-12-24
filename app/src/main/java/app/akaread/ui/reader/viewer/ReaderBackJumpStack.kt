package app.akaread.ui.reader.viewer

data class ReaderJumpPoint(
    val chapterId: Long,
    val pageIndex: Int,
)

class ReaderBackJumpStack(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive, got $maxEntries" }
    }

    private val entries = ArrayDeque<ReaderJumpPoint>()

    val size: Int
        get() = entries.size

    val isEmpty: Boolean
        get() = entries.isEmpty()

    val isNotEmpty: Boolean
        get() = entries.isNotEmpty()

    fun recordJump(
        from: ReaderJumpPoint,
        to: ReaderJumpPoint,
    ): Boolean {
        if (from.pageIndex < 0 || to.pageIndex < 0) return false
        if (from == to) return false
        if (entries.lastOrNull() == from) return false
        while (entries.size >= maxEntries) {
            entries.removeFirst()
        }
        entries.addLast(from)
        return true
    }

    fun pop(): ReaderJumpPoint? = entries.removeLastOrNull()

    fun peek(): ReaderJumpPoint? = entries.lastOrNull()

    fun clear() {
        entries.clear()
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 20
    }
}
