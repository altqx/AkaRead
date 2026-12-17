package eu.kanade.tachiyomi.ui.migration.manga.design

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import com.bluelinelabs.conductor.Router
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.base.SmallToolbarInterface
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.migration.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.migration.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.migration.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.migration.manga.design.compose.PreMigrationScreen
import eu.kanade.tachiyomi.ui.migration.manga.design.compose.PreMigrationSourceUi
import eu.kanade.tachiyomi.ui.migration.manga.design.compose.PreMigrationUiState
import eu.kanade.tachiyomi.ui.migration.manga.process.MigrationListController
import eu.kanade.tachiyomi.ui.migration.manga.process.MigrationProcedureConfig
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy

class PreMigrationController(
    bundle: Bundle? = null,
) : BaseController<ComposeViewBinding>(bundle),
    SmallToolbarInterface,
    StartMigrationListener {
    private val sourceManager: SourceManager by injectLazy()
    private val prefs: PreferencesHelper by injectLazy()
    private val extensionManager: ExtensionManager by injectLazy()

    private var items: MutableList<MigrationSourceItem>? = null
    private var pendingRestore: List<MigrationSourceItem.ParcelableSI>? = null

    private val config: LongArray = args.getLongArray(MANGA_IDS_EXTRA) ?: LongArray(0)

    private var dialog: BottomSheetDialog? = null

    private var uiState by mutableStateOf(PreMigrationUiState())
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    override fun getTitle() = view?.context?.getString(R.string.select_sources)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        setupWindowInsets()
        dialog = null
        ensureItems()
        rebuildUiState()
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                PreMigrationScreen(
                    state = uiState,
                    topPadding = with(density) { topPaddingPx.toDp() },
                    bottomPadding = with(density) { bottomPaddingPx.toDp() },
                    onToggle = { index -> toggleItem(index) },
                    onMoveUp = { index -> moveItem(index, -1) },
                    onMoveDown = { index -> moveItem(index, 1) },
                    onMigrateClick = { showOptionsDialog() },
                )
            }
        }
    }

    private fun setupWindowInsets() {
        val composeView = binding.composeView
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx = systemInsets.bottom
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout {
            composeView.requestApplyInsets()
        }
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
        val listOfSources =
            items
                ?.filter { it.sourceEnabled }
                ?.joinToString("/") { it.source.id.toString() } ?: ""
        prefs.migrationSources().set(listOfSources)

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

    private fun toggleItem(position: Int) {
        val list = items ?: return
        if (position !in list.indices) return
        list[position].sourceEnabled = !list[position].sourceEnabled
        rebuildUiState()
    }

    private fun moveItem(
        position: Int,
        delta: Int,
    ) {
        val list = items ?: return
        val target = position + delta
        if (position !in list.indices || target !in list.indices) return
        val item = list.removeAt(position)
        list.add(target, item)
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
