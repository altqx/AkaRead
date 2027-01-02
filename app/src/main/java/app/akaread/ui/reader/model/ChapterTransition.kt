package app.akaread.ui.reader.model

sealed class ChapterTransition {
    abstract val from: ReaderChapter
    abstract val to: ReaderChapter?

    class Prev(
        override val from: ReaderChapter,
        override val to: ReaderChapter?,
    ) : ChapterTransition()

    class Next(
        override val from: ReaderChapter,
        override val to: ReaderChapter?,
    ) : ChapterTransition()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ChapterTransition) return false
        if (from == other.from && to == other.to && to != null) return true
        if (from == other.to && to == other.from && to != null) return true
        if (to == other.to && to == null && from == other.from && other::class == this::class) return true
        return false
    }

    override fun hashCode(): Int {
        val toChapter = to
        return if (toChapter != null) {
            val h1 = from.hashCode()
            val h2 = toChapter.hashCode()
            31 * minOf(h1, h2) + maxOf(h1, h2)
        } else {
            31 * from.hashCode() + this::class.hashCode()
        }
    }

    override fun toString(): String = "${javaClass.simpleName}(from=${from.chapter.url}, to=${to?.chapter?.url})"
}
