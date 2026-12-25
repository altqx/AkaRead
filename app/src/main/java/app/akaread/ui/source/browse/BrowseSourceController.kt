package app.akaread.ui.source.browse

import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.widget.PopupMenu
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import coil3.request.ImageRequest
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.data.image.coil.useCustomCover
import app.akaread.data.preference.PreferencesHelper
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.ConfigurableSource
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.source.pkgName
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.extension.details.ExtensionDetailsController
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.source.BrowseController
import app.akaread.ui.source.browse.compose.BrowseMangaUi
import app.akaread.ui.source.browse.compose.BrowseSourceScreen
import app.akaread.ui.source.browse.compose.BrowseSourceUiState
import app.akaread.ui.source.browse.compose.ComposeViewBinding
import app.akaread.ui.source.browse.compose.createComposeViewBinding
import app.akaread.ui.source.browse.compose.setOwnersFrom
import app.akaread.ui.source.globalsearch.GlobalSearchController
import app.akaread.ui.source.searchhistory.FilterApplyResult
import app.akaread.ui.source.searchhistory.SaveSearchDialog
import app.akaread.ui.source.searchhistory.SearchHistoryDelegate
import app.akaread.ui.source.searchhistory.SearchHistoryEntry
import app.akaread.ui.source.searchhistory.addToSearchHistory
import app.akaread.ui.source.searchhistory.applicableTo
import app.akaread.ui.source.searchhistory.applyTo
import app.akaread.ui.source.searchhistory.diffFromDefault
import app.akaread.ui.webview.WebViewActivity
import app.akaread.util.addOrRemoveToFavorites
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.toast
import app.akaread.util.view.activityBinding
import app.akaread.util.view.fullAppBarHeight
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.previousController
import app.akaread.util.view.requestApplyInsetsWhenAttached
import app.akaread.util.view.requestFilePermissionsSafe
import app.akaread.di.fromAppGraph
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.snack
import app.akaread.util.view.withFadeTransaction
import timber.log.Timber

