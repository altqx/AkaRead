package app.akaread.ui.recents

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Bundle
import android.preference.PreferenceManager
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import androidx.activity.BackEventCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import app.akaread.di.AppGraph
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import app.akaread.R
import app.akaread.data.backup.BackupRestoreJob
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.DownloadQueueSort
import app.akaread.data.download.model.Download
import app.akaread.data.export.ReleaseScheduleIcsExporter
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferenceKeys
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.presentation.core.components.BulkActionItem
import app.akaread.presentation.recents.DownloadUiState
import app.akaread.presentation.recents.RecentChapterUiState
import app.akaread.presentation.recents.RecentsSectionType
import app.akaread.presentation.recents.RecentsSectionUiState
import app.akaread.presentation.recents.RecentsUiState
import app.akaread.presentation.recents.RecentsViewTab
import app.akaread.ui.base.SelectionRangeHelper
import app.akaread.ui.base.SelectionState
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.base.controller.DialogController
import app.akaread.ui.main.BottomSheetController
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.RootSearchInterface
import app.akaread.ui.main.TabbedInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.reader.ReaderActivity
import app.akaread.presentation.recents.DownloadsSheetContent
import app.akaread.ui.recents.compose.DownloadsDockSheet
import app.akaread.ui.recents.compose.RECENTS_EXTRA_PLACEHOLDER_ID
import app.akaread.ui.recents.compose.RecentsComposeHost
import app.akaread.ui.recents.compose.RecentsUiStateMapper
import app.akaread.ui.recents.options.TabbedRecentsOptionsSheet
import app.akaread.util.addOrRemoveToFavorites
import app.akaread.util.chapter.formatScheduledUnlock
import app.akaread.util.chapter.isRestricted
import app.akaread.util.chapter.updateTrackChapterMarkedAsRead
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.isLocal
import app.akaread.util.manga.FetchInterval
import app.akaread.util.manga.ReleaseScheduleFormatter
import app.akaread.util.moveCategories
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import java.time.LocalDate
import java.time.ZoneId
import app.akaread.util.system.addCheckBoxPrompt
import app.akaread.util.system.ignoredSystemInsets
import app.akaread.util.system.isPromptChecked
import app.akaread.util.system.isTablet
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.setCustomTitleAndMessage
import app.akaread.util.system.toast
import app.akaread.util.system.withUIContext
import app.akaread.util.view.activityBinding
import app.akaread.util.view.fullAppBarHeight
import app.akaread.util.view.getText
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.requestApplyInsetsWhenAttached
import app.akaread.util.view.requestFilePermissionsSafe
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.snack
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.Locale
import kotlin.math.max
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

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
    private var rebuildJob: Job? = null
    private val upNextCache = UpNextCache()
    private var uiState by mutableStateOf(
        RecentsViewTab.fromLegacy(launchWithType ?: presenter.viewType).let { initialTab ->
            cachedUiStateFor(initialTab) ?: RecentsUiState(viewType = initialTab, isLoading = true)
        },
    )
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
    private var downloadsSheetBackProgress by mutableFloatStateOf(0f)
    private var downloadsSheetOverlayAttached = false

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
        (activity as? MainActivity)?.showTabBar(showTabs(), animate)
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
        if (uiState.isLoading) {
            rebuildUiState()
        }
        updateContentPadding()

        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val contentPadding = rememberShellContentPadding(shellState)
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
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    RecentsComposeHost(
                        state = uiState,
                        shellState = shellState,
                        contentPadding = contentPadding,
                        bottomBarHiddenProgressProvider = { shellState?.bottomBarHiddenProgress ?: 0f },
                        nestedScrollConnection = scrollConnection,
                        listState = listState,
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
                        onOpenDownloadsSheet = { setDownloadsSheetVisible(true) },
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
                        onCheckDueUpcoming = ::onCheckDueUpcoming,
                        onExportUpcomingCalendar = ::onExportUpcomingCalendar,
                        onUpdatesFilterClick = { setUpdatesFilterSheetVisible(true) },
                        onDismissUpdatesFilterSheet = { setUpdatesFilterSheetVisible(false) },
                        onUpdatesFilterChange = ::onUpdatesFilterChange,
                        onResetUpdatesFilters = { onUpdatesFilterChange(UpdatesFilterState.DEFAULT) },
                        onUpNextClick = ::onUpNextClick,
                        onUpNextSeriesClick = ::onUpcomingMangaClick,
                        bulkActions = bulkActions,
                        onBulkActionClick = ::onBulkActionClick,
                    )
                }
            }
        }

        attachDownloadsSheetOverlay()
        LibraryUpdateJob.updateFlow
            .onEach { upNextCache.invalidate() }
            .launchIn(viewScope)
        var wasLibraryUpdateRunning = LibraryUpdateJob.isRunningFlow.value
        LibraryUpdateJob.isRunningFlow
            .onEach { running ->
                if (wasLibraryUpdateRunning && !running) {
                    upNextCache.invalidate()
                }
                wasLibraryUpdateRunning = running
                setRefreshing(running)
                if (!running && uiState.upcomingSheetVisible) {
                    refreshUpcomingSheetData()
                }
            }.launchIn(viewScope)
        requestFilePermissionsSafe(301, presenter.preferences)
    }

    private fun collectDisplayPreferenceFlows() {
        val preferences = presenter.preferences
        merge<Any>(
            preferences.showRecentsDownloads().asFlow().drop(1),
            preferences.showRecentsRemHistory().asFlow().drop(1),
            preferences.showTitleFirstInRecents().asFlow().drop(1),
            preferences.showChapterThumbnailsInRecents().asFlow().drop(1),
            preferences.showUpdatedTime().asFlow().drop(1),
            preferences.uniformGrid().asFlow().drop(1),
            preferences.collapseGroupedUpdates().asFlow().drop(1),
            preferences.collapseGroupedHistory().asFlow().drop(1),
            preferences.sortFetchedTime().asFlow().drop(1),
            preferences.libraryUpdateLastTimestamp().asFlow().drop(1),
            preferences.relativeTime().asFlow().drop(1),
            preferences.dateFormatPref().asFlow().drop(1),
            preferences.timeFormatPref().asFlow().drop(1),
            preferences.filterUpdatesDownloaded().asFlow().drop(1),
            preferences.filterUpdatesUnread().asFlow().drop(1),
            preferences.filterUpdatesStarted().asFlow().drop(1),
            preferences.filterUpdatesBookmarked().asFlow().drop(1),
        ).debounce(16.milliseconds)
            .onEach { rebuildUiState() }
            .launchIn(viewScope)
    }

    private fun mapper(): RecentsUiStateMapper {
        mapper?.let { return it }
        val context =
            activity?.applicationContext ?: binding.composeView.context.applicationContext
        return RecentsUiStateMapper(context, presenter.preferences).also { mapper = it }
    }

    fun rebuildUiState(items: List<RecentMangaItem> = presenter.recentItems) {
        if (!isBindingInitialized) return
        val itemsSnapshot = items.toList()
        if (!hasLoadedOnce && itemsSnapshot.isEmpty() && !uiState.isLoading && !isSearching()) {
            return
        }
        val viewTypeSnapshot = presenter.viewType
        val isLoadingSnapshot = (presenter.isLoading || !hasLoadedOnce) && itemsSnapshot.isEmpty()
        val isRefreshingSnapshot = isRefreshingFromLibrary
        val updatesFilterSnapshot = presenter.preferences.updatesFilterState()
        val searchingSnapshot = isSearching()
        val emptyMessageSnapshot =
            if (itemsSnapshot.isEmpty() &&
                (searchingSnapshot || (viewTypeSnapshot.isUpdates && updatesFilterSnapshot.isActive))
            ) {
                binding.composeView.context.getString(R.string.no_results_found)
            } else {
                null
            }
        val lastUpdatedSnapshot = presenter.preferences.libraryUpdateLastTimestamp().get()
        val expandedSnapshot = presenter.expandedSectionsMap.toMap()
        val alwaysExpandedSnapshot = alwaysExpanded()
        val dateFormatSnapshot = presenter.dateFormat
        val downloadsQueueSnapshot = presenter.downloadManager.queue.toList()
        val downloadsPausedSnapshot = presenter.downloadManager.isPaused()
        val isIndexingSnapshot = presenter.downloadManager.isInitializing.value
        val stateMapper = mapper()

        val targetUpNextGeneration = upNextCache.currentGeneration()
        val shouldReloadUpNext =
            upNextCache.shouldReload(
                isUpdatesTab = viewTypeSnapshot.isUpdates,
                isSearching = searchingSnapshot,
            )

        rebuildJob?.cancel()
        rebuildJob =
            viewScope.launch {
                val mappedBase =
                    withContext(Dispatchers.Default) {
                        stateMapper.map(
                            items = itemsSnapshot,
                            viewType = viewTypeSnapshot,
                            isLoading = isLoadingSnapshot,
                            isRefreshing = isRefreshingSnapshot,
                            emptyMessage = emptyMessageSnapshot,
                            lastUpdatedTime = lastUpdatedSnapshot,
                            expandedSectionsMap = expandedSnapshot,
                            alwaysExpanded = alwaysExpandedSnapshot,
                            dateFormat = dateFormatSnapshot,
                            downloadsQueue = downloadsQueueSnapshot,
                            downloadsPaused = downloadsPausedSnapshot,
                            downloadsSheetVisible = false,
                            isIndexingDownloads = isIndexingSnapshot,
                            updatesFilter = updatesFilterSnapshot,
                            updatesFilterSheetVisible = false,
                        )
                    }
                val upNextEntries =
                    if (shouldReloadUpNext) {
                        val loaded =
                            try {
                                withContext(Dispatchers.IO) {
                                    UpNextQueueBuilder.loadFromDatabase(presenter.db)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Timber.e(e, "Failed to load UpNext queue")
                                null
                            }
                        if (loaded != null) {
                            upNextCache.recordLoaded(loaded, targetUpNextGeneration)
                            loaded
                        } else {
                            upNextCache.cachedEntries(
                                isUpdatesTab = viewTypeSnapshot.isUpdates,
                                isSearching = searchingSnapshot,
                            )
                        }
                    } else {
                        upNextCache.cachedEntries(
                            isUpdatesTab = viewTypeSnapshot.isUpdates,
                            isSearching = searchingSnapshot,
                        )
                    }
                if (!isBindingInitialized) return@launch
                val current = uiState
                val mapped =
                    mappedBase.copy(
                        isRefreshing = isRefreshingFromLibrary,
                        downloadsSheetVisible = current.downloadsSheetVisible,
                        updatesFilterSheetVisible = current.updatesFilterSheetVisible,
                        upcomingSheetVisible = current.upcomingSheetVisible,
                        upcomingGroups = current.upcomingGroups,
                        upcomingDueCount = current.upcomingDueCount,
                        upNextEntries = upNextEntries,
                    )
                uiState = applySelectionToState(mapped)
                if (hasLoadedOnce && !searchingSnapshot) {
                    updateCachedUiState(
                        state = mappedBase,
                        hasActiveFilter = viewTypeSnapshot.isUpdates && updatesFilterSnapshot.isActive,
                    )
                }
                bulkActions = if (isUpdatesSelectionActive()) buildBulkActions() else emptyList()
            }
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
            activityBinding?.appBar?.isInvisible = false
            activity.setStatusBarColorTransparent(false)
            setTitle()
            activity.syncRecentsNavSelection()
        }
    }

    fun setRefreshing(refresh: Boolean) {
        isRefreshingFromLibrary = refresh
        if (isBindingInitialized && uiState.isRefreshing != refresh) {
            uiState = uiState.copy(isRefreshing = refresh)
        }
    }

    override fun canStillGoBack(): Boolean =
        isUpdatesSelectionActive() ||
            showingDownloads ||
            uiState.upcomingSheetVisible ||
            uiState.updatesFilterSheetVisible ||
            presenter.preferences.recentsViewType().get() != presenter.viewType.mainValue

    override fun handleOnBackStarted(backEvent: BackEventCompat) {
        if (showingDownloads) {
            downloadsSheetBackProgress = 0f
        }
    }

    override fun handleOnBackProgressed(backEvent: BackEventCompat) {
        if (showingDownloads) {
            downloadsSheetBackProgress = backEvent.progress.coerceIn(0f, 1f)
        } else if (!uiState.updatesFilterSheetVisible) {
            super.handleOnBackProgressed(backEvent)
        }
    }

    override fun handleOnBackCancelled() {
        downloadsSheetBackProgress = 0f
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

    override fun onAttach(view: View) {
        super.onAttach(view)
        setRefreshing(LibraryUpdateJob.isRunningFlow.value)
    }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        if (!isBindingInitialized) return
        setRefreshing(LibraryUpdateJob.isRunningFlow.value)
        upNextCache.invalidate()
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
        upNextCache.invalidate()
        detachDownloadsSheetOverlay()
        destroyActionModeIfNeeded()
        super.onDestroyView(view)
        displaySheet?.dismiss()
        displaySheet = null
    }

    private fun attachDownloadsSheetOverlay() {
        if (downloadsSheetOverlayAttached) return
        val shell = mainShellState ?: return
        downloadsSheetOverlayAttached = true
        shell.setSheetOverlay(this) {
            val shellState = mainShellState
            val restingBottomDp = with(LocalDensity.current) { (shellState?.restingBottomPaddingPx ?: 0).toDp() }
            Box(modifier = Modifier.fillMaxSize()) {
                DownloadsDockSheet(
                    visible = uiState.downloadsSheetVisible,
                    blurState = null,
                    bottomContentPadding = restingBottomDp,
                    backProgress = downloadsSheetBackProgress,
                    onBackdropProgress = { progress ->
                        if (isControllerVisible) {
                            mainShellState?.let { shell ->
                                shell.sheetBackdropAnimate = false
                                shell.sheetBackdropAlpha = progress
                                shell.onSheetBackdropClick = if (progress > 0.05f) ({ setDownloadsSheetVisible(false) }) else null
                            }
                        }
                    },
                    onDismiss = { setDownloadsSheetVisible(false) },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    DownloadsSheetContent(
                        downloads = uiState.downloads,
                        isPaused = uiState.downloadsPaused,
                        isIndexingDownloads = uiState.isIndexingDownloads,
                        onPauseClick = ::onPauseDownloads,
                        onResumeClick = ::onResumeDownloads,
                        onCancelDownload = ::onCancelDownload,
                        onCancelSeries = ::onCancelSeries,
                        onDownloadClick = ::onDownloadItemClick,
                        onClearQueueClick = ::onClearQueueClick,
                        onForceBypassClick = ::onForceBypassClick,
                        forceBypassEnabled = forceBypassEnabled,
                        onMoveToTop = ::onMoveDownloadToTop,
                        onMoveToBottom = ::onMoveDownloadToBottom,
                        onMoveSeriesToTop = ::onMoveSeriesToTop,
                        onMoveSeriesToBottom = ::onMoveSeriesToBottom,
                        onReorder = ::onReorderDownloads,
                        onSort = ::onSortDownloads,
                    )
                }
            }
        }
    }

    private fun detachDownloadsSheetOverlay() {
        downloadsSheetOverlayAttached = false
        mainShellState?.clearSheetOverlay(this)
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
        if (isControllerVisible) {
            attachDownloadsSheetOverlay()
            activityBinding?.appBar?.lockYPos = false
        }
        if (displaySheet != null) {
            upNextCache.invalidate()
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
            val queue = presenter.downloadManager.queue
            val paused = presenter.downloadManager.isPaused()
            if (uiState.downloadsSheetVisible || uiState.downloads.size != queue.size) {
                uiState =
                    uiState.copy(
                        downloads = mapper().mapDownloads(queue),
                        downloadsPaused = paused,
                    )
            } else if (uiState.downloadsPaused != paused) {
                uiState = uiState.copy(downloadsPaused = paused)
            }
        }
        val id = download.chapter.id ?: return
        val item =
            presenter.recentItems.find {
                id == it.chapter.id || it.mch.extraChapters.any { ch -> ch.id == id }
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

    private fun onUpNextClick(entry: UpNextEntry) {
        viewScope.launch {
            val (series, chapter) =
                withContext(Dispatchers.IO) {
                    val manga = presenter.db.getManga(entry.seriesId).executeAsBlocking()
                    val ch = presenter.db.getChapter(entry.chapterId).executeAsBlocking()
                    manga to ch
                }
            if (series != null && chapter != null) {
                openChapter(null, series, chapter)
            }
        }
    }

    private fun onRecentItemClick(ui: RecentChapterUiState) {
        if (isUpdatesSelectionActive()) {
            toggleUpdateSelection(ui, fromLongPress = false)
            return
        }
        val located = locate(ui) ?: return
        if (located.item.mch.manga.id == null) return
        if (located.chapter.isRestricted()) {
            showLockedChapterSnackbar(located.item.mch.manga, located.chapter)
            return
        }
        openChapter(null, located.item.mch.manga, located.chapter)
    }

    private fun showLockedChapterSnackbar(
        manga: Manga,
        chapter: Chapter,
    ) {
        val context = view?.context ?: return
        val now = Clock.System.now()
        val message =
            when (val access = chapter.contentAccess) {
                is SChapter.ContentAccess.Scheduled ->
                    if (access.unlockAt > now) {
                        context.getString(
                            R.string.chapter_scheduled_snackbar,
                            formatScheduledUnlock(context, access.unlockAt, now),
                        )
                    } else {
                        openChapter(null, manga, chapter)
                        return
                    }
                else -> context.getString(R.string.chapter_locked_snackbar)
            }
        showShellSnackbar(
            message = message,
            duration = SnackbarDuration.Long,
        )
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
        if (!isBindingInitialized || located.chapter.isRestricted()) return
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
                activityBinding?.bottomNav?.takeIf { it.isVisible }?.let { anchorView = it }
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

    private fun onAddToLibraryClick(ui: RecentChapterUiState) {
        val located = locate(ui) ?: return
        val manga = located.item.mch.manga
        val view = view ?: return
        val activity = activity ?: return
        if (manga.favorite) return
        snack?.dismiss()
        val returnedSnack =
            manga.addOrRemoveToFavorites(
                db = presenter.db,
                preferences = presenter.preferences,
                view = view,
                activity = activity,
                sourceManager = AppGraph.get().sourceManager,
                controller = this,
                onMangaAdded = { migrationInfo ->
                    upNextCache.invalidate()
                    if (migrationInfo != null) {
                        refresh()
                    } else {
                        rebuildUiState()
                    }
                    showShellSnackbar(view.context.getString(R.string.added_to_library))
                },
                onMangaMoved = {
                    upNextCache.invalidate()
                    rebuildUiState()
                },
                onMangaDeleted = {
                    upNextCache.invalidate()
                    rebuildUiState()
                },
            )
        if (returnedSnack != null && mainShellState?.snackbarHostState != null) {
            val message = returnedSnack.getText().toString()
            val actionButton =
                returnedSnack.view.findViewById<Button>(com.google.android.material.R.id.snackbar_action)
            val actionLabel = actionButton?.takeIf { it.isVisible }?.text?.toString()?.takeIf { it.isNotBlank() }
            returnedSnack.dismiss()
            showShellSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
                onAction =
                    if (actionLabel != null) {
                        {
                            manga.moveCategories(presenter.db, activity) {
                                upNextCache.invalidate()
                                rebuildUiState()
                            }
                        }
                    } else {
                        null
                    },
            )
        } else {
            snack = returnedSnack
            activityBinding?.bottomNav?.takeIf { it.isVisible }?.let { snack?.anchorView = it }
        }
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
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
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
        (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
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
        val appContext = view.context.applicationContext
        val launchUpdate: () -> Unit = {
            viewScope.launch {
                if (LibraryUpdateJob.isRunningFlow.value) {
                    setRefreshing(true)
                    return@launch
                }
                val wasRunning = withContext(Dispatchers.IO) { LibraryUpdateJob.isRunning(appContext) }
                if (wasRunning) {
                    setRefreshing(true)
                    return@launch
                }
                setRefreshing(true)
                val started = withContext(Dispatchers.IO) { LibraryUpdateJob.startNow(appContext) }
                if (!started) {
                    if (!LibraryUpdateJob.isRunningFlow.value) {
                        setRefreshing(false)
                    }
                    return@launch
                }
                showShellSnackbar(
                    message = appContext.getString(R.string.updating_library),
                    actionLabel = appContext.getString(R.string.cancel),
                    duration = SnackbarDuration.Long,
                    onAction = {
                        setRefreshing(false)
                        viewScope.launchIO {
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
            mainActivity.showNotificationPermissionPrompt(true, onResult = launchUpdate)
        } else {
            launchUpdate()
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
        upNextCache.invalidate()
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
        if (!presenter.downloadManager.hasQueue()) return
        val context = activity ?: return
        (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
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
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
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
        upNextCache.invalidate()
        presenter.markChapterRead(chapter, !wasRead)
        val context = view?.context ?: return
        val messageRes = if (wasRead) R.string.marked_as_unread else R.string.marked_as_read
        showShellSnackbar(
            message = context.getString(messageRes),
            actionLabel = context.getString(R.string.undo),
            duration = SnackbarDuration.Long,
            onAction = {
                upNextCache.invalidate()
                presenter.markChapterRead(chapter, wasRead, lastRead, pagesLeft)
            },
            onDismiss = {
                if (!wasRead) {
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
            },
            isUndo = true,
        )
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
        downloadsSheetBackProgress = 0f
        if (visible) {
            recordAppBarScrollProgress(0f)
            recordBottomBarHiddenProgress(0f)
        }
        uiState =
            uiState.copy(
                downloadsSheetVisible = visible,
                downloads = mapper().mapDownloads(presenter.downloadManager.queue),
                downloadsPaused = presenter.downloadManager.isPaused(),
                isIndexingDownloads = presenter.downloadManager.isInitializing.value,
                upcomingSheetVisible = if (visible) false else uiState.upcomingSheetVisible,
            )
        if (visible) {
            mainShellState?.bottomBarHiddenProgress = 0f
        }
        if (isControllerVisible) {
            activityBinding?.tabsFrameLayout?.isVisible = showTabs()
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
        refreshUpcomingSheetData(openSheet = true)
    }

    private fun refreshUpcomingSheetData(openSheet: Boolean = false) {
        val context = view?.context ?: return
        viewScope.launchIO {
            val favorites = presenter.db.getFavoriteMangas().executeAsBlocking()
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            favorites.forEach { manga ->
                if (FetchInterval.shouldReconcileSchedule(manga)) {
                    val chapters = presenter.db.getChapters(manga).executeAsBlocking()
                    if (chapters.isNotEmpty()) {
                        val result =
                            FetchInterval.calculate(
                                manga = manga,
                                chapters = chapters,
                                today = today,
                                zone = zone,
                                foundRelease = false,
                            )
                        if (result.fetchInterval != manga.fetch_interval || result.nextUpdate != manga.next_update) {
                            manga.fetch_interval = result.fetchInterval
                            manga.next_update = result.nextUpdate
                            presenter.db.updateMangaFetchInterval(manga).executeAsBlocking()
                        }
                    }
                }
            }
            val groups =
                ReleaseScheduleFormatter.buildUpcomingGroups(
                    context = context,
                    mangas = favorites,
                    sourceManager = AppGraph.get().sourceManager,
                    today = today,
                    zone = zone,
                )
            val dueCount = ReleaseScheduleFormatter.selectDueSeriesIds(favorites, today = today, zone = zone).size
            withUIContext {
                if (!isBindingInitialized) return@withUIContext
                if (openSheet) {
                    mainShellState?.clearSheetBackdrop()
                }
                uiState =
                    uiState.copy(
                        downloadsSheetVisible = if (openSheet) false else uiState.downloadsSheetVisible,
                        updatesFilterSheetVisible = if (openSheet) false else uiState.updatesFilterSheetVisible,
                        upcomingSheetVisible = if (openSheet) true else uiState.upcomingSheetVisible,
                        upcomingGroups = groups,
                        upcomingDueCount = dueCount,
                    )
            }
        }
    }

    private fun onCheckDueUpcoming() {
        val context = view?.context ?: return
        val appContext = context.applicationContext
        viewScope.launchIO {
            val today = LocalDate.now()
            val zone = ZoneId.systemDefault()
            val favorites = presenter.db.getFavoriteMangas().executeAsBlocking()
            val dueIds = ReleaseScheduleFormatter.selectDueSeriesIds(favorites, today = today, zone = zone).toHashSet()
            if (dueIds.isEmpty()) {
                withUIContext {
                    context.toast(R.string.upcoming_nothing_due)
                }
                return@launchIO
            }
            val dueLibraryManga =
                presenter.db
                    .getLibraryMangas()
                    .executeAsBlocking()
                    .filter { it.id in dueIds }
                    .distinctBy { it.id }
            val started =
                LibraryUpdateJob.startNow(
                    context = appContext,
                    mangaToUse = dueLibraryManga,
                    ignoreRestrictions = true,
                )
            withUIContext {
                if (started) {
                    context.toast(context.getString(R.string.upcoming_check_due_started, dueLibraryManga.size))
                }
            }
        }
    }

    private fun onUpcomingMangaClick(mangaId: Long) {
        setUpcomingSheetVisible(false)
        router.pushController(MangaDetailsController(mangaId).withFadeTransaction())
    }

    private fun onExportUpcomingCalendar() {
        val groups = uiState.upcomingGroups
        if (groups.isEmpty()) return
        val context = view?.context ?: return
        viewScope.launchIO {
            val events = ReleaseScheduleIcsExporter.fromUpcomingGroups(groups)
            if (events.isEmpty()) return@launchIO
            val result =
                runCatching {
                    val file = ReleaseScheduleIcsExporter.writeToCacheFile(context, events)
                    ReleaseScheduleIcsExporter.createViewIntent(context, file)
                }
            withUIContext {
                val intent = result.getOrNull()
                if (intent == null) {
                    context.toast(R.string.upcoming_export_calendar_error)
                    return@withUIContext
                }
                try {
                    startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    context.toast(R.string.upcoming_export_calendar_no_app)
                }
            }
        }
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
            if (selected.any { !it.chapter.isRestricted() && (it.status == Download.State.NOT_DOWNLOADED || it.status == Download.State.ERROR) }) {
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
                upNextCache.invalidate()
                presenter.markChaptersRead(selected.map { it.manga to it.chapter }, true)
                destroyActionModeIfNeeded()
            }
            ACTION_MARK_UNREAD -> {
                upNextCache.invalidate()
                presenter.markChaptersRead(selected.map { it.manga to it.chapter }, false)
                destroyActionModeIfNeeded()
            }
            ACTION_DOWNLOAD -> {
                val toDownload =
                    selected
                        .filter { !it.chapter.isRestricted() && (it.status == Download.State.NOT_DOWNLOADED || it.status == Download.State.ERROR) }
                        .map { it.manga to it.chapter }
                if (toDownload.isNotEmpty()) {
                    (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                }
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
            attachDownloadsSheetOverlay()
            markUpdatesSeenIfNeeded()
            if (type == ControllerChangeType.POP_ENTER) {
                upNextCache.invalidate()
                refresh()
            }
            setDownloadsSheetVisible(false)
            if (isControllerVisible) {
                setupTabs(true)
            }
        } else {
            detachDownloadsSheetOverlay()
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

        private val cachedUiStates = mutableMapOf<RecentsViewTab, RecentsUiState>()

        fun cachedUiStateFor(tab: RecentsViewTab): RecentsUiState? = cachedUiStates[tab]

        fun clearCachedUiState() {
            cachedUiStates.clear()
        }

        private fun updateCachedUiState(
            state: RecentsUiState,
            hasActiveFilter: Boolean,
        ) {
            if (state.sections.isNotEmpty() || state.items.isNotEmpty()) {
                cachedUiStates[state.viewType] = sanitizeRecentsUiStateForCache(state)
            } else if (!hasActiveFilter) {
                cachedUiStates.remove(state.viewType)
            }
        }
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

internal class UpNextCache {
    private var entries: List<UpNextEntry> = emptyList()
    private var generation: Long = 1L
    private var loadedGeneration: Long = 0L

    fun invalidate() {
        generation++
    }

    fun currentGeneration(): Long = generation

    fun shouldReload(
        isUpdatesTab: Boolean,
        isSearching: Boolean,
    ): Boolean = !isUpdatesTab && !isSearching && loadedGeneration != generation

    fun cachedEntries(
        isUpdatesTab: Boolean,
        isSearching: Boolean,
    ): List<UpNextEntry> = if (isUpdatesTab || isSearching) emptyList() else entries

    fun recordLoaded(
        loaded: List<UpNextEntry>,
        targetGeneration: Long,
    ) {
        if (targetGeneration >= loadedGeneration) {
            entries = loaded
            loadedGeneration = targetGeneration
        }
    }
}

internal fun sanitizeRecentsUiStateForCache(state: RecentsUiState): RecentsUiState {
    fun clearSelection(item: RecentChapterUiState): RecentChapterUiState =
        if (!item.selected && item.extraChapters.none { it.selected || it.extraChapters.any { sub -> sub.selected } }) {
            item
        } else {
            item.copy(
                selected = false,
                extraChapters = item.extraChapters.map(::clearSelection),
            )
        }

    return state.copy(
        sections =
            state.sections.map { section ->
                section.copy(items = section.items.map(::clearSelection))
            },
        items = state.items.map(::clearSelection),
        isLoading = false,
        isRefreshing = false,
        emptyMessage = null,
        errorMessage = null,
        downloadsSheetVisible = false,
        upcomingSheetVisible = false,
        upcomingGroups = emptyList(),
        updatesFilterSheetVisible = false,
        selectionMode = false,
    )
}
