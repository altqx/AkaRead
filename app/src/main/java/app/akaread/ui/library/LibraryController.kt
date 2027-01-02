package app.akaread.ui.library

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.doOnLayout
import androidx.core.view.isGone
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import androidx.recyclerview.widget.RecyclerView
import app.akaread.di.AppGraph
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.github.florent37.viewtooltip.ViewTooltip
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.R
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.MassDownloadGuard
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.databinding.MarkReadStatusDialogBinding
import app.akaread.presentation.library.LibraryScreen
import app.akaread.presentation.library.LibrarySelectionAction
import app.akaread.presentation.library.LibrarySelectionState
import app.akaread.presentation.library.LibraryUiState
import app.akaread.presentation.library.MangaItemUi
import app.akaread.source.LocalSource
import app.akaread.ui.base.BulkDownloadOption
import app.akaread.ui.base.MaterialMenuSheet
import app.akaread.ui.base.MiniSearchView
import app.akaread.ui.base.SelectionRangeHelper
import app.akaread.ui.base.SelectionState
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.category.CategoryController
import app.akaread.ui.category.ManageCategoryDialog
import app.akaread.ui.library.LibraryGroup.BY_DEFAULT
import app.akaread.ui.library.compose.LibraryComposeBinding
import app.akaread.ui.library.compose.LibraryComposeStateHolder
import app.akaread.ui.library.compose.buildLibraryUiState
import app.akaread.ui.library.compose.createLibraryComposeBinding
import app.akaread.ui.library.compose.setOwnersFrom
import app.akaread.ui.library.display.TabbedLibraryDisplaySheet
import app.akaread.ui.library.filter.FilterBottomSheet
import androidx.biometric.BiometricPrompt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.fragment.app.FragmentActivity
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.ui.library.search.compose.LibrarySearchFieldOption
import app.akaread.ui.library.search.compose.LibrarySearchFilterSheetContent
import app.akaread.ui.library.search.compose.SearchCombinator
import app.akaread.ui.library.smart.CategoryPrivacyFlags
import app.akaread.ui.library.smart.CategoryTreeBuilder
import app.akaread.ui.library.smart.CategoryTreePickerSheetContent
import app.akaread.util.system.AuthenticatorUtil
import app.akaread.util.system.AuthenticatorUtil.isAuthenticationSupported
import app.akaread.util.system.AuthenticatorUtil.startAuthentication
import app.akaread.ui.main.BottomSheetController
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.RootSearchInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.migration.manga.design.PreMigrationController
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.source.globalsearch.GlobalSearchController
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.isLocal
import app.akaread.util.lang.toNormalized
import app.akaread.util.moveCategories
import app.akaread.util.system.addCheckBoxPrompt
import app.akaread.util.system.disableItems
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.getResourceDrawable
import app.akaread.util.system.isImeVisible
import app.akaread.util.system.isPromptChecked
import app.akaread.util.system.launchUI
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.view.activityBinding
import app.akaread.util.view.collapse
import app.akaread.util.view.expand
import app.akaread.util.view.fullAppBarHeight
import app.akaread.util.view.getItemView
import app.akaread.util.view.hide
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.isExpanded
import app.akaread.util.view.isHidden
import app.akaread.util.view.isSettling
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.snack
import app.akaread.util.view.withFadeTransaction
import app.akaread.widget.ComposeAnchoredDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

