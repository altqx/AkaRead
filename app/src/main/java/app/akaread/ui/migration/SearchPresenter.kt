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
        return GlobalSearchItem(source, results, source.id == manga.source, filterResult, error)
    }
}
