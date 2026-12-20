package app.akaread.ui.migration

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.akaread.R
import app.akaread.data.preference.PreferenceValues
import app.akaread.di.AppGraph
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.migration.compose.MigrationScreen
import app.akaread.ui.migration.compose.MigrationUiState
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.migration.manga.design.PreMigrationController
import app.akaread.ui.source.BrowseController
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.launchIO
import app.akaread.util.system.openInBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
                val shellState = mainShellState
                val listState = rememberLazyListState()
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
                        scrollOffsetFromTopPx = { listState.scrollOffsetFromTopPx() },
                    )
                Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection)) {
                    MigrationScreen(
                        state = uiState,
                        contentPadding = rememberShellContentPadding(shellState),
                        listState = listState,
                        onSourceClick = { item -> presenter.setSelectedSource(item.source) },
                        onSourceAllClick = { item -> onAllClick(item) },
                        onMangaClick = { item ->
                            PreMigrationController.navigateToMigration(
                                AppGraph.get().preferencesHelper.skipPreMigration().get(),
                                router,
                                listOf(item.manga.id!!),
                            )
                        },
                    )
                }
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
        viewScope.launchIO {
            val manga = AppGraph.get().databaseHelper.getFavoriteMangas().executeAsBlocking()
            val sourceMangas =
                manga
                    .asSequence()
                    .filter { it.source == item.source.id }
                    .mapNotNull { it.id }
                    .toList()
            withContext(Dispatchers.Main) {
                if (!isAttached) return@withContext
                PreMigrationController.navigateToMigration(
                    AppGraph.get().preferencesHelper.skipPreMigration().get(),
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