open class BrowseSourceController(
    bundle: Bundle,
) : BaseCoroutineController<ComposeViewBinding, BrowseSourcePresenter>(bundle),
    FloatingSearchInterface {
    constructor(
        source: CatalogueSource,
        searchQuery: String? = null,
        smartSearchConfig: BrowseController.SmartSearchConfig? = null,
        useLatest: Boolean = false,
    ) : this(
        Bundle().apply {
            putLong(SOURCE_ID_KEY, source.id)

            if (searchQuery != null) {
                putString(SEARCH_QUERY_KEY, searchQuery)
            }

            if (smartSearchConfig != null) {
                putParcelable(SMART_SEARCH_CONFIG_KEY, smartSearchConfig)
            }
            putBoolean(USE_LATEST_KEY, useLatest)
        },
    )

    constructor(source: CatalogueSource) : this(
        Bundle().apply {
            putLong(SOURCE_ID_KEY, source.id)
        },
    )

    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    private var snack: Snackbar? = null

    private var uiState by mutableStateOf(BrowseSourceUiState())
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var coverContext: Context? = null
    private val coverRequestCache = mutableMapOf<Long, Pair<String?, ImageRequest>>()
    private val displayItems = mutableListOf<BrowseSourceItem>()
    private var floatingBarHeightPx = 0
    private var scrollResetToken = 0
    private var scrollRestoreToken = 0
    private var scrollRestoreIndex = 0
    private var lastReportedScrollIndex = 0
    private var loadMoreFailed = false

    private val searchHistory =
        SearchHistoryDelegate(
            controller = this,
            container = { binding.container },
            recycler = { null },
            onApplyFilters = { entry ->
                if (!presenter.sourceIsInitialized) {
                    return@SearchHistoryDelegate FilterApplyResult.NONE
                }
                val previousFilters = presenter.sourceFilters
                presenter.sourceFilters = safeGetFilterList()
                val strict = entry.sourceId == presenter.source.id
                val result = entry.filters.applyTo(presenter.sourceFilters, strict = strict)
                if (result == FilterApplyResult.NONE) {
                    presenter.sourceFilters = previousFilters
                } else {
                    showProgressBar()
                    clearDisplayItems()
                    presenter.setSourceFilter(presenter.sourceFilters)
                    syncUiState()
                }
                syncUiState()
                result
            },
            showFilterSnapshots = { presenter.sourceFilters.isNotEmpty() },
            extraBottomPadding = {
                if (uiState.showFloatingBar) floatingBarHeightPx else 0
            },
            currentSourceId = {
                if (presenter.sourceIsInitialized) presenter.source.id else args.getLong(SOURCE_ID_KEY)
            },
            onHidden = {
                recordBottomBarHiddenProgress(0f)
                recordAppBarScrollProgress(0f)
            },
        )

    private var filterSheet: SourceFilterSheet? = null
    private var lastPosition: Int = -1

    private val isBehindGlobalSearch: Boolean
        get() = previousController is GlobalSearchController

    init {
        setHasOptionsMenu(true)
    }

    override fun getTitle(): String? = if (presenter.sourceIsInitialized) presenter.source.name else null

    override fun getSearchTitle(): String? = if (presenter.sourceIsInitialized) searchTitle(presenter.source.name) else null

    override fun getIncognitoSourceId(): Long? = if (presenter.sourceIsInitialized) presenter.source.id else args.getLong(SOURCE_ID_KEY)

    override val presenter =
        BrowseSourcePresenter(
            args.getLong(SOURCE_ID_KEY),
            args.getString(SEARCH_QUERY_KEY),
            args.getBoolean(USE_LATEST_KEY),
        )

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)

        if (!presenter.sourceIsInitialized && !presenter.isAwaitingSourceLoad) {
            onSourceNotFound()
            return
        }

        coverContext = activity ?: binding.composeView.context
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        setupWindowInsets()
        searchHistory.setUp()
        updateHistoryPadding()

        activityBinding?.appBar?.y = 0f
        activityBinding?.appBar?.lockYPos = true

        syncUiState()

        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val contentPadding = rememberShellContentPadding(shellState)
                val listState = rememberLazyListState()
                val gridState = rememberLazyGridState()
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
                        scrollOffsetFromTopPx = {
                            if (uiState.isListMode) listState.scrollOffsetFromTopPx() else gridState.scrollOffsetFromTopPx()
                        },
                    )
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    BrowseSourceScreen(
                        state = uiState,
                        contentPadding = contentPadding,
                        bottomBarHiddenProgressProvider = { shellState?.bottomBarHiddenProgress ?: 0f },
                        nestedScrollConnection = scrollConnection,
                        listState = listState,
                        gridState = gridState,
                        onMangaClick = { index, item -> findMangaItem(index, item)?.let { handleMangaClick(it) } },
                        onMangaLongClick = { index, item, x, y -> findMangaItem(index, item)?.let { handleMangaLongClick(it, x, y) } },
                        onPopularClick = ::onPopularClick,
                        onLatestClick = ::onLatestClick,
                        onFilterClick = ::onFilterClick,
                        onRetryClick = ::retryLoadMore,
                        onOpenInWebViewClick = ::openInWebView,
                        onLocalSourceHelpClick = ::openLocalSourceHelpGuide,
                        onLoadMore = ::onLoadMoreRequested,
                        onFirstVisibleIndexChange = { lastReportedScrollIndex = it },
                        onBarHeightChange = { height ->
                            floatingBarHeightPx = height
                            updateHistoryPadding()
                        },
                    )
                }
            }
        }

        if (presenter.items.isNotEmpty()) {
            onAddPage(1, presenter.items)
        }
        if (presenter.sourceIsInitialized) {
            requestFilePermissionsSafe(301, preferences, presenter.source is LocalSource)
        }
    }

    fun onSourceLoaded() {
        if (!isBindingInitialized || !presenter.sourceIsInitialized) return
        setTitle()
        activity?.invalidateOptionsMenu()
        syncUiState()
        updateHistoryPadding()
        requestFilePermissionsSafe(301, preferences, presenter.source is LocalSource)
    }

    fun onSourceNotFound() {
        activity?.toast(R.string.source_not_installed)
        if (activity is SearchActivity) {
            activity?.finish()
        } else if (router.backstack.any { it.controller === this }) {
            router.popController(this)
        }
    }

    private fun setupWindowInsets() {
        val composeView = binding.composeView
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx =
                insets
                    .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                    .bottom
            updateHistoryPadding()
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { composeView.requestApplyInsets() }
    }

    private fun updateHistoryPadding() {
        if (!isBindingInitialized) return
        val appBar = activityBinding?.appBar
        val visibleAppBarHeight =
            ((appBar?.height ?: 0) + (appBar?.translationY ?: 0f)).toInt().coerceAtLeast(0)
        searchHistory.view?.setContentPadding(
            top = visibleAppBarHeight.takeIf { it > 0 } ?: topPaddingPx,
            bottom = bottomPaddingPx + if (uiState.showFloatingBar) floatingBarHeightPx else 0,
        )
    }

    override fun onDestroyView(view: View) {
        snack = null
        coverContext = null
        coverRequestCache.clear()
        searchHistory.onDestroyView()
        super.onDestroyView(view)
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.browse_source, menu)

        val searchItem = activityBinding?.searchToolbar?.searchItem
        val searchView = activityBinding?.searchToolbar?.searchView

        activityBinding?.searchToolbar?.setQueryHint("", !isBehindGlobalSearch && presenter.query.isBlank())
        if (presenter.query.isNotBlank()) {
            searchItem?.expandActionView()
            searchView?.setQuery(presenter.query, true)
            searchView?.clearFocus()
        } else if (activityBinding?.searchToolbar?.isSearchExpanded == true) {
            searchItem?.collapseActionView()
            searchView?.setQuery("", true)
        }
        setOnQueryTextChangeListener(
            searchView,
            onlyOnSubmit = true,
            hideKbOnSubmit = true,
            onTextChange = { searchHistory.setVisible(it.isNullOrBlank()) },
        ) {
            searchWithQuery(it ?: "", save = !searchHistory.consumeSuppressSave())
            true
        }
        updateDisplayMenuItem(menu)
    }

    private fun updateDisplayMenuItem(
        menu: Menu?,
        isListMode: Boolean? = null,
    ) {
        menu?.findItem(R.id.action_display_mode)?.apply {
            val icon =
                if (isListMode ?: presenter.prefs.browseAsList().get()) {
                    R.drawable.ic_view_module_24dp
                } else {
                    R.drawable.ic_view_list_24dp
                }
            setIcon(icon)
        }
    }

    override fun onActionViewExpand(item: MenuItem?) = searchHistory.setVisible(presenter.query.isBlank())

    override fun onActionViewCollapse(item: MenuItem?) {
        searchHistory.setVisible(false)
        if (isBehindGlobalSearch) {
            router.popController(this)
        } else {
            searchWithQuery("", save = false)
        }
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)

        val source = if (presenter.sourceIsInitialized) presenter.source else null
        menu.findItem(R.id.action_open_in_web_view).isVisible = source is HttpSource
        menu.findItem(R.id.action_source_settings).isVisible =
            source is ConfigurableSource || (source is HttpSource && source.pkgName() != null)
        menu.findItem(R.id.action_local_source_help).isVisible = source is LocalSource
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_search -> expandActionViewFromInteraction = true
            R.id.action_display_mode -> swapDisplayMode()
            R.id.action_open_in_web_view -> openInWebView()
            R.id.action_local_source_help -> openLocalSourceHelpGuide()
            R.id.action_source_settings -> openSourceSettings()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun onPopularClick() {
        if (!presenter.sourceIsInitialized) return
        recordBottomBarHiddenProgress(0f)
        recordAppBarScrollProgress(0f)
        if (presenter.useLatest || !presenter.filtersMatchDefault() || presenter.query.isNotBlank()) {
            presenter.useLatest = false
            resetPager()
        }
        syncUiState()
    }

    private fun onLatestClick() {
        if (!presenter.sourceIsInitialized) return
        recordBottomBarHiddenProgress(0f)
        recordAppBarScrollProgress(0f)
        if (!presenter.useLatest || !presenter.filtersMatchDefault() || presenter.query.isNotBlank()) {
            presenter.useLatest = true
            resetPager()
        }
        syncUiState()
    }

    private fun onFilterClick() {
        showFilters()
        syncUiState()
    }

    private fun safeGetFilterList(): FilterList =
        try {
            presenter.source.getFilterList()
        } catch (t: Throwable) {
            if (t is VirtualMachineError && t !is StackOverflowError) throw t
            Timber.e(t, "Failed to get filter list for %s", presenter.source.name)
            FilterList()
        }

    private fun showFilters() {
        if (!presenter.sourceIsInitialized || filterSheet != null) return
        val hostActivity = activity ?: return
        val sheet = SourceFilterSheet(hostActivity)
        filterSheet = sheet
        sheet.setSavedSearchesVisible(
            presenter.prefs
                .savedSearches()
                .get()
                .applicableTo(presenter.source.id)
                .isNotEmpty(),
        )
        sheet.setFilters(presenter.filterItems)
        presenter.filtersChanged = false
        val oldFilters = mutableListOf<Any?>()
        for (i in presenter.sourceFilters) {
            if (i is Filter.Group<*>) {
                val subFilters = mutableListOf<Any?>()
                for (j in i.state) {
                    subFilters.add((j as Filter<*>).state)
                }
                oldFilters.add(subFilters)
            } else {
                oldFilters.add(i.state)
            }
        }
        sheet.onSearchClicked = {
            var matches = true
            for (i in presenter.sourceFilters.indices) {
                val filter = oldFilters.getOrNull(i)
                if (filter is List<*>) {
                    for (j in filter.indices) {
                        if (filter[j] !=
                            (
                                (presenter.sourceFilters[i] as Filter.Group<*>).state[j] as
                                    Filter<*>
                            ).state
                        ) {
                            matches = false
                            break
                        }
                    }
                } else if (filter != presenter.sourceFilters[i].state) {
                    matches = false
                    break
                }
                if (!matches) break
            }
            if (!matches) {
                val allDefault = presenter.filtersMatchDefault()
                if (!allDefault) {
                    val diff = presenter.sourceFilters.diffFromDefault(safeGetFilterList())
                    presenter.prefs.addToSearchHistory(presenter.query, diff, presenter.source.id)
                }
                if (presenter.query.isBlank()) {
                    searchHistory.setVisible(false)
                }
                showProgressBar()
                clearDisplayItems()
                presenter.setSourceFilter(if (allDefault) FilterList() else presenter.sourceFilters)
                syncUiState()
            }
        }

        sheet.onResetClicked = {
            presenter.appliedFilters = FilterList()
            val newFilters = safeGetFilterList()
            presenter.sourceFilters = newFilters
            sheet.setFilters(presenter.filterItems)
        }
        sheet.onSaveClicked = {
            val saveActivity = activity
            if (saveActivity != null) {
                val diff = presenter.sourceFilters.diffFromDefault(safeGetFilterList())
                val draft = SearchHistoryEntry(id = 0L, query = presenter.query, filters = diff, sourceId = presenter.source.id)
                SaveSearchDialog.show(
                    activity = saveActivity,
                    entry = draft,
                    isExisting = false,
                    onSaved = {
                        sheet.setSavedSearchesVisible(true)
                        sheet.setFilters(presenter.filterItems)
                    },
                )
            }
        }
        sheet.onSavedSearchesClicked = {
            if (activityBinding?.searchToolbar?.isSearchExpanded != true) {
                activityBinding?.searchToolbar?.searchItem?.expandActionView()
            }
            searchHistory.setVisible(true)
        }
        sheet.setOnDismissListener {
            filterSheet = null
        }
        sheet.setOnCancelListener {
            filterSheet = null
        }
        sheet.show()
    }

    fun searchGenres(
        names: List<String>,
        useContains: Boolean = false,
    ) {
        if (!presenter.sourceIsInitialized) return
        presenter.sourceFilters = safeGetFilterList()
        val genreNames = names.map { it.split(":").last().trim() }
        var filterList: FilterList? = null
        genres@ for (genreName in genreNames) {
            filter@ for (sourceFilter in presenter.sourceFilters) {
                if (sourceFilter is Filter.Group<*>) {
                    for (filter in sourceFilter.state) {
                        if (filter is Filter<*> &&
                            if (useContains) {
                                filter.name.contains(genreName, true)
                            } else {
                                filter.name.equals(genreName, true)
                            }
                        ) {
                            when (filter) {
                                is Filter.TriState -> filter.state = 1
                                is Filter.CheckBox -> filter.state = true
                                else -> break
                            }
                            filterList = presenter.sourceFilters
                            break@filter
                        }
                    }
                } else if (sourceFilter is Filter.Select<*>) {
                    val index =
                        sourceFilter.values
                            .filterIsInstance<String>()
                            .indexOfFirst {
                                if (useContains) {
                                    it.contains(genreName, true)
                                } else {
                                    it.equals(genreName, true)
                                }
                            }

                    if (index != -1) {
                        sourceFilter.state = index
                        filterList = presenter.sourceFilters
                        break
                    }
                }
            }
        }

        if (filterList != null) {
            filterSheet?.setFilters(presenter.filterItems)

            showProgressBar()

            clearDisplayItems()
            presenter.restartPager("", filterList)
            presenter.prefs.addToSearchHistory(
                "",
                presenter.sourceFilters.diffFromDefault(safeGetFilterList()),
                presenter.source.id,
            )
        } else {
            if (!useContains) {
                searchGenres(genreNames, true)
                return
            }
            if (genreNames.size == 1) {
                searchWithQuery(genreNames.first())
            }
        }
        syncUiState()
    }

    private fun openInWebView() {
        if (!presenter.sourceIsInitialized) return
        val source = presenter.source as? HttpSource ?: return
        val activity = activity ?: return
        val intent =
            WebViewActivity.newIntent(
                activity,
                source.getHomeUrl().ifBlank { source.baseUrl },
                source.id,
                source.name,
            )
        startActivity(intent)
    }

    private fun openLocalSourceHelpGuide() {
        activity?.openInBrowser(LocalSource.HELP_URL)
    }

    private fun openSourceSettings() {
        if (!presenter.sourceIsInitialized) return
        presenter.source.pkgName()?.let { pkgName ->
            router.pushController(
                ExtensionDetailsController(
                    pkgName,
                    presenter.source.id,
                ).withFadeTransaction(),
            )
        }
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (type == ControllerChangeType.POP_ENTER && lastPosition > -1) {
            syncUiState()
            lastPosition = -1
        }
    }

    private fun searchWithQuery(
        newQuery: String,
        save: Boolean = true,
    ) {
        if (!presenter.sourceIsInitialized) return
        if (save) {
            presenter.prefs.addToSearchHistory(
                newQuery,
                presenter.sourceFilters.diffFromDefault(safeGetFilterList()),
                presenter.source.id,
            )
        }
        searchHistory.setVisible(false)
        if (presenter.query == newQuery) {
            return
        }

        showProgressBar()
        clearDisplayItems()

        presenter.restartPager(newQuery)
        syncUiState()
    }

    fun onAddPage(
        page: Int,
        mangas: List<BrowseSourceItem>,
    ) {
        if (page == 1) {
            displayItems.clear()
        }
        val uniqueMangas =
            deduplicateBrowseItems(
                existing = displayItems,
                incoming = mangas,
                keySelector = { browseMangaDedupKey(it.manga) },
            )
        displayItems.addAll(uniqueMangas)
        loadMoreFailed = false
        uiState = uiState.copy(isLoading = false, isLoadingMore = false, errorMessage = null)
        syncUiState()
        if (isControllerVisible) {
            activityBinding?.appBar?.lockYPos = false
        }
    }

    fun onAddPageError(error: Throwable) {
        Timber.e(error)
        snack?.dismiss()

        val message = getErrorMessage(error)
        uiState = uiState.copy(isLoading = false, isLoadingMore = false)

        if (displayItems.isEmpty()) {
            uiState =
                uiState.copy(
                    errorMessage = message,
                    showRetryAction = presenter.sourceIsInitialized && presenter.source !is LocalSource,
                    showLocalSourceHelpAction = presenter.sourceIsInitialized && presenter.source is LocalSource,
                    showOpenInWebViewAction = presenter.sourceIsInitialized && presenter.source is HttpSource,
                )
            syncUiState()
        } else {
            syncUiState()
            loadMoreFailed = true
            val anchor = view ?: (if (isBindingInitialized) binding.root else null)
            val anchorView = anchor ?: return
            val retryAction =
                View.OnClickListener {
                    retryLoadMore()
                }
            snack =
                anchorView.snack(message, Snackbar.LENGTH_INDEFINITE) {
                    setAction(R.string.retry, retryAction)
                }
        }
        if (isControllerVisible) {
            activityBinding?.appBar?.lockYPos = false
        }
    }

    private fun retryLoadMore() {
        if (!presenter.sourceIsInitialized) return
        loadMoreFailed = false
        if (displayItems.isNotEmpty()) {
            uiState = uiState.copy(isLoadingMore = true)
            syncUiState()
        } else {
            showProgressBar()
        }
        presenter.requestNext()
    }

    private fun getErrorMessage(error: Throwable): String {
        val context = activity ?: view?.context ?: applicationContext
        if (error is NoResultsException) {
            return context?.getString(R.string.no_results_found) ?: ""
        }

        val message = error.message
        return when {
            message == null -> ""
            message.startsWith("HTTP error") -> {
                val hint = context?.getString(R.string.check_site_in_web)
                if (hint != null) "$message: $hint" else message
            }
            else -> message
        }
    }

    private fun onLoadMoreRequested() {
        if (!presenter.sourceIsInitialized) return
        if (loadMoreFailed || uiState.isLoading || uiState.isLoadingMore || displayItems.isEmpty()) return
        if (presenter.hasNextPage()) {
            uiState = uiState.copy(isLoadingMore = true)
            syncUiState()
            presenter.requestNext()
        }
    }

    fun onMangaInitialized(manga: Manga) {
        syncUiState()
    }

    private fun swapDisplayMode() {
        if (!presenter.sourceIsInitialized) return

        val isListMode = !presenter.prefs.browseAsList().get()
        presenter.prefs.browseAsList().set(isListMode)
        listOf(activityBinding?.toolbar?.menu, activityBinding?.searchToolbar?.menu).forEach {
            updateDisplayMenuItem(it, isListMode)
        }
        scrollRestoreIndex = lastReportedScrollIndex
        scrollRestoreToken++
        syncUiState()
        val context = view?.context ?: coverContext ?: return
        if (!context.connectivityManager.isActiveNetworkMetered) {
            val mangas = displayItems.map { it.manga }
            presenter.initializeMangas(mangas)
        }
    }

    private fun resetPager() {
        if (!presenter.sourceIsInitialized) return
        showProgressBar()
        clearDisplayItems()

        val searchItem = activityBinding?.searchToolbar?.searchItem
        searchItem?.collapseActionView()

        presenter.appliedFilters = FilterList()
        val newFilters = safeGetFilterList()
        presenter.sourceFilters = newFilters
        presenter.filtersChanged = false

        presenter.restartPager("")
        syncUiState()
    }

    private fun clearDisplayItems() {
        displayItems.clear()
        scrollResetToken++
        uiState = uiState.copy(isLoadingMore = false)
        syncUiState()
    }

    private fun showProgressBar() {
        loadMoreFailed = false
        uiState = uiState.copy(isLoading = true, isLoadingMore = false, errorMessage = null)
        snack?.dismiss()
        snack = null
        syncUiState()
    }

    private fun syncUiState() {
        if (!presenter.sourceIsInitialized) {
            uiState =
                uiState.copy(
                    scrollResetToken = scrollResetToken,
                    scrollRestoreToken = scrollRestoreToken,
                    scrollRestoreIndex = scrollRestoreIndex,
                )
            return
        }
        val allDefault = presenter.filtersMatchDefault() && presenter.query.isBlank()
        val showFloatingBar = !(presenter.sourceFilters.isEmpty() && !presenter.source.supportsLatest)
        uiState =
            uiState.copy(
                items =
                    displayItems.map { item ->
                        BrowseMangaUi(
                            id = item.manga.id ?: -1L,
                            title = item.manga.title,
                            url = item.manga.url,
                            coverModel = coverRequest(item.manga),
                            isFavorite = item.manga.favorite,
                            isDuplicateInLibrary = item.isDuplicateInLibrary,
                        )
                    },
                isListMode = presenter.prefs.browseAsList().get(),
                libraryLayoutType = presenter.prefs.libraryLayout().get(),
                gridSize = presenter.prefs.gridSize().get(),
                portraitColumns = presenter.prefs.portraitColumns().get(),
                landscapeColumns = presenter.prefs.landscapeColumns().get(),
                outlineOnCovers = presenter.prefs.outlineOnCovers().get(),
                showFloatingBar = showFloatingBar,
                showLatestButton = presenter.source.supportsLatest,
                showFilterButton = presenter.sourceFilters.isNotEmpty(),
                popularChecked = !presenter.useLatest && allDefault,
                latestChecked = presenter.useLatest && allDefault,
                filterChecked = !allDefault,
                scrollResetToken = scrollResetToken,
                scrollRestoreToken = scrollRestoreToken,
                scrollRestoreIndex = scrollRestoreIndex,
            )
    }

    private fun coverRequest(manga: Manga): Any? {
        val context = coverContext ?: return manga
        val id = manga.id ?: return manga
        val thumbnailUrl = manga.thumbnail_url
        val cached = coverRequestCache[id]
        if (cached != null && cached.first == thumbnailUrl) return cached.second
        val request =
            ImageRequest
                .Builder(context)
                .data(manga)
                .useCustomCover(false)
                .build()
        coverRequestCache[id] = thumbnailUrl to request
        return request
    }

    private fun findMangaItem(
        index: Int,
        item: BrowseMangaUi,
    ): BrowseSourceItem? {
        displayItems
            .getOrNull(index)
            ?.takeIf {
                (item.url.isNotEmpty() && it.manga.url == item.url) || it.manga.title == item.title
            }?.let { return it }
        if (item.id != -1L) {
            displayItems.firstOrNull { it.manga.id == item.id }?.let { return it }
        }
        if (item.url.isNotEmpty()) {
            displayItems.firstOrNull { it.manga.url == item.url }?.let { return it }
        }
        return displayItems.firstOrNull { it.manga.title == item.title }
    }

    private fun handleMangaClick(item: BrowseSourceItem) {
        router.pushController(MangaDetailsController(item.manga, true).withFadeTransaction())
        lastPosition = displayItems.indexOf(item)
    }

    private fun handleMangaLongClick(
        item: BrowseSourceItem,
        x: Float,
        y: Float,
    ) {
        val manga = item.manga
        val position = displayItems.indexOf(item)
        if (manga.favorite) {
            showRemoveFromLibraryPopup(manga, position, x, y)
        } else {
            addOrRemoveFromFavorites(manga, position)
        }
    }

    private fun showRemoveFromLibraryPopup(
        manga: Manga,
        position: Int,
        x: Float,
        y: Float,
    ) {
        if (!isBindingInitialized) return
        val container = binding.container
        val location = IntArray(2)
        container.getLocationInWindow(location)
        val anchor =
            View(container.context).apply {
                layoutParams =
                    FrameLayout.LayoutParams(1, 1).also {
                        it.leftMargin = (x - location[0]).toInt().coerceAtLeast(0)
                        it.topMargin = (y - location[1]).toInt().coerceAtLeast(0)
                    }
            }
        container.addView(anchor)
        val popup = PopupMenu(anchor.context, anchor, Gravity.NO_GRAVITY)
        popup.menu.add(0, R.id.action_remove_from_library, 0, R.string.remove_from_library)
        popup.setOnMenuItemClickListener {
            addOrRemoveFromFavorites(manga, position)
            true
        }
        popup.setOnDismissListener { container.removeView(anchor) }
        popup.show()
    }

    private fun addOrRemoveFromFavorites(
        manga: Manga,
        position: Int,
    ) {
        val view = view ?: (if (isBindingInitialized) binding.root else null)
        val anchorView = view ?: return
        val activity = activity ?: return
        snack?.dismiss()
        snack =
            manga.addOrRemoveToFavorites(
                presenter.db,
                preferences,
                anchorView,
                activity,
                presenter.sourceManager,
                this,
                onMangaAdded = {
                    syncUiState()
                    snack = anchorView.snack(R.string.added_to_library)
                },
                onMangaMoved = { syncUiState() },
                onMangaDeleted = { presenter.confirmDeletion(manga) },
            )
        if (snack?.duration == Snackbar.LENGTH_INDEFINITE) {
            (activity as? MainActivity)?.setUndoSnackBar(snack)
        }
    }

    companion object {
        const val SOURCE_ID_KEY = "sourceId"

        const val SEARCH_QUERY_KEY = "searchQuery"

        const val USE_LATEST_KEY = "useLatest"

        const val SMART_SEARCH_CONFIG_KEY = "smartSearchConfig"
    }
}
