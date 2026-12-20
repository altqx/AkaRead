package eu.kanade.tachiyomi.ui.source

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.RoundedCorner
import android.view.View
import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.appcompat.widget.SearchView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnNextLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.snackbar.Snackbar
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferenceValues
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.presentation.browse.BrowseSourceUi
import eu.kanade.tachiyomi.presentation.browse.SourceLanguageSectionUi
import eu.kanade.tachiyomi.presentation.browse.SourceListState
import eu.kanade.tachiyomi.presentation.browse.rememberShellScrollConnection
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.isIncognitoModeForSource
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.extension.ExtensionBottomSheet
import eu.kanade.tachiyomi.ui.extension.ExtensionFilterController
import eu.kanade.tachiyomi.ui.main.BottomSheetController
import eu.kanade.tachiyomi.ui.main.FloatingSearchInterface
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.main.RootSearchInterface
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.recordAppBarScrollProgress
import eu.kanade.tachiyomi.ui.main.compose.recordBottomBarHiddenProgress
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.setting.SettingsBrowseController
import eu.kanade.tachiyomi.ui.setting.SettingsSourcesController
import eu.kanade.tachiyomi.ui.source.browse.BrowseSourceController
import eu.kanade.tachiyomi.ui.source.browse.repos.RepoController
import eu.kanade.tachiyomi.ui.source.compose.BrowseComposeHost
import eu.kanade.tachiyomi.ui.source.compose.buildSourceListState
import eu.kanade.tachiyomi.ui.source.globalsearch.GlobalSearchController
import eu.kanade.tachiyomi.ui.source.searchhistory.FilterApplyResult
import eu.kanade.tachiyomi.ui.source.searchhistory.SearchHistoryDelegate
import eu.kanade.tachiyomi.ui.source.searchhistory.SearchHistoryEntry
import eu.kanade.tachiyomi.ui.source.searchhistory.addToSearchHistory
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.getBottomGestureInsets
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.tachiyomi.util.system.rootWindowInsetsCompat
import eu.kanade.tachiyomi.util.system.spToPx
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.collapse
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.isCollapsed
import eu.kanade.tachiyomi.util.view.isControllerVisible
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import eu.kanade.tachiyomi.util.view.requestFilePermissionsSafe
import eu.kanade.tachiyomi.util.view.setOnQueryTextChangeListener
import eu.kanade.tachiyomi.util.view.snack
import eu.kanade.tachiyomi.util.view.toolbarHeight
import eu.kanade.tachiyomi.util.view.updateGradiantBGRadius
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.parcelize.Parcelize
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import java.util.Date
import java.util.Locale
import kotlin.math.max

