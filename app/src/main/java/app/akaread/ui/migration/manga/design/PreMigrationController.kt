package app.akaread.ui.migration.manga.design

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.akaread.di.fromAppGraph
import com.bluelinelabs.conductor.Router
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionManager
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.source.SourceManager
import app.akaread.source.nameBasedOnEnabledLanguages
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.migration.manga.design.compose.PreMigrationScreen
import app.akaread.ui.migration.manga.design.compose.PreMigrationSourceUi
import app.akaread.ui.migration.manga.design.compose.PreMigrationUiState
import app.akaread.ui.migration.manga.process.MigrationListController
import app.akaread.ui.migration.manga.process.MigrationProcedureConfig
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.view.expand
import app.akaread.util.view.withFadeTransaction

class PreMigrationController(
    bundle: Bundle? = null,
) : BaseController<ComposeViewBinding>(bundle),
    SmallToolbarInterface,
    StartMigrationListener {
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
    private val prefs: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    private var items: MutableList<MigrationSourceItem>? = null
    private var pendingRestore: List<MigrationSourceItem.ParcelableSI>? = null

    private val config: LongArray = args.getLongArray(MANGA_IDS_EXTRA) ?: LongArray(0)

    private var dialog: BottomSheetDialog? = null

    private var uiState by mutableStateOf(PreMigrationUiState())

    override fun getTitle() = view?.context?.getString(R.string.select_sources)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        dialog = null
        ensureItems()
        rebuildUiState()
        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                    )
                Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection)) {
                    PreMigrationScreen(
                        state = uiState,
                        contentPadding = rememberShellContentPadding(shellState),
                        onToggle = { sourceId -> toggleItem(sourceId) },
                        onReorderSelected = { orderedIds -> reorderSelectedSources(orderedIds) },
                        onMigrateClick = { showOptionsDialog() },
                    )
                }
            }
        }
    }

    override fun onDestroyView(view: View) {
        dialog?.dismiss()
        dialog = null
        super.onDestroyView(view)
    }

    private fun ensureItems() {
        if (items != null) return
        val restored =
            pendingRestore?.mapNotNull { MigrationSourceItem.fromParcelable(sourceManager, it) }
        items =
            if (!restored.isNullOrEmpty()) {
                restored.toMutableList()
            } else {
                getEnabledSources().map { MigrationSourceItem(it, isEnabled(it.id.toString())) }.toMutableList()
            }
        pendingRestore = null
    }

    private fun rebuildUiState() {
        val languages = prefs.enabledLanguages().get()
        uiState =
            PreMigrationUiState(
                sources =
                    items.orEmpty().map { item ->
                        PreMigrationSourceUi(
                            source = item.source,
                            enabled = item.sourceEnabled,
                            displayName = item.source.nameBasedOnEnabledLanguages(languages, extensionManager),
                        )
                    },
            )
    }

    private fun showOptionsDialog() {
        val activity = activity ?: return
        if (dialog?.isShowing != true) {
            dialog = MigrationBottomSheetDialog(activity, this)
            dialog?.show()
            val bottomSheet =
                dialog?.findViewById<FrameLayout>(
                    com.google.android.material.R.id.design_bottom_sheet,
                )
            if (bottomSheet != null) {
                val behavior: BottomSheetBehavior<*> = BottomSheetBehavior.from(bottomSheet)
                behavior.expand()
                behavior.skipCollapsed = true
            }
        }
    }

    override fun startMigration(extraParam: String?) {
        persistSources()

        router.replaceTopController(
            MigrationListController
                .create(
                    MigrationProcedureConfig(
                        config.toList(),
                        extraSearchParams = extraParam,
                    ),
                ).withFadeTransaction()
                .tag(MigrationListController.TAG),
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelableArrayList(
            SELECTED_SOURCES_KEY,
            ArrayList(items.orEmpty().map { it.asParcelable() }),
        )
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        @Suppress("DEPRECATION")
        pendingRestore =
            savedInstanceState.getParcelableArrayList(SELECTED_SOURCES_KEY)
        if (items != null) {
            val restored =
                pendingRestore?.mapNotNull { MigrationSourceItem.fromParcelable(sourceManager, it) }
            if (!restored.isNullOrEmpty()) items = restored.toMutableList()
            pendingRestore = null
            rebuildUiState()
        }
    }

    private fun persistSources() {
        val listOfSources =
            items
                ?.filter { it.sourceEnabled }
                ?.joinToString("/") { it.source.id.toString() } ?: ""
        prefs.migrationSources().set(listOfSources)
    }

    private fun toggleItem(sourceId: Long) {
        val list = items ?: return
        val item = list.firstOrNull { it.source.id == sourceId } ?: return
        item.sourceEnabled = !item.sourceEnabled
        val selected = list.filter { it.sourceEnabled }
        val available = list.filterNot { it.sourceEnabled }.sortedBy { "(${it.source.lang}) ${it.source.name}" }
        items = (selected + available).toMutableList()
        persistSources()
        rebuildUiState()
    }

    private fun reorderSelectedSources(orderedIds: List<Long>) {
        val list = items ?: return
        val byId = list.associateBy { it.source.id }
        val reorderedSelected = orderedIds.mapNotNull { id -> byId[id]?.takeIf { it.sourceEnabled } }
        val reorderedSet = reorderedSelected.map { it.source.id }.toSet()
        val remainingSelected = list.filter { it.sourceEnabled && it.source.id !in reorderedSet }
        val available = list.filterNot { it.sourceEnabled }
        items = (reorderedSelected + remainingSelected + available).toMutableList()
        persistSources()
        rebuildUiState()
    }

    private fun getEnabledSources(): List<HttpSource> {
        val languages = prefs.enabledLanguages().get()
        val sourcesSaved = prefs.migrationSources().get().split("/")
        var sources =
            sourceManager
                .getCatalogueSources()
                .filterIsInstance<HttpSource>()
                .filter { it.lang in languages }
                .sortedBy { "(${it.lang}) ${it.name}" }
        sources =
            sources.filter { isEnabled(it.id.toString()) }.sortedBy {
                sourcesSaved.indexOf(
                    it.id
                        .toString(),
                )
            } +
            sources.filterNot { isEnabled(it.id.toString()) }

        return sources
    }

    fun isEnabled(id: String): Boolean {
        val sourcesSaved = prefs.migrationSources().get()
        val hiddenCatalogues = prefs.hiddenSources().get()
        return if (sourcesSaved.isEmpty()) {
            id !in hiddenCatalogues
        } else {
            sourcesSaved.split("/").contains(id)
        }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.pre_migration, menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_select_all, R.id.action_select_none -> {
                items?.forEach {
                    it.sourceEnabled = item.itemId == R.id.action_select_all
                }
                persistSources()
                rebuildUiState()
            }
            R.id.action_match_enabled, R.id.action_match_pinned -> {
                val enabledSources =
                    if (item.itemId == R.id.action_match_enabled) {
                        prefs.hiddenSources().get().mapNotNull { it.toLongOrNull() }
                    } else {
                        prefs.pinnedCatalogues().get().mapNotNull { it.toLongOrNull() }
                    }
                val current = items?.toList() ?: return true
                current.forEach {
                    it.sourceEnabled =
                        if (item.itemId == R.id.action_match_enabled) {
                            it.source.id !in enabledSources
                        } else {
                            it.source.id in enabledSources
                        }
                }
                val sortedItems = current.sortedBy { it.source.name }.sortedBy { !it.sourceEnabled }
                items = sortedItems.toMutableList()
                persistSources()
                rebuildUiState()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    companion object {
        private const val MANGA_IDS_EXTRA = "manga_ids"
        private const val SELECTED_SOURCES_KEY = "selected_sources"

        fun navigateToMigration(
            skipPre: Boolean,
            router: Router,
            mangaIds: List<Long>,
        ) {
            router.pushController(
                if (skipPre) {
                    MigrationListController.create(
                        MigrationProcedureConfig(mangaIds, null),
                    )
                } else {
                    create(mangaIds)
                }.withFadeTransaction().tag(if (skipPre) MigrationListController.TAG else null),
            )
        }

        fun create(mangaIds: List<Long>): PreMigrationController =
            PreMigrationController(
                Bundle().apply {
                    putLongArray(MANGA_IDS_EXTRA, mangaIds.toLongArray())
                },
            )
    }
}
