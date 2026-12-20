package app.akaread.ui.migration

import app.akaread.data.database.models.Manga
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.ui.source.globalsearch.GlobalSearchItem
import app.akaread.ui.source.globalsearch.GlobalSearchMangaItem
import app.akaread.ui.source.globalsearch.GlobalSearchPresenter
import app.akaread.ui.source.searchhistory.FilterApplyResult

class SearchPresenter(
    initialQuery: String? = "",
    private val manga: Manga,
    sources: List<CatalogueSource>? = null,
) : GlobalSearchPresenter(initialQuery, sourcesToUse = sources) {
    override fun getEnabledSources(): List<CatalogueSource> {
        // Put the source of the selected manga at the top
        return super
            .getEnabledSources()
            .sortedByDescending { it.id == manga.source }
    }

    override fun createCatalogueSearchItem(
        source: CatalogueSource,
        results: List<GlobalSearchMangaItem>?,
        filterResult: FilterApplyResult?,
        error: Throwable?,
    ): GlobalSearchItem {
        // Set the catalogue search item as highlighted if the source matches that of the selected manga
        return GlobalSearchItem(source, results, source.id == manga.source, filterResult, error)
    }
}
