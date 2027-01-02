package app.akaread.ui.source.browse

import app.akaread.data.database.models.Manga

class BrowseSourceItem(
    val manga: Manga,
    val isDuplicateInLibrary: Boolean = false,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is BrowseSourceItem) {
            return manga.id!! == other.manga.id!!
        }
        return false
    }

    override fun hashCode(): Int = manga.id!!.hashCode()
}
