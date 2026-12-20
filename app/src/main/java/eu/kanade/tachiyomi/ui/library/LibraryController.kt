package eu.kanade.tachiyomi.ui.library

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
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
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.github.florent37.viewtooltip.ViewTooltip
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import eu.davidea.flexibleadapter.FlexibleAdapter
import eu.davidea.flexibleadapter.items.IFlexible
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Category
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.download.DownloadJob
import eu.kanade.tachiyomi.data.download.MassDownloadGuard
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.databinding.MarkReadStatusDialogBinding
import eu.kanade.tachiyomi.presentation.library.LibraryScreen
import eu.kanade.tachiyomi.presentation.library.LibrarySelectionAction
import eu.kanade.tachiyomi.presentation.library.MangaItemUi
import eu.kanade.tachiyomi.source.LocalSource
import eu.kanade.tachiyomi.ui.base.BulkDownloadOption
import eu.kanade.tachiyomi.ui.base.MaterialMenuSheet
import eu.kanade.tachiyomi.ui.base.MiniSearchView
import eu.kanade.tachiyomi.ui.base.SelectionRangeHelper
import eu.kanade.tachiyomi.ui.base.SelectionState
import eu.kanade.tachiyomi.ui.base.controller.BaseCoroutineController
import eu.kanade.tachiyomi.ui.category.CategoryController
import eu.kanade.tachiyomi.ui.category.ManageCategoryDialog
import eu.kanade.tachiyomi.ui.library.LibraryGroup.BY_DEFAULT
import eu.kanade.tachiyomi.ui.library.compose.LibraryComposeBinding
import eu.kanade.tachiyomi.ui.library.compose.LibraryComposeStateHolder
import eu.kanade.tachiyomi.ui.library.compose.buildLibraryUiState
import eu.kanade.tachiyomi.ui.library.compose.createLibraryComposeBinding
import eu.kanade.tachiyomi.ui.library.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.library.display.TabbedLibraryDisplaySheet
import eu.kanade.tachiyomi.ui.library.filter.FilterBottomSheet
import eu.kanade.tachiyomi.ui.library.search.compose.LibrarySearchFieldOption
import eu.kanade.tachiyomi.ui.library.search.compose.LibrarySearchFilterSheetContent
import eu.kanade.tachiyomi.ui.library.search.compose.SearchCombinator
import eu.kanade.tachiyomi.ui.main.BottomSheetController
import eu.kanade.tachiyomi.ui.main.FloatingSearchInterface
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.main.RootSearchInterface
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.recordAppBarScrollProgress
import eu.kanade.tachiyomi.ui.main.compose.recordBottomBarHiddenProgress
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.ui.migration.manga.design.PreMigrationController
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.source.globalsearch.GlobalSearchController
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.lang.toNormalized
import eu.kanade.tachiyomi.util.moveCategories
import eu.kanade.tachiyomi.util.system.addCheckBoxPrompt
import eu.kanade.tachiyomi.util.system.disableItems
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.system.getResourceDrawable
import eu.kanade.tachiyomi.util.system.isImeVisible
import eu.kanade.tachiyomi.util.system.isPromptChecked
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.rootWindowInsetsCompat
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.collapse
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.getItemView
import eu.kanade.tachiyomi.util.view.hide
import eu.kanade.tachiyomi.util.view.isControllerVisible
import eu.kanade.tachiyomi.util.view.isExpanded
import eu.kanade.tachiyomi.util.view.isHidden
import eu.kanade.tachiyomi.util.view.isSettling
import eu.kanade.tachiyomi.util.view.setOnQueryTextChangeListener
import eu.kanade.tachiyomi.util.view.snack
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import eu.kanade.tachiyomi.widget.ComposeAnchoredDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

