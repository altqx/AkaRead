package eu.kanade.tachiyomi.ui.migration

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.preference.PreferenceValues
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.base.controller.BaseCoroutineController
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.recordAppBarScrollProgress
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.migration.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.migration.compose.MigrationScreen
import eu.kanade.tachiyomi.ui.migration.compose.MigrationUiState
import eu.kanade.tachiyomi.ui.migration.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.migration.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.migration.manga.design.PreMigrationController
import eu.kanade.tachiyomi.ui.source.BrowseController
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MigrationController :
    BaseCoroutineController<ComposeViewBinding, MigrationPresenter>(),
    BaseMigrationInterface {
    private var title: String? = null
        set(value) {
            field = value
            setTitle()
        }

    override val presenter = MigrationPresenter()

    private var uiState by mutableStateOf(MigrationUiState())

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        binding.composeView.setContent {
            AppComposeTheme {
                MigrationScreen(
                    state = uiState,
                    contentPadding = rememberShellContentPadding(mainShellState),
                    onSourceClick = { item -> presenter.setSelectedSource(item.source) },
                    onSourceAllClick = { item -> onAllClick(item) },
                    onMangaClick = { item ->
                        PreMigrationController.navigateToMigration(
                            Injekt.get<PreferencesHelper>().skipPreMigration().get(),
                            router,
                            listOf(item.manga.id!!),
                        )
                    },
                    onScrollProgress = { recordAppBarScrollProgress(it) },
                )
            }
        }
    }

    override fun getTitle(): String? = title

    override fun canStillGoBack(): Boolean = !uiState.isSourceList

    override fun handleBack(): Boolean =
        if (!uiState.isSourceList) {
            presenter.deselectSource()
            true
        } else {
            super.handleBack()
        }

    private fun onAllClick(item: SourceItem) {
        launchUI {
            val manga = Injekt.get<DatabaseHelper>().getFavoriteMangas().executeAsBlocking()
            val sourceMangas =
                manga
                    .asSequence()
                    .filter { it.source == item.source.id }
                    .map { it.id!! }
                    .toList()
            withContext(Dispatchers.Main) {
                PreMigrationController.navigateToMigration(
                    Injekt.get<PreferencesHelper>().skipPreMigration().get(),
                    router,
                    sourceMangas,
                )
            }
        }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.migration_main, menu)
        menu.findItem(R.id.action_sources_settings).isVisible = false
        val id =
            when (PreferenceValues.MigrationSourceOrder.fromPreference(presenter.preferences)) {
                PreferenceValues.MigrationSourceOrder.Alphabetically -> R.id.action_sort_alpha
                PreferenceValues.MigrationSourceOrder.MostEntries -> R.id.action_sort_largest
                PreferenceValues.MigrationSourceOrder.Obsolete -> R.id.action_sort_obsolete
            }
        menu.findItem(id).isChecked = true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val sorting =
            when (item.itemId) {
                R.id.action_sort_alpha -> PreferenceValues.MigrationSourceOrder.Alphabetically
                R.id.action_sort_largest -> PreferenceValues.MigrationSourceOrder.MostEntries
                R.id.action_sort_obsolete -> PreferenceValues.MigrationSourceOrder.Obsolete
                else -> null
            }
        if (sorting != null) {
            presenter.preferences.migrationSourceOrder().set(sorting.value)
            presenter.refreshMigrations()
            item.isChecked = true
        }
        when (item.itemId) {
            R.id.action_migration_guide -> {
                activity?.openInBrowser(BrowseController.HELP_URL)
            }
        }
        return super.onOptionsItemSelected(item)
    }

    override fun setMigrationManga(
        title: String,
        manga: List<MangaItem>?,
    ) {
        this.title = title
        uiState = MigrationUiState(isSourceList = false, mangas = manga.orEmpty())
    }

    override fun setMigrationSources(sources: List<SourceItem>) {
        title = resources?.getString(R.string.source_migration)
        uiState = MigrationUiState(isSourceList = true, sources = sources)
    }
}
