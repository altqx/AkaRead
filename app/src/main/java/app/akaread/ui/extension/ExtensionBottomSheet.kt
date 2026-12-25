package app.akaread.ui.extension

import android.content.Context
import android.os.SystemClock
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.updatePaddingRelative
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.viewpager.widget.ViewPager
import app.akaread.di.AppGraph
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.tabs.TabLayout
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.databinding.ExtensionsBottomSheetBinding
import app.akaread.databinding.RecyclerWithScrollerBinding
import app.akaread.extension.matchesExtensionQuery
import app.akaread.extension.model.Extension
import app.akaread.extension.model.InstallStep
import app.akaread.extension.model.InstalledExtensionsOrder
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.presentation.browse.ExtensionSheetToolbar
import app.akaread.presentation.browse.ExtensionsSheetContent
import app.akaread.presentation.browse.ExtensionsSheetState
import app.akaread.presentation.browse.ExtensionsSheetTab
import app.akaread.presentation.core.components.ExpressiveSegmentedTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem
import app.akaread.ui.extension.compose.toExtensionsSheetState
import app.akaread.ui.extension.details.ExtensionDetailsController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.migration.BaseMigrationInterface
import app.akaread.ui.migration.MangaAdapter
import app.akaread.ui.migration.MangaItem
import app.akaread.ui.migration.SourceAdapter
import app.akaread.ui.migration.SourceItem
import app.akaread.ui.migration.manga.design.PreMigrationController
import app.akaread.ui.source.BrowseController
import app.akaread.ui.webview.WebViewActivity
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.isPackageInstalled
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.view.activityBinding
import app.akaread.util.view.collapse
import app.akaread.util.view.copyToClipboard
import app.akaread.util.view.doOnApplyWindowInsetsCompat
import app.akaread.util.view.expand
import app.akaread.util.view.isExpanded
import app.akaread.util.view.popupMenu
import app.akaread.util.view.smoothScrollToTop
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ExtensionBottomSheet
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs),
        ExtensionAdapter.OnButtonClickListener,
        FlexibleAdapter.OnItemClickListener,
        FlexibleAdapter.OnItemLongClickListener,
        SourceAdapter.OnAllClickListener,
        BaseMigrationInterface {
        var sheetBehavior: BottomSheetBehavior<*>? = null

        var shouldCallApi = false

        private var extAdapter: ExtensionAdapter? = null
        private var migAdapter: FlexibleAdapter<IFlexible<*>>? = null

        val adapters
            get() = listOf(extAdapter, migAdapter)

        val presenter = ExtensionBottomPresenter()
        var currentSourceTitle by mutableStateOf<String?>(null)

        private var extensions: List<ExtensionItem> = emptyList()
        var canExpand = false
        private lateinit var binding: ExtensionsBottomSheetBinding

        lateinit var controller: BrowseController
        var boundViews = arrayListOf<RecyclerWithScrollerView>()

        val extensionFrameLayout: ComposeView?
            get() = binding.pager.findViewWithTag("TabbedRecycler0") as? ComposeView
        val migrationFrameLayout: RecyclerWithScrollerView?
            get() = binding.pager.findViewWithTag("TabbedRecycler1") as? RecyclerWithScrollerView

        val sheetToolbarView: ComposeView
            get() = binding.sheetToolbar
        val composeTabsView: ComposeView
            get() = binding.composeTabs
        val tabsView: TabLayout
            get() = binding.tabs
        val pillView: ImageView
            get() = binding.pill
        val pagerView: ViewPager
            get() = binding.pager
        val sheetLayoutView: ConstraintLayout
            get() = binding.sheetLayout

        var isExpanding = false

        private var extensionsState by mutableStateOf(ExtensionsSheetState())
        private var selectedExtTab by mutableStateOf(ExtensionsSheetTab.INSTALLED)
        var selectedOuterTab by mutableIntStateOf(0)
            private set
        var extensionUpdateBadgeCount by mutableIntStateOf(0)
            private set
        private var searchState by mutableStateOf(ExtensionSheetSearchState())
        val isSearchActive: Boolean
            get() = searchState.isActive
        val searchQuery: String
            get() = searchState.query
        private var pendingSearchFocus by mutableStateOf(false)
        private var migrationSortOrder by mutableIntStateOf(0)
        private var extBottomPaddingPx by mutableStateOf(0)
        private var installPrivately = false
        private var isLoadingExtensions = false
        private var extensionUpdateDates: Map<String, Long> = emptyMap()
        private var extensionInstallDates: Map<String, Long> = emptyMap()
        private var drawJob: Job? = null
        private var hasFetchedOnline = false
        private var lastOnlineFetchElapsedMs = 0L
        private var lastFetchedRepos: Set<String>? = null

        override fun onFinishInflate() {
            super.onFinishInflate()
            binding = ExtensionsBottomSheetBinding.bind(this)
        }

        fun onCreate(controller: BrowseController) {
            presenter.attachView(this)
            extAdapter = ExtensionAdapter(this)
            extAdapter?.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
            if (migAdapter == null) {
                migAdapter = SourceAdapter(this)
            }
            migAdapter?.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
            sheetBehavior = BottomSheetBehavior.from(this)

            this.controller = controller
            installPrivately =
                presenter.preferences.extensionInstaller().get() == ExtensionInstaller.PRIVATE
            extAdapter?.installPrivately = installPrivately
            migrationSortOrder = presenter.preferences.migrationSourceOrder().get()

            binding.pager.adapter = TabbedSheetAdapter()
            binding.tabs.setupWithViewPager(binding.pager)
            selectedOuterTab = binding.pager.currentItem
            binding.pager.addOnPageChangeListener(
                object : ViewPager.SimpleOnPageChangeListener() {
                    override fun onPageSelected(position: Int) {
                        selectedOuterTab = position
                        if (position != 0) {
                            clearSearchFocus()
                            searchState = searchState.onTabChanged(onExtensionTab = false)
                        }
                    }
                },
            )
            setupComposeToolbar()
            setupComposeTabs()
            binding.pager.doOnApplyWindowInsetsCompat { _, insets, _ ->
                val bottomBar = controller.activityBinding?.bottomNav
                val bottomH = bottomBar?.height ?: insets.getInsets(systemBars()).bottom
                val imeBottom = insets.getInsets(ime()).bottom
                extBottomPaddingPx = maxOf(bottomH, imeBottom)
                migrationFrameLayout?.binding?.recycler?.updatePaddingRelative(bottom = bottomH)
            }
            binding.tabs.addOnTabSelectedListener(
                object : TabLayout.OnTabSelectedListener {
                    override fun onTabSelected(tab: TabLayout.Tab?) {
                        isExpanding = !sheetBehavior.isExpanded()
                        if (canExpand) {
                            this@ExtensionBottomSheet.sheetBehavior?.expand()
                        }
                        this@ExtensionBottomSheet.controller.updateTitleAndMenu()
                        if (tab?.position != 0) {
                            migrationFrameLayout?.binding?.recycler?.isNestedScrollingEnabled = true
                            migrationFrameLayout?.binding?.recycler?.requestLayout()
                        }
                        sheetBehavior?.isDraggable = true
                    }

                    override fun onTabUnselected(tab: TabLayout.Tab?) {
                        if (tab?.position != 0) {
                            migrationFrameLayout?.binding?.recycler?.isNestedScrollingEnabled = false
                        }
                        if (tab?.position == 1) {
                            presenter.deselectSource()
                        }
                    }

                    override fun onTabReselected(tab: TabLayout.Tab?) {
                        isExpanding = !sheetBehavior.isExpanded()
                        this@ExtensionBottomSheet.sheetBehavior?.expand()
                        if (tab?.position != 0) {
                            migrationFrameLayout?.binding?.recycler?.isNestedScrollingEnabled = true
                            if (!isExpanding) {
                                migrationFrameLayout?.binding?.recycler?.smoothScrollToTop()
                            }
                        }
                        sheetBehavior?.isDraggable = true
                    }
                },
            )
            presenter.onCreate()
            updateExtTitle()

            binding.sheetLayout.setOnClickListener {
                if (!sheetBehavior.isExpanded()) {
                    sheetBehavior?.expand()
                    fetchOnlineExtensionsIfNeeded()
                } else {
                    sheetBehavior?.collapse()
                }
            }
            presenter.getExtensionUpdateCount()
        }

        fun isOnView(view: View): Boolean = "TabbedRecycler${binding.pager.currentItem}" == view.tag

        fun updatedNestedRecyclers() {
            migrationFrameLayout?.binding?.recycler?.isNestedScrollingEnabled = binding.pager.currentItem == 1
        }

        fun markOnlineExtensionsFetched(repos: Set<String>? = null) {
            hasFetchedOnline = true
            lastOnlineFetchElapsedMs = SystemClock.elapsedRealtime()
            lastFetchedRepos = repos ?: presenter.preferences.extensionRepos().get()
        }

        fun fetchOnlineExtensionsIfNeeded() {
            val currentRepos = presenter.preferences.extensionRepos().get()
            val effectiveLastFetchedRepos =
                presenter.lastFetchedExtensionRepos ?: lastFetchedRepos
            val shouldFetch =
                shouldFetchOnlineExtensions(
                    isLoading = isLoadingExtensions || presenter.isFetchingAvailableExtensions,
                    shouldCallApi = shouldCallApi,
                    hasFetchedOnline = hasFetchedOnline || presenter.lastFetchedExtensionRepos != null,
                    lastOnlineFetchElapsedMs = lastOnlineFetchElapsedMs,
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                    ttlMs = ONLINE_FETCH_TTL_MS,
                    currentRepos = currentRepos,
                    lastFetchedRepos = effectiveLastFetchedRepos,
                    hasError = presenter.hasAvailableExtensionsError,
                )
            if (shouldFetch) {
                shouldCallApi = false
                presenter.findAvailableExtensions()
            }
        }

        fun updateAllPendingExtensions() {
            presenter.updateAllPendingExtensions()
        }

        fun selectOuterTab(index: Int) {
            val clamped = index.coerceIn(0, 1)
            selectedOuterTab = clamped
            if (binding.pager.currentItem != clamped) {
                binding.pager.currentItem = clamped
            } else {
                binding.tabs.getTabAt(clamped)?.select()
            }
        }

        fun updateExtTitle(extCount: Int = presenter.getExtensionUpdateCount()) {
            val changed = extensionUpdateBadgeCount != extCount
            extensionUpdateBadgeCount = extCount
            if (extensionsState.updateCount != extCount) {
                extensionsState = extensionsState.copy(updateCount = extCount)
            }
            if (changed) {
                if (extCount > 0) {
                    binding.tabs.getTabAt(0)?.orCreateBadge
                } else {
                    binding.tabs.getTabAt(0)?.removeBadge()
                }
            }
        }

        fun syncMigrationSortOrder() {
            migrationSortOrder = presenter.preferences.migrationSourceOrder().get()
        }

        fun clearSearchFocus() {
            pendingSearchFocus = false
            binding.sheetToolbar.clearFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(windowToken, 0)
        }

        fun onSheetCollapsed() {
            clearSearchFocus()
            searchState = searchState.onSheetCollapsed()
        }

        private fun openSearch() {
            searchState = searchState.open()
            pendingSearchFocus = true
            if (::controller.isInitialized) {
                controller.mainShellState?.requestBlurRefresh()
            }
        }

        private fun updateSearchQuery(query: String) {
            if (searchState.query == query) return
            searchState = searchState.updateQuery(query)
            drawExtensions()
            if (::controller.isInitialized) {
                controller.mainShellState?.requestBlurRefresh()
            }
        }

        private fun closeSearch() {
            clearSearchFocus()
            val hadQuery = searchState.query.isNotEmpty()
            searchState = searchState.close()
            if (hadQuery) {
                drawExtensions()
            }
            if (::controller.isInitialized) {
                controller.mainShellState?.requestBlurRefresh()
            }
        }

        override fun onButtonClick(position: Int) {
            val extension = (extAdapter?.getItem(position) as? ExtensionItem)?.extension ?: return
            handleExtensionAction(extension)
        }

        override fun onWebViewClick(position: Int) {
            val extension =
                (extAdapter?.getItem(position) as? ExtensionItem)?.extension as? Extension.Available ?: return
            openWebView(extension)
        }

        override fun onCancelClick(position: Int) {
            val extension = (extAdapter?.getItem(position) as? ExtensionItem) ?: return
            presenter.cancelExtensionInstall(extension)
        }

        override fun onUpdateAllClicked(position: Int) {
            updateAllWithPrompt()
        }

        override fun onExtSortClicked(
            view: TextView,
            position: Int,
        ) {
            view.popupMenu(
                InstalledExtensionsOrder.entries.map { it.value to it.nameRes },
                presenter.preferences.installedExtensionsOrder().get(),
            ) {
                presenter.preferences.installedExtensionsOrder().set(itemId)
                extAdapter?.installedSortOrder = itemId
                view.setText(InstalledExtensionsOrder.fromValue(itemId).nameRes)
                presenter.refreshExtensions()
            }
        }

        private fun updateAllWithPrompt() {
            val activity = controller.activity ?: return
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
            if (presenter.preferences.extensionInstaller().get() != ExtensionInstaller.SHIZUKU &&
                !presenter.preferences.hasPromptedBeforeUpdateAll().get()
            ) {
                activity
                    .materialAlertDialog()
                    .setTitle(R.string.update_all)
                    .setMessage(R.string.some_extensions_may_prompt)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        presenter.preferences.hasPromptedBeforeUpdateAll().set(true)
                        updateAllExtensionsFromState()
                    }.show()
            } else {
                updateAllExtensionsFromState()
            }
        }

        private fun updateAllExtensionsFromState() {
            val pending =
                extensions.mapNotNull { item ->
                    val extension = item.extension
                    if ((item.installStep == null || item.installStep == InstallStep.Error) &&
                        extension is Extension.Installed &&
                        extension.hasUpdate
                    ) {
                        extension
                    } else {
                        null
                    }
                }
            presenter.updateExtensions(pending)
        }

        private fun updateAllExtensions(position: Int) {
            val header = (extAdapter?.getSectionHeader(position)) as? ExtensionGroupItem ?: return
            val items = extAdapter?.getSectionItemPositions(header)
            val extensions =
                items
                    ?.mapNotNull {
                        val extItem = (extAdapter?.getItem(it) as? ExtensionItem) ?: return
                        val extension = (extAdapter?.getItem(it) as? ExtensionItem)?.extension ?: return
                        if ((extItem.installStep == null || extItem.installStep == InstallStep.Error) &&
                            extension is Extension.Installed &&
                            extension.hasUpdate
                        ) {
                            extension
                        } else {
                            null
                        }
                    }.orEmpty()
            presenter.updateExtensions(extensions)
        }

        override fun onItemClick(
            view: View?,
            position: Int,
        ): Boolean {
            when (binding.tabs.selectedTabPosition) {
                0 -> {
                    val extension =
                        (extAdapter?.getItem(position) as? ExtensionItem)?.extension ?: return false
                    if (extension is Extension.Installed) {
                        openDetails(extension)
                    } else if (extension is Extension.Untrusted) {
                        openTrustDialog(extension)
                    } else if (extension is Extension.NotLoaded) {
                        openNotLoadedDialog(extension)
                    }
                }
                else -> {
                    val item = migAdapter?.getItem(position) ?: return false

                    if (item is MangaItem) {
                        PreMigrationController.navigateToMigration(
                            AppGraph.get().preferencesHelper.skipPreMigration().get(),
                            controller.router,
                            listOf(item.manga.id!!),
                        )
                    } else if (item is SourceItem) {
                        presenter.setSelectedSource(item.source)
                    }
                }
            }
            return false
        }

        override fun onItemLongClick(position: Int) {
            if (binding.tabs.selectedTabPosition == 0) {
                val extension = (extAdapter?.getItem(position) as? ExtensionItem)?.extension ?: return
                if (extension is Extension.Installed || extension is Extension.Untrusted || extension is Extension.NotLoaded) {
                    uninstallExtension(extension.name, extension.pkgName)
                }
            }
        }

        override fun onAllClick(position: Int) {
            val item = migAdapter?.getItem(position) as? SourceItem ?: return

            val sourceMangas =
                presenter.mangaItems[item.source.id]?.mapNotNull { it.manga.id }?.toList()
                    ?: emptyList()
            PreMigrationController.navigateToMigration(
                AppGraph.get().preferencesHelper.skipPreMigration().get(),
                controller.router,
                sourceMangas,
            )
        }

        private fun openDetails(extension: Extension.Installed) {
            val controller = ExtensionDetailsController(extension.pkgName)
            this.controller.router.pushController(controller.withFadeTransaction())
        }

        private fun openTrustDialog(extension: Extension.Untrusted) {
            val activity = controller.activity ?: return
            activity
                .materialAlertDialog()
                .setTitle(R.string.untrusted_extension)
                .setMessage(R.string.untrusted_extension_message)
                .setPositiveButton(R.string.trust) { _, _ ->
                    trustExtension(extension.pkgName, extension.versionCode, extension.signatureHash)
                }.setNegativeButton(R.string.uninstall) { _, _ ->
                    uninstallExtension(extension.pkgName)
                }.show()
        }

        private fun openNotLoadedDialog(extension: Extension.NotLoaded) {
            val activity = controller.activity ?: return
            val reason = extension.reason
            val message =
                when (reason) {
                    Extension.NotLoaded.Reason.Malformed ->
                        context.getString(R.string.extension_not_loaded_malformed)
                    Extension.NotLoaded.Reason.UnsupportedLibVersion ->
                        context.getString(
                            R.string.extension_not_loaded_unsupported_lib,
                            extension.libVersion.takeIf { it > 0.0 }?.toString() ?: "?",
                        )
                    Extension.NotLoaded.Reason.Unsigned ->
                        context.getString(R.string.extension_not_loaded_unsigned)
                    is Extension.NotLoaded.Reason.Untrusted ->
                        context.getString(R.string.extension_not_loaded_untrusted)
                    Extension.NotLoaded.Reason.Filtered ->
                        context.getString(R.string.extension_not_loaded_filtered)
                    is Extension.NotLoaded.Reason.Failed ->
                        context.getString(R.string.extension_not_loaded_failed, reason.message)
                }
            val dialog =
                activity
                    .materialAlertDialog()
                    .setTitle(extension.name)
                    .setMessage(message)
                    .setPositiveButton(R.string.uninstall) { _, _ ->
                        uninstallExtension(extension.pkgName)
                    }.setNegativeButton(android.R.string.cancel, null)
            if (reason is Extension.NotLoaded.Reason.Failed && reason.stackTrace.isNotBlank()) {
                dialog.setNeutralButton(R.string.copy_stacktrace) { _, _ ->
                    controller.copyToClipboard(
                        reason.stackTrace,
                        context.getString(R.string.stacktrace),
                        useToast = true,
                    )
                }
            }
            dialog.show()
        }

        private fun handleExtensionAction(extension: Extension) {
            when (extension) {
                is Extension.Installed -> {
                    if (!extension.hasUpdate) {
                        openDetails(extension)
                    } else {
                        presenter.updateExtension(extension)
                    }
                }
                is Extension.Available -> presenter.installExtension(extension)
                is Extension.Untrusted -> openTrustDialog(extension)
                is Extension.NotLoaded -> openNotLoadedDialog(extension)
            }
        }

        private fun openWebView(extension: Extension.Available) {
            val source = extension.sources.firstOrNull { it.baseUrl.isNotBlank() } ?: return
            val activity = controller.activity ?: return
            val url =
                (AppGraph.get().sourceManager.get(source.id) as? HttpSource)
                    ?.getHomeUrl()
                    ?.ifBlank { source.baseUrl }
                    ?: source.baseUrl
            activity.startActivity(
                WebViewActivity.newIntent(activity, url, source.id, source.name),
            )
        }

        fun setExtensions(
            extensions: List<ExtensionItem>,
            updateController: Boolean = true,
            updateDates: Map<String, Long> = emptyMap(),
            installDates: Map<String, Long> = emptyMap(),
        ) {
            this.extensions = extensions
            this.extensionUpdateDates = updateDates
            this.extensionInstallDates = installDates
            if (updateController && ::controller.isInitialized) {
                controller.presenter.updateSources()
            }
            drawExtensions()
        }

        override fun setMigrationSources(sources: List<SourceItem>) {
            currentSourceTitle = null
            val changingAdapters = migAdapter !is SourceAdapter
            if (migAdapter !is SourceAdapter) {
                migAdapter = SourceAdapter(this)
                migrationFrameLayout?.onBind(migAdapter!!)
                migAdapter?.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
            }
            migAdapter?.updateDataSet(sources, changingAdapters)
            controller.updateTitleAndMenu()
        }

        override fun setMigrationManga(
            title: String,
            manga: List<MangaItem>?,
        ) {
            currentSourceTitle = title
            val changingAdapters = migAdapter !is MangaAdapter
            if (migAdapter !is MangaAdapter) {
                migAdapter = MangaAdapter(this, presenter.preferences.outlineOnCovers().get())
                migrationFrameLayout?.onBind(migAdapter!!)
                migAdapter?.stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
            }
            migAdapter?.updateDataSet(manga, changingAdapters)
            controller.updateTitleAndMenu()
        }

        fun setExtensionsLoading(loading: Boolean) {
            isLoadingExtensions = loading
            extensionsState = extensionsState.copy(isLoading = loading)
        }

        fun drawExtensions() {
            val currentExtensions = extensions
            val query = searchState.query
            val sortOrder = presenter.preferences.installedExtensionsOrder().get()
            val tab = selectedExtTab
            val updateCount = presenter.getExtensionUpdateCount()
            val installPrivatelySnapshot = installPrivately
            val loadingSnapshot = isLoadingExtensions
            val updateDatesSnapshot = extensionUpdateDates
            val installDatesSnapshot = extensionInstallDates
            val currentContext = context
            drawJob?.cancel()
            drawJob =
                presenter.presenterScope.launch {
                    val filtered =
                        if (query.isNotBlank()) {
                            currentExtensions.filter { matchesExtensionQuery(it.extension, query) }
                        } else {
                            currentExtensions
                        }
                    val nextState =
                        filtered.toExtensionsSheetState(
                            context = currentContext,
                            sortOrderValue = sortOrder,
                            selectedTab = tab,
                            updateCount = updateCount,
                            installPrivately = installPrivatelySnapshot,
                            isLoading = loadingSnapshot,
                            updateDates = updateDatesSnapshot,
                            installDates = installDatesSnapshot,
                        )
                    withContext(Dispatchers.Main) {
                        extensionsState =
                            nextState.copy(
                                selectedTab = selectedExtTab,
                                installPrivately = installPrivately,
                                isLoading = isLoadingExtensions,
                            )
                        updateExtTitle(updateCount)
                    }
                }
        }

        fun canStillGoBack(): Boolean =
            (binding.tabs.selectedTabPosition == 1 && migAdapter is MangaAdapter) ||
                (binding.tabs.selectedTabPosition == 0 && searchState.isActive)

        fun canGoBack(): Boolean =
            if (binding.tabs.selectedTabPosition == 1 && migAdapter is MangaAdapter) {
                presenter.deselectSource()
                false
            } else if (binding.tabs.selectedTabPosition == 0 && searchState.isActive) {
                closeSearch()
                false
            } else {
                true
            }

        fun downloadUpdate(item: ExtensionItem) {
            val updated = extensions.map { if (it.extension.pkgName == item.extension.pkgName) item else it }
            extensions = if (updated.any { it.extension.pkgName == item.extension.pkgName }) updated else extensions + item
            drawExtensions()
        }

        private fun updateExtUpdateAllButton() {
            val updateHeader =
                extAdapter?.headerItems?.find { it is ExtensionGroupItem && it.canUpdate != null } as? ExtensionGroupItem
                    ?: return
            val items = extAdapter?.getSectionItemPositions(updateHeader) ?: return
            updateHeader.canUpdate =
                items.any {
                    val extItem = (extAdapter?.getItem(it) as? ExtensionItem) ?: return
                    extItem.installStep == null || extItem.installStep == InstallStep.Error
                }
            extAdapter?.updateItem(updateHeader)
        }

        private fun trustExtension(
            pkgName: String,
            versionCode: Long,
            signatureHash: String,
        ) {
            presenter.trustExtension(pkgName, versionCode, signatureHash)
        }

        private fun uninstallExtension(pkgName: String) {
            presenter.uninstallExtension(pkgName)
        }

        private fun uninstallExtension(
            extName: String,
            pkgName: String,
        ) {
            if (context.isPackageInstalled(pkgName)) {
                presenter.uninstallExtension(pkgName)
            } else {
                val activity = controller.activity ?: return
                activity
                    .materialAlertDialog()
                    .setTitle(extName)
                    .setPositiveButton(R.string.remove) { _, _ ->
                        presenter.uninstallExtension(pkgName)
                    }.setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }

        fun setCanInstallPrivately(installPrivately: Boolean) {
            this.installPrivately = installPrivately
            extAdapter?.installPrivately = installPrivately
            extensionsState = extensionsState.copy(installPrivately = installPrivately)
        }

        fun onDestroy() {
            drawJob?.cancel()
            drawJob = null
            presenter.onDestroy()
        }

        private fun extensionItemFor(pkgName: String): ExtensionItem? = extensions.firstOrNull { it.extension.pkgName == pkgName }

        private fun attachViewTreeOwners(
            view: View,
            fallbackContext: Context,
        ) {
            val ownerActivity = if (::controller.isInitialized) controller.activity else null
            val lifecycleOwner = ownerActivity as? LifecycleOwner ?: fallbackContext as? LifecycleOwner
            val viewModelOwner =
                ownerActivity as? ViewModelStoreOwner ?: fallbackContext as? ViewModelStoreOwner
            val savedStateOwner =
                ownerActivity as? SavedStateRegistryOwner ?: fallbackContext as? SavedStateRegistryOwner
            lifecycleOwner?.let { view.setViewTreeLifecycleOwner(it) }
            viewModelOwner?.let { view.setViewTreeViewModelStoreOwner(it) }
            savedStateOwner?.let { view.setViewTreeSavedStateRegistryOwner(it) }
        }

        private fun setupComposeToolbar() {
            binding.sheetToolbar.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachViewTreeOwners(binding.sheetToolbar, context)
            binding.sheetToolbar.setContent {
                AppComposeTheme {
                    ExtensionSheetToolbar(
                        selectedOuterTab = selectedOuterTab,
                        migrationTitle = currentSourceTitle,
                        searchActive = searchState.isActive,
                        searchQuery = searchState.query,
                        pendingSearchFocus = pendingSearchFocus,
                        onSearchFocusConsumed = { pendingSearchFocus = false },
                        onSearchOpen = { openSearch() },
                        onSearchClose = { closeSearch() },
                        onSearchQueryChange = { updateSearchQuery(it) },
                        onCloseClick = {
                            clearSearchFocus()
                            sheetBehavior?.collapse()
                        },
                        onFilterClick = {
                            clearSearchFocus()
                            controller.openExtensionFilter()
                        },
                        onReposClick = {
                            clearSearchFocus()
                            controller.openExtensionRepos()
                        },
                        migrationSortOrder = migrationSortOrder,
                        onMigrationSortOrderChange = { order ->
                            presenter.preferences.migrationSourceOrder().set(order)
                            migrationSortOrder = order
                            presenter.refreshMigrations()
                        },
                        onSourcesSettingsClick = { controller.openSourcesSettings() },
                        onMigrationGuideClick = { controller.openMigrationGuide() },
                    )
                }
            }
        }

        private fun setupComposeTabs() {
            binding.composeTabs.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachViewTreeOwners(binding.composeTabs, context)
            binding.composeTabs.setContent {
                AppComposeTheme {
                    ExpressiveSegmentedTabRow(
                        tabs =
                            listOf(
                                ExpressiveTabItem(
                                    label = context.getString(R.string.extensions),
                                    badgeCount = extensionUpdateBadgeCount,
                                ),
                                ExpressiveTabItem(
                                    label = context.getString(R.string.migration),
                                ),
                            ),
                        selectedIndex = selectedOuterTab,
                        onTabSelected = { index ->
                            if (binding.pager.currentItem != index) {
                                binding.pager.currentItem = index
                            } else {
                                binding.tabs.getTabAt(index)?.select()
                            }
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        }

        private fun createExtensionsComposeView(container: ViewGroup): View {
            val composeView = ComposeView(container.context)
            composeView.layoutParams =
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachViewTreeOwners(composeView, container.context)
            composeView.setContent {
                val density = LocalDensity.current
                AppComposeTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(bottom = with(density) { extBottomPaddingPx.toDp() }),
                        ) {
                            ExtensionsSheetContent(
                                state = extensionsState,
                                modifier = Modifier.fillMaxSize(),
                                onTabSelected = { tab ->
                                    selectedExtTab = tab
                                    extensionsState = extensionsState.copy(selectedTab = tab)
                                },
                                onExtensionClick = { ui ->
                                    val extension = extensionItemFor(ui.pkgName)?.extension
                                    if (extension is Extension.Installed) {
                                        openDetails(extension)
                                    } else if (extension is Extension.Untrusted) {
                                        openTrustDialog(extension)
                                    } else if (extension is Extension.NotLoaded) {
                                        openNotLoadedDialog(extension)
                                    }
                                },
                                onActionButtonClick = { ui ->
                                    extensionItemFor(ui.pkgName)?.extension?.let { handleExtensionAction(it) }
                                },
                                onInstallClick = { ui ->
                                    (extensionItemFor(ui.pkgName)?.extension as? Extension.Available)
                                        ?.let { presenter.installExtension(it) }
                                },
                                onUntrustedClick = { ui ->
                                    (extensionItemFor(ui.pkgName)?.extension as? Extension.Untrusted)
                                        ?.let { openTrustDialog(it) }
                                },
                                onCancelClick = { ui ->
                                    extensionItemFor(ui.pkgName)?.let { presenter.cancelExtensionInstall(it) }
                                },
                                onWebViewClick = { ui ->
                                    (extensionItemFor(ui.pkgName)?.extension as? Extension.Available)
                                        ?.let { openWebView(it) }
                                },
                                onUpdateAllClick = { updateAllWithPrompt() },
                                onSortOrderChange = { order ->
                                    presenter.preferences.installedExtensionsOrder().set(order)
                                    extAdapter?.installedSortOrder = order
                                    presenter.refreshExtensions()
                                },
                                onQueryChange = null,
                                onLongPress = { ui ->
                                    val extension = extensionItemFor(ui.pkgName)?.extension
                                    if (extension is Extension.Installed ||
                                        extension is Extension.Untrusted ||
                                        extension is Extension.NotLoaded
                                    ) {
                                        uninstallExtension(extension.name, extension.pkgName)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            return composeView
        }

        private fun createMigrationView(container: ViewGroup): View {
            val binding =
                RecyclerWithScrollerBinding.inflate(
                    LayoutInflater.from(container.context),
                    container,
                    false,
                )
            val view: RecyclerWithScrollerView = binding.root
            val height =
                if (::controller.isInitialized) {
                    controller.activityBinding
                        ?.bottomNav
                        ?.height
                        ?: view.rootWindowInsetsCompat?.getInsets(systemBars())?.bottom ?: 0
                } else {
                    view.rootWindowInsetsCompat?.getInsets(systemBars())?.bottom ?: 0
                }
            view.setUp(this@ExtensionBottomSheet, binding, height)
            return view
        }

        private inner class TabbedSheetAdapter : RecyclerViewPagerAdapter() {
            init {
                recycle = false
            }

            override fun getCount(): Int = 2

            override fun getPageTitle(position: Int): CharSequence =
                context.getString(
                    when (position) {
                        0 -> R.string.extensions
                        else -> R.string.migration
                    },
                )

            override fun createView(container: ViewGroup): View = createMigrationView(container)

            override fun createView(
                container: ViewGroup,
                position: Int,
            ): View {
                val view =
                    if (position == 0) {
                        createExtensionsComposeView(container)
                    } else {
                        createMigrationView(container)
                    }
                bindView(view, position)
                return view
            }

            override fun destroyView(
                container: ViewGroup,
                position: Int,
                view: View,
            ) {
                recycleView(view, position)
            }

            override fun bindView(
                view: View,
                position: Int,
            ) {
                view.setTag("TabbedRecycler$position")
                if (position == 1 && view is RecyclerWithScrollerView) {
                    view.onBind(adapters[position]!!)
                    boundViews.add(view)
                }
            }

            override fun recycleView(
                view: View,
                position: Int,
            ) {
                if (view is RecyclerWithScrollerView) {
                    boundViews.remove(view)
                }
            }

            override fun getItemPosition(obj: Any): Int {
                val view = obj as? View ?: return POSITION_NONE
                if (view is ComposeView) return 0
                if (view !is RecyclerWithScrollerView) return POSITION_NONE
                val index = adapters.indexOfFirst { it == view.binding?.recycler?.adapter }
                return if (index == -1) POSITION_NONE else index
            }
        }

        fun updateDownloadStatus(isRunning: Boolean) {
            (controller.activity as? MainActivity)?.downloadStatusChanged(isRunning)
        }

        companion object {
            private const val ONLINE_FETCH_TTL_MS = 5 * 60 * 1000L
        }
    }

internal data class ExtensionSheetSearchState(
    val isActive: Boolean = false,
    val query: String = "",
) {
    fun open(): ExtensionSheetSearchState = copy(isActive = true)

    fun updateQuery(newQuery: String): ExtensionSheetSearchState = copy(isActive = true, query = newQuery)

    fun close(): ExtensionSheetSearchState = ExtensionSheetSearchState(isActive = false, query = "")

    fun onTabChanged(onExtensionTab: Boolean): ExtensionSheetSearchState =
        if (!onExtensionTab && query.isEmpty()) {
            copy(isActive = false)
        } else {
            this
        }

    fun onSheetCollapsed(): ExtensionSheetSearchState =
        if (query.isEmpty()) {
            copy(isActive = false)
        } else {
            this
        }
}

internal fun shouldFetchOnlineExtensions(
    isLoading: Boolean,
    shouldCallApi: Boolean,
    hasFetchedOnline: Boolean,
    lastOnlineFetchElapsedMs: Long,
    nowElapsedMs: Long,
    ttlMs: Long,
    currentRepos: Set<String>,
    lastFetchedRepos: Set<String>?,
    hasError: Boolean,
): Boolean {
    if (isLoading) return false
    if (shouldCallApi) return true
    if (hasError) return true
    if (lastFetchedRepos != currentRepos) return true
    return !hasFetchedOnline || nowElapsedMs - lastOnlineFetchElapsedMs >= ttlMs
}
