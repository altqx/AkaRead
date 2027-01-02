package app.akaread.ui.source.browse

import eu.kanade.tachiyomi.source.CatalogueSource

class LatestUpdatesPager(
    val source: CatalogueSource,
) : Pager() {
    override suspend fun requestNextPage() {
        val mangasPage = source.getLatestUpdates(currentPage)
        onPageReceived(mangasPage)
    }
}
