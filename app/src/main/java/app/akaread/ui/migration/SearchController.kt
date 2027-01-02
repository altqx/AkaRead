package app.akaread.ui.migration

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import androidx.core.os.bundleOf
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.source.SourceManager
import app.akaread.ui.main.BottomNavBarInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.migration.manga.process.MigrationListController
import app.akaread.ui.source.globalsearch.GlobalSearchCardAdapter
import app.akaread.ui.source.globalsearch.GlobalSearchController
import app.akaread.ui.source.globalsearch.GlobalSearchPresenter
import app.akaread.util.view.activityBinding
import app.akaread.util.view.setOnQueryTextChangeListener

class SearchController(
    private var manga: Manga? = null,
    private var sources: List<CatalogueSource>? = null,
) : GlobalSearchController(
        manga?.originalTitle,
        bundle =
            bundleOf(
                OLD_MANGA to manga?.id,
                SOURCES to sources?.map { it.id }?.toLongArray(),
            ),
    ),
    BottomNavBarInterface {
    /**
     * Called when controller is initialized.
     */
    init {
        setHasOptionsMenu(true)
    }

    constructor(mangaId: Long, sources: LongArray) :
        this(
            AppGraph.get().databaseHelper.getManga(mangaId).executeAsBlocking(),
            sources.map { AppGraph.get().sourceManager.getOrStub(it) }.filterIsInstance<CatalogueSource>(),
        )

    @Suppress("unused")
    constructor(bundle: Bundle) : this(
        bundle.getLong(OLD_MANGA),
        bundle.getLongArray(SOURCES) ?: LongArray(0),
    )

    override val presenter: GlobalSearchPresenter =
        manga?.let { SearchPresenter(initialQuery, it, sources = sources) }
            ?: GlobalSearchPresenter(initialQuery, sourcesToUse = sources)

    // picking a migration target isnt a browse search, keep it out of the history
    override val supportsSearchHistory: Boolean = false

    override fun onMangaClick(manga: Manga) {
        if (targetController is MigrationListController) {
            val migrationListController = targetController as? MigrationListController
            val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
            val source = sourceManager.get(manga.source) ?: return
            migrationListController?.useMangaForMigration(manga, source)
            router.popCurrentController()
            return
        }
    }

    override fun onMangaLongClick(
        position: Int,
        adapter: GlobalSearchCardAdapter,
    ) {
        // Call parent's default click listener
        val manga = adapter.getItem(position)?.manga ?: return
        super.onMangaClick(manga)
    }

    /**
     * Adds items to the options menu.
     *
     * @param menu menu containing options.
     * @param inflater used to load the menu xml.
     */
    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        // Inflate menu.
        inflater.inflate(R.menu.catalogue_new_list, menu)

        // The Compose-hosted GlobalSearchController expands the search bar from its own
        // menu setup, which this override replaces; mirror that here.
        val searchToolbar = activityBinding?.searchToolbar
        val hint = presenter.query.ifBlank { manga?.title.orEmpty() }
        if (presenter.query.isNotBlank() || !presenter.hasFilters) {
            searchToolbar?.searchItem?.expandActionView()
        }
        searchToolbar?.searchView?.queryHint = hint
        searchToolbar?.searchView?.setQuery(presenter.query, false)
        mainShellState?.searchHint = hint
        mainShellState?.searchTitleText = hint

        setOnQueryTextChangeListener(activityBinding?.searchToolbar?.searchView, onlyOnSubmit = true, hideKbOnSubmit = true) {
            presenter.search(it ?: "")
            setTitle() // Update toolbar title
            true
        }
    }

    override fun canChangeTabs(block: () -> Unit): Boolean {
        val migrationListController =
            router.getControllerWithTag(MigrationListController.TAG)
                as? BottomNavBarInterface
        if (migrationListController != null) return migrationListController.canChangeTabs(block)
        return true
    }

    companion object {
        const val OLD_MANGA = "old_manga"
        const val SOURCES = "sources"
    }
}
