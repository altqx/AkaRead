package eu.kanade.tachiyomi.ui.recents

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.preference.PreferenceManager
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.BackEventCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.backup.BackupRestoreJob
import eu.kanade.tachiyomi.data.database.models.Chapter
import eu.kanade.tachiyomi.data.database.models.History
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.download.DownloadJob
import eu.kanade.tachiyomi.data.download.DownloadQueueSort
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import eu.kanade.tachiyomi.data.notification.NotificationReceiver
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.presentation.browse.rememberShellScrollConnection
import eu.kanade.tachiyomi.presentation.core.components.BulkActionItem
import eu.kanade.tachiyomi.presentation.recents.DownloadUiState
import eu.kanade.tachiyomi.presentation.recents.RecentChapterUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsSectionType
import eu.kanade.tachiyomi.presentation.recents.RecentsSectionUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsViewTab
import eu.kanade.tachiyomi.ui.base.SelectionRangeHelper
import eu.kanade.tachiyomi.ui.base.SelectionState
import eu.kanade.tachiyomi.ui.base.SmallToolbarInterface
import eu.kanade.tachiyomi.ui.base.controller.BaseCoroutineController
import eu.kanade.tachiyomi.ui.base.controller.DialogController
import eu.kanade.tachiyomi.ui.main.BottomSheetController
import eu.kanade.tachiyomi.ui.main.FloatingSearchInterface
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.main.RootSearchInterface
import eu.kanade.tachiyomi.ui.main.TabbedInterface
import eu.kanade.tachiyomi.ui.main.compose.mainShellState
import eu.kanade.tachiyomi.ui.main.compose.recordAppBarScrollProgress
import eu.kanade.tachiyomi.ui.main.compose.recordBottomBarHiddenProgress
import eu.kanade.tachiyomi.ui.main.compose.rememberShellContentPadding
import eu.kanade.tachiyomi.ui.manga.MangaDetailsController
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.recents.compose.RECENTS_EXTRA_PLACEHOLDER_ID
import eu.kanade.tachiyomi.ui.recents.compose.RecentsComposeHost
import eu.kanade.tachiyomi.ui.recents.compose.RecentsUiStateMapper
import eu.kanade.tachiyomi.ui.recents.options.TabbedRecentsOptionsSheet
import eu.kanade.tachiyomi.util.addOrRemoveToFavorites
import eu.kanade.tachiyomi.util.chapter.updateTrackChapterMarkedAsRead
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.isLocal
import eu.kanade.tachiyomi.util.manga.ReleaseScheduleFormatter
import eu.kanade.tachiyomi.util.system.addCheckBoxPrompt
import eu.kanade.tachiyomi.util.system.ignoredSystemInsets
import eu.kanade.tachiyomi.util.system.isPromptChecked
import eu.kanade.tachiyomi.util.system.isTablet
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.setCustomTitleAndMessage
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.withUIContext
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.isControllerVisible
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import eu.kanade.tachiyomi.util.view.requestFilePermissionsSafe
import eu.kanade.tachiyomi.util.view.setOnQueryTextChangeListener
import eu.kanade.tachiyomi.util.view.snack
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Locale
import kotlin.math.max

