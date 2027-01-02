package app.akaread.ui.source.globalsearch

import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.ui.source.searchhistory.FilterApplyResult

/**
 * Item that contains search result information.
 *
 * @param source the source for the search results.
 * @param results the search results.
 * @param highlighted whether this search item should be highlighted/marked in the catalogue search view.
 * @param filterResult how much of the picked entry's filter set this source could take, or null
 * when the search carries no filters at all (and while results are still loading).
 */
class GlobalSearchItem(
    val source: CatalogueSource,
    val results: List<GlobalSearchMangaItem>?,
    val highlighted: Boolean = false,
    val filterResult: FilterApplyResult? = null,
    val error: Throwable? = null,
) {
    val isComplete: Boolean
        get() = results != null || error != null

    /**
     * True when the source was never searched because the picked entry was filters-only and none
     * of them matched here
     */
    var filtersOnlySkipped: Boolean = false

    override fun equals(other: Any?): Boolean {
        if (other is GlobalSearchItem) {
            return source.id == other.source.id
        }
        return false
    }

    override fun hashCode(): Int = source.id.toInt()
}
