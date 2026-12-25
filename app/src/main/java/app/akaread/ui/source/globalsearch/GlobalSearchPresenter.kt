package app.akaread.ui.source.globalsearch

import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.ExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.ui.source.feeds.SavedSearchFeedManager
import app.akaread.ui.source.searchhistory.FilterApplyResult
import app.akaread.ui.source.searchhistory.SavedFilter
import app.akaread.ui.source.searchhistory.applyTo
import app.akaread.util.chapter.syncChaptersWithSource
import app.akaread.util.manga.duplicateLibraryMangaIds
import app.akaread.util.system.launchUI
import app.akaread.util.system.withIOContext
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.io.IOException
import java.util.Date

/**
 * Presenter of [GlobalSearchController]
 * Function calls should be done from here. UI calls should be done from the controller.
 *
 * @param sourceManager manages the different sources.
 * @param db manages the database calls.
 * @param preferences manages the preference calls.
 */
open class GlobalSearchPresenter(
    private val initialQuery: String? = "",
    private val initialExtensionFilter: String? = null,
    private val sourcesToUse: List<CatalogueSource>? = null,
    val sourceManager: SourceManager = AppGraph.get().sourceManager,
    val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val coverCache: CoverCache = AppGraph.get().coverCache,
    private val savedSearchFeedManager: SavedSearchFeedManager = AppGraph.get().savedSearchFeedManager,
) : BaseCoroutinePresenter<GlobalSearchController>() {
    /** Enabled sources. */
    var sources: List<CatalogueSource> = emptyList()
        private set

    /** false for migration searches & extension intent searches */
    val sourceFilterEnabled: Boolean = sourcesToUse == null && initialExtensionFilter.isNullOrEmpty()

    private var awaitSourcesJob: Job? = null
    private var fetchSourcesJob: Job? = null

    private var loadTime = hashMapOf<Long, Long>()

    private val itemsLock = Any()
    private val cachedResultsBySourceId = hashMapOf<Long, GlobalSearchItem>()
    private var pendingPinnedSourceIds: Set<String> = emptySet()
    private var searchGeneration = 0

    var query = ""

    /** Filters carried by the picked search-history entry, applied to each source's own list. */
    var savedFilters: List<SavedFilter> = emptyList()
        private set

    /** Source [savedFilters] were captured on - matched strictly there, loosely everywhere else. */
    var filtersSourceId: Long? = null
        private set

    /**
     * Staged by [stageFilters], consumed by the next [search]. Picking a history entry applies its
     * filters via this, and manual searches clears it.
     */
    private var pendingFilters: Pair<List<SavedFilter>, Long?>? = null

    /** Whether this search has filters to go on, even if they haven't been searched with yet. */
    val hasFilters: Boolean
        get() = savedFilters.isNotEmpty() || pendingFilters?.first?.isNotEmpty() == true

    private val fetchImageFlow = MutableSharedFlow<Pair<List<Manga>, Source>>(extraBufferCapacity = 64)

    private var fetchImageJob: Job? = null

    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }

    private var extensionFilter: String? = null

    var items: List<GlobalSearchItem> = emptyList()

    private val semaphore = Semaphore(DEFAULT_SEARCH_CONCURRENCY)
    private val fetchImageSemaphore = Semaphore(DEFAULT_FETCH_IMAGE_CONCURRENCY)
    private val publishCoalescer =
        GlobalSearchPublishCoalescer(
            scope = presenterScope,
            windowMs = DEFAULT_PUBLISH_COALESCE_WINDOW_MS,
            onFlush = { flushPublishedItems() },
        )

    override fun onCreate() {
        super.onCreate()

        extensionFilter = initialExtensionFilter
        if (sourcesToUse == null && !sourceManager.isLoaded) {
            awaitSourcesJob?.cancel()
            awaitSourcesJob =
                presenterScope.launch {
                    sourceManager.awaitLoaded()
                    sources = getSourcesToQuery()
                    if (items.isEmpty()) {
                        val targetQuery = query.ifEmpty { initialQuery.orEmpty() }
                        if (targetQuery.isNotEmpty() || hasFilters) {
                            if (pendingFilters == null) {
                                stageFilters(savedFilters, filtersSourceId)
                            }
                            search(targetQuery, force = true)
                        } else {
                            withUIContext { view?.setItems(items) }
                        }
                    } else {
                        withUIContext { view?.setItems(items) }
                    }
                }
            return
        }
        sources = getSourcesToQuery()

        if (items.isEmpty()) {
            // Perform a search with previous or initial state
            search(initialQuery.orEmpty())
        }
        presenterScope.launchUI {
            view?.setItems(items)
        }
    }

    fun refreshSourceFilter() {
        if (!sourceFilterEnabled) return
        if (!sourceManager.isLoaded) {
            awaitSourcesJob?.cancel()
            awaitSourcesJob =
                presenterScope.launch {
                    sourceManager.awaitLoaded()
                    if (query.isEmpty() && !initialQuery.isNullOrEmpty() && items.isEmpty()) {
                        sources = getSourcesToQuery()
                        search(initialQuery, force = true)
                    } else {
                        refreshSourceFilter()
                    }
                }
            return
        }
        sources = getSourcesToQuery()
        // changing which sources get queried isn't a new search, so carry the filters over -
        // nothing else stages them, and [search] clears whatever isn't staged
        stageFilters(savedFilters, filtersSourceId)
        search(query, force = true, reuseExisting = true)
    }

    /**
     * Returns a list of enabled sources ordered by language and name.
     *
     * @return list containing enabled sources.
     */
    protected open fun getEnabledSources(): List<CatalogueSource> {
        val languages = preferences.enabledLanguages().get()
        val hiddenCatalogues = preferences.hiddenSources().get()
        val pinnedCatalogues = preferences.pinnedCatalogues().get()

        val list =
            sourceManager
                .getCatalogueSources()
                .filter { it.lang in languages }
                .filterNot { it.id.toString() in hiddenCatalogues }
                .sortedBy { "(${it.lang}) ${it.name}" }

        return if (sourceFilterEnabled && preferences.onlySearchPinned().get()) {
            list.filter { it.id.toString() in pinnedCatalogues }
        } else {
            list.sortedBy { it.id.toString() !in pinnedCatalogues }
        }
    }

    private fun getSourcesToQuery(): List<CatalogueSource> {
        if (sourcesToUse != null) return sourcesToUse
        val filter = extensionFilter
        val enabledSources = getEnabledSources()
        if (filter.isNullOrEmpty()) {
            return enabledSources
        }

        val languages = preferences.enabledLanguages().get()
        val filterSources =
            extensionManager.installedExtensionsFlow.value
                .filter { it.pkgName == filter }
                .flatMap { it.sources }
                .filter { it.lang in languages }
                .filterIsInstance<CatalogueSource>()

        if (filterSources.isEmpty()) {
            return enabledSources
        }

        return filterSources
    }

    /**
     * Creates a catalogue search item
     */
    protected open fun createCatalogueSearchItem(
        source: CatalogueSource,
        results: List<GlobalSearchMangaItem>?,
        filterResult: FilterApplyResult? = null,
        error: Throwable? = null,
    ): GlobalSearchItem = GlobalSearchItem(source, results, filterResult = filterResult, error = error)

    fun confirmDeletion(manga: Manga) {
        coverCache.deleteFromCache(manga)
        val downloadManager: DownloadManager = AppGraph.get().downloadManager
        sourceManager.get(manga.source)?.let { source ->
            downloadManager.deleteManga(manga, source)
        }
    }

    /**
     * Initiates a search for manga per catalogue.
     *
     * @param query query on which to search.
     * @param force if true, re-runs the search even if [query] hasn't changed - used when the
     * set of [sources] to query changes instead, e.g. toggling the pinned/all sources filter.
     */
    fun search(
        query: String,
        force: Boolean = false,
        reuseExisting: Boolean = false,
    ) {
        val (newFilters, newFiltersSourceId) = pendingFilters ?: (emptyList<SavedFilter>() to null)
        pendingFilters = null

        val sameQueryAndFilters =
            this.query == query &&
                savedFilters == newFilters &&
                filtersSourceId == newFiltersSourceId
        if (sameQueryAndFilters && !force) return

        val shouldReuse = reuseExisting && sameQueryAndFilters
        if (shouldReuse && query.isBlank() && newFilters.isEmpty() && items.isEmpty()) {
            return
        }

        if (sourcesToUse == null && !sourceManager.isLoaded) {
            this.query = query
            savedFilters = newFilters
            filtersSourceId = newFiltersSourceId
            awaitSourcesJob?.cancel()
            awaitSourcesJob =
                presenterScope.launch {
                    sourceManager.awaitLoaded()
                    sources = getSourcesToQuery()
                    stageFilters(savedFilters, filtersSourceId)
                    search(this@GlobalSearchPresenter.query, force = true)
                }
            return
        }

        this.query = query
        savedFilters = newFilters
        filtersSourceId = newFiltersSourceId

        val pinnedSourceIds = preferences.pinnedCatalogues().get()
        publishCoalescer.reset()
        val (initialItems, generation) =
            synchronized(itemsLock) {
                if (!shouldReuse) {
                    searchGeneration++
                    cachedResultsBySourceId.clear()
                    loadTime.clear()
                }
                pendingPinnedSourceIds = pinnedSourceIds
                val merged =
                    mergeGlobalSearchItems(
                        sources = sources,
                        cachedBySourceId = cachedResultsBySourceId,
                        pinnedSourceIds = pinnedSourceIds,
                        loadTimes = loadTime,
                        createPlaceholder = { createCatalogueSearchItem(it, null) },
                    )
                items = merged
                merged to searchGeneration
            }

        if (!shouldReuse || fetchImageJob == null) {
            initializeFetchImageSubscription()
        }
        presenterScope.launchUI { view?.setItems(initialItems) }

        val sourcesToFetch = initialItems.filterNot { it.isComplete }.map { it.source }
        fetchSourcesJob?.cancel()
        if (sourcesToFetch.isEmpty()) return

        fetchSourcesJob =
            presenterScope.launch {
                sourcesToFetch.forEach { source ->
                    launch mainLaunch@{
                        semaphore.withPermit {
                            val alreadyComplete =
                                synchronized(itemsLock) {
                                    generation != searchGeneration ||
                                        cachedResultsBySourceId[source.id]?.isComplete == true
                                }
                            if (alreadyComplete) return@mainLaunch

                            var filterResult: FilterApplyResult? = null
                            val mangas =
                                try {
                                    val filterList = source.getFilterList()
                                    filterResult =
                                        if (savedFilters.isEmpty()) {
                                            null
                                        } else {
                                            savedFilters.applyTo(filterList, strict = source.id == filtersSourceId)
                                        }
                                    if (query.isBlank() && filterResult == FilterApplyResult.NONE) {
                                        publishItem(
                                            createCatalogueSearchItem(source, emptyList(), filterResult)
                                                .also { it.filtersOnlySkipped = true },
                                            pinnedSourceIds,
                                            generation,
                                        )
                                        return@mainLaunch
                                    }
                                    val rawMangas =
                                        withSourceSearchTimeout(DEFAULT_SOURCE_SEARCH_TIMEOUT_MS) {
                                            source.getSearchManga(1, query, filterList)
                                        }.mangas
                                            .let { savedSearchFeedManager.filterResults(it) }
                                            .take(10)
                                    withIOContext { networkToLocalMangas(rawMangas, source.id) }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    if (t is VirtualMachineError && t !is StackOverflowError) throw t
                                    Timber.e(t, "Global search failed for source %s", source.name)
                                    publishItem(
                                        createCatalogueSearchItem(
                                            source = source,
                                            results = null,
                                            filterResult = filterResult,
                                            error = t,
                                        ),
                                        pinnedSourceIds,
                                        generation,
                                    )
                                    return@mainLaunch
                                }
                            fetchImage(mangas, source)
                            if (mangas.isNotEmpty()) {
                                synchronized(itemsLock) {
                                    if (generation == searchGeneration && !loadTime.containsKey(source.id)) {
                                        loadTime[source.id] = Date().time
                                    }
                                }
                            }
                            val duplicateIds =
                                if (preferences.showDuplicateInLibraryItems().get()) {
                                    withIOContext { db.duplicateLibraryMangaIds(mangas) }
                                } else {
                                    emptySet()
                                }
                            val mangaItems =
                                mangas.map { manga ->
                                    GlobalSearchMangaItem(manga, isDuplicateInLibrary = manga.id in duplicateIds)
                                }
                            publishItem(
                                createCatalogueSearchItem(source, mangaItems, filterResult),
                                pinnedSourceIds,
                                generation,
                            )
                        }
                    }
                }
            }
    }

    /** Stages filters for the next [search] to pick up. See [pendingFilters]. */
    fun stageFilters(
        filters: List<SavedFilter>,
        sourceId: Long?,
    ) {
        pendingFilters = filters to sourceId
    }

    private suspend fun publishItem(
        result: GlobalSearchItem,
        pinnedSourceIds: Set<String>,
        generation: Int,
    ) {
        currentCoroutineContext().ensureActive()
        val allComplete =
            synchronized(itemsLock) {
                if (generation != searchGeneration) return
                cachedResultsBySourceId[result.source.id] = result
                if (items.none { it.source.id == result.source.id }) return
                pendingPinnedSourceIds = pinnedSourceIds
                items.all { cachedResultsBySourceId[it.source.id]?.isComplete == true }
            }
        publishCoalescer.requestEmit(
            hasResults = !result.results.isNullOrEmpty(),
            allComplete = allComplete,
        )
    }

    private suspend fun flushPublishedItems() {
        val generation =
            synchronized(itemsLock) {
                val next =
                    items
                        .map { item -> cachedResultsBySourceId[item.source.id] ?: item }
                        .sortGlobalSearchItems(pendingPinnedSourceIds, loadTime)
                items = next
                searchGeneration
            }
        withUIContext {
            val latest =
                synchronized(itemsLock) {
                    if (generation != searchGeneration) null else items
                }
            if (latest != null) {
                view?.setItems(latest)
            }
        }
    }

    /**
     * Initialize a list of manga.
     *
     * @param manga the list of manga to initialize.
     */
    private fun fetchImage(
        manga: List<Manga>,
        source: Source,
    ) {
        if (!fetchImageFlow.tryEmit(Pair(manga, source))) {
            presenterScope.launch {
                fetchImageFlow.emit(Pair(manga, source))
            }
        }
    }

    /**
     * Subscribes to the initializer of manga details and updates the view if needed.
     */
    private fun initializeFetchImageSubscription() {
        fetchImageJob?.cancel()
        fetchImageJob =
            presenterScope.launch {
                fetchImageFlow.collect { (mangaList, source) ->
                    val fetchChapters = preferences.fetchMangaChapters().get()
                    mangaList
                        .filter { (it.thumbnail_url == null && !it.initialized) || fetchChapters }
                        .forEach { manga ->
                            launch(Dispatchers.IO) {
                                fetchImageSemaphore.withPermit {
                                    try {
                                        val initialized =
                                            withSourceSearchTimeout(DEFAULT_SOURCE_SEARCH_TIMEOUT_MS) {
                                                getMangaDetails(manga, source)
                                            }
                                        withUIContext {
                                            view?.onMangaInitialized(source as CatalogueSource, initialized)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        if (t is VirtualMachineError && t !is StackOverflowError) throw t
                                        Timber.e(t)
                                        withUIContext {
                                            view?.onMangaInitialized(source as CatalogueSource, manga)
                                        }
                                    }
                                }
                            }
                        }
                }
            }
    }

    /**
     * Initializes the given manga.
     *
     * @param manga the manga to initialize.
     * @return The initialized manga.
     */
    private suspend fun getMangaDetails(
        manga: Manga,
        source: Source,
    ): Manga {
        val includeChapters = preferences.fetchMangaChapters().get()
        val update = source.getMangaUpdate(manga.copy(), emptyList(), fetchDetails = true, fetchChapters = includeChapters)
        manga.copyFrom(update.getManga())
        manga.initialized = true
        db.insertManga(manga).executeAsBlocking()
        if (includeChapters) {
            val fetchedChapters = update.getChapters()
            if (fetchedChapters.isNotEmpty()) {
                syncChaptersWithSource(db, fetchedChapters, manga, source)
            }
        }
        return manga
    }

    protected open fun networkToLocalMangas(
        sMangas: List<SManga>,
        sourceId: Long,
    ): List<Manga> = db.networkToLocalMangas(sMangas, sourceId).executeAsBlocking()

    /**
     * Returns a manga from the database for the given manga from network. It creates a new entry
     * if the manga is not yet in the database.
     *
     * @param sManga the manga from the source.
     * @return a manga from the database.
     */
    protected open fun networkToLocalManga(
        sManga: SManga,
        sourceId: Long,
    ): Manga = db.networkToLocalMangas(listOf(sManga), sourceId).executeAsBlocking().first()

    companion object {
        const val DEFAULT_SEARCH_CONCURRENCY = 8
        const val DEFAULT_FETCH_IMAGE_CONCURRENCY = 4
        const val DEFAULT_SOURCE_SEARCH_TIMEOUT_MS = 12_000L
        const val DEFAULT_PUBLISH_COALESCE_WINDOW_MS = 90L
    }
}

