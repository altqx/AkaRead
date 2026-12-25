package app.akaread.ui.source.globalsearch

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.recyclerview.widget.RecyclerView
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.data.database.models.Manga
import app.akaread.data.image.coil.useCustomCover
import app.akaread.data.preference.PreferencesHelper
import app.akaread.presentation.browse.GlobalSearchMangaUi
import app.akaread.presentation.browse.GlobalSearchSourceUi
import app.akaread.presentation.browse.GlobalSearchState
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.source.LocalSource
import app.akaread.source.isIncognitoModeForSource
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.main.SearchControllerInterface
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.migration.SearchController
import app.akaread.ui.source.browse.BrowseSourceController
import app.akaread.ui.source.globalsearch.compose.ComposeViewBinding
import app.akaread.ui.source.globalsearch.compose.GlobalSearchComposeScreen
import app.akaread.ui.source.globalsearch.compose.createComposeViewBinding
import app.akaread.ui.source.globalsearch.compose.setOwnersFrom
import app.akaread.ui.source.searchhistory.FilterApplyResult
import app.akaread.ui.source.searchhistory.SearchHistoryDelegate
import app.akaread.ui.source.searchhistory.addToSearchHistory
import app.akaread.util.addOrRemoveToFavorites
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.LocaleHelper
import app.akaread.util.system.extensionIntentForText
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.withUIContext
import app.akaread.util.view.activityBinding
import app.akaread.util.view.fullAppBarHeight
import app.akaread.di.fromAppGraph
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.requestApplyInsetsWhenAttached
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.snack
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.text.DecimalFormat

