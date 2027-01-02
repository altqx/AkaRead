package app.akaread.ui.source

import eu.kanade.tachiyomi.source.CatalogueSource

/**
 * Item that contains source information.
 *
 * @param source Instance of [CatalogueSource] containing source information.
 * @param header The header for this item.
 */
class SourceItem(
    val source: CatalogueSource,
    val header: LangItem? = null,
    val isPinned: Boolean? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (other is SourceItem) {
            return source.id == other.source.id &&
                header?.code == other.header?.code
        }
        return false
    }

    override fun hashCode(): Int = 31 * source.id.hashCode() + (header?.hashCode() ?: 0)
}