open class LibraryController(
    bundle: Bundle? = null,
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) : BaseCoroutineController<LibraryComposeBinding, LibraryPresenter>(bundle),
    ActionMode.Callback,
    FlexibleAdapter.OnItemClickListener,
    FlexibleAdapter.OnItemLongClickListener,
    FlexibleAdapter.OnItemMoveListener,
    LibraryCategoryAdapter.LibraryListener,
    BottomSheetController,
    RootSearchInterface,
    FloatingSearchInterface {
    init {
        setHasOptionsMenu(true)
        retainViewMode = RetainViewMode.RETAIN_DETACH
    }

    private var activeCategory: Int = preferences.lastUsedCategory().get()
    private var lastUsedCategory: Int = preferences.lastUsedCategory().get()
    private var lastUsedCategoryAtTop: Boolean = preferences.lastUsedCategoryAtTop().get()

    private var justStarted = true

    private var actionMode: ActionMode? = null

    private var libraryLayout: Int = preferences.libraryLayout().get()

    var singleCategory: Boolean =
        if (this is FilteredLibraryController) {
            false
        } else {
            (cachedUiState?.categories?.size ?: 0) <= 1
        }
        private set
    var hopperAnimation: ValueAnimator? = null
    var catGestureDetector: GestureDetector? = null

    private var query = ""

    val isSubClass: Boolean
        get() = this is FilteredLibraryController

    protected open val pullRefreshEnabled: Boolean
        get() = true

    private val selectedMangas = mutableSetOf<Manga>()

    private var lastClickPosition = -1
    private var lastClickCategoryIndex = -1
    private val unlockedCategoryIds = mutableSetOf<Int>()
    private var showCategoryTreePicker by mutableStateOf(false)

    private var lastItemPosition: Int? = null
    private var lastItem: IFlexible<*>? = null

    override var presenter = LibraryPresenter()

    private var observeLater: Boolean = false
    var searchItem = SearchGlobalItem()

    var snack: Snackbar? = null
        set(value) {
            field = value
            trackSnackbarOffset(value)
        }
    private var snackbarBottomOffsetPx by mutableIntStateOf(0)
    var displaySheet: TabbedLibraryDisplaySheet? = null

    private var hasExpanded = false

    val hasActiveFilters: Boolean
        get() = presenter.hasActiveFilters

    private val composeHolder =
        LibraryComposeStateHolder(
            initialState =
                if (this is FilteredLibraryController) {
                    LibraryUiState(isLoading = true)
                } else {
                    cachedUiState ?: LibraryUiState(isLoading = true)
                },
        )
    private var currentCategoryName: String =
        if (this is FilteredLibraryController) {
            ""
        } else {
            cachedUiState?.selectedCategory?.name.orEmpty()
        }
    private var hasReceivedLibraryUpdate = false
    private var isRefreshingCompose = false
    private var scrollToTopToken = 0
    private var currentPageAtTop = true
    private var currentPageScrolling = false
    private var imeVisible = false
    private var hopperVisibleState by mutableStateOf(true)
    private var groupTypeState by mutableIntStateOf(presenter.groupType)
    private var rebuildJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var categoryPersistJob: Job? = null
    private var notificationPromptShown = false

    private val sourceIconCache by lazy {
        LibrarySourceIconCache(presenter.sourceManager) { rebuildUiState() }
    }

    var hopperGravity: Int = preferences.hopperGravity().get()
        set(value) {
            field = value
            rebuildUiState()
        }

    private var filterTooltip: ViewTooltip? = null
    var hasMovedHopper = preferences.shownHopperSwipeTutorial().get()
    private var shouldScrollToTop = false
    private val showCategoryInTitle
        get() = preferences.showCategoryInTitle().get() && presenter.showAllCategories

    override val mainRecycler: RecyclerView?
        get() = null
    var isPoppingIn = false
    var tempItems: List<LibraryItem>? = null

    private var isFindingDownloads = false

    private var showAllCategoriesView: ImageView? = null

    private var pendingTokenRange: IntRange? = null
    private var tokenBackspaceWatcher: TextWatcher? = null

    private var filterJob: Job? = null

    override fun getTitle(): String? {
        setSubtitle()
        return view?.context?.getString(R.string.library)
    }

    override fun getSearchTitle(): String? {
        setSubtitle()
        return searchTitle(
            if (preferences.showLibrarySearchSuggestions().get() &&
                preferences.librarySearchSuggestion().get().isNotBlank()
            ) {
                "\"${preferences.librarySearchSuggestion().get()}\""
            } else {
                view?.context?.getString(R.string.your_library)?.lowercase(Locale.ROOT)
            },
        )
    }

    val cb =
        object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
            override fun onStart(
                animation: WindowInsetsAnimationCompat,
                bounds: WindowInsetsAnimationCompat.BoundsCompat,
            ): WindowInsetsAnimationCompat.BoundsCompat {
                updateHopperY()
                return bounds
            }

            override fun onProgress(
                insets: WindowInsetsCompat,
                runningAnimations: List<WindowInsetsAnimationCompat>,
            ): WindowInsetsCompat {
                updateHopperY(insets)
                return insets
            }

            override fun onEnd(animation: WindowInsetsAnimationCompat) {
                updateHopperY()
            }
        }

    private fun computeHopperVisible(): Boolean =
        !imeVisible &&
            (!preferences.autohideHopper().get() || !currentPageScrolling || currentPageAtTop)

    private fun updateHopperVisibleState() {
        val next = computeHopperVisible()
        if (hopperVisibleState != next) {
            hopperVisibleState = next
        }
    }

    private fun trackSnackbarOffset(snackbar: Snackbar?) {
        if (snackbar == null) {
            snackbarBottomOffsetPx = 0
            return
        }
        val snackView = snackbar.view
        val updateOffset: () -> Unit = {
            if (snack === snackbar) {
                val lp = snackView.layoutParams as? ViewGroup.MarginLayoutParams
                val bottomMargin = lp?.bottomMargin ?: 0
                snackbarBottomOffsetPx =
                    if (snackView.height > 0) {
                        snackView.height + bottomMargin
                    } else {
                        0
                    }
            }
        }
        val layoutListener =
            View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                updateOffset()
            }
        snackView.addOnLayoutChangeListener(layoutListener)
        snackbar.addCallback(
            object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                override fun onShown(transientBottomBar: Snackbar?) {
                    updateOffset()
                }

                override fun onDismissed(
                    transientBottomBar: Snackbar?,
                    event: Int,
                ) {
                    snackView.removeOnLayoutChangeListener(layoutListener)
                    if (snack === snackbar) {
                        snackbarBottomOffsetPx = 0
                    }
                }
            },
        )
        snackView.post(updateOffset)
    }

    private fun setRefreshing(refresh: Boolean) {
        val next = refresh && pullRefreshEnabled
        isRefreshingCompose = next
        if (isBindingInitialized && composeHolder.uiState.isRefreshing != next) {
            composeHolder.uiState = composeHolder.uiState.copy(isRefreshing = next)
        }
    }

    private fun rebuildUiState() {
        if (!isBindingInitialized) return
        if (!hasReceivedLibraryUpdate && presenter.categories.isEmpty() && !composeHolder.uiState.isLoading && query.isBlank()) {
            return
        }
        searchDebounceJob?.cancel()
        searchDebounceJob = null
        val context = (view?.context ?: binding.root.context).applicationContext
        val querySnapshot = query
        val selectedIdsSnapshot =
            if (selectedMangas.isEmpty()) {
                emptySet()
            } else {
                selectedMangas.mapNotNullTo(HashSet(selectedMangas.size)) { it.id }
            }
        val selectionActiveSnapshot = selectedMangas.isNotEmpty()
        val activeCategorySnapshot = activeCategory
        val hopperGravitySnapshot = hopperGravity
        val hopperVisibleSnapshot = computeHopperVisible()
        if (hopperVisibleState != hopperVisibleSnapshot) {
            hopperVisibleState = hopperVisibleSnapshot
        }
        val isLoadingSnapshot = !hasReceivedLibraryUpdate
        val isRefreshingSnapshot = isRefreshingCompose
        val refreshEnabledSnapshot = pullRefreshEnabled
        val scrollToTopTokenSnapshot = scrollToTopToken
        val showGlobalSearchSnapshot = !isSubClass && querySnapshot.isNotBlank()
        val showSourceBadge = preferences.sourceBadge().get()
        val iconCacheSnapshot = if (showSourceBadge) sourceIconCache else null
        val showCategoryRefreshSnapshot = !isSubClass
        val isIndexingDownloadsSnapshot = presenter.isDownloadCacheInitializing.value
        val uiSnapshot = presenter.snapshotForUi()

        rebuildJob?.cancel()
        rebuildJob =
            viewScope.launch {
                val mappedBase =
                    withContext(Dispatchers.Default) {
                        val resolvedItemsSnapshot =
                            uiSnapshot.categories.map { category ->
                                resolveItemsForCategory(
                                    categoryId = category.id ?: Int.MIN_VALUE,
                                    sectionedItems = uiSnapshot.sectionedItems,
                                    hiddenItemsByCategory = uiSnapshot.hiddenItemsByCategory,
                                )
                            }
                        val itemCountsSnapshot =
                            uiSnapshot.categories.map { category ->
                                resolveItemCountForCategory(
                                    categoryId = category.id ?: Int.MIN_VALUE,
                                    sectionedItems = uiSnapshot.sectionedItems,
                                )
                            }
                        buildLibraryUiState(
                            presenter = presenter,
                            preferences = preferences,
                            context = context,
                            query = querySnapshot,
                            selectedIds = selectedIdsSnapshot,
                            selectionActive = selectionActiveSnapshot,
                            activeCategoryOrder = activeCategorySnapshot,
                            hopperGravityValue = hopperGravitySnapshot,
                            hopperVisible = hopperVisibleSnapshot,
                            isLoading = isLoadingSnapshot,
                            isRefreshing = isRefreshingSnapshot,
                            refreshEnabled = refreshEnabledSnapshot,
                            scrollToTopToken = scrollToTopTokenSnapshot,
                            showGlobalSearch = showGlobalSearchSnapshot,
                            sourceIconCache = iconCacheSnapshot,
                            showCategoryRefresh = showCategoryRefreshSnapshot,
                            isIndexingDownloads = isIndexingDownloadsSnapshot,
                            categoriesSnapshot = uiSnapshot.categories,
                            resolvedItemsSnapshot = resolvedItemsSnapshot,
                            itemCountsSnapshot = itemCountsSnapshot,
                            hasActiveFiltersSnapshot = uiSnapshot.hasActiveFilters,
                            currentCategorySnapshot = uiSnapshot.currentCategory,
                        )
                    }
                if (!isBindingInitialized) return@launch
                val mapped = mappedBase.copy(isRefreshing = isRefreshingCompose)
                val prev = composeHolder.uiState
                val viewChanged =
                    groupTypeState != uiSnapshot.groupType ||
                        prev.displayMode != mapped.displayMode ||
                        prev.useCategoryTabs != mapped.useCategoryTabs ||
                        prev.useStaggeredGrid != mapped.useStaggeredGrid ||
                        prev.categories.size != mapped.categories.size ||
                        prev.isLoading != mapped.isLoading
                groupTypeState = uiSnapshot.groupType
                composeHolder.uiState = mapped
                mapped.selectedCategory?.let { currentCategoryName = it.name }
                if (viewChanged) {
                    mainShellState?.requestBlurRefresh()
                }
                if (!isSubClass && hasReceivedLibraryUpdate && querySnapshot.isBlank()) {
                    updateCachedUiState(mapped, uiSnapshot.hasActiveFilters)
                }
            }
    }

    open fun updateHopperY(windowInsets: WindowInsetsCompat? = null) {
        if (!isBindingInitialized) return
        val view = view ?: return
        val insets = windowInsets ?: view.rootWindowInsetsCompat
        val ime =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets?.isImeVisible() == true
        if (ime != imeVisible) {
            imeVisible = ime
            updateHopperVisibleState()
        }
    }

    fun resetHopperY() {
        currentPageAtTop = true
        currentPageScrolling = false
        updateHopperVisibleState()
    }

    fun hideHopper(hide: Boolean) {
        preferences.hideHopper().set(hide)
        rebuildUiState()
    }

    private fun applyFilterSheetTranslation(hiddenProgress: Float) {
        if (!isBindingInitialized) return
        val shellState = (if (!isSubClass) mainShellState else null) ?: return
        val systemBottom = view?.rootWindowInsetsCompat?.getInsets(systemBars())?.bottom ?: 0
        val restingBarPx =
            if (!shellState.isTablet && shellState.bottomNavVisible) {
                shellState.restingBottomPaddingPx
            } else {
                0
            }
        val collapsiblePx = (restingBarPx - systemBottom).coerceAtLeast(0)
        binding.filterBottomSheet.filterBottomSheet.translationY =
            collapsiblePx * hiddenProgress.coerceIn(0f, 1f)
    }

    fun updateFilterSheetY() {
        if (!isBindingInitialized) return
        val systemInsets = view?.rootWindowInsetsCompat?.getInsets(systemBars())
        val systemBottom = systemInsets?.bottom ?: 0
        val shellState = if (!isSubClass) mainShellState else null
        val bottomSheet = binding.filterBottomSheet.filterBottomSheet
        val bottomBarPadding =
            if (shellState != null && !shellState.isTablet && shellState.bottomNavVisible) {
                maxOf(shellState.restingBottomPaddingPx, systemBottom)
            } else {
                val bottomBar = if (!isSubClass) activityBinding?.bottomNav else null
                if (bottomBar != null && bottomBar.height > 0) {
                    maxOf((bottomBar.height - bottomBar.translationY).toInt(), systemBottom)
                } else {
                    systemBottom
                }
            }
        bottomSheet.updatePaddingRelative(bottom = bottomBarPadding)
        bottomSheet.sheetBehavior?.peekHeight = 66.dpToPx + bottomBarPadding
        if (shellState != null) {
            applyFilterSheetTranslation(shellState.bottomBarHiddenProgress)
        } else {
            bottomSheet.translationY = 0f
        }
        updateHopperY()
        syncComposeBottomPadding()
    }

    private fun syncComposeBottomPadding() {
        if (!isBindingInitialized) return
        binding.filterBottomSheet.filterBottomSheet.updateRootPadding()
    }

    fun saveActiveCategory(category: Category) {
        activeCategory = category.order
        currentCategoryName = category.name
        rebuildUiState()
        setSubtitle()
    }

    fun showMiniBar() {
        setSubtitle()
    }

    fun setDownloadCacheScanning(scanning: Boolean) {
        isFindingDownloads = scanning
        setSubtitle()
    }

    private fun setSubtitle() {
        if (!isBindingInitialized) return
        if (!isControllerVisible) {
            activityBinding?.searchToolbar?.subtitle = null
            mainShellState?.subtitle = null
            return
        }
        val showCategory =
            showCategoryInTitle &&
                !singleCategory &&
                currentCategoryName.isNotBlank() &&
                query.isBlank()
        val subtitle =
            when {
                showCategory && isFindingDownloads ->
                    "$currentCategoryName - ${view?.context?.getString(R.string.finding_downloads)}"
                showCategory -> currentCategoryName
                isFindingDownloads -> view?.context?.getString(R.string.finding_downloads)
                else -> null
            }
        activityBinding?.searchToolbar?.subtitle = subtitle
        mainShellState?.subtitle = subtitle?.takeIf { it.isNotBlank() }
    }

    fun showCategoryText(name: String) {
        currentCategoryName = name
        setSubtitle()
    }

    fun isAtTop(): Boolean = currentPageAtTop

    fun isAtBottom(): Boolean =
        presenter.categories.isNotEmpty() &&
            composeHolder.uiState.selectedCategoryIndex >= presenter.categories.lastIndex

    private fun showFilterTip() {
        if (preferences.shownFilterTutorial().get() || !hasExpanded) return
        if (filterTooltip != null) return
        val activityBinding = activityBinding ?: return
        val activity = activity ?: return
        val icon = (activityBinding.bottomNav ?: activityBinding.sideNav)?.getItemView(R.id.nav_library) ?: return
        filterTooltip =
            ViewTooltip
                .on(activity, icon)
                .autoHide(false, 0L)
                .align(ViewTooltip.ALIGN.START)
                .position(ViewTooltip.Position.TOP)
                .text(R.string.tap_library_to_show_filters)
                .textColor(activity.getResourceColor(R.attr.colorOnPrimary))
                .color(activity.getResourceColor(R.attr.colorPrimary))
                .textSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                .withShadow(false)
                .corner(30)
                .arrowWidth(15)
                .arrowHeight(15)
                .distanceWithView(0)

        filterTooltip?.show()
    }

    private fun openRandomManga() {
        val items =
            presenter.allLibraryItems.filter {
                !it.manga.isBlank() &&
                    !it.manga.isHidden() &&
                    (!it.manga.initialized || it.manga.unread > 0)
            }
        if (items.isNotEmpty()) {
            val item = items.random()
            openManga(item.manga)
        }
    }

    internal fun showGroupOptions() {
        val groupItems =
            mutableListOf(
                LibraryGroup.BY_DEFAULT,
                LibraryGroup.BY_TAG,
                LibraryGroup.BY_SOURCE,
                LibraryGroup.BY_STATUS,
                LibraryGroup.BY_AUTHOR,
            )
        if (presenter.isLoggedIntoTracking) {
            groupItems.add(LibraryGroup.BY_TRACK_STATUS)
        }
        groupItems.add(LibraryGroup.BY_LANGUAGE)
        if (presenter.allCategories.size > 1) {
            groupItems.add(LibraryGroup.UNGROUPED)
        }
        val items =
            groupItems.map { id ->
                MaterialMenuSheet.MenuSheetItem(
                    id,
                    LibraryGroup.groupTypeDrawableRes(id),
                    LibraryGroup.groupTypeStringRes(id, presenter.allCategories.size > 1),
                )
            }
        val hostActivity = activity ?: return
        MaterialMenuSheet(
            hostActivity,
            items,
            hostActivity.getString(R.string.group_library_by),
            presenter.groupType,
        ) { _, item ->
            if (!isSubClass) {
                preferences.groupLibraryBy().set(item)
            }
            presenter.groupType = item
            shouldScrollToTop = true
            presenter.getLibrary()
            true
        }.show()
    }

    internal fun showDisplayOptions() {
        if (displaySheet == null) {
            displaySheet = TabbedLibraryDisplaySheet(this)
            displaySheet?.show()
        }
    }

    internal fun closeTip() {
        if (filterTooltip != null) {
            filterTooltip?.close()
            filterTooltip = null
            if (!isSubClass) {
                preferences.shownFilterTutorial().set(true)
            }
        }
    }

    override fun createBinding(inflater: LayoutInflater) = createLibraryComposeBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        binding.composeView.setContent {
            AppComposeTheme {
                val state = composeHolder.uiState
                val density = LocalDensity.current
                val shellState = mainShellState
                LaunchedEffect(shellState) {
                    if (shellState == null) return@LaunchedEffect
                    launch {
                        snapshotFlow {
                            shellState.restingBottomPaddingPx to shellState.bottomNavVisible
                        }.distinctUntilChanged().collect {
                            updateFilterSheetY()
                        }
                    }
                    launch {
                        snapshotFlow { shellState.bottomBarHiddenProgress }
                            .distinctUntilChanged()
                            .collect { progress ->
                                applyFilterSheetTranslation(progress)
                            }
                    }
                }
                val contentPadding =
                    rememberShellContentPadding(
                        shellState = shellState,
                        extraBottom = with(density) { composeHolder.filterSheetExtraBottomPx.toDp() },
                    )
                val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
                val collapsibleBottomBarDp =
                    with(density) {
                        if (shellState != null && !shellState.isTablet && shellState.bottomNavVisible) {
                            (shellState.restingBottomPaddingPx - navBarBottomPx).coerceAtLeast(0).toDp()
                        } else {
                            0.dp
                        }
                    }
                val snackbarBottomOffsetDp = with(density) { snackbarBottomOffsetPx.toDp() }
                LibraryScreen(
                    state = state,
                    groupType = groupTypeState,
                    mainShellState = shellState,
                    hopperVisible = hopperVisibleState,
                    contentPadding = contentPadding,
                    collapsibleBottomBarHeight = collapsibleBottomBarDp,
                    snackbarBottomOffset = snackbarBottomOffsetDp,
                    onCategorySelected = ::onComposeCategorySelected,
                    onVisibleCategoryChanged = ::onComposeVisibleCategoryChanged,
                    onCategoryLongPress = ::onComposeCategoryLongPress,
                    onCategoryToggleCollapse = ::onComposeCategoryToggleCollapse,
                    onCategorySortClick = ::onComposeCategorySortClick,
                    onCategoryShuffleClick = { presenter.reshuffleRandomSort() },
                    onCategoryRefreshClick = ::onComposeCategoryRefreshClick,
                    onCategorySelectAllClick = ::onComposeCategorySelectAllClick,
                    onCategoryManageClick = ::onComposeCategoryManageClick,
                    onRefresh = ::onComposeRefresh,
                    onRetry = { onRefresh() },
                    onItemClick = ::onComposeItemClick,
                    onItemLongClick = ::onComposeItemLongClick,
                    onStartReadingClick = ::onComposeStartReading,
                    onSelectionAction = ::onComposeSelectionAction,
                    onDownloadOptionSelected = ::onComposeDownloadOptionSelected,
                    onGlobalSearchClick = { globalSearch(query) },
                    onPageScrollStateChanged = ::onComposePageScrollStateChanged,
                    onScrollProgressChanged = { appBarProgress, bottomBarProgress ->
                        if (isControllerVisible && actionMode == null) {
                            recordAppBarScrollProgress(appBarProgress)
                            recordBottomBarHiddenProgress(bottomBarProgress)
                        }
                    },
                    appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                    twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
                )
                if (showCategoryTreePicker) {
                    HostWindowBlurEffect()
                    @OptIn(ExperimentalMaterial3Api::class)
                    ModalBottomSheet(
                        onDismissRequest = { showCategoryTreePicker = false },
                        dragHandle = null,
                    ) {
                        val unreadTotals =
                            state.categories
                                .mapNotNull { ui -> ui.id?.let { it to ui.unread } }
                                .toMap()
                        val seriesTotals =
                            state.categories
                                .mapNotNull { ui -> ui.id?.let { it to ui.total } }
                                .toMap()
                        CategoryTreePickerSheetContent(
                            categories = presenter.categories,
                            unreadChaptersByCategoryId = unreadTotals,
                            seriesCountByCategoryId = seriesTotals,
                            selectedCategoryId = state.selectedCategory?.id,
                            onSelectCategory = { picked ->
                                showCategoryTreePicker = false
                                val targetIndex = presenter.categories.indexOfFirst { it.id == picked.id }
                                if (targetIndex >= 0) {
                                    onComposeCategorySelected(targetIndex)
                                }
                            },
                        )
                    }
                }
            }
        }
        setupFilterSheet()
        setPreferenceFlows()
        LibraryUpdateJob.isRunningFlow
            .onEach { running ->
                setRefreshing(running)
                if (!running && isBindingInitialized && composeHolder.uiState.categories.any { it.isRefreshing }) {
                    rebuildUiState()
                }
            }.launchIn(viewScope)
        LibraryUpdateJob.updateFlow
            .debounce(300.milliseconds)
            .onEach(::onUpdateManga)
            .launchIn(viewScope)
        presenter.isDownloadCacheInitializing
            .onEach { indexing ->
                if (isBindingInitialized && composeHolder.uiState.isIndexingDownloads != indexing) {
                    composeHolder.uiState = composeHolder.uiState.copy(isIndexingDownloads = indexing)
                }
            }.launchIn(viewScope)

        activityBinding?.appBar?.lockYPos = false
        activityBinding?.appBar?.y = 0f
        refreshTopPadding()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            refreshTopPadding(insets)
            updateFilterSheetY()
            updateHopperY(insets)
            insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(view, cb)
        activityBinding?.appBar?.doOnLayout { refreshTopPadding() }

        viewScope.launchUI {
            delay(50.milliseconds)
            updateHopperY()
        }

        if (selectedMangas.isNotEmpty()) {
            createActionModeIfNeeded()
        }

        if (presenter.libraryItems.isNotEmpty() && !isSubClass) {
            presenter.restoreLibrary()
            if (justStarted) {
                val activityBinding = activityBinding ?: return
                val bigToolbarHeight = fullAppBarHeight ?: return
                if (!lastUsedCategoryAtTop) {
                    activityBinding.appBar.y =
                        -bigToolbarHeight + activityBinding.cardFrame.height.toFloat()
                    activityBinding.appBar.useSearchToolbarForMenu(true)
                } else {
                    activityBinding.appBar.y = 0f
                }
                activityBinding.appBar.lockYPos = true
                binding.composeView.post {
                    activityBinding.appBar.updateAppBarAfterY(null)
                    activityBinding.appBar.lockYPos = false
                    refreshTopPadding()
                }
            }
        }
    }

    private fun refreshTopPadding(insets: WindowInsetsCompat? = null) {
    }

    private fun setPreferenceFlows() {
        LibraryItem.updateDisplayPrefs()
        libraryLayout = preferences.libraryLayout().get()
        listOf(
            preferences.libraryLayout(),
            preferences.uniformGrid(),
            preferences.gridSize(),
            preferences.portraitColumns(),
            preferences.landscapeColumns(),
            preferences.useStaggeredGrid(),
            preferences.hideStartReadingButton(),
            preferences.unreadBadgeType(),
            preferences.downloadBadge(),
            preferences.localBadge(),
            preferences.languageBadge(),
            preferences.sourceBadge(),
            preferences.outlineOnCovers(),
            preferences.categoryNumberOfItems(),
            preferences.libraryCategoryTabs(),
            preferences.hideHopper(),
            preferences.autohideHopper(),
            preferences.hopperGravity(),
        ).forEach {
            it
                .asFlow()
                .drop(1)
                .onEach {
                    LibraryItem.updateDisplayPrefs()
                    libraryLayout = preferences.libraryLayout().get()
                    hopperGravity = preferences.hopperGravity().get()
                    rebuildUiState()
                }.launchIn(viewScope)
        }
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (type.isEnter) {
            if (isBindingInitialized) {
                binding.filterBottomSheet.filterBottomSheet.isVisible = true
            }
            if (type == ControllerChangeType.POP_ENTER) {
                presenter.getLibrary()
                isPoppingIn = true
            }
            DownloadJob.callListeners()
            singleCategory =
                if (presenter.categories.isNotEmpty()) {
                    presenter.categories.size <= 1
                } else {
                    composeHolder.uiState.categories.size <= 1
                }
            if (currentCategoryName.isBlank()) {
                currentCategoryName = composeHolder.uiState.selectedCategory?.name.orEmpty()
            }
            setSubtitle()
            if (isBindingInitialized) {
                refreshTopPadding()
                updateFilterSheetY()
            }
            activityBinding?.appBar?.setToolbarModeBy(this)
            activityBinding?.appBar?.hideBigView(false)
            activityBinding?.appBar?.y = 0f
            activityBinding?.appBar?.updateAppBarAfterY(null)
            mainShellState?.requestBlurRefresh()
        } else {
            mainShellState?.subtitle = null
            clearSearchShowAllCategoriesState()
            updateFilterSheetY()
            closeTip()
            if (isBindingInitialized &&
                binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                    .isHidden()
            ) {
                binding.filterBottomSheet.filterBottomSheet.isInvisible = true
            }
            activityBinding?.searchToolbar?.setOnLongClickListener(null)
            setToolbarFilterButtonVisible(false, animated = false)
        }
    }

    override fun onChangeEnded(
        changeHandler: ControllerChangeHandler,
        changeType: ControllerChangeType,
    ) {
        super.onChangeEnded(changeHandler, changeType)
        if (isPoppingIn) {
            isPoppingIn = false
            tempItems?.let { onNextLibraryUpdate(it) }
            tempItems = null
        }
        if (changeType.isEnter) {
            setSubtitle()
            syncSearchShowAllCategoriesState()
            mainShellState?.requestBlurRefresh()
        }
    }

    override fun onAttach(view: View) {
        super.onAttach(view)
        setRefreshing(LibraryUpdateJob.isRunningFlow.value)
    }

    override fun onDetach(view: View) {
        mainShellState?.subtitle = null
        clearSearchShowAllCategoriesState()
        super.onDetach(view)
    }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        if (!isBindingInitialized) return
        setRefreshing(LibraryUpdateJob.isRunningFlow.value)
        refreshTopPadding()
        updateFilterSheetY()
        if (observeLater) {
            presenter.getLibrary()
        }
    }

    override fun onActivityPaused(activity: Activity) {
        super.onActivityPaused(activity)
        observeLater = true
    }

    override fun onDestroyView(view: View) {
        searchDebounceJob?.cancel()
        searchDebounceJob = null
        categoryPersistJob?.cancel()
        categoryPersistJob = null
        mainShellState?.subtitle = null
        clearSearchShowAllCategoriesState()
        destroyActionModeIfNeeded()
        displaySheet?.dismiss()
        displaySheet = null
        snackbarBottomOffsetPx = 0

        showAllCategoriesView?.let {
            (activityBinding?.searchToolbar?.searchView as? MiniSearchView)?.removeSearchModifierIcon(it)
        }
        showAllCategoriesView = null
        activityBinding?.toolbarFilterButton?.let {
            it.isGone = true
            it.setOnClickListener(null)
        }
        tokenBackspaceWatcher?.let { searchEditText()?.removeTextChangedListener(it) }
        tokenBackspaceWatcher = null
        pendingTokenRange = null
        super.onDestroyView(view)
    }

    open fun onNextLibraryUpdate(
        mangaMap: List<LibraryItem>,
        freshStart: Boolean = false,
    ) {
        if (isPoppingIn) {
            tempItems = mangaMap
            return
        }
        view ?: return
        hasReceivedLibraryUpdate = true
        if (actionMode != null) {
            invalidateActionMode()
        }
        if (mangaMap.isNotEmpty() && !notificationPromptShown) {
            notificationPromptShown = true
            (activity as? MainActivity)?.showNotificationPermissionPrompt()
        }
        singleCategory = presenter.categories.size <= 1
        if (!presenter.showAllCategories) {
            presenter.categories.find { it.id == presenter.currentCategory }?.let {
                activeCategory = it.order
            }
        }
        if (!freshStart) {
            justStarted = false
        }
        if (shouldScrollToTop) {
            scrollToTopToken++
            shouldScrollToTop = false
        }
        rebuildUiState()
        if (freshStart && justStarted) {
            binding.composeView.post {
                if (isControllerVisible) {
                    activityBinding?.appBar?.y = 0f
                    activityBinding?.appBar?.updateAppBarAfterY(null)
                    if (!lastUsedCategoryAtTop) {
                        activityBinding?.appBar?.useSearchToolbarForMenu(true)
                    }
                    activityBinding?.appBar?.lockYPos = false
                    refreshTopPadding()
                }
            }
        } else if (isControllerVisible) {
            activityBinding?.appBar?.lockYPos = false
        }
        with(binding.filterBottomSheet.root) {
            viewScope.launch {
                checkForManhwa(presenter.sourceManager)
            }
            updateGroupTypeButton(presenter.groupType)
            setExpandText(canCollapseOrExpandCategory())
        }
        setSubtitle()
        mainShellState?.requestBlurRefresh()
    }

    open fun showCategories(
        show: Boolean,
        closeSearch: Boolean = false,
        category: Int = -1,
    ) {
        if (closeSearch) {
            activityBinding?.searchToolbar?.searchItem?.collapseActionView()
        }
        if (show) {
            if (isBindingInitialized) {
                binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                    ?.hide()
            }
            activityBinding?.appBar?.y = 0f
            activityBinding?.appBar?.updateAppBarAfterY(null)
        } else if (category >= 0) {
            val index = presenter.categories.indexOfFirst { it.order == category }
            if (index >= 0) {
                onComposeCategorySelected(index)
            }
        }
        rebuildUiState()
        setSubtitle()
    }

    fun scrollToCategory(category: Category?) {
        if (category != null && activeCategory != category.order) {
            val index = presenter.categories.indexOfFirst { it.order == category.order }
            if (index >= 0) {
                onComposeCategorySelected(index)
            }
        }
    }

    private fun schedulePersistSelectedCategory(
        categoryOrder: Int,
        atTop: Boolean,
        stateSnapshot: LibraryUiState,
    ) {
        if (isSubClass) return
        categoryPersistJob?.cancel()
        categoryPersistJob =
            viewScope.launch {
                delay(250.milliseconds)
                withContext(Dispatchers.IO) {
                    preferences.lastUsedCategory().set(categoryOrder)
                    preferences.lastUsedCategoryAtTop().set(atTop)
                }
                if (hasReceivedLibraryUpdate && query.isBlank()) {
                    updateCachedUiState(stateSnapshot, presenter.hasActiveFilters)
                }
            }
    }

    private fun onComposeCategorySelected(index: Int) {
        val category = presenter.categories.getOrNull(index) ?: return
        if (CategoryPrivacyFlags.requiresBiometricUnlock(category, unlockedCategoryIds)) {
            val fragmentActivity = activity as? FragmentActivity
            if (fragmentActivity != null && fragmentActivity.isAuthenticationSupported()) {
                fragmentActivity.startAuthentication(
                    title = fragmentActivity.getString(R.string.category_unlock_title, category.name),
                    callback =
                        object : AuthenticatorUtil.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                super.onAuthenticationSucceeded(result)
                                category.id?.let { unlockedCategoryIds.add(it) }
                                onComposeCategorySelected(index)
                            }
                        },
                )
                return
            }
        }
        activeCategory = category.order
        lastUsedCategory = category.order
        lastUsedCategoryAtTop = index == 0
        currentCategoryName = category.name
        currentPageAtTop = true
        currentPageScrolling = false
        if (!presenter.showAllCategories) {
            if (!isSubClass) {
                preferences.lastUsedCategory().set(category.order)
                preferences.lastUsedCategoryAtTop().set(lastUsedCategoryAtTop)
            }
            presenter.switchSection(category.order)
        } else {
            val updated = composeHolder.uiState.copy(selectedCategoryIndex = index)
            composeHolder.uiState = updated
            schedulePersistSelectedCategory(category.order, lastUsedCategoryAtTop, updated)
        }
        if (composeHolder.uiState.useCategoryTabs || index == 0) {
            activityBinding?.appBar?.y = 0f
            activityBinding?.appBar?.updateAppBarAfterY(null)
            recordAppBarScrollProgress(0f)
            recordBottomBarHiddenProgress(0f)
        }
        setSubtitle()
    }

    private fun onComposeVisibleCategoryChanged(index: Int) {
        if (composeHolder.uiState.selectedCategoryIndex == index) return
        val category = presenter.categories.getOrNull(index) ?: return
        activeCategory = category.order
        lastUsedCategory = category.order
        lastUsedCategoryAtTop = index == 0
        currentCategoryName = category.name
        val updated = composeHolder.uiState.copy(selectedCategoryIndex = index)
        composeHolder.uiState = updated
        schedulePersistSelectedCategory(category.order, lastUsedCategoryAtTop, updated)
        setSubtitle()
    }

    private fun onComposeCategoryToggleCollapse(categoryId: Int) {
        presenter.toggleCategoryVisibility(categoryId)
    }

    private fun onComposeCategorySortClick(categoryId: Int) {
        val category = presenter.categories.find { it.id == categoryId } ?: return
        val activity = activity ?: return
        val items = LibrarySort.entries.map { it.menuSheetItem(category.isDynamic) }
        val sortingMode = category.sortingMode(true)
        val sheet =
            MaterialMenuSheet(
                activity,
                items,
                activity.getString(R.string.sort_by),
                sortingMode?.mainValue,
            ) { menuSheet, item ->
                val clickedSort = LibrarySort.valueOf(item) ?: LibrarySort.Title
                val modType =
                    when {
                        clickedSort == LibrarySort.Random -> clickedSort.categoryValue
                        clickedSort != LibrarySort.DragAndDrop && clickedSort == category.sortingMode() -> {
                            if (category.isAscending()) clickedSort.categoryValueDescending else clickedSort.categoryValue
                        }
                        else -> clickedSort.categoryValue
                    }
                sortCategory(categoryId, modType)
                val updated = presenter.categories.find { it.id == categoryId }
                menuSheet.setDrawable(
                    item,
                    categorySortIndicatorRes(clickedSort, updated?.isAscending() ?: false),
                )
                false
            }
        sheet.setDrawable(
            sortingMode?.mainValue ?: -1,
            categorySortIndicatorRes(sortingMode, category.isAscending()),
        )
        sheet.show()
    }

    private fun categorySortIndicatorRes(
        sortMode: LibrarySort?,
        isAscending: Boolean,
    ): Int {
        sortMode ?: return R.drawable.ic_check_24dp
        return when (sortMode) {
            LibrarySort.DragAndDrop -> R.drawable.ic_check_24dp
            LibrarySort.Random -> R.drawable.ic_shuffle_24dp
            else ->
                if (if (sortMode.hasInvertedSort) !isAscending else isAscending) {
                    R.drawable.ic_arrow_downward_24dp
                } else {
                    R.drawable.ic_arrow_upward_24dp
                }
        }
    }

    private fun onComposeCategoryRefreshClick(categoryId: Int) {
        val category = presenter.categories.find { it.id == categoryId } ?: return
        if (updateCategoryInternal(category)) {
            rebuildUiState()
        }
    }

    private fun onComposeCategorySelectAllClick(categoryId: Int) {
        val index = presenter.categories.indexOfFirst { it.id == categoryId }
        if (index < 0) return
        val items = composeHolder.uiState.itemsFor(index)
        if (items.isEmpty()) return
        val selectedIds = selectedMangas.mapNotNull { it.id }.toSet()
        val allSelectedNow = items.all { it.id in selectedIds }
        items.forEach { item ->
            mangaById(item.id)?.let { setSelection(it, !allSelectedNow) }
        }
        invalidateActionMode()
    }

    private fun onComposeCategoryManageClick(categoryId: Int) {
        val category = presenter.categories.find { it.id == categoryId } ?: return
        if (!category.isDynamic) {
            ManageCategoryDialog(category) {
                presenter.getLibrary()
            }.showDialog(router)
        }
    }

    private fun onComposeCategoryLongPress(index: Int) {
        if (CategoryTreeBuilder.hasHierarchy(presenter.categories)) {
            showCategoryTreePicker = true
            return
        }
        when (preferences.hopperLongPressAction().get()) {
            4 -> openRandomManga()
            3 -> showGroupOptions()
            2 -> showDisplayOptions()
            1 -> if (canCollapseOrExpandCategory() != null) presenter.toggleAllCategoryVisibility()
            else ->
                if (!isSubClass) {
                    activityBinding?.searchToolbar?.menu?.performIdentifierAction(
                        R.id.action_search,
                        0,
                    )
                }
        }
    }

    private fun onComposePageScrollStateChanged(
        categoryIndex: Int,
        isAtTop: Boolean,
        isScrolling: Boolean,
    ) {
        if (composeHolder.uiState.useCategoryTabs && categoryIndex != composeHolder.uiState.selectedCategoryIndex) {
            return
        }
        val changed = currentPageAtTop != isAtTop || currentPageScrolling != isScrolling
        currentPageAtTop = isAtTop
        currentPageScrolling = isScrolling
        if (changed) {
            updateHopperVisibleState()
        }
    }

    private fun onComposeRefresh() {
        if (!pullRefreshEnabled) return
        val context = view?.context ?: return
        if (LibraryUpdateJob.isRunningFlow.value) {
            setRefreshing(true)
            return
        }
        if (LibraryUpdateJob.isRunning(context)) return
        setRefreshing(true)
        when (
            val target =
                resolveLibraryRefreshTarget(
                    showAllCategories = presenter.showAllCategories,
                    groupType = presenter.groupType,
                    currentCategoryId = presenter.currentCategory,
                    categories = presenter.categories,
                    allCategories = presenter.allCategories,
                )
        ) {
            LibraryRefreshTarget.FullLibrary -> updateLibrary()
            is LibraryRefreshTarget.DefaultCategory -> updateLibrary(target.category)
            is LibraryRefreshTarget.GroupedCategory -> {
                if (!updateCategoryInternal(target.category)) {
                    setRefreshing(false)
                }
            }
        }
    }

    private fun onRefresh() {
        showCategories(false)
        presenter.getLibrary()
        destroyActionModeIfNeeded()
    }

    private fun onFilterChanged() {
        presenter.requestFilterUpdate()
        destroyActionModeIfNeeded()
    }

    fun search(query: String?) {
        val normalizedQuery = query?.toNormalized() ?: ""
        val isShowAllCategoriesSet = preferences.showAllCategories().get()
        if (normalizedQuery.isNotBlank() && this.query.isBlank() && !isShowAllCategoriesSet) {
            presenter.forceShowAllCategories = preferences.showAllCategoriesWhenSearchingSingleCategory().get()
            presenter.getLibrary()
        } else if (normalizedQuery.isBlank() && this.query.isNotBlank() && !isShowAllCategoriesSet) {
            if (!isSubClass) {
                preferences
                    .showAllCategoriesWhenSearchingSingleCategory()
                    .set(presenter.forceShowAllCategories)
            }
            presenter.forceShowAllCategories = false
            presenter.getLibrary()
        }

        if (normalizedQuery != this.query && normalizedQuery.isNotBlank()) {
            scrollToTopToken++
        }
        this.query = normalizedQuery
        syncSearchShowAllCategoriesState()
        setSubtitle()
        if (this.query.isNotBlank()) {
            searchItem.string = this.query
        }
        searchDebounceJob?.cancel()
        searchDebounceJob = null
        filterJob?.cancel()
        if (this.query.isBlank() || presenter.allLibraryItems.isEmpty()) {
            rebuildUiState()
            filterJob = rebuildJob
            return
        }
        searchDebounceJob =
            viewScope.launch {
                delay(SEARCH_DEBOUNCE_MS)
                rebuildUiState()
                filterJob = rebuildJob
            }
    }

    override fun onDestroyActionMode(mode: ActionMode?) {
        selectedMangas.clear()
        actionMode = null
        lastClickPosition = -1
        lastClickCategoryIndex = -1
        rebuildUiState()
    }

    private fun setSelection(
        manga: Manga,
        selected: Boolean,
    ) {
        if (manga.isBlank()) return
        if (selected) {
            selectedMangas.add(manga)
        } else {
            selectedMangas.remove(manga)
        }
        rebuildUiState()
    }

    private fun setSelection(
        position: Int,
        selected: Boolean = true,
    ) {
        val item = presenter.libraryItems.getOrNull(position) ?: return
        setSelection(item.manga, selected)
        invalidateActionMode()
    }

    private fun mangaById(mangaId: Long): Manga? =
        presenter.allLibraryItems.firstOrNull { it.manga.id == mangaId }?.manga
            ?: presenter.libraryItems.firstOrNull { it.manga.id == mangaId }?.manga

    private fun locateInUiState(mangaId: Long): Pair<Int, Int> {
        composeHolder.uiState.itemsByCategory.forEachIndexed { categoryIndex, items ->
            val index = items.indexOfFirst { it.id == mangaId }
            if (index >= 0) return categoryIndex to index
        }
        return -1 to -1
    }

    private fun toggleMangaSelection(manga: Manga) {
        setSelection(manga, manga !in selectedMangas)
        val mangaId = manga.id ?: -1L
        val (categoryIndex, index) = locateInUiState(mangaId)
        if (index >= 0) {
            lastClickPosition = index
            lastClickCategoryIndex = categoryIndex
        }
        invalidateActionMode()
    }

    private fun toggleSearchShowAllCategories() {
        presenter.forceShowAllCategories = !presenter.forceShowAllCategories
        if (!isSubClass) {
            preferences
                .showAllCategoriesWhenSearchingSingleCategory()
                .set(presenter.forceShowAllCategories)
        }
        presenter.getLibrary()
        syncSearchShowAllCategoriesState()
    }

    private fun syncSearchShowAllCategoriesState() {
        val isShowAllCategoriesSet = preferences.showAllCategories().get()
        val visible =
            isControllerVisible &&
                !isShowAllCategoriesSet &&
                presenter.groupType == BY_DEFAULT &&
                query.isNotBlank()
        showAllCategoriesView?.isGone = !visible
        showAllCategoriesView?.isSelected = presenter.forceShowAllCategories
        mainShellState?.let { shell ->
            shell.searchShowAllCategoriesVisible = visible
            shell.searchShowAllCategoriesChecked = presenter.forceShowAllCategories
            shell.onSearchShowAllCategoriesClick =
                if (visible) {
                    ::toggleSearchShowAllCategories
                } else {
                    null
                }
        }
    }

    private fun clearSearchShowAllCategoriesState() {
        showAllCategoriesView?.isGone = true
        mainShellState?.let { shell ->
            shell.searchShowAllCategoriesVisible = false
            shell.searchShowAllCategoriesChecked = false
            shell.onSearchShowAllCategoriesClick = null
        }
    }

    private fun dismissSnackbar() {
        snack?.dismiss()
        mainShellState?.snackbarHostState?.currentSnackbarData?.dismiss()
    }

    private fun showShellSnackbar(
        message: String,
        actionLabel: String? = null,
        duration: SnackbarDuration = SnackbarDuration.Short,
        onAction: (() -> Unit)? = null,
        onDismiss: (() -> Unit)? = null,
        isUndo: Boolean = false,
    ) {
        snack?.dismiss()
        val hostState = mainShellState?.snackbarHostState
        if (hostState != null) {
            hostState.currentSnackbarData?.dismiss()
            viewScope.launchUI {
                var actionPerformed = false
                try {
                    val result =
                        hostState.showSnackbar(
                            message = message,
                            actionLabel = actionLabel,
                            duration = duration,
                        )
                    if (result == SnackbarResult.ActionPerformed) {
                        actionPerformed = true
                        onAction?.invoke()
                    }
                } finally {
                    if (!actionPerformed) {
                        onDismiss?.invoke()
                    }
                }
            }
            return
        }
        val legacyLength =
            when {
                isUndo -> Snackbar.LENGTH_INDEFINITE
                duration == SnackbarDuration.Long -> Snackbar.LENGTH_LONG
                duration == SnackbarDuration.Indefinite -> Snackbar.LENGTH_INDEFINITE
                else -> Snackbar.LENGTH_SHORT
            }
        snack =
            view?.snack(message, legacyLength) {
                anchorView()?.let { anchorView = it }
                view.elevation = 15f.dpToPx
                var handledAction = false
                if (actionLabel != null && onAction != null) {
                    setAction(actionLabel) {
                        handledAction = true
                        onAction()
                    }
                }
                if (onDismiss != null) {
                    addCallback(
                        object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                            override fun onDismissed(
                                transientBottomBar: Snackbar?,
                                event: Int,
                            ) {
                                super.onDismissed(transientBottomBar, event)
                                if (!handledAction) {
                                    onDismiss()
                                }
                            }
                        },
                    )
                }
            }
        if (isUndo) {
            (activity as? MainActivity)?.setUndoSnackBar(snack)
        }
    }

    private fun handleMangaLongClick(manga: Manga) {
        dismissSnackbar()
        if (libraryLayout == LibraryItem.LAYOUT_COVER_ONLY_GRID && actionMode == null) {
            showShellSnackbar(manga.title, duration = SnackbarDuration.Short)
        }
        createActionModeIfNeeded()
        val mangaId = manga.id ?: -1L
        val (categoryIndex, index) = locateInUiState(mangaId)
        if (categoryIndex >= 0 && lastClickCategoryIndex == categoryIndex && lastClickPosition >= 0) {
            val items = composeHolder.uiState.itemsFor(categoryIndex)
            val from = if (lastClickPosition < index) lastClickPosition else index
            val to = if (lastClickPosition < index) index else lastClickPosition
            for (i in from..to) {
                items.getOrNull(i)?.let { mangaById(it.id) }?.let { setSelection(it, true) }
            }
        } else {
            setSelection(manga, true)
        }
        if (index >= 0) {
            lastClickPosition = index
            lastClickCategoryIndex = categoryIndex
        }
        invalidateActionMode()
    }

    private fun onComposeItemClick(item: MangaItemUi) {
        val manga = mangaById(item.id) ?: return
        if (manga.isBlank()) return
        if (selectedMangas.isNotEmpty()) {
            dismissSnackbar()
            toggleMangaSelection(manga)
        } else {
            openManga(manga)
        }
    }

    private fun onComposeItemLongClick(item: MangaItemUi) {
        val manga = mangaById(item.id) ?: return
        if (manga.isBlank()) return
        handleMangaLongClick(manga)
    }

    private fun onComposeStartReading(item: MangaItemUi) {
        val manga = mangaById(item.id) ?: return
        if (manga.isBlank()) return
        if (selectedMangas.isNotEmpty()) {
            toggleMangaSelection(manga)
            return
        }
        val activity = activity ?: return
        val chapter = presenter.getFirstUnread(manga) ?: return
        activity.startActivity(ReaderActivity.newIntent(activity, manga, chapter))
        destroyActionModeIfNeeded()
    }

    private fun onComposeSelectionAction(action: LibrarySelectionAction) {
        when (action) {
            LibrarySelectionAction.DOWNLOAD_UNREAD -> {
                onComposeDownloadOptionSelected(BulkDownloadOption.UNREAD)
            }
            LibrarySelectionAction.MARK_READ -> {
                showMarkReadStatusDialog(R.string.mark_all_chapters_as_read, R.string.mark_as_read) {
                    markReadStatus(R.string.marked_as_read, true)
                }
            }
            LibrarySelectionAction.MARK_UNREAD -> {
                showMarkReadStatusDialog(R.string.mark_all_chapters_as_unread, R.string.mark_as_unread) {
                    markReadStatus(R.string.marked_as_unread, false)
                }
            }
            LibrarySelectionAction.MOVE_TO_CATEGORY -> showChangeMangaCategoriesSheet()
            LibrarySelectionAction.EDIT -> {
                val ids = selectedMangas.mapNotNull { it.id }.distinct().toLongArray()
                if (ids.isNotEmpty()) {
                    BulkEditMangaDialog(this, ids).showDialog(router)
                }
            }
            LibrarySelectionAction.REMOVE -> showDeleteMangasDialog()
        }
    }

    private fun onComposeDownloadOptionSelected(option: BulkDownloadOption) {
        val mangas = selectedMangas.toList()
        if (mangas.isEmpty()) return
        destroyActionModeIfNeeded()
        if (!preferences.confirmMassDownload().get()) {
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
            presenter.downloadChapters(mangas, option)
            return
        }
        viewScope.launchUI {
            val resolved = presenter.resolveChaptersToDownload(mangas, option)
            val totalCount = resolved.sumOf { it.second.size }
            if (totalCount == 0) return@launchUI
            val hostActivity = activity
            if (hostActivity != null &&
                MassDownloadGuard.shouldWarn(
                    chapterCount = totalCount,
                    confirmEnabled = preferences.confirmMassDownload().get(),
                )
            ) {
                hostActivity
                    .materialAlertDialog()
                    .setTitle(
                        hostActivity.resources.getQuantityString(
                            R.plurals.confirm_mass_download_title,
                            totalCount,
                            totalCount,
                        ),
                    ).addCheckBoxPrompt(R.string.dont_ask_again)
                    .setPositiveButton(R.string.download) { dialog, _ ->
                        if (dialog.isPromptChecked) {
                            preferences.confirmMassDownload().set(false)
                        }
                        (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                        presenter.enqueueDownloads(resolved)
                    }.setNegativeButton(android.R.string.cancel, null)
                    .show()
            } else {
                (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                presenter.enqueueDownloads(resolved)
            }
        }
    }

    private fun activeCategoryItemIds(): List<Long> {
        val state = composeHolder.uiState
        val index = state.selectedCategoryIndex.coerceIn(0, (state.categories.size - 1).coerceAtLeast(0))
        return state.itemsFor(index).map { it.id }
    }

    private fun selectAllInActiveCategory() {
        val categoryIds = activeCategoryItemIds()
        if (categoryIds.isEmpty()) return
        val current = SelectionState(selectedIds = selectedMangas.mapNotNull { it.id }.toSet())
        val updated = SelectionRangeHelper.addAll(current, categoryIds)
        applySelectionIds(updated.selectedIds)
    }

    private fun invertSelectionInActiveCategory() {
        val categoryIds = activeCategoryItemIds()
        if (categoryIds.isEmpty()) return
        val current = SelectionState(selectedIds = selectedMangas.mapNotNull { it.id }.toSet())
        val updated = SelectionRangeHelper.invert(current, categoryIds)
        applySelectionIds(updated.selectedIds)
    }

    private fun applySelectionIds(ids: Set<Long>) {
        selectedMangas.clear()
        ids.forEach { id ->
            mangaById(id)?.takeUnless { it.isBlank() }?.let { selectedMangas.add(it) }
        }
        lastClickPosition = -1
        lastClickCategoryIndex = -1
        rebuildUiState()
        if (selectedMangas.isEmpty()) {
            destroyActionModeIfNeeded()
        } else {
            invalidateActionMode()
        }
    }

    override fun startReading(
        position: Int,
        view: View?,
    ) {
        val manga = presenter.libraryItems.getOrNull(position)?.manga ?: return
        if (manga.isBlank()) return
        if (selectedMangas.isNotEmpty()) {
            toggleMangaSelection(manga)
            return
        }
        val activity = activity ?: return
        val chapter = presenter.getFirstUnread(manga) ?: return
        activity.startActivity(ReaderActivity.newIntent(activity, manga, chapter))
        destroyActionModeIfNeeded()
    }

    private fun toggleSelection(position: Int) {
        val item = presenter.libraryItems.getOrNull(position) ?: return
        if (item.manga.isBlank()) return
        toggleMangaSelection(item.manga)
    }

    override fun canDrag(): Boolean {
        val filterOff = !hasActiveFilters && presenter.groupType == BY_DEFAULT
        return filterOff && selectedMangas.isEmpty()
    }

    override fun onItemClick(
        view: View?,
        position: Int,
    ): Boolean {
        val item = presenter.libraryItems.getOrNull(position) ?: return false
        return if (selectedMangas.isNotEmpty()) {
            dismissSnackbar()
            toggleSelection(position)
            false
        } else {
            openManga(item.manga)
            false
        }
    }

    private fun openManga(manga: Manga) {
        router.pushController(MangaDetailsController(manga).withFadeTransaction())
    }

    override fun onItemLongClick(position: Int) {
        val item = presenter.libraryItems.getOrNull(position) ?: return
        if (item.manga.isBlank()) return
        handleMangaLongClick(item.manga)
    }

    override fun globalSearch(query: String) {
        router.pushController(GlobalSearchController(query).withFadeTransaction())
    }

    override fun onActionStateChanged(
        viewHolder: RecyclerView.ViewHolder?,
        actionState: Int,
    ) { }

    private fun onUpdateManga(mangaId: Long?) {
        if (mangaId == LibraryUpdateJob.STARTING_UPDATE_SOURCE) return
        if (mangaId == null) {
            setRefreshing(false)
            rebuildUiState()
        } else {
            presenter.updateManga()
        }
    }

    override fun onItemMove(
        fromPosition: Int,
        toPosition: Int,
    ) { }

    override fun shouldMoveItem(
        fromPosition: Int,
        toPosition: Int,
    ): Boolean = false

    override fun onItemReleased(position: Int) {
        lastItem = null
        lastItemPosition = null
        isDragging = false
    }

    override fun updateCategory(position: Int): Boolean {
        val category =
            presenter.categories.getOrNull(categoryIndexForPositionArg(position)) ?: return false
        return updateCategoryInternal(category)
    }

    private fun updateCategoryInternal(category: Category): Boolean {
        val context = view?.context ?: return false
        val dynamicManga =
            if (category.isDynamic) {
                presenter.getMangaInCategories(category.id).orEmpty()
            } else {
                null
            }
        if (dynamicManga != null && dynamicManga.isEmpty()) {
            return false
        }
        val appContext = context.applicationContext
        val startUpdate = {
            val inQueue = LibraryUpdateJob.categoryInQueue(category.id)
            val wasRunning = LibraryUpdateJob.isRunning(appContext)
            val started =
                if (!inQueue) {
                    LibraryUpdateJob.startNow(
                        appContext,
                        category,
                        mangaToUse = dynamicManga,
                    )
                } else {
                    false
                }
            if (!started && !LibraryUpdateJob.isRunningFlow.value) {
                setRefreshing(false)
            }
            if (inQueue || wasRunning || started) {
                val message =
                    appContext.getString(
                        when {
                            inQueue -> R.string._already_in_queue
                            wasRunning -> R.string.adding_category_to_queue
                            else -> R.string.updating_
                        },
                        category.name,
                    )
                showShellSnackbar(
                    message = message,
                    actionLabel = appContext.getString(R.string.cancel),
                    duration = SnackbarDuration.Long,
                    onAction = {
                        setRefreshing(false)
                        viewScope.launch(Dispatchers.IO) {
                            LibraryUpdateJob.stop(appContext)
                            NotificationReceiver.dismissNotification(
                                appContext,
                                Notifications.ID_LIBRARY_PROGRESS,
                            )
                        }
                    },
                )
            }
        }
        val mainActivity = activity as? MainActivity
        if (mainActivity != null) {
            mainActivity.showNotificationPermissionPrompt(true, onResult = startUpdate)
        } else {
            startUpdate()
        }
        return true
    }

    override fun toggleCategoryVisibility(position: Int) {
        if (!presenter.showAllCategories) {
            showCategories(true)
            return
        }
        val index = categoryIndexForPositionArg(position)
        if (index < 0) return
        val catId = presenter.categories[index].id ?: return
        presenter.toggleCategoryVisibility(catId)
    }

    fun canCollapseOrExpandCategory(): Boolean? {
        if (singleCategory || !presenter.showAllCategories || isSubClass) {
            return null
        }
        return presenter.allCategoriesExpanded()
    }

    override fun manageCategory(position: Int) {
        val index = categoryIndexForPositionArg(position)
        if (index < 0) return
        val category = presenter.categories[index]
        if (!category.isDynamic) {
            ManageCategoryDialog(category) {
                presenter.getLibrary()
            }.showDialog(router)
        }
    }

    override fun sortCategory(
        catId: Int,
        sortBy: Char,
    ) {
        val category = presenter.categories.find { it.id == catId }
        if (category?.isDynamic == false && sortBy == LibrarySort.DragAndDrop.categoryValue) {
            val mangaIds =
                presenter.sectionedItems[catId]
                    .orEmpty()
                    .filter { !it.manga.isBlank() }
                    .mapNotNull { it.manga.id }
            presenter.rearrangeCategory(catId, mangaIds)
        } else {
            presenter.sortCategory(catId, sortBy)
        }
    }

    override fun selectAll(position: Int) {
        val index = categoryIndexForPositionArg(position)
        if (index < 0) return
        val items = composeHolder.uiState.itemsFor(index)
        val allSelectedNow = allSelected(position)
        items.forEach { item ->
            mangaById(item.id)?.let { setSelection(it, !allSelectedNow) }
        }
        invalidateActionMode()
    }

    override fun allSelected(position: Int): Boolean {
        val index = categoryIndexForPositionArg(position)
        if (index < 0) return false
        val items = composeHolder.uiState.itemsFor(index)
        if (items.isEmpty()) return false
        val selectedIds = selectedMangas.mapNotNull { it.id }.toSet()
        return items.all { it.id in selectedIds }
    }

    private fun categoryIndexForPositionArg(position: Int): Int {
        val byOrder = presenter.categories.indexOfFirst { it.order == position }
        if (byOrder >= 0) return byOrder
        return position.takeIf { it in presenter.categories.indices } ?: -1
    }

    private fun anchorView(): View? {
        val sheet = binding.filterBottomSheet.filterBottomSheet
        return sheet.takeUnless { it.sheetBehavior.isHidden() }
    }

    private fun updateLibrary(category: Category? = null) {
        val view = view ?: return
        val context = view.context
        val dynamicManga =
            if (category?.isDynamic == true) {
                presenter.getMangaInCategories(category.id).orEmpty()
            } else {
                null
            }
        if (dynamicManga != null && dynamicManga.isEmpty()) {
            setRefreshing(false)
            return
        }
        val appContext = context.applicationContext
        val startUpdate = {
            val started = LibraryUpdateJob.startNow(appContext, category, mangaToUse = dynamicManga)
            if (!started) {
                if (!LibraryUpdateJob.isRunningFlow.value) {
                    setRefreshing(false)
                }
            } else {
                showShellSnackbar(
                    message = appContext.getString(R.string.updating_library),
                    actionLabel = appContext.getString(R.string.cancel),
                    duration = SnackbarDuration.Long,
                    onAction = {
                        setRefreshing(false)
                        viewScope.launch(Dispatchers.IO) {
                            LibraryUpdateJob.stop(appContext)
                            NotificationReceiver.dismissNotification(
                                appContext,
                                Notifications.ID_LIBRARY_PROGRESS,
                            )
                        }
                    },
                )
            }
        }
        val mainActivity = activity as? MainActivity
        if (mainActivity != null) {
            mainActivity.showNotificationPermissionPrompt(true, onResult = startUpdate)
        } else {
            startUpdate()
        }
    }

    fun onSideNavWidthChanged() { }

    fun handleGeneralEvent(event: MotionEvent) { }

    fun jumpToNextCategory(next: Boolean): Boolean {
        if (presenter.categories.isEmpty()) return false
        val currentIndex = composeHolder.uiState.selectedCategoryIndex
        val target = currentIndex + if (next) 1 else -1
        if (target !in presenter.categories.indices) return false
        onComposeCategorySelected(target)
        return true
    }

    fun visibleHeaderHolder(): LibraryHeaderHolder? = null

    override fun showSheet() {
        closeTip()
        val sheetBehavior = binding.filterBottomSheet.filterBottomSheet.sheetBehavior
        when {
            sheetBehavior.isHidden() -> sheetBehavior?.collapse()
            !sheetBehavior.isExpanded() -> sheetBehavior?.expand()
            else -> showDisplayOptions()
        }
    }

    override fun hideSheet() {
        val sheetBehavior = binding.filterBottomSheet.filterBottomSheet.sheetBehavior
        when {
            sheetBehavior.isExpanded() -> sheetBehavior?.collapse()
            !sheetBehavior.isHidden() ->
                binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                    ?.hide()
        }
    }

    override fun toggleSheet() {
        closeTip()
        when {
            binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                .isHidden() ->
                binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                    ?.collapse()
            !binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                .isExpanded() ->
                binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                    ?.expand()
            else ->
                binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                    ?.hide()
        }
    }

    override fun canStillGoBack(): Boolean =
        isBindingInitialized &&
            binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                .isExpanded()

    @Deprecated("Deprecated in Java")
    override fun handleBack(): Boolean {
        if (!isBindingInitialized) return false
        if (binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                .isExpanded()
        ) {
            binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                ?.collapse()
            return true
        }
        return false
    }

    private fun setupFilterSheet() {
        val sheet = binding.filterBottomSheet.filterBottomSheet
        sheet.onExtraBottomPaddingChanged = { extraPx ->
            composeHolder.filterSheetExtraBottomPx = extraPx
        }
        sheet.onCreate(this)

        sheet.onGroupClicked = {
            when (it) {
                FilterBottomSheet.ACTION_REFRESH -> onRefresh()
                FilterBottomSheet.ACTION_FILTER -> onFilterChanged()
                FilterBottomSheet.ACTION_HIDE_FILTER_TIP -> showFilterTip()
                FilterBottomSheet.ACTION_DISPLAY -> showDisplayOptions()
                FilterBottomSheet.ACTION_EXPAND_COLLAPSE_ALL -> presenter.toggleAllCategoryVisibility()
                FilterBottomSheet.ACTION_GROUP_BY -> showGroupOptions()
            }
        }

        sheet.sheetBehavior?.addBottomSheetCallback(
            object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onStateChanged(
                    bottomSheet: View,
                    newState: Int,
                ) {
                    syncComposeBottomPadding()
                    if (newState == BottomSheetBehavior.STATE_HIDDEN ||
                        newState == BottomSheetBehavior.STATE_COLLAPSED ||
                        newState == BottomSheetBehavior.STATE_EXPANDED
                    ) {
                        mainShellState?.requestBlurRefresh()
                    }
                }

                override fun onSlide(
                    bottomSheet: View,
                    slideOffset: Float,
                ) {
                    syncComposeBottomPadding()
                }
            },
        )
        binding.root.post { syncComposeBottomPadding() }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.library, menu)

        val searchItem = activityBinding?.searchToolbar?.searchItem
        val searchView = activityBinding?.searchToolbar?.searchView
        activityBinding?.searchToolbar?.setQueryHint(resources?.getString(R.string.library_search_hint), query.isEmpty())
        attachTokenBackspaceWatcher()

        if (showAllCategoriesView == null) {
            showAllCategoriesView =
                (searchView as? MiniSearchView)?.addSearchModifierIcon { context ->
                    ImageView(context).apply {
                        isSelected = presenter.forceShowAllCategories
                        isGone = true
                        setOnClickListener { toggleSearchShowAllCategories() }
                        val pad = 12.dpToPx
                        setPadding(pad, 0, pad, 0)
                        setImageResource(R.drawable.ic_show_all_categories_24dp)
                        background = context.getResourceDrawable(R.attr.selectableItemBackgroundBorderless)
                        imageTintList = ColorStateList.valueOf(context.getResourceColor(R.attr.actionBarTintColor))
                        tooltipText = resources?.getText(R.string.show_all_categories)
                    }
                }
        }
        syncSearchShowAllCategoriesState()

        activityBinding?.toolbarFilterButton?.setOnClickListener { openSearchFilterSheet() }

        if (query.isNotEmpty()) {
            if (activityBinding?.searchToolbar?.isSearchExpanded != true) {
                searchItem?.expandActionView()
                searchView?.setQuery(query, true)
                searchView?.clearFocus()
            } else {
                searchView?.setQuery(query, false)
            }
            search(query)
        } else if (activityBinding?.searchToolbar?.isSearchExpanded == true) {
            searchItem?.collapseActionView()
        }
        activityBinding?.toolbarFilterButton?.isGone = activityBinding?.searchToolbar?.isSearchExpanded != true

        setOnQueryTextChangeListener(activityBinding?.searchToolbar?.searchView) {
            search(it)
            true
        }
    }

    override fun onActionViewExpand(item: MenuItem?) {
        setToolbarFilterButtonVisible(true, animated = true)
        syncSearchShowAllCategoriesState()
    }

    private fun openSearchFilterSheet() {
        val activity = activity as? MainActivity ?: return
        val anchor = activityBinding?.toolbarFilterButton ?: return
        val dialog = ComposeAnchoredDialog(activity, anchor)
        dialog.setContent {
            LibrarySearchFilterSheetContent(
                minDateAddedMillis = presenter.earliestDateAdded,
                showOptional = query.isNotBlank(),
                seriesTypeOptions = presenter.availableSeriesTypes,
                showScore = presenter.isLoggedIntoTracking,
                onFieldSelected = { combinator, optional, field, separator, value ->
                    insertSearchToken(combinator, optional, field, separator, value)
                    dialog.dismiss()
                },
                onDateRangeSelected = { combinator, optional, field, startValue, endValue ->
                    insertSearchDateRangeToken(combinator, optional, field, startValue, endValue)
                    dialog.dismiss()
                },
            )
        }
        dialog.show()
    }

    private fun insertSearchToken(
        combinator: SearchCombinator,
        optional: Boolean,
        field: LibrarySearchFieldOption,
        separator: String,
        value: String?,
    ) {
        val wrapInQuotes = !field.isComparison && value == null
        val insertedValue = if (wrapInQuotes) "\"\"" else value.orEmpty()

        insertSearchTokenText(
            combinator = combinator,
            optional = optional,
            core = "${field.token}$separator$insertedValue",
            trackBackspaceRange = !field.opensDatePicker,
            cursorInsideQuotes = wrapInQuotes,
        )
    }

    private fun insertSearchDateRangeToken(
        combinator: SearchCombinator,
        optional: Boolean,
        field: LibrarySearchFieldOption,
        startValue: String,
        endValue: String,
    ) {
        insertSearchTokenText(
            combinator = combinator,
            optional = optional,
            core = "(${field.token}>=$startValue, ${field.token}<=$endValue)",
            trackBackspaceRange = false,
            cursorInsideQuotes = false,
        )
    }

    private fun insertSearchTokenText(
        combinator: SearchCombinator,
        optional: Boolean,
        core: String,
        trackBackspaceRange: Boolean,
        cursorInsideQuotes: Boolean,
    ) {
        val searchView = activityBinding?.searchToolbar?.searchView ?: return
        val existing =
            searchView.query
                ?.toString()
                .orEmpty()
                .trimEnd()
                .removeSuffix(",")
                .removeSuffix("||")
                .removeSuffix("-")
                .trimEnd()
        val excluding = combinator == SearchCombinator.NOT
        val prefix =
            when {
                existing.isEmpty() -> if (excluding) "-" else ""
                optional -> if (excluding) "$existing || -" else "$existing || "
                else -> if (excluding) "$existing -" else "$existing, "
            }

        val newQuery = "$prefix$core"
        val searchItem = activityBinding?.searchToolbar?.searchItem
        if (searchItem?.isActionViewExpanded != true) {
            searchItem?.expandActionView()
        }
        searchView.setQuery(newQuery, false)
        searchView.requestFocus()

        if (trackBackspaceRange) {
            pendingTokenRange = existing.length until newQuery.length
        }

        if (cursorInsideQuotes) {
            searchEditText()?.setSelection(newQuery.length - 1)
        }
    }

    private fun searchEditText(): EditText? =
        activityBinding?.searchToolbar?.searchView?.findViewById(androidx.appcompat.R.id.search_src_text)

    private fun attachTokenBackspaceWatcher() {
        if (tokenBackspaceWatcher != null) return
        val editText = searchEditText() ?: return

        val watcher =
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) {
                    val range = pendingTokenRange
                    pendingTokenRange = null
                    if (range == null || before != 1 || count != 0 || start !in range) return

                    editText.post {
                        val text = editText.text ?: return@post
                        val start = range.first.coerceIn(0, text.length)
                        val end = range.last.coerceIn(start, text.length)
                        if (end > start) {
                            text.delete(start, end)
                        }
                        editText.setSelection(start.coerceIn(0, text.length))
                    }
                }

                override fun afterTextChanged(s: Editable?) {}
            }
        editText.addTextChangedListener(watcher)
        tokenBackspaceWatcher = watcher
    }

    override fun onActionViewCollapse(item: MenuItem?) {
        setToolbarFilterButtonVisible(false, animated = true)
        clearSearchShowAllCategoriesState()
    }

    private fun setToolbarFilterButtonVisible(
        visible: Boolean,
        animated: Boolean = false,
    ) {
        val button = activityBinding?.toolbarFilterButton ?: return
        if (animated) {
            (button.parent as? ViewGroup)?.let { parent ->
                androidx.transition.TransitionManager.beginDelayedTransition(
                    parent,
                    androidx.transition
                        .TransitionSet()
                        .addTransition(androidx.transition.Fade())
                        .addTransition(androidx.transition.ChangeBounds())
                        .setDuration(200L),
                )
            }
        }
        button.isVisible = visible
    }

    override fun onSearchActionViewLongClickQuery(): String? {
        if (preferences.showLibrarySearchSuggestions().get()) {
            val suggestion = preferences.librarySearchSuggestion().get().takeIf { it.isNotBlank() }
            return suggestion?.removeSuffix("…")
        }
        return null
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_search -> expandActionViewFromInteraction = true
            R.id.action_filter -> {
                hasExpanded = true
                val sheetBehavior = binding.filterBottomSheet.filterBottomSheet.sheetBehavior
                if (!sheetBehavior.isExpanded() && !sheetBehavior.isSettling()) {
                    sheetBehavior?.expand()
                } else {
                    showDisplayOptions()
                }
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun createActionModeIfNeeded() {
        if (actionMode == null) {
            recordAppBarScrollProgress(0f)
            recordBottomBarHiddenProgress(0f)
            actionMode = (activity as? AppCompatActivity)?.startSupportActionMode(this)
            val view = activity?.window?.currentFocus ?: return
            val imm =
                activity?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    ?: return
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    fun showCategoriesController() {
        router.pushController(CategoryController().withFadeTransaction())
        displaySheet?.dismiss()
    }

    private fun destroyActionModeIfNeeded() {
        actionMode?.finish()
    }

    private fun invalidateActionMode() {
        actionMode?.invalidate()
    }

    override fun onCreateActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        mode.menuInflater.inflate(R.menu.library_selection, menu)
        return true
    }

    override fun onPrepareActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        val count = selectedMangas.size
        val migrationItem = menu.findItem(R.id.action_migrate)
        val shareItem = menu.findItem(R.id.action_share)
        val categoryItem = menu.findItem(R.id.action_move_to_category)
        val editItem = menu.findItem(R.id.action_edit_manga)
        categoryItem.isVisible = presenter.allCategories.size > 1
        editItem.isVisible = selectedMangas.isNotEmpty() && selectedMangas.all { !it.isLocal() }
        migrationItem.isVisible = selectedMangas.any { it.source != LocalSource.ID }
        shareItem.isVisible = migrationItem.isVisible
        if (count == 0) {
            destroyActionModeIfNeeded()
        } else {
            mode.title = resources?.getString(R.string.selected_, count)
        }
        return false
    }

    override fun onActionItemClicked(
        mode: ActionMode,
        item: MenuItem,
    ): Boolean {
        when (item.itemId) {
            R.id.action_select_all -> selectAllInActiveCategory()
            R.id.action_select_inverse -> invertSelectionInActiveCategory()
            R.id.action_move_to_category -> showChangeMangaCategoriesSheet()
            R.id.action_edit_manga -> {
                val ids = selectedMangas.mapNotNull { it.id }.distinct().toLongArray()
                if (ids.isNotEmpty()) {
                    BulkEditMangaDialog(this, ids).showDialog(router)
                }
            }
            R.id.action_share -> shareManga()
            R.id.action_delete -> showDeleteMangasDialog()
            R.id.action_download_next_1 -> onComposeDownloadOptionSelected(BulkDownloadOption.NEXT_1)
            R.id.action_download_next_5 -> onComposeDownloadOptionSelected(BulkDownloadOption.NEXT_5)
            R.id.action_download_next_10 -> onComposeDownloadOptionSelected(BulkDownloadOption.NEXT_10)
            R.id.action_download_next_25 -> onComposeDownloadOptionSelected(BulkDownloadOption.NEXT_25)
            R.id.action_download_all_unread -> onComposeDownloadOptionSelected(BulkDownloadOption.UNREAD)
            R.id.action_download_bookmarked -> onComposeDownloadOptionSelected(BulkDownloadOption.BOOKMARKED)
            R.id.action_download_unread -> Unit
            R.id.action_mark_as_read -> {
                showMarkReadStatusDialog(R.string.mark_all_chapters_as_read, R.string.mark_as_read) {
                    markReadStatus(R.string.marked_as_read, true)
                }
            }
            R.id.action_mark_as_unread -> {
                showMarkReadStatusDialog(R.string.mark_all_chapters_as_unread, R.string.mark_as_unread) {
                    markReadStatus(R.string.marked_as_unread, false)
                }
            }
            R.id.action_migrate -> {
                val skipPre = preferences.skipPreMigration().get()
                PreMigrationController.navigateToMigration(
                    skipPre,
                    router,
                    selectedMangas.filter { !it.isLocal() }.mapNotNull { it.id },
                )
                destroyActionModeIfNeeded()
            }
            else -> return false
        }
        return true
    }

    private fun showDeleteMangasDialog() {
        val hostActivity = activity ?: return
        val options =
            arrayOf(
                R.string.remove_downloads,
                R.string.remove_from_library,
            ).map { hostActivity.getString(it) }
        hostActivity
            .materialAlertDialog()
            .setTitle(R.string.remove)
            .setMultiChoiceItems(
                options.toTypedArray(),
                options.map { true }.toBooleanArray(),
            ) { dialog, position, _ ->
                if (position == 0) {
                    val listView = (dialog as AlertDialog).listView
                    listView.setItemChecked(position, true)
                }
            }.setPositiveButton(R.string.remove) { dialog, _ ->
                val listView = (dialog as AlertDialog).listView
                if (listView.isItemChecked(1)) {
                    deleteMangasFromLibrary()
                } else {
                    val mangas = selectedMangas.toList()
                    presenter.confirmDeletion(mangas, false)
                }
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
            .apply {
                disableItems(arrayOf(options.first()))
            }
    }

    private fun showMarkReadStatusDialog(
        messageRes: Int,
        positiveButtonRes: Int,
        onPositive: () -> Unit,
    ) {
        val hostActivity = activity ?: return
        val dialogBinding = MarkReadStatusDialogBinding.inflate(hostActivity.layoutInflater)
        dialogBinding.mangaStack.setupMangaCoverStack(selectedMangas.toList())
        dialogBinding.message.setText(messageRes)
        hostActivity
            .materialAlertDialog()
            .setView(dialogBinding.root)
            .setPositiveButton(positiveButtonRes) { _, _ -> onPositive() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun markReadStatus(
        resource: Int,
        markRead: Boolean,
    ) {
        val mapMangaChapters = presenter.markReadStatus(selectedMangas.toList(), markRead)
        destroyActionModeIfNeeded()
        val context = view?.context ?: return
        showShellSnackbar(
            message = context.getString(resource),
            actionLabel = context.getString(R.string.undo),
            duration = SnackbarDuration.Long,
            onAction = { presenter.undoMarkReadStatus(mapMangaChapters) },
            onDismiss = { presenter.confirmMarkReadStatus(mapMangaChapters, markRead) },
            isUndo = true,
        )
    }

    private fun shareManga() {
        val context = view?.context ?: return
        val mangas = selectedMangas.toList()
        val urlList = presenter.getMangaUrls(mangas)
        if (urlList.isEmpty()) return
        val urls = urlList.joinToString("\n")
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/*"
                putExtra(Intent.EXTRA_TEXT, urls)
            }
        startActivity(Intent.createChooser(intent, context.getString(R.string.share)))
    }

    open fun deleteMangasFromLibrary() {
        val mangas = selectedMangas.toList()
        presenter.removeMangaFromLibrary(mangas)
        destroyActionModeIfNeeded()
        val context = activity ?: view?.context ?: return
        showShellSnackbar(
            message = context.getString(R.string.removed_from_library),
            actionLabel = context.getString(R.string.undo),
            duration = SnackbarDuration.Long,
            onAction = { presenter.reAddMangas(mangas) },
            onDismiss = { presenter.confirmDeletion(mangas) },
            isUndo = true,
        )
    }

    private fun showChangeMangaCategoriesSheet() {
        val activity = activity ?: return
        selectedMangas.toList().moveCategories(presenter.db, activity) {
            presenter.getLibrary()
            destroyActionModeIfNeeded()
        }
    }

    fun updateDownloadStatus(isRunning: Boolean) {
        (activity as? MainActivity)?.downloadStatusChanged(isRunning)
    }

    companion object {
        internal const val SEARCH_DEBOUNCE_MS = 110L

        @Volatile
        private var cachedUiState: LibraryUiState? = null

        fun clearCachedUiState() {
            cachedUiState = null
        }

        private fun updateCachedUiState(
            state: LibraryUiState,
            hasActiveFilters: Boolean,
        ) {
            cachedUiState =
                if (state.categories.isNotEmpty() || state.hasAnyItems) {
                    sanitizeLibraryUiStateForCache(state)
                } else if (!hasActiveFilters) {
                    null
                } else {
                    cachedUiState
                }
        }
    }
}

internal fun sanitizeLibraryUiStateForCache(state: LibraryUiState): LibraryUiState =
    state.copy(
        categories =
            state.categories.map { category ->
                if (category.isSelected || category.isRefreshing) {
                    category.copy(isSelected = false, isRefreshing = false)
                } else {
                    category
                }
            },
        selectionMode = LibrarySelectionState(),
        hopperVisible = true,
        isLoading = false,
        isRefreshing = false,
        errorMessage = null,
        globalSearchQuery = null,
        scrollToTopToken = 0,
    )

internal sealed interface LibraryRefreshTarget {
    data object FullLibrary : LibraryRefreshTarget

    data class DefaultCategory(
        val category: Category,
    ) : LibraryRefreshTarget

    data class GroupedCategory(
        val category: Category,
    ) : LibraryRefreshTarget
}

internal fun resolveLibraryRefreshTarget(
    showAllCategories: Boolean,
    groupType: Int,
    currentCategoryId: Int,
    categories: List<Category>,
    allCategories: List<Category>,
): LibraryRefreshTarget {
    if (showAllCategories || categories.size <= 1) {
        return LibraryRefreshTarget.FullLibrary
    }
    return if (groupType == BY_DEFAULT) {
        allCategories
            .find { it.id == currentCategoryId }
            ?.let { LibraryRefreshTarget.DefaultCategory(it) }
            ?: LibraryRefreshTarget.FullLibrary
    } else {
        categories
            .find { it.id == currentCategoryId }
            ?.let { LibraryRefreshTarget.GroupedCategory(it) }
            ?: LibraryRefreshTarget.FullLibrary
    }
}