open class LibraryController(
    bundle: Bundle? = null,
    val preferences: PreferencesHelper = Injekt.get(),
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

    var singleCategory: Boolean = false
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

    private var lastItemPosition: Int? = null
    private var lastItem: IFlexible<*>? = null

    override var presenter = LibraryPresenter()

    private var observeLater: Boolean = false
    var searchItem = SearchGlobalItem()

    var snack: Snackbar? = null
    var displaySheet: TabbedLibraryDisplaySheet? = null

    private var hasExpanded = false

    val hasActiveFilters: Boolean
        get() = presenter.hasActiveFilters

    private val composeHolder = LibraryComposeStateHolder()
    private var currentCategoryName: String = ""
    private var hasReceivedLibraryUpdate = false
    private var isRefreshingCompose = false
    private var scrollToTopToken = 0
    private var currentPageAtTop = true
    private var currentPageScrolling = false
    private var imeVisible = false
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

    private fun rebuildUiState() {
        if (!isBindingInitialized) return
        val context = view?.context ?: binding.root.context
        composeHolder.uiState =
            buildLibraryUiState(
                presenter = presenter,
                preferences = preferences,
                context = context,
                query = query,
                selectedIds = selectedMangas.mapNotNull { it.id }.toSet(),
                selectionActive = selectedMangas.isNotEmpty(),
                activeCategoryOrder = activeCategory,
                hopperGravityValue = hopperGravity,
                hopperVisible = computeHopperVisible(),
                isLoading = !hasReceivedLibraryUpdate,
                isRefreshing = isRefreshingCompose,
                refreshEnabled = pullRefreshEnabled,
                scrollToTopToken = scrollToTopToken,
                showGlobalSearch = !isSubClass && query.isNotBlank(),
                sourceIconCache = if (preferences.sourceBadge().get()) sourceIconCache else null,
                showCategoryRefresh = !isSubClass,
                isIndexingDownloads = presenter.isDownloadCacheInitializing.value,
            )
        composeHolder.uiState.selectedCategory?.let { currentCategoryName = it.name }
    }

    open fun updateHopperY(windowInsets: WindowInsetsCompat? = null) {
        if (!isBindingInitialized) return
        val view = view ?: return
        val insets = windowInsets ?: view.rootWindowInsetsCompat
        val ime =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && insets?.isImeVisible() == true
        if (ime != imeVisible) {
            imeVisible = ime
            rebuildUiState()
        }
    }

    fun resetHopperY() {
        currentPageAtTop = true
        currentPageScrolling = false
        rebuildUiState()
    }

    fun hideHopper(hide: Boolean) {
        preferences.hideHopper().set(hide)
        rebuildUiState()
    }

    fun updateFilterSheetY() {
        if (!isBindingInitialized) return
        val systemInsets = view?.rootWindowInsetsCompat?.getInsets(systemBars())
        val systemBottom = systemInsets?.bottom ?: 0
        val shellState = if (!isSubClass) mainShellState else null
        val bottomSheet = binding.filterBottomSheet.filterBottomSheet
        val bottomBarPadding =
            if (shellState != null && !shellState.isTablet && shellState.bottomNavVisible) {
                val barPx = shellState.restingBottomPaddingPx
                val visibleBarPx = (barPx * (1f - shellState.bottomBarHiddenProgress)).toInt()
                maxOf(visibleBarPx, systemBottom)
            } else {
                val bottomBar = if (!isSubClass) activityBinding?.bottomNav else null
                if (bottomBar != null && bottomBar.height > 0) {
                    maxOf((bottomBar.height - bottomBar.translationY).toInt(), systemBottom)
                } else {
                    systemBottom
                }
            }
        bottomSheet.translationY = 0f
        bottomSheet.updatePaddingRelative(bottom = bottomBarPadding)
        bottomSheet.sheetBehavior?.peekHeight = 66.dpToPx + bottomBarPadding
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
            return
        }
        val showCategory =
            showCategoryInTitle &&
                !singleCategory &&
                currentCategoryName.isNotBlank() &&
                query.isBlank()
        activityBinding?.searchToolbar?.subtitle =
            when {
                showCategory && isFindingDownloads ->
                    "$currentCategoryName - ${view?.context?.getString(R.string.finding_downloads)}"
                showCategory -> currentCategoryName
                isFindingDownloads -> view?.context?.getString(R.string.finding_downloads)
                else -> null
            }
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
        MaterialMenuSheet(
            activity!!,
            items,
            activity!!.getString(R.string.group_library_by),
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
                LaunchedEffect(
                    shellState?.restingBottomPaddingPx,
                    shellState?.bottomBarHiddenProgress,
                    shellState?.bottomNavVisible,
                ) {
                    updateFilterSheetY()
                }
                val contentPadding =
                    rememberShellContentPadding(
                        shellState = shellState,
                        extraBottom = with(density) { composeHolder.filterSheetExtraBottomPx.toDp() },
                    )
                LibraryScreen(
                    state = state,
                    contentPadding = contentPadding,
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
                )
            }
        }
        setupFilterSheet()
        setPreferenceFlows()
        LibraryUpdateJob.updateFlow
            .debounce(200.milliseconds)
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
            singleCategory = presenter.categories.size <= 1
            if (isBindingInitialized) {
                refreshTopPadding()
                updateFilterSheetY()
            }
            activityBinding?.appBar?.setToolbarModeBy(this)
            activityBinding?.appBar?.hideBigView(false)
            activityBinding?.appBar?.y = 0f
            activityBinding?.appBar?.updateAppBarAfterY(null)
        } else {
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
    }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        if (!isBindingInitialized) return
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
        destroyActionModeIfNeeded()
        displaySheet?.dismiss()
        displaySheet = null

        showAllCategoriesView?.let {
            (activityBinding?.searchToolbar?.searchView as? MiniSearchView)?.removeSearchModifierIcon(it)
        }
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

    private fun onComposeCategorySelected(index: Int) {
        val category = presenter.categories.getOrNull(index) ?: return
        activeCategory = category.order
        lastUsedCategory = category.order
        lastUsedCategoryAtTop = index == 0
        if (!isSubClass) {
            preferences.lastUsedCategory().set(category.order)
            preferences.lastUsedCategoryAtTop().set(lastUsedCategoryAtTop)
        }
        currentCategoryName = category.name
        currentPageAtTop = true
        currentPageScrolling = false
        if (!presenter.showAllCategories) {
            presenter.switchSection(category.order)
        } else {
            rebuildUiState()
        }
        activityBinding?.appBar?.y = 0f
        activityBinding?.appBar?.updateAppBarAfterY(null)
        recordAppBarScrollProgress(0f)
        recordBottomBarHiddenProgress(0f)
        setSubtitle()
    }

    private fun onComposeVisibleCategoryChanged(index: Int) {
        val category = presenter.categories.getOrNull(index) ?: return
        if (activeCategory == category.order && currentCategoryName == category.name) return
        activeCategory = category.order
        lastUsedCategory = category.order
        lastUsedCategoryAtTop = index == 0
        if (!isSubClass) {
            preferences.lastUsedCategory().set(category.order)
            preferences.lastUsedCategoryAtTop().set(lastUsedCategoryAtTop)
        }
        currentCategoryName = category.name
        composeHolder.uiState = composeHolder.uiState.copy(selectedCategoryIndex = index)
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
        updateCategoryInternal(category)
        rebuildUiState()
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
        if (categoryIndex != composeHolder.uiState.selectedCategoryIndex) return
        val changed = currentPageAtTop != isAtTop || currentPageScrolling != isScrolling
        currentPageAtTop = isAtTop
        currentPageScrolling = isScrolling
        if (changed) {
            rebuildUiState()
        }
    }

    private fun onComposeRefresh() {
        if (!pullRefreshEnabled) return
        val context = view?.context ?: return
        if (LibraryUpdateJob.isRunning(context)) return
        isRefreshingCompose = true
        rebuildUiState()
        when {
            !presenter.showAllCategories && presenter.groupType == BY_DEFAULT -> {
                presenter.allCategories.find { it.id == presenter.currentCategory }?.let {
                    updateLibrary(it)
                } ?: run {
                    isRefreshingCompose = false
                    rebuildUiState()
                }
            }
            !presenter.showAllCategories -> {
                presenter.categories.find { it.id == presenter.currentCategory }?.let {
                    updateCategoryInternal(it)
                } ?: run {
                    isRefreshingCompose = false
                    rebuildUiState()
                }
            }
            else -> updateLibrary()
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
        val isShowAllCategoriesSet = preferences.showAllCategories().get()
        if (!query.isNullOrBlank() && this.query.isBlank() && !isShowAllCategoriesSet) {
            presenter.forceShowAllCategories = preferences.showAllCategoriesWhenSearchingSingleCategory().get()
            presenter.getLibrary()
        } else if (query.isNullOrBlank() && this.query.isNotBlank() && !isShowAllCategoriesSet) {
            if (!isSubClass) {
                preferences
                    .showAllCategoriesWhenSearchingSingleCategory()
                    .set(presenter.forceShowAllCategories)
            }
            presenter.forceShowAllCategories = false
            presenter.getLibrary()
        }

        if (query != this.query && !query.isNullOrBlank()) {
            scrollToTopToken++
        }
        this.query = query?.toNormalized() ?: ""
        showAllCategoriesView?.isGone = isShowAllCategoriesSet || presenter.groupType != BY_DEFAULT || this.query.isBlank()
        showAllCategoriesView?.isSelected = presenter.forceShowAllCategories
        if (this.query.isNotBlank()) {
            searchItem.string = this.query
        }
        if (presenter.allLibraryItems.isEmpty()) {
            rebuildUiState()
            return
        }
        filterJob?.cancel()
        filterJob =
            viewScope.launchUI {
                rebuildUiState()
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

    private fun handleMangaLongClick(manga: Manga) {
        snack?.dismiss()
        if (libraryLayout == LibraryItem.LAYOUT_COVER_ONLY_GRID && actionMode == null) {
            snack =
                view?.snack(manga.title) {
                    anchorView = activityBinding?.bottomNav
                    view.elevation = 15f.dpToPx
                }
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
            snack?.dismiss()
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
                        presenter.enqueueDownloads(resolved)
                    }.setNegativeButton(android.R.string.cancel, null)
                    .show()
            } else {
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
            snack?.dismiss()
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
            if (isRefreshingCompose) {
                isRefreshingCompose = false
                rebuildUiState()
            }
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
        val inQueue = LibraryUpdateJob.categoryInQueue(category.id)
        snack?.dismiss()
        snack =
            view?.snack(
                resources!!.getString(
                    when {
                        inQueue -> R.string._already_in_queue
                        LibraryUpdateJob.isRunning(context) -> R.string.adding_category_to_queue
                        else -> R.string.updating_
                    },
                    category.name,
                ),
                Snackbar.LENGTH_LONG,
            ) {
                anchorView = anchorView()
                view.elevation = 15f.dpToPx
                setAction(R.string.cancel) {
                    LibraryUpdateJob.stop(context)
                    viewScope.launchUI {
                        NotificationReceiver.dismissNotification(
                            context,
                            Notifications.ID_LIBRARY_PROGRESS,
                        )
                    }
                }
            }
        if (!inQueue) {
            LibraryUpdateJob.startNow(
                context,
                category,
                mangaToUse =
                    if (category.isDynamic) {
                        presenter.getMangaInCategories(category.id)
                    } else {
                        null
                    },
            )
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

    private fun anchorView(): View = binding.filterBottomSheet.filterBottomSheet

    private fun updateLibrary(category: Category? = null) {
        val view = view ?: return
        LibraryUpdateJob.startNow(view.context, category)
        snack =
            view.snack(R.string.updating_library) {
                anchorView = anchorView()
                this.view.elevation = 15f.dpToPx
                setAction(R.string.cancel) {
                    LibraryUpdateJob.stop(context)
                    viewScope.launchUI {
                        NotificationReceiver.dismissNotification(
                            context,
                            Notifications.ID_LIBRARY_PROGRESS,
                        )
                    }
                }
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
                        setOnClickListener {
                            presenter.forceShowAllCategories = !presenter.forceShowAllCategories
                            presenter.getLibrary()
                            isSelected = presenter.forceShowAllCategories
                        }
                        val pad = 12.dpToPx
                        setPadding(pad, 0, pad, 0)
                        setImageResource(R.drawable.ic_show_all_categories_24dp)
                        background = context.getResourceDrawable(R.attr.selectableItemBackgroundBorderless)
                        imageTintList = ColorStateList.valueOf(context.getResourceColor(R.attr.actionBarTintColor))
                        tooltipText = resources?.getText(R.string.show_all_categories)
                    }
                }
        }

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
                        text.delete(range.first, range.last)
                        editText.setSelection(range.first.coerceIn(0, text.length))
                    }
                }

                override fun afterTextChanged(s: Editable?) {}
            }
        editText.addTextChangedListener(watcher)
        tokenBackspaceWatcher = watcher
    }

    override fun onActionViewCollapse(item: MenuItem?) {
        setToolbarFilterButtonVisible(false, animated = true)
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
            actionMode = (activity as AppCompatActivity).startSupportActionMode(this)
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
        val options =
            arrayOf(
                R.string.remove_downloads,
                R.string.remove_from_library,
            ).map { activity!!.getString(it) }
        activity!!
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
        val dialogBinding = MarkReadStatusDialogBinding.inflate(activity!!.layoutInflater)
        dialogBinding.mangaStack.setupMangaCoverStack(selectedMangas.toList())
        dialogBinding.message.setText(messageRes)
        activity!!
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
        snack?.dismiss()
        snack =
            view?.snack(resource, Snackbar.LENGTH_INDEFINITE) {
                anchorView = anchorView()
                view.elevation = 15f.dpToPx
                var undoing = false
                setAction(R.string.undo) {
                    presenter.undoMarkReadStatus(mapMangaChapters)
                    undoing = true
                }
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!undoing) {
                                presenter.confirmMarkReadStatus(
                                    mapMangaChapters,
                                    markRead,
                                )
                            }
                        }
                    },
                )
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    private fun shareManga() {
        val context = view?.context ?: return
        val mangas = selectedMangas.toList()
        val urlList = presenter.getMangaUrls(mangas)
        if (urlList.isEmpty()) return
        val urls = presenter.getMangaUrls(mangas).joinToString("\n")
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
        snack?.dismiss()
        snack =
            view?.snack(
                activity?.getString(R.string.removed_from_library) ?: "",
                Snackbar.LENGTH_INDEFINITE,
            ) {
                anchorView = anchorView()
                view.elevation = 15f.dpToPx
                var undoing = false
                setAction(R.string.undo) {
                    presenter.reAddMangas(mangas)
                    undoing = true
                }
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!undoing) presenter.confirmDeletion(mangas)
                        }
                    },
                )
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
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
}