internal suspend fun <T> withSourceSearchTimeout(
    timeoutMs: Long,
    block: suspend () -> T,
): T =
    try {
        withTimeout(timeoutMs) {
            block()
        }
    } catch (e: TimeoutCancellationException) {
        currentCoroutineContext().ensureActive()
        throw IOException("Search timed out after ${timeoutMs / 1000L}s", e)
    }

internal class GlobalSearchPublishCoalescer(
    private val scope: CoroutineScope,
    private val windowMs: Long = GlobalSearchPresenter.DEFAULT_PUBLISH_COALESCE_WINDOW_MS,
    private val onFlush: suspend () -> Unit,
) {
    private val lock = Any()
    private var pendingJob: Job? = null
    private var dirty = false
    private var generation = 0
    private var hasFlushedCompletion = false
    private var hasFlushedNonEmptyResult = false

    fun reset() {
        synchronized(lock) {
            generation++
            pendingJob?.cancel()
            pendingJob = null
            dirty = false
            hasFlushedCompletion = false
            hasFlushedNonEmptyResult = false
        }
    }

    suspend fun requestEmit(
        hasResults: Boolean,
        allComplete: Boolean,
    ) {
        val gen: Int
        val immediate: Boolean
        synchronized(lock) {
            gen = generation
            val firstCompletion = !hasFlushedCompletion
            val firstNonEmpty = hasResults && !hasFlushedNonEmptyResult
            if (firstCompletion) hasFlushedCompletion = true
            if (firstNonEmpty) hasFlushedNonEmptyResult = true
            immediate = firstCompletion || firstNonEmpty || allComplete
            if (immediate) {
                pendingJob?.cancel()
                pendingJob = null
                dirty = false
            } else {
                dirty = true
                if (pendingJob?.isActive != true) {
                    pendingJob =
                        scope.launch {
                            delay(windowMs)
                            val shouldFlush =
                                synchronized(lock) {
                                    pendingJob = null
                                    if (gen != generation || !dirty) {
                                        false
                                    } else {
                                        dirty = false
                                        true
                                    }
                                }
                            if (shouldFlush) {
                                onFlush()
                            }
                        }
                }
            }
        }
        if (immediate) {
            onFlush()
        }
    }
}
