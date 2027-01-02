package app.akaread.ui.recents

class RecentMangaHeaderItem(
    val recentsType: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is RecentMangaHeaderItem) {
            return recentsType == other.recentsType
        }
        return false
    }

    override fun hashCode(): Int = recentsType.hashCode()

    companion object {
        const val CONTINUE_READING = 0
        const val NEW_CHAPTERS = 1
        const val NEWLY_ADDED = 2
    }
}