open class GlobalSearchController(
    protected val initialQuery: String? = null,
    val extensionFilter: String? = null,
    bundle: Bundle? = null,
) : BaseCoroutineController<ComposeViewBinding, GlobalSearchPresenter>(bundle),
    SearchControllerInterface,
    GlobalSearchAdapter.OnTitleClickListener,
    GlobalSearchCardAdapter.OnMangaClickListener {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }

    protected var adapter: GlobalSearchAdapter? = null

    private var customTitle: String? = null

    private var snack: Snackbar? = null
    private var lastPosition: Int = -1

    private var showOnlyResults = false
    private var lastSearchResult: List<GlobalSearchItem> = emptyList()

    private var suppressCollapseBack = false

    protected open val supportsSearchHistory: Boolean = true

    private var uiState by mutableStateOf(GlobalSearchState(isLoading = true))
    private var hasReceivedResults = false
    private var hasRebuiltFirstResult = false
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var coverContext: Context? = null
    private val coverRequestCache = mutableMapOf<Long, Pair<String?, ImageRequest>>()
    private val chapterInfoCache = mutableMapOf<Long, Pair<String?, Int>>()
    private val sourceUiCache = HashMap<Long, Pair<GlobalSearchItem, GlobalSearchSourceUi>>()
    private val chapterNumberFormat = DecimalFormat("#.#")
    private var pendingUiRebuildJob: Job? = null

    private val searchHistory =
        SearchHistoryDelegate(
            controller = this,
            container = { binding.container },
            recycler = { null },
            isEnabled = { supportsSearchHistory },
            requireSearchExpanded = false,
            onApplyFilters = { entry ->
                presenter.stageFilters(entry.filters, entry.sourceId)
                if (entry.query.isBlank()) {
                    activityBinding?.searchToolbar?.searchView?.setQuery("", false)
                    presenter.search("", force = true)
                    collapseSearchBar()
                    setTitle()
                }
                FilterApplyResult.ALL
            },
            showFilterSnapshots = { true },
            collapseSearchOnSnapshot = false,
        )

    override val mainRecycler: RecyclerView?
        get() = null

    init {
        setHasOptionsMenu(true)
    }

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun getSearchTitle(): String? =
        customTitle ?: presenter.query.ifBlank { view?.context?.getString(R.string.label_global_search) }

    override val presenter = GlobalSearchPresenter(initialQuery, extensionFilter)

    override fun onTitleClick(position: Int) {
        val item =
            (adapter?.getItem(position) as? GlobalSearchItem)
                ?: lastSearchResult.getOrNull(position)
                ?: return
        handleSourceClick(item.source, position)
    }

    private fun handleSourceClick(
        source: CatalogueSource,
        position: Int,
    ) {
        if (!isIncognitoModeForSource(source.id, preferences)) {
            preferences.lastUsedCatalogueSource().set(source.id)
        }
        val controller = BrowseSourceController(source, presenter.query)
        if (presenter.savedFilters.isNotEmpty()) {
            controller.presenter.stageInitialFilters(presenter.savedFilters, presenter.filtersSourceId)
        }
        router.pushController(controller.withFadeTransaction())
        lastPosition = position
    }

    override fun onMangaClick(manga: Manga) {
        lastPosition = lastSearchResult.indexOfFirst { it.source.id == manga.source }
        router.pushController(
            MangaDetailsController(manga, true, shouldLockIfNeeded = activity is SearchActivity)
                .withFadeTransaction(),
        )
    }

    override fun onMangaLongClick(
        position: Int,
        adapter: GlobalSearchCardAdapter,
    ) {
        val manga = adapter.getItem(position)?.manga ?: return

        val view = view ?: return
        val activity = activity ?: return
        snack?.dismiss()
        snack =
            manga.addOrRemoveToFavorites(
                presenter.db,
                preferences,
                view,
                activity,
                presenter.sourceManager,
                this,
                onMangaAdded = { migrationInfo ->
                    migrationInfo?.let { (source, stillFaved) ->
                        val item =
                            lastSearchResult.firstOrNull { it.source.id == source } ?: return@let
                        val oldMangaItem =
                            item.results?.firstOrNull {
                                it.manga.title.equals(manga.title, ignoreCase = true)
                            } ?: return@let
                        oldMangaItem.manga.favorite = stillFaved
                    }
                    sourceUiCache.clear()
                    scheduleRebuildUiState(immediate = true)
                    snack = view.snack(R.string.added_to_library)
                },
                onMangaMoved = {
                    sourceUiCache.clear()
                    scheduleRebuildUiState(immediate = true)
                },
                onMangaDeleted = { presenter.confirmDeletion(manga) },
            )
        if (snack?.duration == Snackbar.LENGTH_INDEFINITE) {
            (activity as? MainActivity)?.setUndoSnackBar(snack)
        }
    }

    override fun showFloatingBar() =
        activity !is SearchActivity ||
            customTitle == null ||
            extensionFilter == null

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.catalogue_new_list, menu)

        activityBinding?.searchToolbar?.setQueryHint(view?.context?.getString(R.string.global_search), false)
        setUpSearchBar()

        setOnQueryTextChangeListener(
            activityBinding?.searchToolbar?.searchView,
            onlyOnSubmit = true,
            hideKbOnSubmit = true,
            onTextChange = { searchHistory.setVisible(it.isNullOrBlank()) },
        ) {
            applicationContext?.extensionIntentForText(it.orEmpty())?.let { intent ->
                startActivity(intent)
                return@setOnQueryTextChangeListener true
            }
            if (!searchHistory.consumeSuppressSave()) {
                preferences.addToSearchHistory(it ?: "")
            }
            searchHistory.setVisible(false)
            presenter.search(it ?: "")
            setTitle()
            true
        }
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        if (type.isEnter && isControllerVisible) {
            setUpSearchBar()
            if (presenter.query.isNotBlank()) {
                activityBinding?.searchToolbar?.searchView?.clearFocus()
            }
        }
        if (type == ControllerChangeType.POP_ENTER && lastPosition > -1) {
            sourceUiCache.clear()
            scheduleRebuildUiState(immediate = true)
            lastPosition = -1
        }
    }

    private fun shouldExpandSearch(): Boolean = presenter.query.isNotBlank() || !presenter.hasFilters

    private fun setUpSearchBar() {
        val searchToolbar = activityBinding?.searchToolbar ?: return
        if (shouldExpandSearch()) {
            searchToolbar.searchItem?.expandActionView()
        } else {
            collapseSearchBar()
        }
        searchToolbar.searchView?.setQuery(presenter.query, false)
        if (presenter.query.isBlank() && !presenter.hasFilters) {
            searchToolbar.searchView?.requestFocus()
        }
    }

    private fun collapseSearchBar() {
        val searchItem = activityBinding?.searchToolbar?.searchItem ?: return
        if (!searchItem.isActionViewExpanded) return
        suppressCollapseBack = true
        searchItem.collapseActionView()
    }

    override fun onActionViewExpand(item: MenuItem?) {
        val searchView = activityBinding?.searchToolbar?.searchView ?: return
        searchView.setQuery(presenter.query, false)
        searchHistory.setVisible(presenter.query.isBlank())
    }

    override fun onActionViewCollapse(item: MenuItem?) {
        if (suppressCollapseBack) {
            suppressCollapseBack = false
            searchHistory.setVisible(false)
            return
        }
        if (activity is SearchActivity) {
            (activity as? SearchActivity)?.onBackPressedDispatcher?.onBackPressed()
        } else if (customTitle == null) {
            router.popCurrentController()
        }
    }

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        coverContext = activity ?: binding.composeView.context
        binding.setOwnersFrom(activity ?: binding.composeView.context)
        setupWindowInsets()
        activityBinding?.appBar?.let {
            it.y = 0f
            it.lockYPos = false
        }

        setupFilterHeader()
        searchHistory.setUp()
        updateHistoryPadding()
        if (extensionFilter != null) {
            customTitle = view.context?.getString(R.string.loading)
            setTitle()
        }

        applicationContext?.extensionIntentForText(presenter.query)?.let {
            startActivity(it)
        }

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
                    GlobalSearchComposeScreen(
                        state = uiState,
                        contentPadding = contentPadding,
                        nestedScrollConnection = scrollConnection,
                        listState = listState,
                        onMangaClick = { ui -> findManga(ui)?.let { onMangaClick(it) } },
                        onMangaLongClick = { ui ->
                            findManga(ui)?.let { manga ->
                                val shim =
                                    GlobalSearchCardAdapter(this@GlobalSearchController).apply {
                                        updateDataSet(listOf(GlobalSearchMangaItem(manga, ui.isDuplicateInLibrary)))
                                    }
                                onMangaLongClick(0, shim)
                            }
                        },
                        onSourceClick = { ui -> handleComposeSourceClick(ui) },
                        onShowOnlyResultsChange = if (extensionFilter.isNullOrEmpty()) ::setHasResultsFilter else null,
                        onPinnedOnlyChange = if (presenter.sourceFilterEnabled) ::setPinnedOnlyFilter else null,
                    )
                }
            }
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
            bottom = bottomPaddingPx,
        )
    }

    private fun handleComposeSourceClick(ui: GlobalSearchSourceUi) {
        if (extensionFilter != null || this is SearchController) return
        val index = lastSearchResult.indexOfFirst { it.source.id == ui.sourceId }
        if (index < 0) return
        val source = lastSearchResult[index].source
        handleSourceClick(source, index)
    }

    private fun findManga(ui: GlobalSearchMangaUi): Manga? {
        val scopedSources =
            if (ui.sourceId != 0L) {
                lastSearchResult.asSequence().filter { it.source.id == ui.sourceId }
            } else {
                lastSearchResult.asSequence()
            }
        val byId =
            ui.id?.let { id ->
                scopedSources
                    .flatMap { it.results.orEmpty() }
                    .firstOrNull { it.manga.id == id }
                    ?.manga
            }
        if (byId != null) return byId
        return scopedSources
            .flatMap { it.results.orEmpty() }
            .firstOrNull { it.manga.title == ui.title }
            ?.manga
    }

    override fun onDestroyView(view: View) {
        pendingUiRebuildJob?.cancel()
        pendingUiRebuildJob = null
        adapter = null
        snack = null
        coverContext = null
        coverRequestCache.clear()
        chapterInfoCache.clear()
        sourceUiCache.clear()
        searchHistory.onDestroyView()
        super.onDestroyView(view)
    }

    override fun onSaveViewState(
        view: View,
        outState: Bundle,
    ) {
        super.onSaveViewState(view, outState)
        adapter?.onSaveInstanceState(outState)
    }

    override fun onRestoreViewState(
        view: View,
        savedViewState: Bundle,
    ) {
        super.onRestoreViewState(view, savedViewState)
        adapter?.onRestoreInstanceState(savedViewState)
    }

    private fun getHolder(source: CatalogueSource): GlobalSearchHolder? {
        val adapter = adapter ?: return null

        adapter.allBoundViewHolders.forEach { holder ->
            val item = adapter.getItem(holder.flexibleAdapterPosition) as? GlobalSearchItem
            if (item != null && source.id == item.source.id) {
                return holder as GlobalSearchHolder
            }
        }

        return null
    }

    fun setItems(searchResult: List<GlobalSearchItem>) {
        if (extensionFilter != null) {
            val firstItem = searchResult.firstOrNull()
            val results = firstItem?.results
            if (results != null && searchResult.size == 1 && results.size == 1) {
                val manga = results.first().manga
                router.replaceTopController(
                    MangaDetailsController(manga, true, shouldLockIfNeeded = true)
                        .withFadeTransaction(),
                )
                return
            } else if (firstItem?.isComplete == true) {
                (activity as? SearchActivity)?.setFloatingToolbar(true)
                customTitle = null
                setTitle()
                activity?.invalidateOptionsMenu()
                activityBinding?.appBar?.updateAppBarAfterY(null)
            }
        }
        hasReceivedResults = true
        lastSearchResult = searchResult
        val progress = computeGlobalSearchProgress(searchResult)
        if (progress.progress == 0) {
            hasRebuiltFirstResult = false
            sourceUiCache.clear()
        }
        val hasAnyResults = searchResult.any { !it.results.isNullOrEmpty() }
        val shouldFlushNow =
            progress.progress == 0 ||
                progress.remaining == 0 ||
                (!hasRebuiltFirstResult && hasAnyResults)
        if (hasAnyResults) {
            hasRebuiltFirstResult = true
        }
        scheduleRebuildUiState(immediate = shouldFlushNow)
    }

    fun onMangaInitialized(
        source: CatalogueSource,
        manga: Manga,
    ) {
        getHolder(source)?.setImage(manga)
        getHolder(source)?.setChaptersCount(manga)
        val id = manga.id
        if (id != null && preferences.fetchMangaChapters().get()) {
            viewScope.launchIO {
                val chapters = presenter.db.getChapters(manga).executeAsBlocking()
                withUIContext {
                    if (chapters.isNotEmpty()) {
                        val latestChapter = chapters.maxOfOrNull { it.chapter_number } ?: -1f
                        val context = activity ?: view?.context ?: coverContext
                        val subtitle =
                            context?.getString(
                                R.string.latest_,
                                if (latestChapter >= 0f) {
                                    chapterNumberFormat.format(latestChapter)
                                } else {
                                    context.getString(R.string.unknown)
                                },
                            )
                        chapterInfoCache[id] = subtitle to if (!manga.favorite) chapters.size else 0
                    } else {
                        chapterInfoCache.remove(id)
                    }
                    sourceUiCache.remove(source.id)
                    scheduleRebuildUiState(immediate = false)
                }
            }
        } else {
            sourceUiCache.remove(source.id)
            scheduleRebuildUiState(immediate = false)
        }
    }

    private fun scheduleRebuildUiState(immediate: Boolean) {
        if (immediate) {
            pendingUiRebuildJob?.cancel()
            pendingUiRebuildJob = null
            rebuildUiState()
            return
        }
        if (pendingUiRebuildJob?.isActive == true) return
        pendingUiRebuildJob =
            viewScope.launchUI {
                delay(UI_REBUILD_COALESCE_MS)
                pendingUiRebuildJob = null
                rebuildUiState()
            }
    }

    private fun rebuildUiState() {
        val context = activity ?: view?.context ?: coverContext
        val filtered = filterGlobalSearchItems(lastSearchResult, showOnlyResults)
        val progressState = computeGlobalSearchProgress(lastSearchResult)
        val isInitialLoading = !hasReceivedResults && presenter.query.isNotBlank() && lastSearchResult.isEmpty()
        val showEmpty =
            !isInitialLoading &&
                showOnlyResults &&
                progressState.remaining == 0 &&
                lastSearchResult.isNotEmpty() &&
                filtered.isEmpty()
        if (sourceUiCache.size > lastSearchResult.size * 2 && lastSearchResult.isNotEmpty()) {
            val activeIds = lastSearchResult.mapTo(HashSet(lastSearchResult.size)) { it.source.id }
            sourceUiCache.keys.retainAll(activeIds)
        }
        uiState =
            GlobalSearchState(
                query = presenter.query,
                sources = filtered.map { item -> toUiCached(item, context) },
                isLoading = isInitialLoading,
                loadingFooterVisible = showOnlyResults && progressState.remaining > 0,
                showOnlyResults = showOnlyResults,
                pinnedOnly = preferences.onlySearchPinned().get(),
                showSourceFilter = extensionFilter.isNullOrEmpty(),
                emptyText = if (showEmpty) context?.getString(R.string.no_results_found) else null,
                progress = progressState.progress,
                total = progressState.total,
            )
    }

    private fun toUiCached(
        item: GlobalSearchItem,
        context: Context?,
    ): GlobalSearchSourceUi {
        val cached = sourceUiCache[item.source.id]
        if (cached != null && cached.first === item) {
            return cached.second
        }
        val ui = item.toUi(context)
        sourceUiCache[item.source.id] = item to ui
        return ui
    }

    private fun GlobalSearchItem.toUi(context: Context?): GlobalSearchSourceUi {
        val filterNote =
            when {
                filtersOnlySkipped -> null
                filterResult == FilterApplyResult.SOME -> context?.getString(R.string.some_filters_not_applied)
                filterResult == FilterApplyResult.NONE -> context?.getString(R.string.no_filters_applied)
                else -> null
            }
        val langDisplayName =
            LocaleHelper.getDisplayName(source.lang).takeIf { source !is LocalSource }
        return GlobalSearchSourceUi(
            sourceId = source.id,
            sourceName = source.name,
            langDisplayName = langDisplayName,
            highlighted = highlighted,
            filterNote = filterNote,
            filtersOnlySkipped = filtersOnlySkipped,
            results = results?.map { it.toUi() },
            isError = error != null,
            errorMessage =
                error?.let {
                    it.message?.takeIf(String::isNotBlank) ?: context?.getString(R.string.unknown_error)
                },
        )
    }

    private fun GlobalSearchMangaItem.toUi(): GlobalSearchMangaUi {
        val chapterInfo = manga.id?.let { chapterInfoCache[it] }
        return GlobalSearchMangaUi(
            id = manga.id,
            sourceId = manga.source,
            title = manga.title,
            coverModel = coverRequest(manga),
            subtitle = chapterInfo?.first,
            isFavorite = manga.favorite,
            isDuplicateInLibrary = isDuplicateInLibrary,
            unreadCount = chapterInfo?.second ?: 0,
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
                .crossfade(false)
                .useCustomCover(false)
                .build()
        coverRequestCache[id] = thumbnailUrl to request
        return request
    }

    private fun setHasResultsFilter(enabled: Boolean) {
        showOnlyResults = enabled
        preferences.onlySearchWithResults().set(enabled)
        scheduleRebuildUiState(immediate = true)
    }

    private fun setPinnedOnlyFilter(enabled: Boolean) {
        preferences.onlySearchPinned().set(enabled)
        presenter.refreshSourceFilter()
        scheduleRebuildUiState(immediate = true)
    }

    private fun setupFilterHeader() {
        if (extensionFilter.isNullOrEmpty()) {
            showOnlyResults = preferences.onlySearchWithResults().get()
        }
        scheduleRebuildUiState(immediate = true)
    }

    companion object {
        internal const val UI_REBUILD_COALESCE_MS = 90L
    }
}
