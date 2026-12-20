package app.akaread.ui.source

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import app.akaread.R
import app.akaread.data.preference.PreferenceValues
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionManager
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.presentation.browse.BrowseSourceUi
import app.akaread.presentation.browse.SourceLanguageSectionUi
import app.akaread.presentation.browse.SourceListState
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.isIncognitoModeForSource
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.extension.ExtensionBottomSheet
import app.akaread.ui.extension.ExtensionFilterController
import app.akaread.ui.main.BottomSheetController
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.RootSearchInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.source.browse.compose.ComposeViewBinding
import app.akaread.ui.source.browse.compose.createComposeViewBinding
import app.akaread.ui.source.browse.compose.setOwnersFrom
import app.akaread.ui.setting.SettingsBrowseController
import app.akaread.ui.setting.SettingsSourcesController
import app.akaread.ui.source.browse.BrowseSourceController
import app.akaread.ui.source.browse.repos.RepoController
import app.akaread.ui.source.compose.BrowseComposeHost
import app.akaread.ui.source.compose.buildSourceListState
import app.akaread.ui.source.globalsearch.GlobalSearchController
import app.akaread.ui.source.searchhistory.FilterApplyResult
import app.akaread.ui.source.searchhistory.SearchHistoryDelegate
import app.akaread.ui.source.searchhistory.SearchHistoryEntry
import app.akaread.ui.source.searchhistory.addToSearchHistory
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getBottomGestureInsets
import app.akaread.util.system.launchUI
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.system.spToPx
import app.akaread.util.view.activityBinding
import app.akaread.util.view.collapse
import app.akaread.util.view.expand
import app.akaread.util.view.fullAppBarHeight
import app.akaread.util.view.isCollapsed
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.requestApplyInsetsWhenAttached
import app.akaread.util.view.requestFilePermissionsSafe
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.snack
import app.akaread.util.view.toolbarHeight
import app.akaread.util.view.updateGradiantBGRadius
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.parcelize.Parcelize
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
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    private var adapter: SourceAdapter? = null

    val presenter = SourcePresenter(this)

    private var sourceListState by mutableStateOf(cachedUiState ?: SourceListState(isLoading = true))
    private var cachedSources: List<SourceItem> = emptyList()
    private var cachedLastUsed: SourceItem? = null
    private var sourcesLoaded = false
    private var hasCreatedView = false
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var sheetSlideProgress by mutableFloatStateOf(0f)
    private var sheetOverlayActive by mutableStateOf(false)

    private var sheetCoordinator: androidx.coordinatorlayout.widget.CoordinatorLayout? = null
    private var extSheet: ExtensionBottomSheet? = null

    private val searchHistory =
        SearchHistoryDelegate(
            controller = this,
            container = { binding.container },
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
        retainViewMode = RetainViewMode.RETAIN_DETACH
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
        if (showingExtensions) {
            attachExtensionsSheetOverlay()
        }
        presenter.onCreate()
        if (presenter.sourceItems.isNotEmpty()) {
            setSources(presenter.sourceItems, presenter.lastUsedItem)
        }
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                val shellState = mainShellState
                LaunchedEffect(
                    shellState?.restingTopPaddingPx,
                    shellState?.restingBottomPaddingPx,
                    shellState?.bottomBarHiddenProgress,
                    shellState?.bottomNavVisible,
                ) {
                    setBottomPadding()
                }
                val peekExtraBottom = 68.dp
                val restingBottomDp = with(density) { (shellState?.restingBottomPaddingPx ?: 0).toDp() }
                val contentPadding =
                    rememberShellContentPadding(
                        shellState = shellState,
                        extraBottom = peekExtraBottom,
                    )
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
                val sheet = extSheet
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    BrowseComposeHost(
                        state = sourceListState,
                        shellState = shellState,
                        contentPadding = contentPadding,
                        restingBottomPadding = restingBottomDp,
                        bottomBarHiddenProgressProvider = { shellState?.bottomBarHiddenProgress ?: 0f },
                        showExtensionsPeekBar = !sheetOverlayActive,
                        selectedSheetTab = sheet?.selectedOuterTab ?: 0,
                        extensionUpdateBadgeCount = sheet?.extensionUpdateBadgeCount ?: 0,
                        onOpenExtensionsSheet = { tabIndex ->
                            openExtensionsSheet(tabIndex)
                        },
                        nestedScrollConnection = scrollConnection,
                        listState = listState,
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
        extSheet?.let { sheet ->
            setBottomSheetTabs(if (sheet.sheetBehavior.isCollapsed()) 0f else 1f)
        }
        if (activity != null) {
            updateTitleAndMenu()
        }
        setBottomPadding()
    }

    private fun setupWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx =
                mainShellState?.restingTopPaddingPx?.takeIf { it > 0 }
                    ?: (systemInsets.top + (fullAppBarHeight ?: activityBinding?.appBar?.height ?: 0))
            headerHeight = topPaddingPx
            bottomPaddingPx =
                (
                    mainShellState?.restingBottomPaddingPx?.takeIf { it > 0 }
                        ?: activityBinding?.bottomNav?.height
                        ?: systemInsets.bottom
                ) + 58.spToPx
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
        sheet.sheetBehavior?.isFitToContents = true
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
                    if (!sheet.sheetToolbarView.isVisible) {
                        sheet.sheetToolbarView.isVisible = true
                    }
                    if (progress > 0.05f && mainShellState?.appBarScrollProgress != 0f) {
                        recordAppBarScrollProgress(0f)
                        recordBottomBarHiddenProgress(0f)
                    }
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
                        sheet.sheetToolbarView.isInvisible = !showingExtensions
                        updateTitleAndMenu()
                        (activity as? MainActivity)?.reEnableBackPressedCallBack()
                        if (state == BottomSheetBehavior.STATE_EXPANDED) {
                            recordAppBarScrollProgress(0f)
                            recordBottomBarHiddenProgress(0f)
                            sheet.fetchOnlineExtensionsIfNeeded()
                        }
                    }

                    sheet.sheetLayoutView.isClickable = state == BottomSheetBehavior.STATE_COLLAPSED
                    sheet.sheetLayoutView.isFocusable = state == BottomSheetBehavior.STATE_COLLAPSED
                    if (state == BottomSheetBehavior.STATE_COLLAPSED || state == BottomSheetBehavior.STATE_EXPANDED) {
                        setBottomSheetTabs(if (state == BottomSheetBehavior.STATE_COLLAPSED) 0f else 1f)
                        if (state == BottomSheetBehavior.STATE_COLLAPSED) {
                            detachExtensionsSheetOverlay()
                        }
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
            val searchView = searchItem.actionView as? SearchView ?: return@let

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
            activityBinding?.appBar?.isInvisible = false
            mainShellState?.appBarVisible = true
            activity.setStatusBarColorTransparent(false)
            if (showingExtensions) {
                mainShellState?.let { shell ->
                    shell.sheetBackdropAnimate = false
                    shell.sheetBackdropAlpha = 1f
                    shell.onSheetBackdropClick = { hideSheet() }
                }
            } else if (sheetSlideProgress <= 0.001f) {
                mainShellState?.clearSheetBackdrop()
            }
            updateSheetMenu()
        }
    }

    fun setBottomSheetTabs(progress: Float) {
        val sheet = extSheet ?: return
        val clamped = progress.coerceIn(0f, 1f)
        sheetSlideProgress = clamped
        val halfStepProgress = (max(0.5f, clamped) - 0.5f) * 2f
        val statusTopPx =
            mainShellState?.statusBarHeightPx?.takeIf { it > 0 }
                ?: view?.rootWindowInsetsCompat?.getInsets(WindowInsetsCompat.Type.statusBars())?.top
                ?: activityBinding?.appBar?.paddingTop
                ?: 0
        val targetTopMargin =
            (statusTopPx - 9f.dpToPx + (toolbarHeight ?: 56.dpToPx))
                .toInt()
                .coerceAtLeast(0)
        val composeTabs = sheet.composeTabsView
        val currentTopMargin = (composeTabs.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        if (currentTopMargin != targetTopMargin) {
            composeTabs.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = targetTopMargin
            }
        }
        val offsetY = -targetTopMargin * (1f - halfStepProgress)
        composeTabs.translationY = offsetY
        sheet.sheetToolbarView.translationY = offsetY
        sheet.pagerView.translationY = offsetY
        sheet.pillView.alpha = (1f - clamped) * 0.25f
        sheet.sheetToolbarView.alpha = clamped
        sheet.updateGradiantBGRadius(
            ogRadius,
            deviceRadius,
            clamped,
            sheet.sheetLayoutView,
        )
        if (isControllerVisible) {
            mainShellState?.let { shell ->
                shell.sheetBackdropAnimate = false
                shell.sheetBackdropAlpha = clamped
                shell.onSheetBackdropClick = if (clamped > 0.05f) ({ hideSheet() }) else null
                shell.requestBlurRefresh()
            }
        }
        sheet.pagerView.alpha = (clamped * 10f).coerceIn(0f, 1f)
    }

    private fun openExtensionsSheet(tabIndex: Int? = null) {
        if (!isBindingInitialized) return
        val sheet = extSheet ?: return
        recordAppBarScrollProgress(0f)
        recordBottomBarHiddenProgress(0f)
        setBottomPadding()
        if (tabIndex != null) {
            sheet.selectOuterTab(tabIndex)
        }
        sheet.fetchOnlineExtensionsIfNeeded()
        if (showingExtensions && sheetOverlayActive) {
            sheet.sheetToolbarView.isVisible = true
            updateTitleAndMenu()
            return
        }
        sheet.sheetBehavior?.state = BottomSheetBehavior.STATE_COLLAPSED
        setBottomSheetTabs(0f)
        attachExtensionsSheetOverlay()
        val coordinator = sheetCoordinator ?: return
        coordinator.doOnLayout {
            coordinator.post {
                sheet.sheetToolbarView.isVisible = true
                sheet.sheetBehavior?.expand()
            }
        }
    }

    private fun attachExtensionsSheetOverlay() {
        val coordinator = sheetCoordinator ?: return
        sheetOverlayActive = true
        mainShellState?.setSheetOverlay(this) {
            AndroidView(
                factory = {
                    (coordinator.parent as? ViewGroup)?.removeView(coordinator)
                    coordinator
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    private fun detachExtensionsSheetOverlay() {
        sheetOverlayActive = false
        mainShellState?.clearSheetOverlay(this)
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
        shellState?.restingTopPaddingPx?.takeIf { it > 0 }?.let {
            topPaddingPx = it
            headerHeight = it
        }
        bottomPaddingPx = padding + 68.dpToPx
        searchHistory.view?.setContentPadding(top = topPaddingPx, bottom = bottomPaddingPx)
    }

    override fun showSheet() {
        openExtensionsSheet()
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
        if (showingExtensions || !sheet.sheetBehavior.isCollapsed()) {
            sheet.sheetBehavior?.collapse()
        } else {
            openExtensionsSheet()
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
        detachExtensionsSheetOverlay()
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
            detachExtensionsSheetOverlay()
            val sheet = extSheet
            sheet?.canExpand = false
            activityBinding?.appBar?.alpha = 1f
            activityBinding?.appBar?.isInvisible = false
            mainShellState?.appBarVisible = true
            sheet?.sheetToolbarView?.menu?.findItem(R.id.action_search)?.let { searchItem ->
                val searchView = searchItem.actionView as? SearchView
                searchView?.clearFocus()
            }
        } else {
            if (showingExtensions) {
                attachExtensionsSheetOverlay()
                sheetCoordinator?.doOnLayout {
                    extSheet?.sheetToolbarView?.isVisible = true
                    setBottomSheetTabs(1f)
                    updateTitleAndMenu()
                }
            }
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

        val undoAction = {
            val newCurrent = preferences.hiddenSources().get()
            preferences.hiddenSources().set(newCurrent - source.id.toString())
            presenter.updateSources()
        }
        val context = view?.context
        val hostState = mainShellState?.snackbarHostState
        if (hostState != null && context != null) {
            snackbar?.dismiss()
            hostState.currentSnackbarData?.dismiss()
            viewScope.launchUI {
                val result =
                    hostState.showSnackbar(
                        message = context.getString(R.string.source_hidden),
                        actionLabel = context.getString(R.string.undo),
                        duration = SnackbarDuration.Long,
                    )
                if (result == SnackbarResult.ActionPerformed) {
                    undoAction()
                }
            }
        } else {
            snackbar?.dismiss()
            snackbar =
                view?.snack(R.string.source_hidden, Snackbar.LENGTH_INDEFINITE) {
                    setAction(R.string.undo) {
                        undoAction()
                    }
                }
            (activity as? MainActivity)?.setUndoSnackBar(snackbar)
        }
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
        val next =
            buildSourceListState(
                context = binding.composeView.context,
                sources = cachedSources,
                lastUsed = cachedLastUsed,
                enabledLanguages = preferences.enabledLanguages().get(),
                extensionManager = extensionManager,
                isLoading = !sourcesLoaded,
            )
        sourceListState = next
        if (sourcesLoaded) {
            val hasContent =
                next.lastUsed != null ||
                    next.pinned.isNotEmpty() ||
                    next.sections.any { it.sources.isNotEmpty() }
            cachedUiState =
                if (hasContent) {
                    sanitizeSourceListStateForCache(next)
                } else {
                    null
                }
        }
    }

    @Parcelize
    data class SmartSearchConfig(
        val origTitle: String,
        val origMangaId: Long,
    ) : Parcelable

    companion object {
        const val HELP_URL = "https://mihon.app/docs/guides/source-migration"

        @Volatile
        private var cachedUiState: SourceListState? = null

        fun clearCachedUiState() {
            cachedUiState = null
        }
    }
}

internal fun sanitizeSourceListStateForCache(state: SourceListState): SourceListState =
    state.copy(
        isLoading = false,
        query = "",
        emptyText = null,
    )