class BrowseController :
    BaseController<ComposeViewBinding>(),
    FlexibleAdapter.OnItemClickListener,
    FlexibleAdapter.OnItemLongClickListener,
    SourceAdapter.SourceListener,
    RootSearchInterface,
    FloatingSearchInterface,
    BottomSheetController {
    private val preferences: PreferencesHelper = Injekt.get()
    private val extensionManager: ExtensionManager by injectLazy()

    private var adapter: SourceAdapter? = null

    val presenter = SourcePresenter(this)

    private var sourceListState by mutableStateOf(SourceListState(isLoading = true))
    private var cachedSources: List<SourceItem> = emptyList()
    private var cachedLastUsed: SourceItem? = null
    private var sourcesLoaded = false
    private var hasCreatedView = false
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    private var sheetCoordinator: androidx.coordinatorlayout.widget.CoordinatorLayout? = null
    private var extSheet: ExtensionBottomSheet? = null

    private val searchHistory =
        SearchHistoryDelegate(
            controller = this,
            container = { sheetCoordinator ?: binding.composeView },
            recycler = { null },
            extraShouldShow = { !showingExtensions },
            showFilterSnapshots = { true },
            onApplyFilters = { entry ->
                if (entry.query.isBlank()) {
                    openGlobalSearch("", entry)
                } else {
                    pendingFilterEntry = entry
                }
                FilterApplyResult.ALL
            },
            collapseSearchOnSnapshot = false,
        )

    private var pendingFilterEntry: SearchHistoryEntry? = null

    var extQuery = ""
        private set

    var headerHeight = 0

    var showingExtensions = false

    var snackbar: Snackbar? = null

    private var ogRadius = 0f
    private var deviceRadius = 0f to 0f
    private var lastScale = 1f

    init {
        setHasOptionsMenu(true)
    }

    override fun getTitle(): String? = view?.context?.getString(R.string.browse)

    override fun getSearchTitle(): String? = searchTitle(view?.context?.getString(R.string.sources)?.lowercase(Locale.ROOT))

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        val isReturning = hasCreatedView
        hasCreatedView = true
        activity?.let { binding.setOwnersFrom(it) }
        ogRadius = view.resources.getDimension(R.dimen.rounded_radius)
        setupWindowInsets()
        ensureSheet(view.context)
        searchHistory.setUp()
        if (!isReturning) {
            activityBinding?.appBar?.lockYPos = true
        }
        requestFilePermissionsSafe(301, preferences)
        val coordinator = checkNotNull(sheetCoordinator)
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                val shellState = mainShellState
                LaunchedEffect(
                    shellState?.restingBottomPaddingPx,
                    shellState?.bottomBarHiddenProgress,
                    shellState?.bottomNavVisible,
                ) {
                    setBottomPadding()
                }
                val peekExtraBottom = 68.dp
                val contentPadding =
                    rememberShellContentPadding(
                        shellState = shellState,
                        extraBottom = peekExtraBottom,
                    )
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                    )
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    BrowseComposeHost(
                        state = sourceListState,
                        contentPadding = contentPadding,
                        nestedScrollConnection = scrollConnection,
                        sheetCoordinator = coordinator,
                        onSourceClick = { onSourceClick(it) },
                        onPinClick = { onSourcePinClick(it) },
                        onLatestClick = { onSourceLatestClick(it) },
                        onLanguageClick = { onLanguageClick(it) },
                        onLongPress = ::onSourceLongPress,
                        onSwipeHide = ::onSourceSwipeHide,
                    )
                }
            }
        }
        binding.composeView.post {
            val sheet = extSheet
            if (sheet != null) {
                setBottomSheetTabs(if (sheet.sheetBehavior.isCollapsed()) 0f else 1f)
            }
            updateTitleAndMenu()
        }
        presenter.onCreate()
        if (presenter.sourceItems.isNotEmpty()) {
            setSources(presenter.sourceItems, presenter.lastUsedItem)
        }
        setBottomPadding()
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: activityBinding?.appBar?.height ?: 0)
            headerHeight = topPaddingPx
            bottomPaddingPx =
                (activityBinding?.bottomNav?.height ?: systemInsets.bottom) + 58.spToPx
            deviceRadius =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val wInsets = insets.toWindowInsets()
                    val lCorner = wInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                    val rCorner = wInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)
                    (lCorner?.radius?.toFloat() ?: 0f) to (rCorner?.radius?.toFloat() ?: 0f)
                } else {
                    ogRadius to ogRadius
                }
            searchHistory.view?.setContentPadding(top = topPaddingPx, bottom = bottomPaddingPx)
            insets
        }
        binding.composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { binding.composeView.requestApplyInsets() }
    }

    private fun ensureSheet(context: Context) {
        if (sheetCoordinator != null) return
        val coordinator = androidx.coordinatorlayout.widget.CoordinatorLayout(context)
        val sheet =
            LayoutInflater.from(context).inflate(R.layout.extensions_bottom_sheet, coordinator, false)
                as ExtensionBottomSheet
        coordinator.addView(sheet)
        sheetCoordinator = coordinator
        extSheet = sheet
        sheet.onCreate(this)
        sheet.sheetBehavior?.isGestureInsetBottomIgnored = true
        preferences
            .extensionInstaller()
            .asFlow()
            .drop(1)
            .onEach {
                sheet.setCanInstallPrivately(it == ExtensionInstaller.PRIVATE)
            }.launchIn(viewScope)
        sheet.sheetBehavior?.addBottomSheetCallback(
            object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onSlide(
                    bottomSheet: View,
                    progress: Float,
                ) {
                    val oldShow = showingExtensions
                    showingExtensions = progress > 0.92f
                    if (oldShow != showingExtensions) {
                        updateTitleAndMenu()
                        (activity as? MainActivity)?.reEnableBackPressedCallBack()
                    }
                    sheet.apply {
                        if (lastScale != 1f && scaleY != 1f) {
                            val scaleProgress = ((1f - progress) * (1f - lastScale)) + lastScale
                            scaleX = scaleProgress
                            scaleY = scaleProgress
                            for (i in 0 until childCount) {
                                val childView = getChildAt(i)
                                childView.scaleY = scaleProgress
                            }
                        }
                    }
                    sheet.sheetToolbarView.isVisible = true
                    setBottomSheetTabs(max(0f, progress))
                }

                override fun onStateChanged(
                    p0: View,
                    state: Int,
                ) {
                    if (state == BottomSheetBehavior.STATE_SETTLING) {
                        sheet.updatedNestedRecyclers()
                    } else if (state == BottomSheetBehavior.STATE_EXPANDED && sheet.isExpanding) {
                        sheet.updatedNestedRecyclers()
                        sheet.isExpanding = false
                    }

                    sheet.apply {
                        if ((
                                state == BottomSheetBehavior.STATE_COLLAPSED ||
                                    state == BottomSheetBehavior.STATE_EXPANDED ||
                                    state == BottomSheetBehavior.STATE_HIDDEN
                            ) &&
                            scaleY != 1f
                        ) {
                            scaleX = 1f
                            scaleY = 1f
                            pivotY = 0f
                            translationX = 0f
                            for (i in 0 until childCount) {
                                val childView = getChildAt(i)
                                childView.scaleY = 1f
                            }
                            lastScale = 1f
                        }
                    }

                    if (state == BottomSheetBehavior.STATE_EXPANDED ||
                        state == BottomSheetBehavior.STATE_COLLAPSED
                    ) {
                        sheet.sheetBehavior?.isDraggable = true
                        showingExtensions = state == BottomSheetBehavior.STATE_EXPANDED
                        sheet.sheetToolbarView.isVisible = showingExtensions
                        updateTitleAndMenu()
                        if (state == BottomSheetBehavior.STATE_EXPANDED) {
                            sheet.fetchOnlineExtensionsIfNeeded()
                        } else {
                            sheet.shouldCallApi = true
                        }
                    }

                    retainViewMode =
                        if (state == BottomSheetBehavior.STATE_EXPANDED) {
                            RetainViewMode.RETAIN_DETACH
                        } else {
                            RetainViewMode.RELEASE_DETACH
                        }
                    sheet.sheetLayoutView.isClickable = state == BottomSheetBehavior.STATE_COLLAPSED
                    sheet.sheetLayoutView.isFocusable = state == BottomSheetBehavior.STATE_COLLAPSED
                    if (state == BottomSheetBehavior.STATE_COLLAPSED || state == BottomSheetBehavior.STATE_EXPANDED) {
                        setBottomSheetTabs(if (state == BottomSheetBehavior.STATE_COLLAPSED) 0f else 1f)
                    }
                }
            },
        )
        if (showingExtensions) {
            sheet.sheetBehavior?.expand()
        }
        setSheetToolbar()
    }

    private fun updateSheetMenu() {
        val sheet = extSheet ?: return
        sheet.sheetToolbarView.title =
            if (sheet.tabsView.selectedTabPosition != 0) {
                sheet.currentSourceTitle
                    ?: view?.context?.getString(R.string.source_migration)
            } else {
                view?.context?.getString(R.string.extensions)
            }
        val onExtensionTab = sheet.tabsView.selectedTabPosition == 0
        if (sheet.sheetToolbarView.menu
                .findItem(if (onExtensionTab) R.id.action_search else R.id.action_migration_guide) !=
            null
        ) {
            return
        }
        val oldSearchView =
            sheet.sheetToolbarView.menu
                .findItem(R.id.action_search)
                ?.actionView as? SearchView
        oldSearchView?.setOnQueryTextListener(null)
        sheet.sheetToolbarView.menu
            .clear()
        sheet.sheetToolbarView.inflateMenu(
            if (sheet.tabsView.selectedTabPosition == 0) {
                R.menu.extension_main
            } else {
                R.menu.migration_main
            },
        )

        val id =
            when (PreferenceValues.MigrationSourceOrder.fromPreference(preferences)) {
                PreferenceValues.MigrationSourceOrder.Alphabetically -> R.id.action_sort_alpha
                PreferenceValues.MigrationSourceOrder.MostEntries -> R.id.action_sort_largest
                PreferenceValues.MigrationSourceOrder.Obsolete -> R.id.action_sort_obsolete
            }
        sheet.sheetToolbarView.menu
            .findItem(id)
            ?.isChecked = true

        sheet.sheetToolbarView.menu.findItem(R.id.action_search)?.let { searchItem ->
            val searchView = searchItem.actionView as SearchView

            searchView.queryHint = view?.context?.getString(R.string.search_extensions)
            if (extQuery.isNotEmpty()) {
                searchView.setOnQueryTextListener(null)
                searchItem.expandActionView()
                searchView.setQuery(extQuery, true)
                searchView.clearFocus()
            } else {
                searchItem.collapseActionView()
            }
            setOnQueryTextChangeListener(searchView) {
                extQuery = it ?: ""
                extSheet?.drawExtensions()
                true
            }
        }
    }

    private fun setSheetToolbar() {
        val sheet = extSheet ?: return
        sheet.sheetToolbarView.setOnMenuItemClickListener { item ->
            val sorting =
                when (item.itemId) {
                    R.id.action_sort_alpha -> PreferenceValues.MigrationSourceOrder.Alphabetically
                    R.id.action_sort_largest -> PreferenceValues.MigrationSourceOrder.MostEntries
                    R.id.action_sort_obsolete -> PreferenceValues.MigrationSourceOrder.Obsolete
                    else -> null
                }
            if (sorting != null) {
                preferences.migrationSourceOrder().set(sorting.value)
                extSheet?.presenter?.refreshMigrations()
                item.isChecked = true
                return@setOnMenuItemClickListener true
            }
            when (item.itemId) {
                R.id.action_filter -> {
                    router.pushController(ExtensionFilterController().withFadeTransaction())
                }
                R.id.action_migration_guide -> {
                    activity?.openInBrowser(HELP_URL)
                }
                R.id.action_sources_settings -> {
                    router.pushController(SettingsBrowseController().withFadeTransaction())
                }
                R.id.action_ext_repos -> {
                    router.pushController(RepoController().withFadeTransaction())
                }
            }
            return@setOnMenuItemClickListener true
        }
        sheet.sheetToolbarView.setNavigationOnClickListener {
            extSheet?.sheetBehavior?.collapse()
        }
        updateSheetMenu()
    }

    fun updateTitleAndMenu() {
        if (isControllerVisible) {
            val activity = (activity as? MainActivity) ?: return
            activityBinding?.appBar?.isInvisible = showingExtensions
            mainShellState?.appBarVisible = !showingExtensions
            activity.setStatusBarColorTransparent(showingExtensions)
            updateSheetMenu()
        }
    }

    fun setBottomSheetTabs(progress: Float) {
        val sheet = extSheet ?: return
        val bottomSheet = sheet
        val halfStepProgress = (max(0.5f, progress) - 0.5f) * 2
        sheet.tabsView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin =
                (
                    (
                        activityBinding
                            ?.appBar
                            ?.paddingTop
                            ?.minus(9f.dpToPx)
                            ?.plus(toolbarHeight ?: 0) ?: 0f
                    ) * halfStepProgress
                ).toInt()
        }
        sheet.pillView.alpha = (1 - progress) * 0.25f
        sheet.sheetToolbarView.alpha = progress
        if (isControllerVisible) {
            activityBinding?.appBar?.alpha = (1 - progress * 3) + 0.5f
        }

        bottomSheet.updateGradiantBGRadius(
            ogRadius,
            deviceRadius,
            progress,
            sheet.sheetLayoutView,
        )

        val selectedColor =
            ColorUtils.setAlphaComponent(
                bottomSheet.context.getResourceColor(R.attr.tabBarIconColor),
                (progress * 255).toInt(),
            )
        val unselectedColor =
            ColorUtils.setAlphaComponent(
                bottomSheet.context.getResourceColor(R.attr.actionBarTintColor),
                153,
            )
        sheet.pagerView.alpha = progress * 10
        sheet.tabsView.setSelectedTabIndicatorColor(selectedColor)
        sheet.tabsView.setTabTextColors(
            ColorUtils.blendARGB(
                bottomSheet.context.getResourceColor(R.attr.actionBarTintColor),
                unselectedColor,
                progress,
            ),
            ColorUtils.blendARGB(
                bottomSheet.context.getResourceColor(R.attr.actionBarTintColor),
                selectedColor,
                progress,
            ),
        )
    }

    private fun setBottomPadding() {
        val sheet = extSheet ?: return
        val systemBottom = view?.rootWindowInsetsCompat?.getBottomGestureInsets() ?: 0
        val shellState = mainShellState
        val padding =
            if (shellState != null && !shellState.isTablet && shellState.bottomNavVisible) {
                val barPx = shellState.restingBottomPaddingPx
                val visibleBarPx = (barPx * (1f - shellState.bottomBarHiddenProgress)).toInt()
                max(visibleBarPx, systemBottom)
            } else {
                val bottomBar = activityBinding?.bottomNav
                val pad = bottomBar?.translationY?.minus(bottomBar.height) ?: 0f
                max((-pad).toInt(), systemBottom)
            }
        sheet.sheetBehavior?.peekHeight = 68.dpToPx + padding
        sheet.migrationFrameLayout?.binding?.fastScroller?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = padding
        }
        bottomPaddingPx = padding + 68.dpToPx
    }

    override fun showSheet() {
        if (!isBindingInitialized) return
        extSheet?.sheetBehavior?.expand()
    }

    fun updateAllPendingExtensions() {
        if (!isBindingInitialized) return
        extSheet?.updateAllPendingExtensions()
    }

    override fun hideSheet() {
        if (!isBindingInitialized) return
        extSheet?.sheetBehavior?.collapse()
    }

    override fun toggleSheet() {
        val sheet = extSheet ?: return
        if (!sheet.sheetBehavior.isCollapsed()) {
            sheet.sheetBehavior?.collapse()
        } else {
            sheet.sheetBehavior?.expand()
        }
    }

    override fun canStillGoBack(): Boolean = showingExtensions

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
        val sheet = extSheet
        if (showingExtensions && sheet != null && !sheet.canStillGoBack()) {
            sheet.sheetBehavior?.startBackProgress(backEvent)
        }
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        val sheet = extSheet
        if (showingExtensions && sheet != null && !sheet.canStillGoBack()) {
            sheet.sheetBehavior?.updateBackProgress(backEvent)
        } else {
            super.handleOnBackProgressed(backEvent)
        }
    }

    override fun handleOnBackCancelled() {
        val sheet = extSheet
        if (showingExtensions && sheet != null && !sheet.canStillGoBack()) {
            sheet.sheetBehavior?.cancelBackProgress()
        } else {
            super.handleOnBackCancelled()
        }
    }

    override fun handleBack(): Boolean {
        if (showingExtensions) {
            val sheet = extSheet
            if (sheet != null && sheet.canGoBack()) {
                lastScale = sheet.scaleX
                sheet.sheetBehavior?.collapse()
            }
            return true
        }
        return false
    }

    override fun onDestroyView(view: View) {
        adapter = null
        searchHistory.onDestroyView()
        extSheet?.onDestroy()
        extSheet = null
        sheetCoordinator = null
        super.onDestroyView(view)
    }

    override fun onDestroy() {
        super.onDestroy()
        presenter.onDestroy()
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (!type.isPush) {
            extSheet?.updateExtTitle()
            extSheet?.presenter?.refreshExtensions()
            presenter.updateSources()
            if (type.isEnter && isControllerVisible) {
                activityBinding?.appBar?.doOnNextLayout {
                    activityBinding?.appBar?.y = 0f
                    activityBinding?.appBar?.updateAppBarAfterY(null)
                }
                updateSheetMenu()
            }
        }
        if (!type.isEnter) {
            val sheet = extSheet
            sheet?.canExpand = false
            activityBinding?.appBar?.alpha = 1f
            activityBinding?.appBar?.isInvisible = false
            mainShellState?.appBarVisible = true
            sheet?.sheetToolbarView?.menu?.findItem(R.id.action_search)?.let { searchItem ->
                val searchView = searchItem.actionView as SearchView
                searchView.clearFocus()
            }
        } else {
            extSheet?.presenter?.refreshMigrations()
            updateTitleAndMenu()
        }
        setBottomPadding()
    }

    override fun onChangeEnded(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeEnded(handler, type)
        if (type.isEnter) {
            extSheet?.canExpand = true
            setBottomPadding()
            updateTitleAndMenu()
        }
    }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        if (!isBindingInitialized) return
        extSheet?.presenter?.refreshExtensions()
        extSheet?.presenter?.refreshMigrations()
        setBottomPadding()
        if (showingExtensions) {
            updateSheetMenu()
        }
    }

    override fun onItemClick(
        view: View,
        position: Int,
    ): Boolean {
        val item = cachedSources.getOrNull(position) ?: return false
        openCatalogue(item.source, BrowseSourceController(item.source))
        return false
    }

    override fun onItemLongClick(position: Int) {
        val item = cachedSources.getOrNull(position) ?: return
        uninstallExtensionForSource(item.source)
    }

    private fun uninstallExtensionForSource(source: CatalogueSource) {
        val extension =
            extensionManager.installedExtensionsFlow.value.find { it.sources.any { s -> s.id == source.id } } ?: return
        extensionManager.uninstallExtension(extension.pkgName)
    }

    fun hideCatalogue(position: Int) {
        val source = cachedSources.getOrNull(position)?.source ?: return
        hideCatalogue(source)
    }

    fun hideCatalogue(source: CatalogueSource) {
        val current = preferences.hiddenSources().get()
        preferences.hiddenSources().set(current + source.id.toString())

        presenter.updateSources()

        snackbar =
            view?.snack(R.string.source_hidden, Snackbar.LENGTH_INDEFINITE) {
                anchorView = extSheet ?: binding.composeView
                setAction(R.string.undo) {
                    val newCurrent = preferences.hiddenSources().get()
                    preferences.hiddenSources().set(newCurrent - source.id.toString())
                    presenter.updateSources()
                }
            }
        (activity as? MainActivity)?.setUndoSnackBar(snackbar)
    }

    private fun pinCatalogue(
        source: Source,
        isPinned: Boolean,
    ) {
        val current = preferences.pinnedCatalogues().get()
        if (isPinned) {
            preferences.pinnedCatalogues().set(current - source.id.toString())
        } else {
            preferences.pinnedCatalogues().set(current + source.id.toString())
        }

        presenter.updateSources()
    }

    override fun onPinClick(position: Int) {
        val item = cachedSources.getOrNull(position) ?: return
        val isPinned =
            item.isPinned ?: item.header?.code?.equals(SourcePresenter.PINNED_KEY)
                ?: false
        pinCatalogue(item.source, isPinned)
    }

    override fun onLatestClick(position: Int) {
        val item = cachedSources.getOrNull(position) ?: return
        openCatalogue(item.source, BrowseSourceController(item.source, useLatest = true))
    }

    private fun sourceForUi(ui: BrowseSourceUi): CatalogueSource? =
        cachedSources.firstOrNull { it.source.id == ui.id }?.source
            ?: presenter.sources.firstOrNull { it.id == ui.id }

    private fun onSourceClick(ui: BrowseSourceUi) {
        val source = sourceForUi(ui) ?: return
        openCatalogue(source, BrowseSourceController(source))
    }

    private fun onSourcePinClick(ui: BrowseSourceUi) {
        val source = sourceForUi(ui) ?: return
        pinCatalogue(source, ui.isPinned)
    }

    private fun onSourceLatestClick(ui: BrowseSourceUi) {
        val source = sourceForUi(ui) ?: return
        openCatalogue(source, BrowseSourceController(source, useLatest = true))
    }

    private fun onSourceLongPress(ui: BrowseSourceUi) {
        val source = sourceForUi(ui) ?: return
        uninstallExtensionForSource(source)
    }

    private fun onSourceSwipeHide(ui: BrowseSourceUi) {
        val source = sourceForUi(ui) ?: return
        hideCatalogue(source)
    }

    private fun onLanguageClick(
        @Suppress("UNUSED_PARAMETER") section: SourceLanguageSectionUi,
    ) {
        router.pushController(SettingsSourcesController().withFadeTransaction())
    }

    private fun openCatalogue(
        source: CatalogueSource,
        controller: BrowseSourceController,
    ) {
        if (!isIncognitoModeForSource(source.id, preferences)) {
            preferences.lastUsedCatalogueSource().set(source.id)
            if (source !is LocalSource) {
                val list = preferences.lastUsedSources().get().toMutableSet()
                list.removeAll { it.startsWith("${source.id}:") }
                list.add("${source.id}:${Date().time}")
                val sortedList =
                    list
                        .filter { it.split(":").size == 2 }
                        .sortedByDescending { it.split(":").last().toLong() }
                preferences
                    .lastUsedSources()
                    .set(sortedList.take(2).toSet())
            }
        }
        router.pushController(controller.withFadeTransaction())
    }

    override fun expandSearch() {
        if (showingExtensions) {
            extSheet?.sheetBehavior?.collapse()
        } else {
            activityBinding
                ?.searchToolbar
                ?.menu
                ?.findItem(R.id.action_search)
                ?.expandActionView()
        }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.catalogue_main, menu)

        val searchView = activityBinding?.searchToolbar?.searchView

        activityBinding?.searchToolbar?.searchQueryHint = view?.context?.getString(R.string.global_search)

        setOnQueryTextChangeListener(
            searchView,
            true,
            onTextChange = { searchHistory.setVisible(it.isNullOrBlank()) },
        ) {
            if (!it.isNullOrBlank()) performGlobalSearch(it)
            true
        }
    }

    private fun performGlobalSearch(query: String) {
        if (!searchHistory.consumeSuppressSave()) {
            preferences.addToSearchHistory(query)
        }
        searchHistory.setVisible(false)
        val entry = pendingFilterEntry
        pendingFilterEntry = null
        openGlobalSearch(query, entry)
    }

    private fun openGlobalSearch(
        query: String,
        entry: SearchHistoryEntry? = null,
    ) {
        val controller = GlobalSearchController(query)
        if (entry != null && entry.filters.isNotEmpty()) {
            controller.presenter.stageFilters(entry.filters, entry.sourceId)
        }
        router.pushController(controller.withFadeTransaction())
    }

    override fun onActionViewExpand(item: MenuItem?) = searchHistory.onActionViewExpand(item)

    override fun onActionViewCollapse(item: MenuItem?) = searchHistory.onActionViewCollapse(item)

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_filter -> {
                router.pushController(SettingsSourcesController().withFadeTransaction())
            }
            R.id.action_migration_guide -> {
                activity?.openInBrowser(HELP_URL)
            }
            R.id.action_sources_settings -> {
                router.pushController(SettingsBrowseController().withFadeTransaction())
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    fun setSources(
        sources: List<IFlexible<*>>,
        lastUsed: SourceItem?,
    ) {
        cachedSources = sources.filterIsInstance<SourceItem>()
        cachedLastUsed = lastUsed
        sourcesLoaded = true
        rebuildSourceState()
        if (isControllerVisible) {
            activityBinding?.appBar?.lockYPos = false
        }
    }

    fun setLastUsedSource(item: SourceItem?) {
        cachedLastUsed = item
        rebuildSourceState()
    }

    private fun rebuildSourceState() {
        if (!isBindingInitialized) return
        sourceListState =
            buildSourceListState(
                context = binding.composeView.context,
                sources = cachedSources,
                lastUsed = cachedLastUsed,
                enabledLanguages = preferences.enabledLanguages().get(),
                extensionManager = extensionManager,
                isLoading = !sourcesLoaded,
            )
    }

    @Parcelize
    data class SmartSearchConfig(
        val origTitle: String,
        val origMangaId: Long,
    ) : Parcelable

    companion object {
        const val HELP_URL = "https://mihon.app/docs/guides/source-migration"
    }
}