class RecentsController(
    bundle: Bundle? = null,
    var launchWithType: RecentsViewType? = null,
) : BaseCoroutineController<ComposeViewBinding, RecentsPresenter>(bundle),
    TabbedInterface,
    RootSearchInterface,
    FloatingSearchInterface,
    BottomSheetController,
    ActionMode.Callback {
    init {
        setHasOptionsMenu(true)
        retainViewMode = RetainViewMode.RETAIN_DETACH
    }

    var displaySheet: TabbedRecentsOptionsSheet? = null

    override var presenter = RecentsPresenter()
    private var snack: Snackbar? = null
    private var forceBypassEnabled by mutableStateOf(presenter.preferences.forceBypassCloudflare())

    private var query = ""
        set(value) {
            field = value
            presenter.query = value
        }

    private var mapper: RecentsUiStateMapper? = null
    private var uiState by mutableStateOf(RecentsUiState(isLoading = true))
    private var activeDownloadMenuKey by mutableStateOf<String?>(null)
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var scrollToTopToken by mutableIntStateOf(0)
    private var lastSystemTopPx = 0
    private var lastSystemBottomPx = 0
    private var hasLoadedOnce = false
    private var isRefreshingFromLibrary = false
    private var actionMode: ActionMode? = null
    private var selectionState by mutableStateOf(SelectionState<Long>())
    private var bulkActions by mutableStateOf<List<BulkActionItem>>(emptyList())

    private val showingDownloads: Boolean
        get() = uiState.downloadsSheetVisible

    override val mainRecycler: RecyclerView?
        get() = null

    override fun getTitle(): String? = view?.context?.getString(R.string.recents)

    override fun getSearchTitle(): String? =
        searchTitle(
            view
                ?.context
                ?.getString(
                    when (presenter.viewType) {
                        RecentsViewType.History -> R.string.history
                        RecentsViewType.Updates -> R.string.updates
                        else -> R.string.updates_and_history
                    },
                )?.lowercase(Locale.ROOT),
        )

    override fun showTabs(): Boolean = activity?.isTablet() != true || activityBinding?.sideNav?.isExpanded != true

    fun setupTabs(animate: Boolean) {
        val tabs = activityBinding?.mainTabs ?: return
        tabs.removeAllTabs()
        tabs.clearOnTabSelectedListeners()
        val selectedTab = presenter.viewType
        RecentsViewType.entries.forEach { viewType ->
            tabs.addTab(
                tabs.newTab().setText(viewType.stringRes).also { tab ->
                    tab.view.tooltipText = null
                },
                viewType == selectedTab,
            )
        }
        tabs.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab?) {
                    setViewType(RecentsViewType.valueOf(tab?.position))
                }

                override fun onTabUnselected(tab: TabLayout.Tab?) {}

                override fun onTabReselected(tab: TabLayout.Tab?) {
                    scrollToTopToken++
                }
            },
        )
        (activity as? MainActivity)?.showTabBar(showTabs() && !showingDownloads, animate)
        if (isBindingInitialized) {
            activityBinding?.appBar?.useTabsInPreLayout = showTabs()
            binding.composeView.requestApplyInsets()
        }
    }

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        launchWithType?.let {
            presenter.toggleGroupRecents(it, getRecents = false)
            launchWithType = null
        }
        markUpdatesSeenIfNeeded()
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        (activity as? MainActivity)?.cachedSystemInsets?.let {
            lastSystemTopPx = it.top
            lastSystemBottomPx = it.bottom
        }
        activityBinding?.appBar?.apply {
            lockYPos = false
            y = 0f
            useTabsInPreLayout = showTabs()
            setToolbarModeBy(this@RecentsController)
            hideBigView(false)
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.composeView) { _, insets ->
            updateContentPadding(insets)
            insets
        }
        binding.composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout {
            if (isBindingInitialized) binding.composeView.requestApplyInsets()
        }
        activityBinding?.bottomNav?.doOnLayout {
            if (isBindingInitialized) updateContentPadding()
        }
        binding.composeView.doOnLayout { updateContentPadding() }

        collectDisplayPreferenceFlows()
        presenter.downloadManager.isInitializing
            .onEach { indexing ->
                if (isBindingInitialized && uiState.isIndexingDownloads != indexing) {
                    uiState = uiState.copy(isIndexingDownloads = indexing)
                }
            }.launchIn(viewScope)
        rebuildUiState()
        updateContentPadding()

        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val contentPadding = rememberShellContentPadding(shellState)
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
                    RecentsComposeHost(
                        state = uiState,
                        contentPadding = contentPadding,
                        nestedScrollConnection = scrollConnection,
                        scrollToTopToken = scrollToTopToken,
                        activeDownloadMenuKey = activeDownloadMenuKey,
                        onDismissDownloadMenu = { activeDownloadMenuKey = null },
                        onStartDownloadNow = ::onStartDownloadNow,
                        onDeleteDownload = ::onDeleteDownload,
                        onItemClick = ::onRecentItemClick,
                        onItemLongClick = ::onRecentLongClick,
                        onCoverClick = ::onRecentCoverClick,
                        onDownloadClick = ::onRecentDownloadClick,
                        onAddToLibraryClick = ::onAddToLibraryClick,
                        onRemoveHistoryClick = ::onRecentLongClick,
                        onToggleExtraChapters = ::onToggleExtraChapters,
                        onSubChapterClick = ::onRecentItemClick,
                        onSubChapterLongClick = ::onRecentLongClick,
                        onSectionFooterClick = ::onSectionFooterClick,
                        onTabSelected = ::onTabSelected,
                        onRefresh = ::startLibraryUpdate,
                        onDismissDownloadsSheet = { setDownloadsSheetVisible(false) },
                        onPauseDownloads = ::onPauseDownloads,
                        onResumeDownloads = ::onResumeDownloads,
                        onCancelDownload = ::onCancelDownload,
                        onDownloadItemClick = ::onDownloadItemClick,
                        onLoadMore = ::onLoadMoreNearEnd,
                        onSwipeMarkRead = ::onRecentSwipeMarkRead,
                        onClearQueueClick = ::onClearQueueClick,
                        onForceBypassClick = ::onForceBypassClick,
                        forceBypassEnabled = forceBypassEnabled,
                        onMoveDownloadToTop = ::onMoveDownloadToTop,
                        onMoveDownloadToBottom = ::onMoveDownloadToBottom,
                        onMoveSeriesToTop = ::onMoveSeriesToTop,
                        onMoveSeriesToBottom = ::onMoveSeriesToBottom,
                        onCancelSeries = ::onCancelSeries,
                        onReorderDownloads = ::onReorderDownloads,
                        onSortDownloads = ::onSortDownloads,
                        onDismissUpcomingSheet = { setUpcomingSheetVisible(false) },
                        onUpcomingMangaClick = ::onUpcomingMangaClick,
                        onUpdatesFilterClick = { setUpdatesFilterSheetVisible(true) },
                        onDismissUpdatesFilterSheet = { setUpdatesFilterSheetVisible(false) },
                        onUpdatesFilterChange = ::onUpdatesFilterChange,
                        onResetUpdatesFilters = { onUpdatesFilterChange(UpdatesFilterState.DEFAULT) },
                        bulkActions = bulkActions,
                        onBulkActionClick = ::onBulkActionClick,
                    )
                }
            }
        }

        isRefreshingFromLibrary = LibraryUpdateJob.isRunning(view.context)
        if (isBindingInitialized) {
            uiState = uiState.copy(isRefreshing = isRefreshingFromLibrary)
        }
        requestFilePermissionsSafe(301, presenter.preferences)
    }

    private fun collectDisplayPreferenceFlows() {
        val preferences = presenter.preferences
        preferences
            .showRecentsDownloads()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .showRecentsRemHistory()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .showTitleFirstInRecents()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .showUpdatedTime()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .uniformGrid()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .collapseGroupedUpdates()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .collapseGroupedHistory()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .sortFetchedTime()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .libraryUpdateLastTimestamp()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .relativeTime()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .dateFormatPref()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        preferences
            .timeFormatPref()
            .asFlow()
            .drop(1)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
        listOf(
            preferences.filterUpdatesDownloaded(),
            preferences.filterUpdatesUnread(),
            preferences.filterUpdatesStarted(),
            preferences.filterUpdatesBookmarked(),
        ).forEach { pref ->
            pref
                .asFlow()
                .drop(1)
                .onEach { rebuildUiState() }
                .launchIn(viewScope)
        }
    }

    private fun mapper(): RecentsUiStateMapper {
        mapper?.let { return it }
        val context =
            activity?.applicationContext ?: binding.composeView.context.applicationContext
        return RecentsUiStateMapper(context, presenter.preferences).also { mapper = it }
    }

    fun rebuildUiState(items: List<RecentMangaItem> = presenter.recentItems) {
        if (!isBindingInitialized) return
        val current = uiState
        val mapped =
            mapper()
                .map(
                    items = items,
                    viewType = presenter.viewType,
                    isLoading = presenter.isLoading || !hasLoadedOnce,
                    isRefreshing =
                        isRefreshingFromLibrary ||
                            LibraryUpdateJob.isRunning(binding.composeView.context),
                    emptyMessage =
                        if (items.isEmpty() &&
                            (isSearching() || (presenter.viewType.isUpdates && presenter.preferences.updatesFilterState().isActive))
                        ) {
                            binding.composeView.context.getString(R.string.no_results_found)
                        } else {
                            null
                        },
                    lastUpdatedTime = presenter.preferences.libraryUpdateLastTimestamp().get(),
                    expandedSectionsMap = presenter.expandedSectionsMap,
                    alwaysExpanded = alwaysExpanded(),
                    dateFormat = presenter.dateFormat,
                    downloadsQueue = presenter.downloadManager.queue,
                    downloadsPaused = presenter.downloadManager.isPaused(),
                    downloadsSheetVisible = current.downloadsSheetVisible,
                    isIndexingDownloads = presenter.downloadManager.isInitializing.value,
                    updatesFilter = presenter.preferences.updatesFilterState(),
                    updatesFilterSheetVisible = current.updatesFilterSheetVisible,
                ).copy(
                    upcomingSheetVisible = current.upcomingSheetVisible,
                    upcomingGroups = current.upcomingGroups,
                )
        uiState = applySelectionToState(mapped)
        bulkActions = if (isUpdatesSelectionActive()) buildBulkActions() else emptyList()
    }

    private fun updateContentPadding(insets: WindowInsetsCompat? = null) {
        if (insets != null) {
            val systemInsets = insets.ignoredSystemInsets
            lastSystemTopPx = systemInsets.top
            lastSystemBottomPx = systemInsets.bottom
        }
        topPaddingPx = lastSystemTopPx + (fullAppBarHeight ?: 0)
        bottomPaddingPx = max(lastSystemBottomPx, activityBinding?.bottomNav?.height ?: 0)
    }

    private fun setBottomPadding() {
        updateContentPadding()
    }

    fun setPadding(sheetIsHidden: Boolean) {
        updateContentPadding()
    }

    fun updateTitleAndMenu() {
        if (isControllerVisible) {
            val activity = (activity as? MainActivity) ?: return
            activityBinding?.appBar?.isInvisible = showingDownloads
            activity.setStatusBarColorTransparent(showingDownloads)
            setTitle()
            activity.syncRecentsNavSelection()
        }
    }

    fun setRefreshing(refresh: Boolean) {
        isRefreshingFromLibrary = refresh
        if (isBindingInitialized) {
            uiState =
                uiState.copy(
                    isRefreshing =
                        refresh || LibraryUpdateJob.isRunning(binding.composeView.context),
                )
        }
    }

    override fun canStillGoBack(): Boolean =
        isUpdatesSelectionActive() ||
            showingDownloads ||
            uiState.upcomingSheetVisible ||
            uiState.updatesFilterSheetVisible ||
            presenter.preferences.recentsViewType().get() != presenter.viewType.mainValue

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        if (!showingDownloads && !uiState.updatesFilterSheetVisible) {
            super.handleOnBackProgressed(backEvent)
        }
    }

    override fun handleOnBackCancelled() {
        if (!showingDownloads && !uiState.updatesFilterSheetVisible) {
            super.handleOnBackCancelled()
        }
    }

    override fun handleBack(): Boolean {
        if (actionMode != null || selectionState.isNotEmpty) {
            destroyActionModeIfNeeded()
            return true
        }
        if (uiState.upcomingSheetVisible) {
            setUpcomingSheetVisible(false)
            return true
        }
        if (uiState.updatesFilterSheetVisible) {
            setUpdatesFilterSheetVisible(false)
            return true
        }
        if (showingDownloads) {
            setDownloadsSheetVisible(false)
            return true
        }
        val viewType = RecentsViewType.valueOf(presenter.preferences.recentsViewType().get())
        if (viewType != presenter.viewType) {
            tempJumpTo(viewType)
            return true
        }
        return false
    }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        if (!isBindingInitialized) return
        if (!presenter.isLoading) {
            refresh()
        }
        setBottomPadding()
        updateDownloadStatus(!presenter.downloadManager.isPaused())
    }

    override fun onDestroy() {
        super.onDestroy()
        snack?.dismiss()
        snack = null
    }

    override fun onDestroyView(view: View) {
        destroyActionModeIfNeeded()
        super.onDestroyView(view)
        displaySheet?.dismiss()
        displaySheet = null
    }

    fun refresh() = presenter.getRecents()

    fun showLists(
        recents: List<RecentMangaItem>,
        hasNewItems: Boolean,
        shouldMoveToTop: Boolean = false,
    ) {
        val view = view ?: return
        if (hasLoadedOnce && recents.isNotEmpty()) {
            (activity as? MainActivity)?.showNotificationPermissionPrompt()
        }
        hasLoadedOnce = true
        isRefreshingFromLibrary = LibraryUpdateJob.isRunning(view.context)
        if (isControllerVisible) {
            activityBinding?.appBar?.lockYPos = false
        }
        rebuildUiState(recents)
        if (shouldMoveToTop) {
            scrollToTopToken++
        }
    }

    fun updateChapterDownload(
        download: Download,
        updateDLSheet: Boolean = true,
    ) {
        if (view == null || !isBindingInitialized) return
        if (updateDLSheet) {
            uiState =
                uiState.copy(
                    downloads = mapper().mapDownloads(presenter.downloadManager.queue),
                    downloadsPaused = presenter.downloadManager.isPaused(),
                )
        }
        val id = download.chapter.id ?: return
        val item =
            presenter.recentItems.find {
                id == it.chapter.id || id in it.mch.extraChapters.map { ch -> ch.id }
            } ?: return
        val isExtra = item.chapter.id != id
        if (isExtra && item.mch.extraChapters.none { it.id == id }) return
        val patched =
            mapper().patchDownload(
                state = uiState,
                mangaId = item.mch.manga.id,
                chapterId = id,
                status = download.status,
                progressInt = download.progress,
                read = download.chapter.read,
                isLocal = item.mch.manga.isLocal(),
            )
        if (patched != null) {
            uiState = patched
            if (isUpdatesSelectionActive()) {
                bulkActions = buildBulkActions()
            }
        } else {
            rebuildUiState()
        }
    }

    fun updateDownloadStatus(isRunning: Boolean) {
        if (isBindingInitialized) {
            uiState =
                uiState.copy(
                    downloadsPaused = !isRunning,
                    downloads = mapper().mapDownloads(presenter.downloadManager.queue),
                )
        }
        (activity as? MainActivity)?.downloadStatusChanged(isRunning)
    }

    fun tempJumpTo(viewType: RecentsViewType) {
        if (viewType != presenter.viewType) {
            destroyActionModeIfNeeded()
        }
        presenter.toggleGroupRecents(viewType, false)
        if (isBindingInitialized) {
            uiState = uiState.copy(viewType = RecentsViewTab.fromMainValue(viewType.mainValue))
        }
        activityBinding?.mainTabs?.run { selectTab(getTabAt(viewType.mainValue)) }
        (activity as? MainActivity)?.reEnableBackPressedCallBack()
        updateTitleAndMenu()
    }

    fun setViewType(viewType: RecentsViewType) {
        if (viewType != presenter.viewType) {
            destroyActionModeIfNeeded()
            presenter.toggleGroupRecents(viewType)
            markUpdatesSeenIfNeeded()
            if (isBindingInitialized) {
                uiState = uiState.copy(viewType = RecentsViewTab.fromMainValue(viewType.mainValue))
            }
            updateTitleAndMenu()
        }
    }

    private fun markUpdatesSeenIfNeeded() {
        val viewType = presenter.viewType
        if (viewType.isUpdates || viewType.isAll) {
            val unseenPref = presenter.preferences.unseenUpdatesCount()
            if (unseenPref.get() > 0) {
                unseenPref.set(0)
            }
            presenter.preferences.lastSeenUpdatesTimestamp().set(System.currentTimeMillis())
        }
    }

    fun getViewType(): RecentsViewType = presenter.viewType

    fun scope(): CoroutineScope = viewScope

    private fun alwaysExpanded(): Boolean = query.isNotEmpty() || (presenter.viewType.isHistory && !presenter.groupHistory.isByTime)

    private fun isSearching() = query.isNotEmpty()

    private data class LocatedRecent(
        val item: RecentMangaItem,
        val chapter: Chapter,
        val history: History?,
        val isExtra: Boolean,
    )

    private fun locate(ui: RecentChapterUiState): LocatedRecent? {
        if (ui.id == RECENTS_EXTRA_PLACEHOLDER_ID) return null
        val item =
            presenter.recentItems.firstOrNull {
                it.mch.manga.id == ui.mangaId &&
                    (
                        it.chapter.id == ui.id ||
                            (ui.id == 0L && it.chapter.id == null) ||
                            it.mch.extraChapters.any { ch -> ch.id == ui.id }
                    )
            } ?: return null
        val extra = item.mch.extraChapters.find { it.id == ui.id && ui.id != 0L }
        return if (extra != null && item.chapter.id != ui.id) {
            LocatedRecent(item, extra, extra.history, true)
        } else {
            LocatedRecent(item, item.chapter, item.mch.history, false)
        }
    }

    private fun onRecentItemClick(ui: RecentChapterUiState) {
        if (isUpdatesSelectionActive()) {
            toggleUpdateSelection(ui, fromLongPress = false)
            return
        }
        val located = locate(ui) ?: return
        if (located.item.mch.manga.id == null) return
        openChapter(null, located.item.mch.manga, located.chapter)
    }

    private fun onRecentLongClick(ui: RecentChapterUiState) {
        if (presenter.viewType.isUpdates) {
            toggleUpdateSelection(ui, fromLongPress = true)
            return
        }
        val located = locate(ui) ?: return
        val history = located.history ?: return
        showRemoveHistoryDialog(located.item.mch.manga, history, located.chapter)
    }

    private fun onRecentCoverClick(ui: RecentChapterUiState) {
        if (isUpdatesSelectionActive()) {
            toggleUpdateSelection(ui, fromLongPress = false)
            return
        }
        val manga =
            presenter.recentItems
                .firstOrNull { it.mch.manga.id == ui.mangaId }
                ?.mch
                ?.manga ?: return
        router.pushController(MangaDetailsController(manga).withFadeTransaction())
    }

    private fun onRecentDownloadClick(ui: RecentChapterUiState) {
        if (isUpdatesSelectionActive()) {
            toggleUpdateSelection(ui, fromLongPress = false)
            return
        }
        val located = locate(ui) ?: return
        if (!isBindingInitialized) return
        val status =
            if (located.isExtra) {
                located.item.downloadInfo
                    .find { it.chapterId == located.chapter.id }
                    ?.status
                    ?: Download.State.NOT_DOWNLOADED
            } else {
                located.item.status
            }
        downloadOrRemoveMenu(ui, status, located.item.mch.manga, located.chapter)
    }

    private fun onAddToLibraryClick(ui: RecentChapterUiState) {
        val located = locate(ui) ?: return
        val manga = located.item.mch.manga
        val view = view ?: return
        val activity = activity ?: return
        if (manga.favorite) return
        snack?.dismiss()
        snack =
            manga.addOrRemoveToFavorites(
                db = presenter.db,
                preferences = presenter.preferences,
                view = view,
                activity = activity,
                sourceManager = Injekt.get(),
                controller = this,
                onMangaAdded = { migrationInfo ->
                    if (migrationInfo != null) {
                        refresh()
                    } else {
                        rebuildUiState()
                    }
                    snack?.dismiss()
                    snack =
                        view.snack(R.string.added_to_library) {
                            anchorView = activityBinding?.bottomNav ?: binding.composeView
                        }
                },
                onMangaMoved = {
                    rebuildUiState()
                },
                onMangaDeleted = {
                    rebuildUiState()
                },
            )
        snack?.anchorView = activityBinding?.bottomNav ?: binding.composeView
    }

    private fun downloadOrRemoveMenu(
        ui: RecentChapterUiState,
        status: Download.State,
        manga: Manga,
        chapter: Chapter,
    ) {
        val context = activity ?: return
        if (!isBindingInitialized) return
        if (status == Download.State.NOT_DOWNLOADED || status == Download.State.ERROR) {
            activeDownloadMenuKey = null
            if (status == Download.State.ERROR) {
                DownloadJob.start(context)
            } else {
                presenter.downloadChapter(manga, chapter)
            }
        } else {
            activeDownloadMenuKey = ui.key
        }
    }

    private fun onStartDownloadNow(ui: RecentChapterUiState) {
        val located = locate(ui) ?: return
        presenter.startDownloadChapterNow(located.chapter)
    }

    private fun onDeleteDownload(ui: RecentChapterUiState) {
        val located = locate(ui) ?: return
        presenter.deleteChapter(located.chapter, located.item.mch.manga)
    }

    private fun onToggleExtraChapters(ui: RecentChapterUiState) {
        if (alwaysExpanded()) return
        val located = locate(ui) ?: return
        val stateMapper = mapper()
        val invertDefault = !stateMapper.collapseGrouped(presenter.viewType)
        val expanded = !ui.extraChaptersExpanded
        presenter.expandedSectionsMap[stateMapper.expandedKey(located.item, presenter.dateFormat)] =
            expanded.xor(invertDefault)
        rebuildUiState()
    }

    private fun onSectionFooterClick(section: RecentsSectionUiState) {
        when (section.type) {
            RecentsSectionType.NewChapters -> tempJumpTo(RecentsViewType.Updates)
            RecentsSectionType.ContinueReading -> tempJumpTo(RecentsViewType.History)
            else -> Unit
        }
    }

    private fun onTabSelected(tab: RecentsViewTab) {
        setViewType(RecentsViewType.valueOf(tab.mainValue))
    }

    private fun onLoadMoreNearEnd() {
        val view = view ?: return
        if (presenter.finished ||
            BackupRestoreJob.isRunning(view.context.applicationContext) ||
            (presenter.viewType == RecentsViewType.GroupedAll && !isSearching())
        ) {
            return
        }
        presenter.requestNext()
        rebuildUiState()
    }

    private fun startLibraryUpdate() {
        val view = view ?: return
        val context = view.context
        if (!LibraryUpdateJob.isRunning(context)) {
            snack?.dismiss()
            snack =
                view.snack(R.string.updating_library) {
                    anchorView = activityBinding?.bottomNav ?: binding.composeView
                    setAction(R.string.cancel) {
                        LibraryUpdateJob.stop(context)
                        viewScope.launchUI {
                            NotificationReceiver.dismissNotification(
                                context,
                                Notifications.ID_LIBRARY_PROGRESS,
                            )
                        }
                    }
                    addCallback(
                        object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                            override fun onDismissed(
                                transientBottomBar: Snackbar?,
                                event: Int,
                            ) {
                                super.onDismissed(transientBottomBar, event)
                                setRefreshing(LibraryUpdateJob.isRunning(context))
                            }
                        },
                    )
                }
            LibraryUpdateJob.startNow(context)
        }
    }

    private fun openChapter(
        view: View?,
        manga: Manga,
        chapter: Chapter,
    ) {
        val activity = activity ?: return
        activity.apply {
            if (view != null) {
                val (intent, bundle) =
                    ReaderActivity
                        .newIntentWithTransitionOptions(activity, manga, chapter, view)
                startActivity(intent, bundle)
            } else {
                val intent = ReaderActivity.newIntent(activity, manga, chapter)
                startActivity(intent)
            }
        }
    }

    private fun showRemoveHistoryDialog(
        manga: Manga,
        history: History,
        chapter: Chapter,
    ) {
        val activity = activity ?: return
        if (history.id != null) {
            activity
                .materialAlertDialog()
                .setCustomTitleAndMessage(
                    R.string.reset_chapter_question,
                    activity.getString(
                        R.string.this_will_remove_the_read_date_for_x_question,
                        chapter.name,
                    ),
                ).addCheckBoxPrompt(
                    activity.getString(
                        R.string.reset_all_chapters_for_this_,
                        manga.seriesType(activity),
                    ),
                ).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.reset) { dialog, _ ->
                    removeHistory(manga, history, dialog.isPromptChecked)
                }.show()
        }
    }

    private fun removeHistory(
        manga: Manga,
        history: History,
        all: Boolean,
    ) {
        if (all) {
            presenter.removeAllFromHistory(manga.id!!)
        } else {
            presenter.removeFromHistory(history)
        }
    }

    private fun onPauseDownloads() {
        presenter.downloadManager.pauseDownloads()
        updateDownloadStatus(!presenter.downloadManager.isPaused())
    }

    private fun onResumeDownloads() {
        val context = activity ?: return
        DownloadJob.start(context)
        updateDownloadStatus(!presenter.downloadManager.isPaused())
    }

    private fun onCancelDownload(downloadUi: DownloadUiState) {
        val download =
            presenter.downloadManager.queue.find { it.chapter.id == downloadUi.id } ?: return
        presenter.downloadManager.deletePendingDownloads(download)
    }

    private fun onDownloadItemClick(downloadUi: DownloadUiState) {
        val download =
            presenter.downloadManager.queue.find { it.chapter.id == downloadUi.id } ?: return
        if (download.status == Download.State.ERROR) {
            val context = activity ?: return
            DownloadJob.start(context)
        } else {
            setDownloadsSheetVisible(false)
            router.pushController(MangaDetailsController(download.manga).withFadeTransaction())
        }
    }

    private fun onRecentSwipeMarkRead(ui: RecentChapterUiState) {
        val located = locate(ui) ?: return
        val chapter = located.chapter
        val manga = located.item.mch.manga
        val wasRead = chapter.read
        val lastRead = chapter.last_page_read
        val pagesLeft = chapter.pages_left
        presenter.markChapterRead(chapter, !wasRead)
        snack?.dismiss()
        snack =
            view?.snack(
                if (wasRead) {
                    R.string.marked_as_unread
                } else {
                    R.string.marked_as_read
                },
                Snackbar.LENGTH_INDEFINITE,
            ) {
                anchorView = activityBinding?.bottomNav ?: binding.composeView
                var undoing = false
                setAction(R.string.undo) {
                    presenter.markChapterRead(chapter, wasRead, lastRead, pagesLeft)
                    undoing = true
                }
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!undoing && !wasRead) {
                                if (presenter.preferences.removeAfterMarkedAsRead()) {
                                    presenter.deleteChapter(chapter, manga)
                                }
                                updateTrackChapterMarkedAsRead(
                                    presenter.db,
                                    presenter.preferences,
                                    chapter,
                                    manga.id,
                                ) {
                                    (router.backstack.lastOrNull()?.controller as? MangaDetailsController)
                                        ?.presenter
                                        ?.fetchTracks()
                                }
                            }
                        }
                    },
                )
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    private fun onClearQueueClick() {
        presenter.downloadManager.clearQueue()
        presenter.downloadManager.stopDownloads()
        updateDownloadStatus(!presenter.downloadManager.isPaused())
        if (!presenter.downloadManager.hasQueue()) {
            setDownloadsSheetVisible(false)
        }
    }

    private fun onForceBypassClick() {
        val context = activity ?: view?.context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val current = prefs.getBoolean(PreferenceKeys.forceBypassCloudflare, false)
        prefs.edit {
            putBoolean(PreferenceKeys.forceBypassCloudflare, !current)
        }
        forceBypassEnabled = !current
        context.toast(
            "${context.getString(R.string.force_bypass_cloudflare)}: " +
                context.getString(if (!current) R.string.enabled else R.string.disabled),
        )
    }

    private fun onMoveDownloadToTop(downloadUi: DownloadUiState) {
        moveDownload(downloadUi, toTop = true)
    }

    private fun onMoveDownloadToBottom(downloadUi: DownloadUiState) {
        moveDownload(downloadUi, toTop = false)
    }

    private fun moveDownload(
        downloadUi: DownloadUiState,
        toTop: Boolean,
    ) {
        val download =
            presenter.downloadManager.queue.find { it.chapter.id == downloadUi.id } ?: return
        presenter.downloadManager.moveDownload(download, toTop = toTop)
        refreshDownloadsUiState()
    }

    private fun onMoveSeriesToTop(downloadUi: DownloadUiState) {
        moveSeries(downloadUi, toTop = true)
    }

    private fun onMoveSeriesToBottom(downloadUi: DownloadUiState) {
        moveSeries(downloadUi, toTop = false)
    }

    private fun moveSeries(
        downloadUi: DownloadUiState,
        toTop: Boolean,
    ) {
        val download =
            presenter.downloadManager.queue.find { it.chapter.id == downloadUi.id } ?: return
        presenter.downloadManager.moveSeries(download, toTop = toTop)
        refreshDownloadsUiState()
    }

    private fun onCancelSeries(downloadUi: DownloadUiState) {
        val download =
            presenter.downloadManager.queue.find { it.chapter.id == downloadUi.id } ?: return
        presenter.downloadManager.cancelSeries(download)
    }

    private fun onReorderDownloads(orderedChapterIds: List<Long>) {
        presenter.downloadManager.reorderQueueByChapterIds(orderedChapterIds)
        refreshDownloadsUiState()
    }

    private fun onSortDownloads(sort: DownloadQueueSort) {
        presenter.downloadManager.sortQueue(sort)
        refreshDownloadsUiState()
    }

    private fun refreshDownloadsUiState() {
        if (isBindingInitialized) {
            uiState =
                uiState.copy(
                    downloads = mapper().mapDownloads(presenter.downloadManager.queue),
                )
        }
    }

    private fun setDownloadsSheetVisible(visible: Boolean) {
        if (!isBindingInitialized) return
        if (uiState.downloadsSheetVisible == visible) return
        uiState =
            uiState.copy(
                downloadsSheetVisible = visible,
                downloads = mapper().mapDownloads(presenter.downloadManager.queue),
                downloadsPaused = presenter.downloadManager.isPaused(),
                isIndexingDownloads = presenter.downloadManager.isInitializing.value,
                upcomingSheetVisible = if (visible) false else uiState.upcomingSheetVisible,
            )
        if (isControllerVisible) {
            activityBinding?.tabsFrameLayout?.isVisible = showTabs() && !visible
        }
        updateTitleAndMenu()
        (activity as? MainActivity)?.reEnableBackPressedCallBack()
    }

    private fun setUpcomingSheetVisible(visible: Boolean) {
        if (!isBindingInitialized) return
        if (!visible) {
            if (!uiState.upcomingSheetVisible) return
            uiState = uiState.copy(upcomingSheetVisible = false)
            return
        }
        val context = view?.context ?: return
        viewScope.launchIO {
            val favorites = presenter.db.getFavoriteMangas().executeAsBlocking()
            val groups =
                ReleaseScheduleFormatter.buildUpcomingGroups(
                    context = context,
                    mangas = favorites,
                    sourceManager = Injekt.get(),
                )
            withUIContext {
                if (!isBindingInitialized) return@withUIContext
                uiState =
                    uiState.copy(
                        downloadsSheetVisible = false,
                        updatesFilterSheetVisible = false,
                        upcomingSheetVisible = true,
                        upcomingGroups = groups,
                    )
            }
        }
    }

    private fun onUpcomingMangaClick(mangaId: Long) {
        setUpcomingSheetVisible(false)
        router.pushController(MangaDetailsController(mangaId).withFadeTransaction())
    }

    private fun setUpdatesFilterSheetVisible(visible: Boolean) {
        if (!isBindingInitialized) return
        if (uiState.updatesFilterSheetVisible == visible) return
        uiState =
            uiState.copy(
                updatesFilterSheetVisible = visible,
                upcomingSheetVisible = if (visible) false else uiState.upcomingSheetVisible,
            )
        (activity as? MainActivity)?.reEnableBackPressedCallBack()
    }

    private fun onUpdatesFilterChange(next: UpdatesFilterState) {
        val prefs = presenter.preferences
        if (prefs.filterUpdatesDownloaded().get() != next.downloaded) {
            prefs.filterUpdatesDownloaded().set(next.downloaded)
        }
        if (prefs.filterUpdatesUnread().get() != next.unread) {
            prefs.filterUpdatesUnread().set(next.unread)
        }
        if (prefs.filterUpdatesStarted().get() != next.started) {
            prefs.filterUpdatesStarted().set(next.started)
        }
        if (prefs.filterUpdatesBookmarked().get() != next.bookmarked) {
            prefs.filterUpdatesBookmarked().set(next.bookmarked)
        }
        if (isBindingInitialized) {
            uiState = uiState.copy(updatesFilter = next)
        }
    }

    fun hasQueue() = presenter.downloadManager.hasQueue()

    override fun showSheet() {
        if (!isBindingInitialized) return
        if (hasQueue()) {
            setDownloadsSheetVisible(true)
        }
    }

    override fun hideSheet() {
        if (!isBindingInitialized) return
        setDownloadsSheetVisible(false)
    }

    override fun toggleSheet() {
        if (!isBindingInitialized) return
        if (showingDownloads) {
            setDownloadsSheetVisible(false)
        } else {
            setDownloadsSheetVisible(true)
        }
    }

    override fun expandSearch() {
        if (showingDownloads) {
            setDownloadsSheetVisible(false)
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
        inflater.inflate(R.menu.recents, menu)

        val searchItem = activityBinding?.searchToolbar?.searchItem
        val searchView = activityBinding?.searchToolbar?.searchView
        activityBinding?.searchToolbar?.setQueryHint(view?.context?.getString(R.string.search_recents), !isSearching())
        if (isSearching()) {
            searchItem?.expandActionView()
            searchView?.setQuery(query, true)
            searchView?.clearFocus()
        }
        setOnQueryTextChangeListener(activityBinding?.searchToolbar?.searchView) {
            if (query != it) {
                query = it ?: return@setOnQueryTextChangeListener false
                refresh()
            }
            true
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_upcoming -> setUpcomingSheetVisible(true)
            R.id.display_options -> {
                displaySheet =
                    TabbedRecentsOptionsSheet(
                        this,
                        (presenter.viewType.mainValue - 1).coerceIn(0, 2),
                    )
                displaySheet?.show()
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun isUpdatesSelectionActive(): Boolean = presenter.viewType.isUpdates && selectionState.isNotEmpty

    private fun visibleUpdateItems(): List<RecentChapterUiState> {
        val rows =
            if (uiState.sections.isNotEmpty()) {
                uiState.sections.flatMap { it.items }
            } else {
                uiState.items
            }
        return buildList {
            for (row in rows) {
                if (!row.isPlaceholder && row.id > 0L && row.id != RECENTS_EXTRA_PLACEHOLDER_ID) {
                    add(row)
                }
                if (row.extraChaptersExpanded) {
                    for (sub in row.extraChapters) {
                        if (!sub.isPlaceholder && sub.id > 0L && sub.id != RECENTS_EXTRA_PLACEHOLDER_ID) {
                            add(sub)
                        }
                    }
                }
            }
        }
    }

    private fun visibleUpdateChapterIds(): List<Long> = visibleUpdateItems().map { it.id }

    private fun applySelectionToState(state: RecentsUiState): RecentsUiState {
        val active = isUpdatesSelectionActive()
        val selectedIds = if (active) selectionState.selectedIds else emptySet()

        fun applyItem(item: RecentChapterUiState): RecentChapterUiState =
            item.copy(
                selected = active && item.id in selectedIds,
                extraChapters = item.extraChapters.map(::applyItem),
            )

        return state.copy(
            sections = state.sections.map { section -> section.copy(items = section.items.map(::applyItem)) },
            items = state.items.map(::applyItem),
            selectionMode = active,
        )
    }

    private data class LocatedUpdate(
        val manga: Manga,
        val chapter: Chapter,
        val status: Download.State,
    )

    private fun selectedLocatedUpdates(): List<LocatedUpdate> {
        val selectedIds = selectionState.selectedIds
        if (selectedIds.isEmpty()) return emptyList()
        return visibleUpdateItems()
            .filter { it.id in selectedIds }
            .distinctBy { it.id }
            .mapNotNull { ui ->
                val located = locate(ui) ?: return@mapNotNull null
                val status =
                    if (located.isExtra) {
                        located.item.downloadInfo
                            .find { it.chapterId == located.chapter.id }
                            ?.status ?: Download.State.NOT_DOWNLOADED
                    } else {
                        located.item.status
                    }
                LocatedUpdate(located.item.mch.manga, located.chapter, status)
            }
    }

    private fun toggleUpdateSelection(
        ui: RecentChapterUiState,
        fromLongPress: Boolean,
    ) {
        if (ui.isPlaceholder || ui.id <= 0L || ui.id == RECENTS_EXTRA_PLACEHOLDER_ID) return
        val orderedIds = visibleUpdateChapterIds()
        selectionState =
            SelectionRangeHelper.toggle(
                current = selectionState,
                orderedIds = orderedIds,
                targetId = ui.id,
                fromLongPress = fromLongPress,
            )
        if (selectionState.selectedIds.none { it in orderedIds }) {
            destroyActionModeIfNeeded()
        } else {
            createActionModeIfNeeded()
            actionMode?.invalidate()
            rebuildUiState()
        }
    }

    private fun buildBulkActions(): List<BulkActionItem> {
        val selected = selectedLocatedUpdates()
        if (selected.isEmpty()) return emptyList()
        return buildList {
            if (selected.any { !it.chapter.bookmark }) {
                add(BulkActionItem(ACTION_BOOKMARK, R.drawable.ic_bookmark_24dp, R.string.action_bookmark))
            }
            if (selected.any { it.chapter.bookmark }) {
                add(BulkActionItem(ACTION_UNBOOKMARK, R.drawable.ic_bookmark_off_24dp, R.string.action_remove_bookmark))
            }
            if (selected.any { !it.chapter.read }) {
                add(BulkActionItem(ACTION_MARK_READ, R.drawable.ic_read_24dp, R.string.mark_as_read))
            }
            if (selected.any { it.chapter.read }) {
                add(BulkActionItem(ACTION_MARK_UNREAD, R.drawable.ic_eye_off_24dp, R.string.mark_as_unread))
            }
            if (selected.any { it.status == Download.State.NOT_DOWNLOADED || it.status == Download.State.ERROR }) {
                add(BulkActionItem(ACTION_DOWNLOAD, R.drawable.ic_file_download_24dp, R.string.download))
            }
            if (selected.any { it.status != Download.State.NOT_DOWNLOADED && it.status != Download.State.ERROR }) {
                add(BulkActionItem(ACTION_DELETE, R.drawable.ic_delete_24dp, R.string.remove_downloads, isDestructive = true))
            }
        }
    }

    private fun onBulkActionClick(actionId: String) {
        val selected = selectedLocatedUpdates()
        if (selected.isEmpty()) {
            destroyActionModeIfNeeded()
            return
        }
        when (actionId) {
            ACTION_BOOKMARK -> {
                presenter.bookmarkChapters(selected.map { it.chapter }, true)
                destroyActionModeIfNeeded()
            }
            ACTION_UNBOOKMARK -> {
                presenter.bookmarkChapters(selected.map { it.chapter }, false)
                destroyActionModeIfNeeded()
            }
            ACTION_MARK_READ -> {
                presenter.markChaptersRead(selected.map { it.manga to it.chapter }, true)
                destroyActionModeIfNeeded()
            }
            ACTION_MARK_UNREAD -> {
                presenter.markChaptersRead(selected.map { it.manga to it.chapter }, false)
                destroyActionModeIfNeeded()
            }
            ACTION_DOWNLOAD -> {
                val toDownload =
                    selected
                        .filter { it.status == Download.State.NOT_DOWNLOADED || it.status == Download.State.ERROR }
                        .map { it.manga to it.chapter }
                presenter.downloadChapters(toDownload)
                destroyActionModeIfNeeded()
            }
            ACTION_DELETE -> {
                val toDelete =
                    selected
                        .filter { it.status != Download.State.NOT_DOWNLOADED && it.status != Download.State.ERROR }
                        .map { it.manga to it.chapter }
                if (toDelete.isEmpty()) return
                val context = view?.context ?: return
                context
                    .materialAlertDialog()
                    .setMessage(
                        context.resources.getQuantityString(
                            R.plurals.remove_n_chapters,
                            toDelete.size,
                            toDelete.size,
                        ),
                    ).setPositiveButton(R.string.remove) { _, _ ->
                        presenter.deleteChapters(toDelete)
                        destroyActionModeIfNeeded()
                    }.setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
        }
    }

    private fun createActionModeIfNeeded() {
        if (actionMode == null) {
            recordAppBarScrollProgress(0f)
            recordBottomBarHiddenProgress(0f)
            actionMode = (activity as? AppCompatActivity)?.startSupportActionMode(this)
            val focus = activity?.window?.currentFocus ?: return
            val imm =
                activity?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    ?: return
            imm.hideSoftInputFromWindow(focus.windowToken, 0)
        }
    }

    private fun destroyActionModeIfNeeded() {
        val mode = actionMode
        if (mode != null) {
            mode.finish()
        } else if (selectionState.isNotEmpty || bulkActions.isNotEmpty()) {
            selectionState = SelectionRangeHelper.clear()
            bulkActions = emptyList()
            if (isBindingInitialized) {
                rebuildUiState()
            }
        }
    }

    override fun onCreateActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        mode.menuInflater.inflate(R.menu.generic_selection, menu)
        return true
    }

    override fun onPrepareActionMode(
        mode: ActionMode,
        menu: Menu,
    ): Boolean {
        val visibleIds = visibleUpdateChapterIds()
        val count = visibleIds.count { it in selectionState.selectedIds }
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
        val visibleIds = visibleUpdateChapterIds()
        when (item.itemId) {
            R.id.action_select_all -> {
                selectionState = SelectionRangeHelper.selectAll(visibleIds)
                actionMode?.invalidate()
                rebuildUiState()
            }
            R.id.action_select_inverse -> {
                selectionState = SelectionRangeHelper.invert(selectionState, visibleIds)
                if (selectionState.selectedIds.none { it in visibleIds }) {
                    destroyActionModeIfNeeded()
                } else {
                    actionMode?.invalidate()
                    rebuildUiState()
                }
            }
            else -> return false
        }
        return true
    }

    override fun onDestroyActionMode(mode: ActionMode?) {
        actionMode = null
        selectionState = SelectionRangeHelper.clear()
        bulkActions = emptyList()
        if (isBindingInitialized) {
            rebuildUiState()
        }
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (type.isEnter) {
            markUpdatesSeenIfNeeded()
            if (type == ControllerChangeType.POP_ENTER) refresh()
            setDownloadsSheetVisible(false)
            if (isControllerVisible) {
                setupTabs(true)
            }
        } else {
            destroyActionModeIfNeeded()
            val lastController = router.backstack.lastOrNull()?.controller
            if (lastController !is DialogController) {
                (activity as? MainActivity)?.showTabBar(show = false, animate = lastController !is SmallToolbarInterface)
            }
            snack?.dismiss()
        }
        setBottomPadding()
    }

    companion object {
        private const val ACTION_BOOKMARK = "bookmark"
        private const val ACTION_UNBOOKMARK = "unbookmark"
        private const val ACTION_MARK_READ = "mark_read"
        private const val ACTION_MARK_UNREAD = "mark_unread"
        private const val ACTION_DOWNLOAD = "download"
        private const val ACTION_DELETE = "delete"
    }

    override fun onChangeEnded(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeEnded(handler, type)
        if (type == ControllerChangeType.POP_ENTER) {
            setBottomPadding()
        }
        if (type.isEnter && isControllerVisible) {
            updateTitleAndMenu()
        }
    }
}
