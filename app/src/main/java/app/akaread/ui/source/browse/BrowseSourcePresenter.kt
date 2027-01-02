package app.akaread.ui.source.browse

import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.CatalogueSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.ui.source.feeds.SavedSearchFeedManager
import app.akaread.ui.source.filter.CheckboxItem
import app.akaread.ui.source.filter.CheckboxSectionItem
import app.akaread.ui.source.filter.GroupItem
import app.akaread.ui.source.filter.HeaderItem
import app.akaread.ui.source.filter.SelectItem
import app.akaread.ui.source.filter.SelectSectionItem
import app.akaread.ui.source.filter.SeparatorItem
import app.akaread.ui.source.filter.SortGroup
import app.akaread.ui.source.filter.SortItem
import app.akaread.ui.source.filter.TextItem
import app.akaread.ui.source.filter.TextSectionItem
import app.akaread.ui.source.filter.TriStateItem
import app.akaread.ui.source.filter.TriStateSectionItem
import app.akaread.ui.source.searchhistory.FilterApplyResult
import app.akaread.ui.source.searchhistory.SavedFilter
import app.akaread.ui.source.searchhistory.applyTo
import app.akaread.util.manga.duplicateLibraryMangaIds
import app.akaread.util.system.launchIO
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.catch
import app.akaread.di.AppGraph
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Presenter of [BrowseSourceController].
 */
open class BrowseSourcePresenter(
    private val sourceId: Long,
    searchQuery: String? = null,
    var useLatest: Boolean = false,
    val sourceManager: SourceManager = AppGraph.get().sourceManager,
    val db: DatabaseHelper = AppGraph.get().databaseHelper,
    val prefs: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val coverCache: CoverCache = AppGraph.get().coverCache,
    private val savedSearchFeedManager: SavedSearchFeedManager = AppGraph.get().savedSearchFeedManager,
) : BaseCoroutinePresenter<BrowseSourceController>() {
    /**
     * Selected source.
     */
    lateinit var source: CatalogueSource

    val sourceIsInitialized
        get() = this::source.isInitialized

    var filtersChanged = false

    var items = mutableListOf<BrowseSourceItem>()
    val page: Int
        get() = if (::pager.isInitialized) pager.currentPage else 1

    var isAwaitingSourceLoad: Boolean = false
        private set

    /**
     * Modifiable list of filters.
     */
    var sourceFilters = FilterList()
        set(value) {
            field = value
            filtersChanged = true
            filterItems = value.toItems()
        }

    var filterItems: List<IFlexible<*>> = emptyList()

    /**
     * List of filters used by the [Pager]. If empty alongside [query], the popular query is used.
     */
    var appliedFilters = FilterList()

    private var initialFilters: List<SavedFilter> = emptyList()
    private var initialFiltersSourceId: Long? = null

    /**
     * Pager containing a list of manga results.
     */
    private lateinit var pager: Pager
    private var pagerJob: Job? = null
    private var sourceLoadJob: Job? = null
    private val initLock = Any()
    private var initMangasJob: CompletableJob = SupervisorJob(presenterScope.coroutineContext[Job])

    /**
     * Subscription for one request from the pager.
     */
    private var nextPageJob: Job? = null

    var query = searchQuery ?: ""

    private val oldFilters = mutableListOf<Any?>()

    fun stageInitialFilters(
        filters: List<SavedFilter>,
        sourceId: Long?,
    ) {
        initialFilters = filters
        initialFiltersSourceId = sourceId
    }

    override fun onCreate() {
        super.onCreate()
        if (::pager.isInitialized) return

        val resolved = sourceManager.get(sourceId) as? CatalogueSource
        if (resolved != null) {
            isAwaitingSourceLoad = false
            initializeWithSource(resolved)
            return
        }

        if (sourceManager.isLoaded) {
            isAwaitingSourceLoad = false
            return
        }

        if (sourceLoadJob?.isActive == true) return
        isAwaitingSourceLoad = true
        sourceLoadJob =
            presenterScope.launchIO {
                sourceManager.awaitLoaded()
                val loadedSource = sourceManager.get(sourceId) as? CatalogueSource
                withUIContext {
                    isAwaitingSourceLoad = false
                    if (loadedSource != null) {
                        if (!::pager.isInitialized) {
                            initializeWithSource(loadedSource)
                        }
                        view?.onSourceLoaded()
                    } else {
                        view?.onSourceNotFound()
                    }
                }
            }
    }

    private fun safeGetFilterList(): FilterList =
        try {
            source.getFilterList()
        } catch (t: Throwable) {
            if (t is VirtualMachineError && t !is StackOverflowError) throw t
            Timber.e(t, "Failed to get filter list for %s", source.name)
            FilterList()
        }

    private fun initializeWithSource(resolved: CatalogueSource) {
        source = resolved
        sourceFilters = safeGetFilterList()

        if (oldFilters.isEmpty()) {
            for (i in sourceFilters) {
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
        }
        filtersChanged = false
        val filterResult =
            initialFilters
                .takeIf { it.isNotEmpty() }
                ?.applyTo(sourceFilters, strict = initialFiltersSourceId == sourceId)
        if (filterResult != null && filterResult != FilterApplyResult.NONE) {
            filtersChanged = true
            restartPager(filters = sourceFilters)
        } else {
            restartPager()
        }
    }

    fun filtersMatchDefault(): Boolean {
        for (i in sourceFilters.indices) {
            val filter = oldFilters.getOrNull(i)
            if (filter is List<*>) {
                val group = sourceFilters.getOrNull(i) as? Filter.Group<*> ?: return false
                for (j in filter.indices) {
                    val state = (group.state.getOrNull(j) as? Filter<*>)?.state
                    if (filter[j] != state) {
                        return false
                    }
                }
            } else if (filter != sourceFilters.getOrNull(i)?.state) {
                return false
            }
        }
        return true
    }

    /**
     * Restarts the pager for the active source with the provided query and filters.
     *
     * @param query the query.
     * @param filters the current state of the filters (for search mode).
     */
    fun restartPager(
        query: String = this.query,
        filters: FilterList = this.appliedFilters,
    ) {
        if (!sourceIsInitialized) return
        this.query = query
        this.appliedFilters = filters

        val currentPager =
            createPager(
                query,
                filters.takeIf { it.isNotEmpty() || query.isBlank() }
                    ?: safeGetFilterList(),
            )
        pager = currentPager

        val sourceId = source.id

        val browseAsList = prefs.browseAsList()
        val sourceListType = prefs.libraryLayout()
        val outlineCovers = prefs.outlineOnCovers()

        nextPageJob?.cancel()
        pagerJob?.cancel()
        val pagerInitJob = resetInitializeMangasJob()
        items.clear()

        pagerJob =
            presenterScope.launchIO {
                val seenKeys = HashSet<Any>()
                currentPager
                    .results()
                    .onSubscription {
                        withUIContext {
                            if (pager === currentPager) {
                                requestNext()
                            }
                        }
                    }.onEach { (page, second) ->
                        try {
                            val rawMangas =
                                networkToLocalMangas(second, sourceId)
                                    .let { savedSearchFeedManager.filterResults(it) }
                                    .filter { !prefs.hideInLibraryItems().get() || !it.favorite }
                            if (rawMangas.isEmpty() && page == 1) {
                                withUIContext { view?.onAddPageError(NoResultsException()) }
                                return@onEach
                            }
                            val mangas =
                                deduplicateBrowseItems(
                                    seenKeys = seenKeys,
                                    incoming = rawMangas,
                                    keySelector = ::browseMangaDedupKey,
                                )
                            if (mangas.isNotEmpty()) {
                                initializeMangas(mangas, pagerInitJob)
                            }
                            val duplicateIds =
                                if (mangas.isNotEmpty() && prefs.showDuplicateInLibraryItems().get()) {
                                    db.duplicateLibraryMangaIds(mangas)
                                } else {
                                    emptySet()
                                }
                            val pageItems =
                                mangas.map {
                                    BrowseSourceItem(
                                        it,
                                        browseAsList,
                                        sourceListType,
                                        outlineCovers,
                                        isDuplicateInLibrary = it.id in duplicateIds,
                                    )
                                }
                            withUIContext {
                                this@BrowseSourcePresenter.items.addAll(pageItems)
                                view?.onAddPage(page, pageItems)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (error: Exception) {
                            Timber.e(error)
                        }
                    }.collect()
            }
    }

    /**
     * Requests the next page for the active pager.
     */
    fun requestNext() {
        if (!hasNextPage()) return

        nextPageJob?.cancel()
        nextPageJob =
            presenterScope.launchIO {
                try {
                    pager.requestNextPage()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (t is VirtualMachineError && t !is StackOverflowError) throw t
                    withUIContext { view?.onAddPageError(t) }
                }
            }
    }

    /**
     * Returns true if the last fetched page has a next page.
     */
    fun hasNextPage(): Boolean = ::pager.isInitialized && pager.hasNextPage

    private fun networkToLocalMangas(
        sMangas: List<SManga>,
        sourceId: Long,
    ): List<Manga> = db.networkToLocalMangas(sMangas, sourceId, updateBlankTitle = true).executeAsBlocking()

    /**
     * Returns a manga from the database for the given manga from network. It creates a new entry
     * if the manga is not yet in the database.
     *
     * @param sManga the manga from the source.
     * @return a manga from the database.
     */
    private fun networkToLocalManga(
        sManga: SManga,
        sourceId: Long,
    ): Manga = db.networkToLocalMangas(listOf(sManga), sourceId, updateBlankTitle = true).executeAsBlocking().first()

    private fun resetInitializeMangasJob(): CompletableJob =
        synchronized(initLock) {
            initMangasJob.cancel()
            SupervisorJob(presenterScope.coroutineContext[Job]).also { initMangasJob = it }
        }

    /**
     * Initialize a list of manga.
     *
     * @param mangas the list of manga to initialize.
     */
    fun initializeMangas(mangas: List<Manga>) {
        val parentJob = synchronized(initLock) { initMangasJob }
        initializeMangas(mangas, parentJob)
    }

    private fun initializeMangas(
        mangas: List<Manga>,
        parentJob: Job,
    ) {
        presenterScope.launch(Dispatchers.IO + parentJob) {
            mangas
                .asFlow()
                .filter { it.thumbnail_url == null && !it.initialized }
                .map { getMangaDetails(it) }
                .onEach {
                    withUIContext { view?.onMangaInitialized(it) }
                }.catch { e -> Timber.e(e) }
                .collect()
        }
    }

    /**
     * Returns the initialized manga.
     *
     * @param manga the manga to initialize.
     * @return the initialized manga
     */
    private suspend fun getMangaDetails(manga: Manga): Manga {
        try {
            val networkManga =
                source.getMangaUpdate(manga.copy(), emptyList(), fetchDetails = true, fetchChapters = false).getManga()
            manga.copyFrom(networkManga)
            manga.initialized = true
            db.insertManga(manga).executeAsBlocking()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (t is VirtualMachineError && t !is StackOverflowError) throw t
            Timber.e(t)
        }
        return manga
    }

    fun confirmDeletion(manga: Manga) {
        if (!sourceIsInitialized) return
        launchIO {
            coverCache.deleteFromCache(manga)
            val downloadManager: DownloadManager = AppGraph.get().downloadManager
            downloadManager.deleteManga(manga, source)
        }
    }

    /**
     * Set the filter states for the current source.
     *
     * @param filters a list of active filters.
     */
    fun setSourceFilter(filters: FilterList) {
        filtersChanged = true
        restartPager(filters = filters)
    }

    open fun createPager(
        query: String,
        filters: FilterList,
    ): Pager =
        if (useLatest && query.isBlank() && !filtersChanged) {
            LatestUpdatesPager(source)
        } else {
            useLatest = false
            BrowseSourcePager(source, query, filters)
        }

    private fun FilterList.toItems(): List<IFlexible<*>> =
        mapNotNull { filter ->
            when (filter) {
                is Filter.Header -> HeaderItem(filter)
                is Filter.Separator -> SeparatorItem(filter)
                is Filter.CheckBox -> CheckboxItem(filter)
                is Filter.TriState -> TriStateItem(filter)
                is Filter.Text -> TextItem(filter)
                is Filter.Select<*> -> SelectItem(filter)
                is Filter.Group<*> -> {
                    val group = GroupItem(filter)
                    val subItems =
                        filter.state.mapNotNull { type ->
                            when (type) {
                                is Filter.CheckBox -> CheckboxSectionItem(type)
                                is Filter.TriState -> TriStateSectionItem(type)
                                is Filter.Text -> TextSectionItem(type)
                                is Filter.Select<*> -> SelectSectionItem(type)
                                else -> null
                            }
                        }
                    subItems.forEach { it.header = group }
                    group.subItems = subItems
                    group
                }
                is Filter.Sort -> {
                    val group = SortGroup(filter)
                    val subItems =
                        filter.values.map {
                            SortItem(it, group)
                        }
                    group.subItems = subItems
                    group
                }
            }
        }

    /**
     * Get user categories.
     *
     * @return List of categories, not including the default category
     */
    fun getCategories(): List<Category> = db.getCategories().executeAsBlocking()
}

internal fun browseMangaDedupKey(manga: Manga): Any = manga.id ?: manga.url

internal fun <T> deduplicateBrowseItems(
    existing: List<T>,
    incoming: List<T>,
    keySelector: (T) -> Any,
): List<T> {
    if (incoming.isEmpty()) return emptyList()
    val seen = HashSet<Any>(existing.size + incoming.size)
    existing.forEach { seen.add(keySelector(it)) }
    return deduplicateBrowseItems(seen, incoming, keySelector)
}

internal fun <T> deduplicateBrowseItems(
    seenKeys: MutableSet<Any>,
    incoming: List<T>,
    keySelector: (T) -> Any,
): List<T> {
    if (incoming.isEmpty()) return emptyList()
    val unique = ArrayList<T>(incoming.size)
    for (item in incoming) {
        if (seenKeys.add(keySelector(item))) {
            unique.add(item)
        }
    }
    return unique
}
