package app.akaread.ui.library

import app.akaread.R
import timber.log.Timber
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Chapter.Companion.copy
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.model.Download
import app.akaread.data.download.model.DownloadQueue
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.preference.DelayedLibrarySuggestionsJob
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.preference.minusAssign
import app.akaread.data.preference.plusAssign
import app.akaread.data.track.TrackManager
import app.akaread.di.AppGraph
import app.akaread.presentation.browse.TriStateFilterState
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.base.BulkDownloadOption
import app.akaread.ui.base.SelectionRangeHelper
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.ui.library.LibraryGroup.BY_AUTHOR
import app.akaread.ui.library.LibraryGroup.BY_DEFAULT
import app.akaread.ui.library.LibraryGroup.BY_LANGUAGE
import app.akaread.ui.library.LibraryGroup.BY_SOURCE
import app.akaread.ui.library.LibraryGroup.BY_TAG
import app.akaread.ui.library.LibraryGroup.BY_TRACK_STATUS
import app.akaread.ui.library.LibraryGroup.UNGROUPED
import app.akaread.ui.library.filter.FilterBottomSheet
import app.akaread.ui.library.filter.FilterBottomSheet.Companion.STATE_EXCLUDE
import app.akaread.ui.library.filter.FilterBottomSheet.Companion.STATE_IGNORE
import app.akaread.ui.library.filter.FilterBottomSheet.Companion.STATE_INCLUDE
import app.akaread.ui.recents.RecentsPresenter
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.chapter.ChapterSort
import app.akaread.util.isLocal
import app.akaread.util.lang.capitalizeWords
import app.akaread.util.lang.chopByWords
import app.akaread.util.lang.removeArticles
import app.akaread.ui.library.smart.CategoryAutoMoveEngine
import app.akaread.ui.library.smart.CategoryDisplayEntry
import app.akaread.ui.library.smart.CategorySubFolderManager
import app.akaread.ui.library.smart.CategoryTreeBuilder
import app.akaread.ui.library.smart.CategoryTreeNode
import app.akaread.ui.library.smart.FlattenedCategoryTreeRow
import app.akaread.ui.library.smart.SeriesSubFolder
import app.akaread.ui.library.smart.SmartCategory
import app.akaread.ui.library.smart.SmartCategoryManager
import app.akaread.util.mapStatus
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Collections
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.random.Random

data class BulkEditState(
    val commonStatus: Int?,
    val commonSeriesType: Int?,
    val sharedTags: List<BulkSharedTag>,
    val sourceSharedTags: List<BulkSharedTag>,
)

data class BulkSharedTag(
    val name: String,
    val isCustom: Boolean,
    val removable: Boolean,
)

/**
 * Presenter of [LibraryController].
 */
class LibraryPresenter(
    val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val coverCache: CoverCache = AppGraph.get().coverCache,
    val sourceManager: SourceManager = AppGraph.get().sourceManager,
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    private val chapterFilter: ChapterFilter = AppGraph.get().chapterFilter,
    private val trackManager: TrackManager = AppGraph.get().trackManager,
    private val customMangaManager: CustomMangaManager = AppGraph.get().customMangaManager,
    private val categoryAutoMoveEngine: CategoryAutoMoveEngine = AppGraph.get().categoryAutoMoveEngine,
    private val smartCategoryManager: SmartCategoryManager = AppGraph.get().smartCategoryManager,
    private val categorySubFolderManager: CategorySubFolderManager = AppGraph.get().categorySubFolderManager,
) : BaseCoroutinePresenter<LibraryController>(),
    DownloadQueue.DownloadListener {
    private val context = preferences.context
    private val viewContext
        get() = view?.view?.context

    private val loggedServices
        get() = trackManager.services.filter { it.isLogged }

    var groupType = preferences.groupLibraryBy().get()

    val isLoggedIntoTracking
        get() = loggedServices.isNotEmpty()

    val isDownloadCacheInitializing: StateFlow<Boolean>
        get() = downloadManager.isInitializing

    /** Current categories of the library. */
    var categories: List<Category> = emptyList()
        private set

    private var removeArticles: Boolean = preferences.removeArticles().get()

    /** Job for the currently running [getLibrary] DB query, so a newer refresh can cancel a stale one. */
    private var libraryJob: Job? = null

    /** Job waiting on the download cache's first scan to redo the badge/filter pass. */
    private var downloadBadgeJob: Job? = null

    private var downloadBadgeRefreshJob: Job? = null

    /** Job for the currently running sort/filter pass, so a newer request can cancel a stale one. */
    private var sortFilterJob: Job? = null

    /** All categories of the library, in case they are hidden because of hide categories is on */
    var allCategories: List<Category> = emptyList()
        private set

    var libraryItems: List<LibraryItem> = emptyList()
    private var sectionedLibraryItems: Map<Int, List<LibraryItem>> = emptyMap()

    /** Sectioned items by category id, for the Compose library pager. */
    val sectionedItems: Map<Int, List<LibraryItem>>
        get() = sectionedLibraryItems
    var subFolderEntriesByCategory: Map<Int, List<CategoryDisplayEntry>> = emptyMap()
        private set
    private var smartCategoriesByVirtualId: Map<Int, SmartCategory> = emptyMap()
    var currentCategory = -1
        private set
    private class LibraryMetadataCache(
        val items: List<LibraryItem>,
        val earliestDateAdded: Long?,
        val availableSeriesTypes: List<String>,
    )

    private val libraryItemsLock = Any()
    private var metadataCacheJob: Job? = null

    @Volatile
    private var metadataCache: LibraryMetadataCache? = null

    private val pendingMarkReadChapters =
        Collections.synchronizedMap(
            IdentityHashMap<HashMap<Manga, List<Chapter>>, CompletableDeferred<Map<Manga, List<Chapter>>>>(),
        )

    @Volatile
    var allLibraryItems: List<LibraryItem> = emptyList()
        private set(value) {
            synchronized(libraryItemsLock) {
                field = value
                metadataCache = null
                metadataCacheJob?.cancel()
                metadataCacheJob =
                    presenterScope.launchIO {
                        val earliest =
                            value
                                .mapNotNull { it.manga.date_added.takeIf { added -> added > 0L } }
                                .minOrNull()
                        val seriesTypes =
                            value.map { it.manga.seriesType(context, sourceManager) }.distinct()
                        synchronized(libraryItemsLock) {
                            if (allLibraryItems === value) {
                                metadataCache = LibraryMetadataCache(value, earliest, seriesTypes)
                            }
                        }
                    }
            }
        }

    val earliestDateAdded: Long?
        get() {
            val items = allLibraryItems
            val cache = metadataCache
            if (cache != null && cache.items === items) {
                return cache.earliestDateAdded
            }
            return items
                .mapNotNull { it.manga.date_added.takeIf { added -> added > 0L } }
                .minOrNull()
        }

    val availableSeriesTypes: List<String>
        get() {
            val items = allLibraryItems
            val cache = metadataCache
            if (cache != null && cache.items === items) {
                return cache.availableSeriesTypes
            }
            return items
                .map { it.manga.seriesType(context, sourceManager) }
                .distinct()
        }

    private var hiddenLibraryItems: List<LibraryItem> = emptyList()
    private var hiddenItemsByCategory: Map<Int, List<LibraryItem>> = emptyMap()
    var forceShowAllCategories = false
    val showAllCategories
        get() = forceShowAllCategories || preferences.showAllCategories().get()

    private val libraryIsGrouped
        get() = groupType != UNGROUPED

    private val controllerIsSubClass
        get() = view?.isSubClass == true

    var hasActiveFilters: Boolean = hasActivePreferenceFilters()

    private fun hasActivePreferenceFilters(
        filterDownloaded: Int = preferences.filterDownloaded().get(),
        filterUnread: Int = preferences.filterUnread().get(),
        filterCompleted: Int = preferences.filterCompleted().get(),
        filterBookmarked: Int = preferences.filterBookmarked().get(),
        filterMangaType: Int = preferences.filterMangaType().get(),
        hasTrackerFilter: Boolean = preferences.hasActiveTrackerFilters(loggedServices.map { it.id }),
    ): Boolean =
        filterDownloaded != 0 ||
            filterUnread != 0 ||
            filterCompleted != 0 ||
            filterBookmarked != 0 ||
            filterMangaType != 0 ||
            hasTrackerFilter

    /** Save the current list to speed up loading later */
    override fun onDestroy() {
        downloadManager.removeListener(this)
        val isSubController = controllerIsSubClass
        super.onDestroy()
        synchronized(pendingMarkReadChapters) {
            pendingMarkReadChapters.values.forEach { it.complete(emptyMap()) }
            pendingMarkReadChapters.clear()
        }
        if (!isSubController) {
            lastLibraryItems = libraryItems
            lastCategories = categories
            lastAllLibraryItems = allLibraryItems
        }
    }

    override fun onCreate() {
        super.onCreate()
        downloadManager.addListener(this)
        if (!controllerIsSubClass) {
            lastLibraryItems?.let { libraryItems = it }
            lastCategories?.let { categories = it }
            lastAllLibraryItems?.let { allLibraryItems = it }
            lastCategories = null
            lastLibraryItems = null
            lastAllLibraryItems = null
        }
        getLibrary()
        if (!downloadManager.isCacheInitialized) {
            view?.setDownloadCacheScanning(true)
            downloadBadgeJob =
                presenterScope.launch {
                    try {
                        downloadManager.awaitDownloadCacheReady()
                        // The scan can finish before the initial load does - a warm disk snapshot
                        // makes awaitDownloadCacheReady() return almost immediately - and reading
                        // allLibraryItems early would recompute from a stale or empty list.
                        // Looped because a refresh landing while we wait swaps the job out.
                        while (libraryJob?.isActive == true) {
                            libraryJob?.join()
                        }
                        setDownloadCount(allLibraryItems)
                        setDownloadCount(hiddenLibraryItems)
                        var mangaMap = allLibraryItems
                        mangaMap = applyFilters(mangaMap)
                        mangaMap = applySort(mangaMap)
                        sectionLibrary(mangaMap)
                    } finally {
                        // NonCancellable so the subtitle can't stay stuck mid-scan if this job is
                        // superseded or the presenter goes away while it's still waiting.
                        withContext(NonCancellable + Dispatchers.Main) {
                            view?.setDownloadCacheScanning(false)
                        }
                    }
                }
        }
        if (preferences.showLibrarySearchSuggestions().isNotSet()) {
            DelayedLibrarySuggestionsJob.setupTask(context, true)
        } else if (preferences.showLibrarySearchSuggestions().get() &&
            Date().time >= preferences.lastLibrarySuggestion().get() + TimeUnit.HOURS.toMillis(2)
        ) {
            // Doing this instead of a job in case the app isn't used often
            presenterScope.launchIO {
                setSearchSuggestion(preferences, db, sourceManager)
                withUIContext { view?.setTitle() }
            }
        }
    }

    fun getItemCountInCategories(categoryId: Int): Int =
        resolveItemCountForCategory(categoryId, sectionedLibraryItems)

    fun getItemsForCategory(categoryId: Int): List<LibraryItem> =
        resolveItemsForCategory(categoryId, sectionedLibraryItems, hiddenItemsByCategory)

    internal fun snapshotForUi(): LibraryItemsSnapshot =
        LibraryItemsSnapshot(
            categories = categories,
            sectionedItems = sectionedLibraryItems,
            hiddenItemsByCategory = hiddenItemsByCategory,
            hasActiveFilters = hasActiveFilters,
            currentCategory = currentCategory,
            groupType = groupType,
        )

    /** Get favorited manga for library and sort and filter it */
    fun getLibrary() {
        libraryJob?.cancel()
        sortFilterJob?.cancel()
        downloadBadgeRefreshJob?.cancel()
        // Only supersede the pending badge refresh once the cache is actually ready - this load
        // then already computes correct counts. While it's still cold that job is the only thing
        // that will fix the badges, so it has to outlive the refresh.
        if (downloadManager.isCacheInitialized) {
            downloadBadgeJob?.cancel()
        }
        libraryJob =
            presenterScope.launch {
                val loaded =
                    withContext(Dispatchers.IO) {
                        var prefetchedCategories: List<Category>? = null
                        if (categories.isEmpty()) {
                            val dbCategories = db.getCategories().executeAsBlocking()
                            if ((dbCategories + Category.createDefault(context)).distinctBy { it.order }.size != dbCategories.size + 1) {
                                reorderCategories(dbCategories)
                                prefetchedCategories = dbCategories.sortedBy { it.order }
                            } else {
                                prefetchedCategories = dbCategories
                            }
                            categories = lastCategories ?: prefetchedCategories.toList()
                        }
                        getLibraryFromDB(prefetchedCategories)
                    }
                val library = loaded.items
                val hiddenItems = loaded.hiddenItems
                setDownloadCount(library)
                setUnreadBadge(library)
                setSourceLanguage(library)
                setDownloadCount(hiddenItems)
                setUnreadBadge(hiddenItems)
                setSourceLanguage(hiddenItems)
                allLibraryItems = library
                hiddenLibraryItems = hiddenItems
                hiddenItemsByCategory = loaded.hiddenByCategory
                var mangaMap = library
                mangaMap = applyFilters(mangaMap)
                mangaMap = applySort(mangaMap)
                val freshStart = libraryItems.isEmpty()
                sectionLibrary(mangaMap, freshStart)
            }
    }

    private fun reorderCategories(categories: List<Category>) {
        val sortedCategories = categories.sortedBy { it.order }
        sortedCategories.forEachIndexed { i, category -> category.order = i }
        db.insertCategories(sortedCategories).executeAsBlocking()
    }

    fun switchSection(order: Int) {
        preferences.lastUsedCategory().set(order)
        val category = categories.find { it.order == order }?.id ?: return
        currentCategory = category
        view?.onNextLibraryUpdate(sectionedLibraryItems[currentCategory] ?: blankItem())
    }

    fun blankItem(id: Int = currentCategory): List<LibraryItem> =
        listOf(
            LibraryItem(
                LibraryManga.createBlank(id),
                LibraryHeaderItem({ getCategory(id) }, id),
                viewContext,
            ),
        )

    fun restoreLibrary() {
        val showAll = updateSectionedItems(libraryItems)
        view?.onNextLibraryUpdate(visibleLibraryItems(showAll), true)
    }

    fun getMangaInCategories(catId: Int?): List<LibraryManga>? {
        catId ?: return null
        val visible =
            allLibraryItems.filter { it.header.category.id == catId && !it.manga.isBlank() }
        val hidden =
            hiddenItemsByCategory[catId]
                ?.filter { !it.manga.isBlank() }
                .orEmpty()
        return (visible + hidden).map { it.manga }
    }

    private suspend fun sectionLibrary(
        items: List<LibraryItem>,
        freshStart: Boolean = false,
    ) {
        val showAll = updateSectionedItems(items)
        withUIContext {
            view?.onNextLibraryUpdate(visibleLibraryItems(showAll), freshStart)
        }
    }

    private fun updateSectionedItems(items: List<LibraryItem>): Boolean {
        libraryItems = items
        val showAll =
            showAllCategories ||
                !libraryIsGrouped ||
                categories.size <= 1
        sectionedLibraryItems = items.groupBy { it.header.category.id ?: 0 }
        subFolderEntriesByCategory =
            resolveSubFolderEntriesByCategory(
                sectionedItems = sectionedLibraryItems,
                subFolderManager = categorySubFolderManager,
                mangaOf = { it.manga },
            )
        if (!showAll && currentCategory == -1) {
            currentCategory = categories
                .find {
                    it.order == preferences.lastUsedCategory().get()
                }?.id ?: 0
        }
        return showAll
    }

    private fun visibleLibraryItems(showAll: Boolean): List<LibraryItem> =
        if (!showAll) {
            sectionedLibraryItems[currentCategory]
                ?: sectionedLibraryItems[categories.first().id] ?: blankItem()
        } else {
            libraryItems
        }

    private fun applyFilters(items: List<LibraryItem>): List<LibraryItem> {
        val filterDownloaded = preferences.filterDownloaded().get()

        val filterUnread = preferences.filterUnread().get()

        val filterCompleted = preferences.filterCompleted().get()

        val filterTracked = preferences.filterTracked().get()

        val filterMangaType = preferences.filterMangaType().get()

        val filterBookmarked = preferences.filterBookmarked().get()

        val showEmptyCategoriesWhileFiltering = preferences.showEmptyCategoriesWhileFiltering().get()

        val filterTrackers = FilterBottomSheet.FILTER_TRACKER

        val activeLoggedServices = loggedServices
        val loggedTrackerIds = activeLoggedServices.map { it.id }.toSet()
        val perTrackerStates = preferences.filterTrackingStates(loggedTrackerIds)
        val hasTrackerFilter = LibraryTrackerFilter.hasActive(filterTracked, perTrackerStates)
        val customFilter = view as? FilteredLibraryController
        val needsTracks = hasTrackerFilter || (customFilter != null && customFilter.filterTracked != STATE_IGNORE)
        val tracksByMangaId: Map<Long, Set<Int>> =
            if (needsTracks) {
                db
                    .getTracks()
                    .executeAsBlocking()
                    .groupBy({ it.manga_id }, { it.sync_id })
                    .mapValues { it.value.toSet() }
            } else {
                emptyMap()
            }

        val filtersOff =
            view?.isSubClass != true &&
                !hasActivePreferenceFilters(
                    filterDownloaded = filterDownloaded,
                    filterUnread = filterUnread,
                    filterCompleted = filterCompleted,
                    filterBookmarked = filterBookmarked,
                    filterMangaType = filterMangaType,
                    hasTrackerFilter = hasTrackerFilter,
                )
        hasActiveFilters = !filtersOff
        val missingCategorySet = categories.mapNotNull { it.id }.toMutableSet()
        val filteredItems =
            items
                .filter f@{ item ->
                    val itemCategoryId = item.header.catId
                    if (!showEmptyCategoriesWhileFiltering && item.manga.isHidden()) {
                        val subItems =
                            sectionedLibraryItems[itemCategoryId]?.takeUnless { it.size <= 1 }
                                ?: hiddenItemsByCategory[itemCategoryId].orEmpty()
                        if (subItems.isEmpty()) {
                            return@f filtersOff
                        } else {
                            return@f subItems.any {
                                matchesFilters(
                                    it,
                                    filterDownloaded,
                                    filterUnread,
                                    filterCompleted,
                                    filterTracked,
                                    filterMangaType,
                                    filterBookmarked,
                                    filterTrackers,
                                    perTrackerStates,
                                    loggedTrackerIds,
                                    tracksByMangaId,
                                )
                            }
                        }
                    } else if (item.manga.isBlank() || item.manga.isHidden()) {
                        missingCategorySet.remove(itemCategoryId)
                        return@f if (showAllCategories) {
                            filtersOff || showEmptyCategoriesWhileFiltering
                        } else {
                            true
                        }
                    }
                    val matches =
                        matchesFilters(
                            item,
                            filterDownloaded,
                            filterUnread,
                            filterCompleted,
                            filterTracked,
                            filterMangaType,
                            filterBookmarked,
                            filterTrackers,
                            perTrackerStates,
                            loggedTrackerIds,
                            tracksByMangaId,
                        )
                    if (matches) {
                        missingCategorySet.remove(itemCategoryId)
                    }
                    matches
                }.toMutableList()
        if (showEmptyCategoriesWhileFiltering) {
            missingCategorySet.forEach {
                filteredItems.add(blankItem(it).first())
            }
        }
        return filteredItems
    }

    private fun matchesFilters(
        item: LibraryItem,
        filterDownloaded: Int,
        filterUnread: Int,
        filterCompleted: Int,
        filterTracked: Int,
        filterMangaType: Int,
        filterBookmarked: Int,
        filterTrackers: String,
        perTrackerStates: Map<Int, TriStateFilterState>,
        loggedTrackerIds: Set<Int>,
        tracksByMangaId: Map<Long, Set<Int>>,
    ): Boolean {
        (view as? FilteredLibraryController)?.let {
            return matchesCustomFilters(item, it, filterTrackers, loggedTrackerIds, tracksByMangaId)
        }

        if (filterUnread == STATE_INCLUDE && item.manga.unread == 0) return false
        if (filterUnread == STATE_EXCLUDE && item.manga.unread > 0) return false

        if (filterUnread == 3 && !(item.manga.unread > 0 && !item.manga.hasRead)) return false
        if (filterUnread == 4 && !(item.manga.unread > 0 && item.manga.hasRead)) return false

        if (filterBookmarked == STATE_INCLUDE && item.manga.bookmarkCount == 0) return false
        if (filterBookmarked == STATE_EXCLUDE && item.manga.bookmarkCount > 0) return false

        if (filterMangaType > 0) {
            if (if (filterMangaType == Manga.TYPE_MANHWA) {
                    item.manga.seriesType(sourceManager = sourceManager) !in arrayOf(filterMangaType, Manga.TYPE_WEBTOON)
                } else {
                    filterMangaType != item.manga.seriesType(sourceManager = sourceManager)
                }
            ) {
                return false
            }
        }

        if (filterCompleted == STATE_INCLUDE && item.manga.status != SManga.COMPLETED) return false
        if (filterCompleted == STATE_EXCLUDE && item.manga.status == SManga.COMPLETED) return false

        val mangaTrackIds =
            item.manga.id
                ?.let { tracksByMangaId[it] }
                .orEmpty()
        if (!LibraryTrackerFilter.matches(mangaTrackIds, filterTracked, perTrackerStates, loggedTrackerIds)) return false

        if (filterDownloaded != STATE_IGNORE) {
            val isDownloaded =
                when {
                    item.manga.isLocal() -> true
                    item.downloadCount != -1 -> item.downloadCount > 0
                    else -> downloadManager.getDownloadCount(item.manga) > 0
                }
            return if (filterDownloaded == STATE_INCLUDE) isDownloaded else !isDownloaded
        }
        return true
    }

    private fun matchesCustomFilters(
        item: LibraryItem,
        customFilters: FilteredLibraryController,
        filterTrackers: String,
        loggedTrackerIds: Set<Int>,
        tracksByMangaId: Map<Long, Set<Int>>,
    ): Boolean {
        val statuses = customFilters.filterStatus
        if (statuses.isNotEmpty()) {
            if (item.manga.status !in statuses) return false
        }
        val seriesTypes = customFilters.filterMangaType
        if (seriesTypes.isNotEmpty()) {
            if (item.manga.seriesType(sourceManager = sourceManager) !in seriesTypes) return false
        }
        val languages = customFilters.filterLanguages
        if (languages.isNotEmpty()) {
            if (getLanguage(item.manga) !in languages) return false
        }
        val sources = customFilters.filterSources
        if (sources.isNotEmpty()) {
            if (item.manga.source !in sources) return false
        }
        val trackingScore = customFilters.filterTrackingScore
        if (trackingScore >= 0) {
            // item.manga.score is already 0 for untracked/unscored manga, matching
            // filterTrackingScore's own 0-means-unscored convention - but a genuine low average
            // (e.g. 0.4) would also round to 0 and become indistinguishable from "unscored", so
            // real scores are floored at 1 the same way the old per-manga mean calculation did.
            val scoreOutOf10 =
                if (item.manga.score > 0f) {
                    item.manga.score
                        .roundToInt()
                        .coerceIn(1, 10)
                } else {
                    0
                }
            if (scoreOutOf10 != trackingScore) return false
        }
        val legacyTrackerId =
            if (filterTrackers.isNotEmpty()) {
                loggedServices.find { context.getString(it.nameRes()) == filterTrackers }?.id
            } else {
                null
            }
        val mangaTrackIds =
            item.manga.id
                ?.let { tracksByMangaId[it] }
                .orEmpty()
        if (!LibraryTrackerFilter.matchesLegacy(mangaTrackIds, customFilters.filterTracked, legacyTrackerId, loggedTrackerIds)) return false
        val startingYear = customFilters.filterStartYear
        if (startingYear > 0) {
            val mangaStartingYear = item.manga.getStartYear()
            if (mangaStartingYear != startingYear) return false
        }
        val mangaLength = customFilters.filterLength
        if (mangaLength != null) {
            if (item.manga.totalChapters !in mangaLength) return false
        }
        val categories = customFilters.filterCategories
        if (categories.isNotEmpty()) {
            if (item.manga.category !in categories) return false
        }
        val tags = customFilters.filterTags
        if (tags.isNotEmpty()) {
            val genres = item.manga.genres
            if (genres.isEmpty() || tags.any { tag -> genres.none { it.equals(tag, true) } }) return false
        }
        return true
    }

    private fun LibraryManga.getStartYear(): Int {
        if (db.getChapters(id).executeAsBlocking().any { it.read }) {
            val chapters = db.getHistoryByMangaId(id!!).executeAsBlocking().filter { it.last_read > 0 }
            val date = chapters.minOfOrNull { it.last_read } ?: return -1
            val cal = Calendar.getInstance().apply { timeInMillis = date }
            return cal.get(Calendar.YEAR)
        }
        return -1
    }

    private fun setDownloadCount(itemList: List<LibraryItem>) {
        if (!preferences.downloadBadge().get()) {
            for (item in itemList) {
                item.downloadCount = -1
            }
            return
        }

        for (item in itemList) {
            item.downloadCount = downloadManager.getDownloadCount(item.manga)
        }
    }

    private fun setUnreadBadge(itemList: List<LibraryItem>) {
        val unreadType = preferences.unreadBadgeType().get()
        for (item in itemList) {
            item.unreadType = unreadType
        }
    }

    private fun setSourceLanguage(itemList: List<LibraryItem>) {
        val showLanguageBadges = preferences.languageBadge().get()
        for (item in itemList) {
            item.sourceLanguage = if (showLanguageBadges) getLanguage(item.manga) else null
        }
    }

    private fun getLanguage(manga: Manga): String? =
        resolveMangaLanguage(manga.language) {
            if (manga.isLocal()) {
                LocalSource.getMangaLang(manga, context)
            } else {
                sourceManager.get(manga.source)?.lang
            }
        }

    private fun applySort(itemList: List<LibraryItem>): List<LibraryItem> {
        val lastReadManga by lazy {
            var counter = 0
            db.getLastReadManga().executeAsBlocking().associate { it.id!! to counter++ }
        }

        val lastFetchedManga by lazy {
            var counter = 0
            db.getLastFetchedManga().executeAsBlocking().associate { it.id!! to counter++ }
        }

        // Category.mangaSort/mangaOrder are mutable and shared with the UI thread (e.g.
        // sortCategory() mutates them directly while a background sort may still be reading
        // them), so every category's sort mode is snapshotted once up front rather than read
        // live from the comparator - reading live let the same sort see a category's mode
        // flip mid-sort, which TimSort reports as "Comparison method violates its general
        // contract!". Only categories with 2+ items ever reach the same-category comparator
        // branch below, so this only touches the same categories the old inline check did.
        data class CategorySortSnapshot(
            val sortingMode: LibrarySort?,
            val ascending: Boolean,
            val orderIndex: Map<Long, Int>,
            val isDynamic: Boolean,
        )

        val categorySnapshots =
            itemList
                .groupBy { it.header.category.id }
                .values
                .filter { it.size > 1 }
                .associate { group ->
                    val category = group.first().header.category
                    if (category.mangaOrder.isEmpty() && category.mangaSort == null) {
                        category.changeSortTo(preferences.librarySortingMode().get())
                        if (category.id == 0) {
                            preferences
                                .defaultMangaOrder()
                                .set(category.mangaSort.toString())
                        } else if (!category.isDynamic) {
                            db.insertCategory(category).executeAsBlocking()
                        }
                    }
                    (category.id ?: 0) to
                        CategorySortSnapshot(
                            sortingMode = if (category.mangaSort != null) category.sortingMode() ?: LibrarySort.Title else null,
                            ascending = category.isAscending(),
                            orderIndex = category.mangaOrder.withIndex().associate { (index, id) -> id to index },
                            isDynamic = category.isDynamic,
                        )
                }

        val sortTitleCache = mutableMapOf<Long, String>()
        val randomSeed = preferences.randomSortSeed().get()
        val categoryOrderById =
            categories.withIndex().associate { (index, category) -> (category.id ?: 0) to index }

        fun sortAlphabetical(
            i1: LibraryItem,
            i2: LibraryItem,
        ): Int {
            fun sortTitle(item: LibraryItem) =
                sortTitleCache.getOrPut(item.manga.id!!) {
                    if (removeArticles) item.manga.title.removeArticles() else item.manga.title
                }
            return sortTitle(i1).compareTo(sortTitle(i2), true)
        }

        val sortFn: (LibraryItem, LibraryItem) -> Int = { i1, i2 ->
            if (i1.header.category.id == i2.header.category.id) {
                val snapshot = categorySnapshots[i1.header.category.id ?: 0]
                val compare =
                    when {
                        snapshot == null -> 0
                        snapshot.sortingMode != null -> {
                            when (snapshot.sortingMode) {
                                LibrarySort.LatestChapter ->
                                    LibrarySortComparators.compareLatestChapter(
                                        i1.manga.latestUpload,
                                        i2.manga.latestUpload,
                                        snapshot.ascending,
                                    )
                                LibrarySort.LastUpdate ->
                                    LibrarySortComparators.compareLastUpdate(
                                        i1.manga.last_update,
                                        i2.manga.last_update,
                                        snapshot.ascending,
                                    )
                                LibrarySort.TrackerMean ->
                                    LibrarySortComparators.compareTrackerMean(
                                        i1.manga.score,
                                        i2.manga.score,
                                        snapshot.ascending,
                                    )
                                LibrarySort.Random ->
                                    LibrarySortComparators.compareRandom(
                                        randomSeed,
                                        i1.manga.id ?: 0L,
                                        i2.manga.id ?: 0L,
                                    )
                                else -> {
                                    var sort =
                                        when (snapshot.sortingMode) {
                                            LibrarySort.Title -> sortAlphabetical(i1, i2)
                                            LibrarySort.Unread ->
                                                when {
                                                    i1.manga.unread == i2.manga.unread -> 0
                                                    i1.manga.unread == 0 -> if (snapshot.ascending) 1 else -1
                                                    i2.manga.unread == 0 -> if (snapshot.ascending) -1 else 1
                                                    else -> i1.manga.unread.compareTo(i2.manga.unread)
                                                }
                                            LibrarySort.LastRead -> {
                                                val manga1LastRead =
                                                    lastReadManga[i1.manga.id!!] ?: lastReadManga.size
                                                val manga2LastRead =
                                                    lastReadManga[i2.manga.id!!] ?: lastReadManga.size
                                                manga1LastRead.compareTo(manga2LastRead)
                                            }
                                            LibrarySort.TotalChapters -> {
                                                i1.manga.totalChapters.compareTo(i2.manga.totalChapters)
                                            }
                                            LibrarySort.DateFetched -> {
                                                val manga1LastRead =
                                                    lastFetchedManga[i1.manga.id!!] ?: lastFetchedManga.size
                                                val manga2LastRead =
                                                    lastFetchedManga[i2.manga.id!!] ?: lastFetchedManga.size
                                                manga1LastRead.compareTo(manga2LastRead)
                                            }
                                            LibrarySort.DateAdded -> i2.manga.date_added.compareTo(i1.manga.date_added)
                                            LibrarySort.DragAndDrop -> {
                                                if (snapshot.isDynamic) {
                                                    val category1 =
                                                        allCategories.find { i1.manga.category == it.id }?.order
                                                            ?: 0
                                                    val category2 =
                                                        allCategories.find { i2.manga.category == it.id }?.order
                                                            ?: 0
                                                    category1.compareTo(category2)
                                                } else {
                                                    sortAlphabetical(i1, i2)
                                                }
                                            }
                                            LibrarySort.Author -> sortAlphabetical(i1, i2)
                                            LibrarySort.LatestChapter,
                                            LibrarySort.LastUpdate,
                                            LibrarySort.TrackerMean,
                                            LibrarySort.Random,
                                            -> 0
                                        }
                                    if (!snapshot.ascending) sort *= -1
                                    sort
                                }
                            }
                        }
                        snapshot.orderIndex.isNotEmpty() -> {
                            val index1 = snapshot.orderIndex[i1.manga.id!!] ?: -1
                            val index2 = snapshot.orderIndex[i2.manga.id!!] ?: -1
                            when {
                                index1 == index2 -> 0
                                index1 == -1 -> -1
                                index2 == -1 -> 1
                                else -> index1.compareTo(index2)
                            }
                        }
                        else -> 0
                    }
                if (compare == 0) {
                    sortAlphabetical(i1, i2)
                } else {
                    compare
                }
            } else {
                val category = categoryOrderById[i1.header.category.id ?: 0] ?: i1.header.category.order
                val category2 = categoryOrderById[i2.header.category.id ?: 0] ?: i2.header.category.order
                category.compareTo(category2)
            }
        }

        return itemList.sortedWith(Comparator(sortFn))
    }

    private fun getCategory(categoryId: Int): Category {
        val category = categories.find { categoryId == it.id } ?: createDefaultCategory()
        category.isAlone = categories.size <= 1
        return category
    }

    private data class LoadedLibrary(
        val items: List<LibraryItem>,
        val hiddenItems: List<LibraryItem>,
        val hiddenByCategory: Map<Int, List<LibraryItem>>,
    )

    private data class LoadedCustomLibrary(
        val items: List<LibraryItem>,
        val categories: List<Category>,
        val hiddenItems: List<LibraryItem>,
        val hiddenByCategory: Map<Int, List<LibraryItem>>,
    )

    private fun getLibraryFromDB(prefetchedCategories: List<Category>? = null): LoadedLibrary {
        removeArticles = preferences.removeArticles().get()
        val categories = (prefetchedCategories ?: db.getCategories().executeAsBlocking()).toMutableList()
        var libraryManga = db.getLibraryMangas().executeAsBlocking()
        val showAll = showAllCategories
        if (groupType > BY_DEFAULT) {
            libraryManga = libraryManga.distinctBy { it.id }
        }
        val hiddenItems = mutableListOf<LibraryItem>()
        var hiddenByCategory: Map<Int, List<LibraryItem>> = emptyMap()
        var realCategoriesSnapshot: List<Category> = categories

        val items =
            if (groupType <= BY_DEFAULT || !libraryIsGrouped) {
                val categoryAll =
                    Category.createAll(
                        context,
                        preferences.librarySortingMode().get(),
                        preferences.librarySortingAscending().get(),
                    )
                val catItemAll = LibraryHeaderItem({ categoryAll }, -1)
                val categorySet = mutableSetOf<Int>()
                val headerItems =
                    LinkedHashMap<Int, LibraryHeaderItem>().apply {
                        categories.forEach { category ->
                            val id = category.id ?: return@forEach
                            put(id, LibraryHeaderItem({ getCategory(id) }, id))
                        }
                        put(-1, catItemAll)
                        put(0, LibraryHeaderItem({ getCategory(0) }, 0))
                    }

                val rawItems =
                    libraryManga
                        .mapNotNullTo(mutableListOf()) {
                            val headerItem =
                                (
                                    if (!libraryIsGrouped) {
                                        catItemAll
                                    } else {
                                        headerItems[it.category]
                                    }
                                ) ?: return@mapNotNullTo null
                            categorySet.add(it.category)
                            LibraryItem(it, headerItem, viewContext)
                        }

                val categoriesHidden =
                    if (forceShowAllCategories || controllerIsSubClass) {
                        emptySet()
                    } else {
                        preferences
                            .collapsedCategories()
                            .get()
                            .mapNotNull { it.toIntOrNull() }
                            .toSet()
                    }

                if (categorySet.contains(0)) categories.add(0, createDefaultCategory())
                val orderedRealCategories = orderCategoriesByHierarchy(categories).toList()
                categories.clear()
                categories.addAll(orderedRealCategories)
                realCategoriesSnapshot = categories.toList()

                val virtualSmartMap = LinkedHashMap<Int, SmartCategory>()
                if (libraryIsGrouped && !controllerIsSubClass) {
                    val enabledSmartCategories = smartCategoryManager.getEnabled()
                    if (enabledSmartCategories.isNotEmpty()) {
                        val distinctItems = rawItems.distinctBy { it.manga.id }
                        var nextOrder = (categories.maxOfOrNull { it.order } ?: -1) + 1
                        enabledSmartCategories.forEach { smartCategory ->
                            val matched = smartCategoryManager.evaluate(smartCategory, distinctItems)
                            if (matched.isNotEmpty()) {
                                val virtualCategory = smartCategory.toVirtualCategory(nextOrder++)
                                val virtualId = virtualCategory.id ?: return@forEach
                                virtualSmartMap[virtualId] = smartCategory
                                categories.add(virtualCategory)
                                val smartHeader = LibraryHeaderItem({ getCategory(virtualId) }, virtualId)
                                headerItems[virtualId] = smartHeader
                                categorySet.add(virtualId)
                                matched.forEach { item ->
                                    rawItems.add(LibraryItem(item.manga, smartHeader, viewContext))
                                }
                            }
                        }
                    }
                }
                smartCategoriesByVirtualId = virtualSmartMap

                val collapseEnabled = libraryIsGrouped && showAll && categories.size > 1 && categoriesHidden.isNotEmpty()
                val activeCollapsedIds =
                    if (collapseEnabled) {
                        categories.mapNotNullTo(HashSet()) { category ->
                            category.id?.takeIf { it in categoriesHidden }
                        }
                    } else {
                        emptySet()
                    }
                val partition =
                    partitionCollapsedItems(
                        items = rawItems,
                        collapsedCategoryIds = activeCollapsedIds,
                        categoryIdOf = { it.header.catId },
                    )
                val items = partition.visibleItems
                hiddenByCategory = partition.hiddenByCategory

                if (libraryIsGrouped) {
                    categories.forEach { category ->
                        val catId = category.id ?: return@forEach
                        if (catId > 0 &&
                            !categorySet.contains(catId) &&
                            (catId !in categoriesHidden || !showAll)
                        ) {
                            val headerItem = headerItems[catId]
                            if (headerItem != null) {
                                items.add(
                                    LibraryItem(LibraryManga.createBlank(catId), headerItem, viewContext),
                                )
                            }
                        } else if (catId in activeCollapsedIds) {
                            val mangaToRemove = partition.hiddenByCategory[catId].orEmpty()
                            val mergedTitle = buildMergedHiddenTitle(mangaToRemove)
                            hiddenItems.addAll(mangaToRemove)
                            val headerItem = headerItems[catId]
                            if (headerItem != null) {
                                items.add(
                                    LibraryItem(
                                        LibraryManga.createHide(
                                            catId,
                                            mergedTitle,
                                            mangaToRemove.size,
                                        ),
                                        headerItem,
                                        viewContext,
                                    ),
                                )
                            }
                        }
                    }
                }

                categories.forEach {
                    it.isHidden = it.id in categoriesHidden && showAll && categories.size > 1
                }
                this.categories =
                    if (!libraryIsGrouped) {
                        listOf(categoryAll)
                    } else {
                        categories.toList()
                    }

                items
            } else {
                smartCategoriesByVirtualId = emptyMap()
                val custom = getCustomMangaItems(libraryManga)
                this.categories = custom.categories
                hiddenItems.addAll(custom.hiddenItems)
                hiddenByCategory = custom.hiddenByCategory
                custom.items
            }

        this.allCategories = realCategoriesSnapshot

        return LoadedLibrary(items, hiddenItems, hiddenByCategory)
    }

    private fun getCustomMangaItems(
        libraryManga: List<LibraryManga>,
    ): LoadedCustomLibrary {
        val tagItems: MutableMap<String, LibraryHeaderItem> = mutableMapOf()

        fun makeOrGetHeader(
            name: String,
            checkNameSwap: Boolean = false,
        ): LibraryHeaderItem {
            return if (tagItems.containsKey(name)) {
                tagItems[name]!!
            } else {
                if (checkNameSwap && name.contains(" ")) {
                    val swappedName = name.split(" ").reversed().joinToString(" ")
                    if (tagItems.containsKey(swappedName)) {
                        return tagItems[swappedName]!!
                    }
                }
                val headerItem = LibraryHeaderItem({ getCategory(it) }, tagItems.count())
                tagItems[name] = headerItem
                headerItem
            }
        }

        val unknown = context.getString(R.string.unknown)
        val activeLoggedServices = if (groupType == BY_TRACK_STATUS) loggedServices else emptyList()
        val tracksByMangaId =
            if (groupType == BY_TRACK_STATUS) {
                db.getTracks().executeAsBlocking().groupBy { it.manga_id }
            } else {
                emptyMap()
            }
        val items =
            libraryManga
                .map { manga ->
                    when (groupType) {
                        BY_TAG -> {
                            val tags =
                                if (manga.genre.isNullOrBlank()) {
                                    listOf(unknown)
                                } else {
                                    manga.genre?.split(",")?.mapNotNull {
                                        val tag = it.trim().capitalizeWords()
                                        tag.ifBlank { null }
                                    } ?: listOf(unknown)
                                }
                            tags.map {
                                LibraryItem(manga, makeOrGetHeader(it), viewContext)
                            }
                        }
                        BY_TRACK_STATUS -> {
                            val tracks = tracksByMangaId[manga.id].orEmpty()
                            val track =
                                tracks.find { track ->
                                    activeLoggedServices.any { it.id == track.sync_id }
                                }
                            val service = activeLoggedServices.find { it.id == track?.sync_id }
                            val status: String =
                                if (track != null && service != null) {
                                    if (activeLoggedServices.size > 1) {
                                        service.getGlobalStatus(track.status)
                                    } else {
                                        service.getStatus(track.status)
                                    }
                                } else {
                                    context.getString(R.string.not_tracked)
                                }
                            listOf(LibraryItem(manga, makeOrGetHeader(status), viewContext))
                        }
                        BY_SOURCE -> {
                            val source = sourceManager.getOrStub(manga.source)
                            listOf(
                                LibraryItem(
                                    manga,
                                    makeOrGetHeader("${source.name}$sourceSplitter${source.id}"),
                                    viewContext,
                                ),
                            )
                        }
                        BY_AUTHOR -> {
                            if (manga.artist.isNullOrBlank() && manga.author.isNullOrBlank()) {
                                listOf(LibraryItem(manga, makeOrGetHeader(unknown), viewContext))
                            } else {
                                listOfNotNull(
                                    manga.author.takeUnless { it.isNullOrBlank() },
                                    manga.artist.takeUnless { it.isNullOrBlank() },
                                ).map {
                                    it.split(",", "/", " x ", " - ", ignoreCase = true).mapNotNull { name ->
                                        val author = name.trim()
                                        author.ifBlank { null }
                                    }
                                }.flatten()
                                    .distinct()
                                    .map {
                                        LibraryItem(manga, makeOrGetHeader(it, true), viewContext)
                                    }
                            }
                        }
                        BY_LANGUAGE -> {
                            val lang = getLanguage(manga)
                            listOf(
                                LibraryItem(
                                    manga,
                                    makeOrGetHeader(
                                        lang?.plus(langSplitter)?.plus(
                                            run {
                                                val locale = Locale.forLanguageTag(lang)
                                                locale
                                                    .getDisplayName(locale)
                                                    .replaceFirstChar { it.uppercase(locale) }
                                            },
                                        ) ?: unknown,
                                    ),
                                    viewContext,
                                ),
                            )
                        }
                        else -> listOf(LibraryItem(manga, makeOrGetHeader(context.mapStatus(manga.status)), viewContext)) // BY_STATUS
                    }
                }.flatten()
                .toMutableList()

        val hiddenDynamics =
            if (controllerIsSubClass) {
                emptySet()
            } else {
                preferences.collapsedDynamicCategories().get()
            }
        var headers =
            tagItems
                .map { item ->
                    Category
                        .createCustom(
                            item.key,
                            preferences.librarySortingMode().get(),
                            preferences.librarySortingAscending().get(),
                        ).apply {
                            id = item.value.catId
                            if (name.contains(sourceSplitter)) {
                                val split = name.split(sourceSplitter)
                                name = split.first()
                                sourceId = split.last().toLongOrNull()
                            } else if (name.contains(langSplitter)) {
                                val split = name.split(langSplitter)
                                name = split.last()
                                langId = split.first()
                            }
                            isHidden = getDynamicCategoryName(this) in hiddenDynamics
                        }
                }.sortedWith(
                    compareBy(String.CASE_INSENSITIVE_ORDER) {
                        if (groupType == BY_TRACK_STATUS) {
                            mapTrackingOrder(it.name)
                        } else {
                            it.name
                        }
                    },
                )
        if (preferences.collapsedDynamicAtBottom().get()) {
            headers = headers.filterNot { it.isHidden } + headers.filter { it.isHidden }
        }
        val collapsedCatIds =
            headers.mapNotNullTo(HashSet()) { category ->
                category.id?.takeIf { category.isHidden }
            }
        val partition =
            partitionCollapsedItems(
                items = items,
                collapsedCategoryIds = collapsedCatIds,
                categoryIdOf = { it.header.catId },
            )
        val visibleItems = partition.visibleItems
        val hiddenItems = mutableListOf<LibraryItem>()
        if (collapsedCatIds.isNotEmpty()) {
            headers.forEach { category ->
                if (!category.isHidden) return@forEach
                val catId = category.id ?: return@forEach
                val headerItem =
                    tagItems[
                        when {
                            category.sourceId != null -> "${category.name}$sourceSplitter${category.sourceId}"
                            category.langId != null -> "${category.langId}$langSplitter${category.name}"
                            else -> category.name
                        },
                    ]
                val mangaToRemove = partition.hiddenByCategory[catId].orEmpty()
                val mergedTitle = buildMergedHiddenTitle(mangaToRemove)
                hiddenItems.addAll(mangaToRemove)
                if (headerItem != null) {
                    visibleItems.add(
                        LibraryItem(
                            LibraryManga.createHide(catId, mergedTitle, mangaToRemove.size),
                            headerItem,
                            viewContext,
                        ),
                    )
                }
            }
        }

        headers.forEachIndexed { index, category -> category.order = index }
        return LoadedCustomLibrary(visibleItems, headers, hiddenItems, partition.hiddenByCategory)
    }

    private fun mapTrackingOrder(status: String): String {
        with(context) {
            return when (status) {
                getString(R.string.reading), getString(R.string.currently_reading) -> "1"
                getString(R.string.rereading) -> "2"
                getString(R.string.plan_to_read), getString(R.string.want_to_read) -> "3"
                getString(R.string.on_hold), getString(R.string.paused) -> "4"
                getString(R.string.completed) -> "5"
                getString(R.string.dropped) -> "6"
                else -> "7"
            }
        }
    }

    /** Create a default category with the sort set */
    private fun createDefaultCategory(): Category {
        val default = Category.createDefault(view?.applicationContext ?: context)
        default.order = -1
        val defOrder = preferences.defaultMangaOrder().get()
        if (defOrder.firstOrNull()?.isLetter() == true) {
            default.mangaSort = defOrder.first()
        } else {
            default.mangaOrder = defOrder.split("/").mapNotNull { it.toLongOrNull() }
        }
        return default
    }

    /** Requests the library to be filtered. */
    fun requestFilterUpdate() {
        sortFilterJob?.cancel()
        sortFilterJob =
            presenterScope.launch {
                var mangaMap = allLibraryItems
                mangaMap = applyFilters(mangaMap)
                mangaMap = applySort(mangaMap)
                sectionLibrary(mangaMap)
            }
    }

    private fun requestBadgeUpdate(badgeUpdate: (List<LibraryItem>) -> Unit) {
        presenterScope.launch {
            val mangaMap = allLibraryItems
            badgeUpdate(mangaMap)
            allLibraryItems = mangaMap
            val current = libraryItems
            badgeUpdate(current)
            sectionLibrary(current)
        }
    }

    /** Requests the library to have download badges added/removed. */
    fun requestDownloadBadgesUpdate() {
        requestBadgeUpdate { setDownloadCount(it) }
    }

    /** Requests the library to have unread badges changed. */
    fun requestUnreadBadgesUpdate() {
        requestBadgeUpdate { setUnreadBadge(it) }
    }

    /** Requests the library to have language badges changed. */
    fun requestLanguageBadgesUpdate() {
        requestBadgeUpdate { setSourceLanguage(it) }
    }

    /** Requests the library to be sorted. */
    fun requestSortUpdate() {
        sortFilterJob?.cancel()
        sortFilterJob =
            presenterScope.launch {
                var mangaMap = libraryItems
                mangaMap = applySort(mangaMap)
                sectionLibrary(mangaMap)
            }
    }

    fun reshuffleRandomSort() {
        val current = preferences.randomSortSeed().get()
        preferences.randomSortSeed().set(LibrarySortComparators.nextRandomSeed(current))
        requestSortUpdate()
    }

    fun getMangaUrls(mangas: List<Manga>): List<String> =
        mangas.mapNotNull { manga ->
            val source = sourceManager.get(manga.source) as? HttpSource ?: return@mapNotNull null
            try {
                source.getMangaUrl(manga)
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                Timber.e(t, "Failed to get manga URL for %s", source.name)
                null
            }
        }

    /**
     * Remove the selected manga from the library.
     *
     * @param mangas the list of manga to delete.
     */
    fun removeMangaFromLibrary(mangas: List<Manga>) {
        presenterScope.launch {
            val mangaToDelete = mangas.distinctBy { it.id }
            mangaToDelete.forEach { it.favorite = false }

            db.insertMangas(mangaToDelete).executeOnIO()
            getLibrary()
        }
    }

    /** Remove manga from the library and delete the downloads */
    fun confirmDeletion(
        mangas: List<Manga>,
        coverCacheToo: Boolean = true,
    ) {
        launchIO {
            val mangaToDelete = mangas.distinctBy { it.id }
            mangaToDelete.forEach { manga ->
                if (coverCacheToo) {
                    coverCache.deleteFromCache(manga)
                }
                val source = sourceManager.get(manga.source) as? HttpSource
                if (source != null) {
                    downloadManager.deleteManga(manga, source)
                }
            }
            if (!coverCacheToo) {
                requestDownloadBadgesUpdate()
            }
        }
    }

    fun getBulkEditState(mangaIds: List<Long>): BulkEditState =
        getBulkEditStateForMangas(getBulkEditMangas(mangaIds, excludeLocal = true))

    internal fun getBulkEditStateForMangas(mangas: List<Manga>): BulkEditState {
        val editable = if (mangas.any { it.isLocal() }) mangas.filterNot { it.isLocal() } else mangas
        return computeBulkEditState(
            mangas = editable,
            resolveSeriesType = { it.seriesType(sourceManager = sourceManager) },
            customGenresForManga = { customMangaManager.getCustomInfo(it)?.genre },
        )
    }

    fun bulkEditManga(
        mangaIds: List<Long>,
        status: Int?,
        resetStatus: Boolean,
        seriesType: Int?,
        resetSeriesType: Boolean,
        resetTags: Boolean,
        tagsToAdd: List<String>,
        tagsToRemove: List<String>,
    ) {
        val mangas = getBulkEditMangas(mangaIds)
        if (mangas.isEmpty()) return

        val cleanAdds =
            tagsToAdd
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }
        val cleanRemovals =
            tagsToRemove
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(Locale.ROOT) }

        presenterScope.launchIO {
            val updates =
                mangas.mapNotNull { manga ->
                    val existing = customMangaManager.getCustomInfo(manga)
                    var genres = manga.genres
                    var genreChanged = false
                    var changed = false

                    if (resetTags) {
                        val sourceGenres = manga.getOriginalGenres().orEmpty()
                        if (!sameTags(genres, sourceGenres) || existing?.genre != null) {
                            genres = sourceGenres
                            genreChanged = true
                            changed = true
                        }
                    }

                    if (cleanRemovals.isNotEmpty()) {
                        val nextGenres =
                            genres.filterNot { current ->
                                cleanRemovals.any { remove ->
                                    remove.equals(current, ignoreCase = true)
                                }
                            }
                        if (!sameTags(genres, nextGenres)) {
                            genres = nextGenres
                            genreChanged = true
                            changed = true
                        }
                    }

                    cleanAdds.forEach { tag ->
                        if (genres.none { it.equals(tag, ignoreCase = true) }) {
                            genres = genres + tag
                            genreChanged = true
                            changed = true
                        }
                    }

                    if (resetSeriesType || seriesType != null) {
                        val oldType = manga.seriesType(sourceManager = sourceManager)
                        val targetType =
                            if (resetSeriesType) {
                                manga.seriesType(useOriginalTags = true, sourceManager = sourceManager)
                            } else {
                                seriesType!!
                            }
                        val nextGenres =
                            if (resetSeriesType) {
                                restoreDefaultSeriesType(manga, genres)
                            } else {
                                setSeriesType(manga, targetType, genres)
                            }
                        if (!sameTags(genres, nextGenres)) {
                            genres = nextGenres
                            genreChanged = true
                            changed = true
                        }
                        if (oldType != targetType) {
                            manga.viewer_flags = -1
                            db.updateViewerFlags(manga).executeAsBlocking()
                        }
                    }

                    val statusOverride =
                        when {
                            resetStatus -> null
                            status != null -> status.takeUnless { it == manga.originalStatus }
                            else -> existing?.status
                        }
                    if ((resetStatus || status != null) && statusOverride != existing?.status) {
                        changed = true
                    }

                    if (!changed) return@mapNotNull null

                    CustomMangaManager.MangaJson(
                        id = manga.id,
                        title = existing?.title,
                        author = existing?.author,
                        artist = existing?.artist,
                        description = existing?.description,
                        genre = if (genreChanged) customGenreOverride(manga, genres) else existing?.genre,
                        status = statusOverride,
                    )
                }

            if (updates.isNotEmpty()) {
                customMangaManager.saveMangaInfo(updates)
                withUIContext { updateManga() }
            }
        }
    }

    fun getBulkEditMangas(
        mangaIds: List<Long>,
        excludeLocal: Boolean = false,
    ): List<Manga> {
        val ids = mangaIds.toSet()
        return allLibraryItems
            .asSequence()
            .map { it.manga }
            .filter { it.id?.let(ids::contains) == true && (!excludeLocal || !it.isLocal()) }
            .distinctBy { it.id }
            .toList()
    }

    private fun customGenreOverride(
        manga: Manga,
        genres: List<String>,
    ): Array<String>? {
        val originalGenres = manga.getOriginalGenres().orEmpty()
        return genres
            .takeUnless { sameTags(it, originalGenres) }
            ?.toTypedArray()
    }

    private fun setSeriesType(
        manga: Manga,
        seriesType: Int,
        genres: List<String>,
    ): List<String> {
        if (manga.seriesType(sourceManager = sourceManager) == seriesType) return genres
        val tags = genres.toMutableList()
        tags.removeAll { manga.isSeriesTag(it) }
        when (seriesType) {
            Manga.TYPE_MANGA -> tags.add("Manga")
            Manga.TYPE_MANHUA -> tags.add("Manhua")
            Manga.TYPE_MANHWA -> tags.add("Manhwa")
            Manga.TYPE_COMIC -> tags.add("Comic")
            Manga.TYPE_WEBTOON -> tags.add("Webtoon")
        }
        return tags
    }

    private fun restoreDefaultSeriesType(
        manga: Manga,
        genres: List<String>,
    ): List<String> {
        val originalGenres = manga.getOriginalGenres().orEmpty()
        val currentNonSeriesTags = genres.filterNot { manga.isSeriesTag(it) }
        val originalNonSeriesTags = originalGenres.filterNot { manga.isSeriesTag(it) }

        // If series type is the only tag-level override, restore the exact source list so
        // the custom genre override can be removed completely.
        if (sameTags(currentNonSeriesTags, originalNonSeriesTags)) {
            return originalGenres
        }

        val tags = currentNonSeriesTags.toMutableList()
        originalGenres
            .filter { manga.isSeriesTag(it) }
            .forEach { originalTag ->
                if (tags.none { it.equals(originalTag, ignoreCase = true) }) {
                    tags += originalTag
                }
            }
        return tags
    }

    private fun sameTags(
        first: List<String>,
        second: List<String>,
    ): Boolean =
        first.size == second.size &&
            first.zip(second).all { (a, b) -> a.equals(b, ignoreCase = true) }

    /** Called when Library Service updates a manga, update the item as well */
    fun updateManga() {
        presenterScope.launch {
            getLibrary()
        }
    }

    /** Undo the removal of the manga once in library */
    fun reAddMangas(mangas: List<Manga>) {
        presenterScope.launch {
            val mangaToAdd = mangas.distinctBy { it.id }
            mangaToAdd.forEach { it.favorite = true }
            db.insertMangas(mangaToAdd).executeOnIO()
            (view as? FilteredLibraryController)?.updateStatsPage()
            getLibrary()
        }
    }

    /** Returns first unread chapter of a manga */
    fun getFirstUnread(manga: Manga): Chapter? {
        val chapters = db.getChapters(manga).executeAsBlocking()
        return ChapterSort(manga, chapterFilter, preferences).getNextUnreadChapter(chapters, false)
    }

    /** Update a category's sorting */
    fun sortCategory(
        catId: Int,
        order: Char,
    ) {
        val category = categories.find { catId == it.id } ?: return
        val previousSort = category.sortingMode()
        category.mangaSort = order
        val newSort = category.sortingMode()
        if (newSort == LibrarySort.Random && (previousSort == LibrarySort.Random || preferences.randomSortSeed().get() == 0)) {
            preferences.randomSortSeed().set(LibrarySortComparators.nextRandomSeed(preferences.randomSortSeed().get()))
        }
        val smartCategory = smartCategoriesByVirtualId[catId]
        if (smartCategory != null) {
            val sort = newSort ?: LibrarySort.Title
            val updated =
                smartCategory.copy(
                    sortMode = sort.mainValue,
                    ascending = category.isAscending(),
                )
            smartCategoryManager.upsert(updated)
            smartCategoriesByVirtualId = smartCategoriesByVirtualId + (catId to updated)
        } else if (catId == -1 || category.isDynamic) {
            val sort = newSort ?: LibrarySort.Title
            preferences.librarySortingMode().set(sort.mainValue)
            preferences.librarySortingAscending().set(category.isAscending())
            categories.forEach {
                it.mangaSort = category.mangaSort
            }
        } else if (catId >= 0) {
            if (category.id == 0) {
                preferences.defaultMangaOrder().set(category.mangaSort.toString())
            } else {
                AppGraph.get().databaseHelper.insertCategory(category).executeAsBlocking()
            }
        }
        requestSortUpdate()
    }

    /** Update a category's order */
    fun rearrangeCategory(
        catId: Int?,
        mangaIds: List<Long>,
    ) {
        presenterScope.launch {
            val category = categories.find { catId == it.id } ?: return@launch
            if (category.isDynamic) return@launch
            category.mangaSort = null
            category.mangaOrder = mangaIds
            if (category.id == 0) {
                preferences.defaultMangaOrder().set(mangaIds.joinToString("/"))
            } else {
                db.insertCategory(category).executeOnIO()
            }
            requestSortUpdate()
        }
    }

    fun toggleCategoryVisibility(categoryId: Int) {
        if (groupType == BY_DEFAULT) {
            val categoriesHidden =
                preferences
                    .collapsedCategories()
                    .get()
                    .mapNotNull {
                        it.toIntOrNull()
                    }.toMutableSet()
            if (categoryId in categoriesHidden) {
                categoriesHidden.remove(categoryId)
            } else {
                categoriesHidden.add(categoryId)
            }
            preferences
                .collapsedCategories()
                .set(categoriesHidden.map { it.toString() }.toMutableSet())
        } else {
            val categoriesHidden = preferences.collapsedDynamicCategories().get().toMutableSet()
            val category = getCategory(categoryId)
            val dynamicName = getDynamicCategoryName(category)
            if (dynamicName in categoriesHidden) {
                categoriesHidden.remove(dynamicName)
            } else {
                categoriesHidden.add(dynamicName)
            }
            preferences.collapsedDynamicCategories().set(categoriesHidden)
        }
        getLibrary()
    }

    private fun getDynamicCategoryName(category: Category): String =
        groupType.toString() + dynamicCategorySplitter + (
            category.sourceId?.toString() ?: category.langId ?: category.name
        )

    fun toggleAllCategoryVisibility() {
        if (groupType == BY_DEFAULT) {
            if (allCategoriesExpanded()) {
                preferences
                    .collapsedCategories()
                    .set(categories.mapNotNull { it.id?.toString() }.toMutableSet())
            } else {
                preferences.collapsedCategories().set(mutableSetOf())
            }
        } else {
            if (allCategoriesExpanded()) {
                preferences.collapsedDynamicCategories() +=
                    categories.map {
                        getDynamicCategoryName(
                            it,
                        )
                    }
            } else {
                preferences.collapsedDynamicCategories() -=
                    categories.map {
                        getDynamicCategoryName(
                            it,
                        )
                    }
            }
        }
        getLibrary()
    }

    fun allCategoriesExpanded(): Boolean =
        if (groupType == BY_DEFAULT) {
            preferences.collapsedCategories().get().isEmpty()
        } else {
            categories.none { it.isHidden }
        }

    fun getSmartCategories(): List<SmartCategory> = smartCategoryManager.getAll()

    fun getEnabledSmartCategories(): List<SmartCategory> = smartCategoryManager.getEnabled()

    fun isSmartCategory(categoryId: Int): Boolean = categoryId in smartCategoriesByVirtualId

    fun evaluateSmartCategory(
        smartCategory: SmartCategory,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<LibraryItem> =
        smartCategoryManager.evaluate(
            smartCategory = smartCategory,
            items =
                allLibraryItems
                    .filter { !it.manga.isBlank() && !it.manga.isHidden() }
                    .distinctBy { it.manga.id },
            nowMillis = nowMillis,
        )

    fun getSubFoldersForCategory(categoryId: Int): List<SeriesSubFolder> =
        categorySubFolderManager.getFoldersForCategory(categoryId)

    fun getDisplayEntriesForCategory(categoryId: Int): List<CategoryDisplayEntry> =
        subFolderEntriesByCategory[categoryId]
            ?: resolveSubFolderEntriesForCategory(
                categoryId = categoryId,
                items = getItemsForCategory(categoryId),
                subFolderManager = categorySubFolderManager,
                mangaOf = { it.manga },
            )

    fun upsertSubFolder(folder: SeriesSubFolder) {
        categorySubFolderManager.upsertFolder(folder)
        restoreLibrary()
    }

    fun deleteSubFolder(folderId: String) {
        categorySubFolderManager.deleteFolder(folderId)
        restoreLibrary()
    }

    fun toggleSubFolderCollapsed(folderId: String): Boolean {
        val collapsed = categorySubFolderManager.toggleCollapsed(folderId)
        restoreLibrary()
        return collapsed
    }

    fun buildCategoryTree(): List<CategoryTreeNode> {
        val seriesByCategoryId =
            categories.mapNotNull { it.id }.associateWith { categoryId ->
                getItemsForCategory(categoryId).map { it.manga }
            }
        val unreadTotals = CategoryTreeBuilder.unreadChapterTotals(seriesByCategoryId)
        val seriesCounts = seriesByCategoryId.mapValues { it.value.size }
        return CategoryTreeBuilder.build(
            categories = categories,
            unreadChaptersByCategoryId = unreadTotals,
            seriesCountByCategoryId = seriesCounts,
        )
    }

    fun flattenCategoryTree(expandedPaths: Set<String>): List<FlattenedCategoryTreeRow> =
        CategoryTreeBuilder.flatten(buildCategoryTree(), expandedPaths)

    fun downloadChapters(
        mangaList: List<Manga>,
        option: BulkDownloadOption,
    ) {
        if (mangaList.isEmpty()) return
        presenterScope.launch {
            val resolved = resolveChaptersToDownload(mangaList, option)
            enqueueDownloads(resolved)
        }
    }

    suspend fun resolveChaptersToDownload(
        mangaList: List<Manga>,
        option: BulkDownloadOption,
    ): List<Pair<Manga, List<Chapter>>> =
        withContext(Dispatchers.IO) {
            val queuedChapterIds = downloadManager.queue.mapNotNullTo(mutableSetOf()) { it.chapter.id }
            val chaptersByMangaId =
                db
                    .getChapters(mangaList.mapNotNull { it.id }.distinct())
                    .executeAsBlocking()
                    .groupBy { it.manga_id }
            mangaList.mapNotNull { manga ->
                val filtered = chapterFilter.filterChapters(chaptersByMangaId[manga.id].orEmpty(), manga)
                val sorted = filtered.sortedWith(ChapterSort(manga, chapterFilter, preferences).sortComparator(ignoreAsc = true))
                val chapters =
                    SelectionRangeHelper.sliceForBulkDownload(
                        chapters = sorted,
                        option = option,
                        isRead = { it.read },
                        isBookmarked = { it.bookmark },
                        isDownloadedOrQueued = {
                            it.id in queuedChapterIds || downloadManager.isChapterDownloaded(it, manga)
                        },
                    )
                if (chapters.isNotEmpty()) manga to chapters else null
            }
        }

    fun enqueueDownloads(targets: List<Pair<Manga, List<Chapter>>>) {
        if (targets.isEmpty()) return
        presenterScope.launch {
            withContext(Dispatchers.IO) {
                targets.forEach { (manga, chapters) ->
                    downloadManager.downloadChapters(manga, chapters)
                }
            }
            if (preferences.downloadBadge().get()) {
                requestDownloadBadgesUpdate()
            }
        }
    }

    fun markReadStatus(
        mangaList: List<Manga>,
        markRead: Boolean,
    ): HashMap<Manga, List<Chapter>> {
        val mapMangaChapters = HashMap<Manga, List<Chapter>>()
        val deferred = CompletableDeferred<Map<Manga, List<Chapter>>>()
        pendingMarkReadChapters[mapMangaChapters] = deferred
        presenterScope.launchIO {
            var snapshot: Map<Manga, List<Chapter>> = emptyMap()
            try {
                val chaptersByMangaId =
                    db
                        .getChapters(mangaList.mapNotNull { it.id }.distinct())
                        .executeAsBlocking()
                        .groupBy { it.manga_id }
                val allUpdatedChapters = mutableListOf<Chapter>()
                val oldChaptersByManga = LinkedHashMap<Manga, List<Chapter>>(mangaList.size)
                mangaList.forEach { manga ->
                    val oldChapters = chaptersByMangaId[manga.id].orEmpty()
                    val chapters = oldChapters.copy()
                    chapters.forEach {
                        it.read = markRead
                        it.last_page_read = 0
                        it.last_page_scroll_fraction = 0f
                    }
                    allUpdatedChapters.addAll(chapters)
                    oldChaptersByManga[manga] = oldChapters
                }
                if (allUpdatedChapters.isNotEmpty()) {
                    db.updateChaptersProgress(allUpdatedChapters).executeAsBlocking()
                    if (markRead) {
                        mangaList.forEach { series ->
                            categoryAutoMoveEngine.applyIfNeeded(db, series)
                        }
                    }
                }
                snapshot = oldChaptersByManga
                deferred.complete(snapshot)
                getLibrary()
            } finally {
                if (!deferred.isCompleted) {
                    deferred.complete(snapshot)
                }
            }
        }
        return mapMangaChapters
    }

    fun undoMarkReadStatus(mangaList: HashMap<Manga, List<Chapter>>) {
        val deferred = pendingMarkReadChapters.remove(mangaList)
        val fallback = if (deferred == null) mangaList.toMap() else emptyMap()
        launchIO {
            val chaptersByManga = deferred?.await() ?: fallback
            chaptersByManga.forEach { (_, chapters) ->
                db.updateChaptersProgress(chapters).executeAsBlocking()
            }
            getLibrary()
        }
    }

    fun confirmMarkReadStatus(
        mangaList: HashMap<Manga, List<Chapter>>,
        markRead: Boolean,
    ) {
        val deferred = pendingMarkReadChapters.remove(mangaList)
        if (preferences.removeAfterMarkedAsRead() && markRead) {
            val fallback = if (deferred == null) mangaList.toMap() else emptyMap()
            launchIO {
                val chaptersByManga = deferred?.await() ?: fallback
                chaptersByManga.forEach { (manga, oldChapters) ->
                    deleteChapters(manga, oldChapters)
                }
                if (preferences.downloadBadge().get()) {
                    requestDownloadBadgesUpdate()
                }
            }
        }
    }

    private fun deleteChapters(
        manga: Manga,
        chapters: List<Chapter>,
    ) {
        sourceManager.get(manga.source)?.let { source ->
            downloadManager.deleteChapters(chapters, manga, source)
        }
    }

    companion object {
        private var lastLibraryItems: List<LibraryItem>? = null
        private var lastCategories: List<Category>? = null
        private var lastAllLibraryItems: List<LibraryItem>? = null
        private const val sourceSplitter = "◘•◘"
        private const val langSplitter = "⨼⨦⨠"
        private const val dynamicCategorySplitter = "▄╪\t▄╪\t▄"

        private val randomTags = arrayOf(0, 1, 2)
        private const val randomSource = 4
        private const val randomTitle = 3
        private val randomGroupOfTags = arrayOf(1, 2)
        private const val randomGroupOfTagsNormal = 1

        fun onLowMemory() {
            lastLibraryItems = null
            lastCategories = null
            lastAllLibraryItems = null
        }

        suspend fun setSearchSuggestion(
            preferences: PreferencesHelper,
            db: DatabaseHelper,
            sourceManager: SourceManager,
        ) {
            val random: Random =
                run {
                    val cal = Calendar.getInstance()
                    cal.time = Date()
                    cal[Calendar.MINUTE] = 0
                    cal[Calendar.SECOND] = 0
                    cal[Calendar.MILLISECOND] = 0
                    Random(cal.time.time)
                }

            preferences.librarySearchSuggestion().set(
                when (val value = random.nextInt(0, 5)) {
                    randomSource -> {
                        val distinctSources = db.getLibraryMangas().executeOnIO().distinctBy { it.source }
                        val randomSource =
                            sourceManager
                                .get(
                                    distinctSources.randomOrNull(random)?.source ?: 0L,
                                )?.name
                        randomSource?.chopByWords(30)
                    }
                    randomTitle -> {
                        db.getLibraryMangas().executeOnIO().randomOrNull(random)?.title?.chopByWords(30)
                    }
                    in randomTags -> {
                        val recentManga = RecentsPresenter.getRecentManga(true).map { it.first }
                        val tags =
                            recentManga
                                .map {
                                    it.genre
                                        .orEmpty()
                                        .split(",")
                                        .map(String::trim)
                                }.flatten()
                                .filter { it.isNotBlank() }
                        val distinctTags = tags.distinct()
                        if (value in randomGroupOfTags && distinctTags.size > 6) {
                            val shortestTagsSort = distinctTags.sortedBy { it.length }
                            val poolSize = (distinctTags.size / 2 - 2).coerceAtLeast(2)
                            val offset = random.nextInt(0, poolSize)
                            val rawOffset2 = random.nextInt(0, poolSize - 1)
                            val offset2 = if (rawOffset2 >= offset) rawOffset2 + 1 else rawOffset2
                            if (value == randomGroupOfTagsNormal) {
                                "${shortestTagsSort[offset]}, " + shortestTagsSort[offset2]
                            } else {
                                "${shortestTagsSort[offset]}, -" + shortestTagsSort[offset2]
                            }
                        } else {
                            val group = tags.groupingBy { it }.eachCount()
                            val groupedTags = distinctTags.sortedByDescending { group[it] }
                            groupedTags.take(8).randomOrNull(random)
                        }
                    }
                    else -> ""
                } ?: "",
            )

            if (preferences.showLibrarySearchSuggestions().isNotSet()) {
                preferences.showLibrarySearchSuggestions().set(true)
            }
            preferences.lastLibrarySuggestion().set(Date().time)
        }
    }

    override fun updateDownload(download: Download) {
        notifyDownloadStatus()
        if (download.status == Download.State.DOWNLOADED) {
            scheduleDownloadBadgesRefresh()
        }
    }

    override fun updateDownloads() {
        notifyDownloadStatus()
        scheduleDownloadBadgesRefresh()
    }

    private fun notifyDownloadStatus() {
        presenterScope.launchUI {
            view?.updateDownloadStatus(!downloadManager.isPaused())
        }
    }

    private fun scheduleDownloadBadgesRefresh() {
        if (!downloadManager.isCacheInitialized) return
        if (!preferences.downloadBadge().get() && preferences.filterDownloaded().get() == STATE_IGNORE) return
        downloadBadgeRefreshJob?.cancel()
        downloadBadgeRefreshJob =
            presenterScope.launch {
                delay(250)
                while (libraryJob?.isActive == true) {
                    libraryJob?.join()
                }
                val allItems = allLibraryItems
                val hiddenItems = hiddenLibraryItems
                if (allItems.isEmpty() && hiddenItems.isEmpty()) return@launch
                setDownloadCount(allItems)
                setDownloadCount(hiddenItems)
                val updated =
                    if (preferences.filterDownloaded().get() != STATE_IGNORE) {
                        applySort(applyFilters(allItems))
                    } else {
                        val current = libraryItems
                        setDownloadCount(current)
                        current
                    }
                sectionLibrary(updated)
            }
    }
}

internal fun resolveMangaLanguage(
    mangaLanguage: String?,
    fallbackLanguage: () -> String?,
): String? = mangaLanguage?.trim()?.takeIf(String::isNotBlank) ?: fallbackLanguage()

internal data class LibraryItemsSnapshot(
    val categories: List<Category>,
    val sectionedItems: Map<Int, List<LibraryItem>>,
    val hiddenItemsByCategory: Map<Int, List<LibraryItem>>,
    val hasActiveFilters: Boolean,
    val currentCategory: Int,
    val groupType: Int,
)

internal data class CollapsedPartitionResult<T>(
    val visibleItems: MutableList<T>,
    val hiddenByCategory: Map<Int, List<T>>,
)

internal inline fun <T> partitionCollapsedItems(
    items: List<T>,
    collapsedCategoryIds: Set<Int>,
    categoryIdOf: (T) -> Int,
): CollapsedPartitionResult<T> {
    if (collapsedCategoryIds.isEmpty()) {
        return CollapsedPartitionResult(
            visibleItems = ArrayList(items),
            hiddenByCategory = emptyMap(),
        )
    }
    val visibleItems = ArrayList<T>(items.size)
    val hiddenByCategory = HashMap<Int, MutableList<T>>(collapsedCategoryIds.size)
    for (item in items) {
        val catId = categoryIdOf(item)
        if (catId in collapsedCategoryIds) {
            hiddenByCategory.getOrPut(catId) { mutableListOf() }.add(item)
        } else {
            visibleItems.add(item)
        }
    }
    return CollapsedPartitionResult(
        visibleItems = visibleItems,
        hiddenByCategory = hiddenByCategory,
    )
}

internal fun resolveItemCountForCategory(
    categoryId: Int,
    sectionedItems: Map<Int, List<LibraryItem>>,
): Int {
    val items = sectionedItems[categoryId]
    val first = items?.firstOrNull()?.manga
    return if (first != null && (first.isHidden() || first.isBlank())) {
        first.read
    } else {
        items?.size ?: 0
    }
}

internal fun resolveItemsForCategory(
    categoryId: Int,
    sectionedItems: Map<Int, List<LibraryItem>>,
    hiddenItemsByCategory: Map<Int, List<LibraryItem>>,
): List<LibraryItem> {
    val sectionItems = sectionedItems[categoryId]
    if (!sectionItems.isNullOrEmpty()) {
        val hasPlaceholder = sectionItems.any { it.manga.isBlank() || it.manga.isHidden() }
        if (!hasPlaceholder) return sectionItems
        val visibleItems = sectionItems.filter { !it.manga.isBlank() && !it.manga.isHidden() }
        if (visibleItems.isNotEmpty()) return visibleItems
    }
    val hidden = hiddenItemsByCategory[categoryId]
    if (hidden.isNullOrEmpty()) return emptyList()
    return if (hidden.any { it.manga.isBlank() || it.manga.isHidden() }) {
        hidden.filter { !it.manga.isBlank() && !it.manga.isHidden() }
    } else {
        hidden
    }
}

internal fun buildMergedHiddenTitle(items: List<LibraryItem>): String =
    buildString(items.size * 24) {
        for (i in items.indices) {
            if (i > 0) append('-')
            val manga = items[i].manga
            append(manga.title)
            append('-')
            append(manga.author)
        }
    }

private inline fun forEachCsvTag(
    raw: String?,
    action: (String) -> Unit,
) {
    if (raw.isNullOrEmpty()) return
    val len = raw.length
    var start = 0
    while (start <= len) {
        val comma = raw.indexOf(',', start)
        val end = if (comma < 0) len else comma
        var trimStart = start
        while (trimStart < end && raw[trimStart].isWhitespace()) trimStart++
        var trimEnd = end
        while (trimEnd > trimStart && raw[trimEnd - 1].isWhitespace()) trimEnd--
        if (trimEnd > trimStart) {
            action(raw.substring(trimStart, trimEnd))
        }
        if (comma < 0) break
        start = comma + 1
    }
}

private inline fun intersectRawCsvTagsPreservingFirstOrder(
    mangas: List<Manga>,
    rawGenreOf: (Manga) -> String?,
): LinkedHashMap<String, String> {
    val firstRaw = rawGenreOf(mangas[0])
    if (firstRaw.isNullOrBlank()) return LinkedHashMap(0)
    val common = LinkedHashMap<String, String>()
    forEachCsvTag(firstRaw) { tag ->
        common.putIfAbsent(tag.lowercase(Locale.ROOT), tag)
    }
    if (common.isEmpty() || mangas.size == 1) return common
    val present = HashSet<String>(common.size * 2)
    for (i in 1 until mangas.size) {
        val raw = rawGenreOf(mangas[i])
        if (raw.isNullOrBlank()) {
            common.clear()
            break
        }
        present.clear()
        forEachCsvTag(raw) { tag ->
            val lower = tag.lowercase(Locale.ROOT)
            if (common.containsKey(lower)) {
                present.add(lower)
            }
        }
        if (present.isEmpty()) {
            common.clear()
            break
        }
        if (present.size < common.size) {
            common.keys.retainAll(present)
        }
    }
    return common
}

internal fun computeBulkEditState(
    mangas: List<Manga>,
    resolveSeriesType: (Manga) -> Int,
    customGenresForManga: (Manga) -> Array<String>?,
): BulkEditState {
    if (mangas.isEmpty()) {
        return BulkEditState(null, null, emptyList(), emptyList())
    }

    var commonStatus: Int? = mangas[0].status
    for (i in 1 until mangas.size) {
        if (mangas[i].status != commonStatus) {
            commonStatus = null
            break
        }
    }

    var commonSeriesType: Int? = resolveSeriesType(mangas[0])
    for (i in 1 until mangas.size) {
        if (resolveSeriesType(mangas[i]) != commonSeriesType) {
            commonSeriesType = null
            break
        }
    }

    var allOriginalMatchCurrent = true
    for (i in mangas.indices) {
        val m = mangas[i]
        val orig = m.originalGenre
        if (orig != null && orig !== m.genre && orig != m.genre) {
            allOriginalMatchCurrent = false
            break
        }
    }

    val sharedTagMap = intersectRawCsvTagsPreservingFirstOrder(mangas) { it.genre }
    val sharedTags =
        if (sharedTagMap.isEmpty()) {
            emptyList()
        } else {
            val customCandidateKeys = HashSet(sharedTagMap.keys)
            val mangaCustomKeys = HashSet<String>()
            for (manga in mangas) {
                if (customCandidateKeys.isEmpty()) break
                val customGenres = customGenresForManga(manga)
                if (customGenres == null || customGenres.isEmpty()) {
                    customCandidateKeys.clear()
                    break
                }
                mangaCustomKeys.clear()
                for (custom in customGenres) {
                    val lower = custom.lowercase(Locale.ROOT)
                    if (lower in customCandidateKeys) {
                        mangaCustomKeys.add(lower)
                    }
                }
                if (mangaCustomKeys.isEmpty()) {
                    customCandidateKeys.clear()
                    break
                }
                forEachCsvTag(manga.originalGenre ?: manga.genre) { orig ->
                    mangaCustomKeys.remove(orig.lowercase(Locale.ROOT))
                }
                if (mangaCustomKeys.isEmpty()) {
                    customCandidateKeys.clear()
                    break
                }
                if (mangaCustomKeys.size < customCandidateKeys.size) {
                    customCandidateKeys.retainAll(mangaCustomKeys)
                }
            }
            sharedTagMap.map { (lower, displayName) ->
                BulkSharedTag(
                    name = displayName,
                    isCustom = lower in customCandidateKeys,
                    removable = true,
                )
            }
        }

    val sourceSharedTagMap =
        if (allOriginalMatchCurrent) {
            sharedTagMap
        } else {
            intersectRawCsvTagsPreservingFirstOrder(mangas) { it.originalGenre ?: it.genre }
        }
    val sourceSharedTags =
        sourceSharedTagMap.values.map { tag ->
            BulkSharedTag(tag, isCustom = false, removable = true)
        }

    return BulkEditState(commonStatus, commonSeriesType, sharedTags, sourceSharedTags)
}

internal data class EvaluatedSmartCategory(
    val smartCategory: SmartCategory,
    val virtualCategory: Category,
    val matchedSeries: List<LibraryManga>,
)

internal fun evaluateEnabledSmartCategories(
    smartCategoryManager: SmartCategoryManager,
    series: List<LibraryManga>,
    startOrder: Int,
    nowMillis: Long = System.currentTimeMillis(),
    fallbackLanguage: (LibraryManga) -> String? = { null },
    matchesSource: (LibraryManga, String) -> Boolean = { _, _ -> false },
    sourceName: (LibraryManga) -> String = { "" },
): List<EvaluatedSmartCategory> {
    val distinctSeries = series.distinctBy { it.id }
    val enabled = smartCategoryManager.getEnabled()
    if (enabled.isEmpty() || distinctSeries.isEmpty()) return emptyList()
    var nextOrder = startOrder
    return buildList(enabled.size) {
        enabled.forEach { smartCategory ->
            val matched =
                smartCategoryManager.evaluateSeries(
                    smartCategory = smartCategory,
                    series = distinctSeries,
                    nowMillis = nowMillis,
                    fallbackLanguage = fallbackLanguage,
                    matchesSource = matchesSource,
                    sourceName = sourceName,
                )
            if (matched.isNotEmpty()) {
                add(
                    EvaluatedSmartCategory(
                        smartCategory = smartCategory,
                        virtualCategory = smartCategory.toVirtualCategory(nextOrder++),
                        matchedSeries = matched,
                    ),
                )
            }
        }
    }
}

internal fun orderCategoriesByHierarchy(
    categories: List<Category>,
    delimiter: String = CategoryTreeBuilder.DEFAULT_DELIMITER,
): List<Category> {
    if (categories.size <= 1 || !CategoryTreeBuilder.hasHierarchy(categories, delimiter)) {
        return categories.toList()
    }
    val defaultCategories = categories.filter { it.id == 0 }
    val regularCategories = categories.filter { it.id != 0 }
    val roots = CategoryTreeBuilder.build(regularCategories, delimiter = delimiter)
    val ordered = ArrayList<Category>(categories.size)
    val seen = Collections.newSetFromMap(IdentityHashMap<Category, Boolean>())
    defaultCategories.forEach { category ->
        if (seen.add(category)) {
            ordered.add(category)
        }
    }
    fun visit(nodes: List<CategoryTreeNode>) {
        nodes.forEach { node ->
            node.category?.let { category ->
                if (seen.add(category)) {
                    ordered.add(category)
                }
            }
            visit(node.children)
        }
    }
    visit(roots)
    regularCategories.forEach { category ->
        if (seen.add(category)) {
            ordered.add(category)
        }
    }
    return ordered
}

internal inline fun <T> resolveSubFolderEntriesForCategory(
    categoryId: Int,
    items: List<T>,
    subFolderManager: CategorySubFolderManager,
    folders: List<SeriesSubFolder> = subFolderManager.getFoldersForCategory(categoryId),
    mangaOf: (T) -> LibraryManga,
): List<CategoryDisplayEntry> {
    val series =
        items.mapNotNull { item ->
            mangaOf(item).takeIf { !it.isBlank() && !it.isHidden() }
        }
    return subFolderManager.groupSeries(categoryId, series, folders)
}

internal inline fun <T> resolveSubFolderEntriesByCategory(
    sectionedItems: Map<Int, List<T>>,
    subFolderManager: CategorySubFolderManager,
    mangaOf: (T) -> LibraryManga,
): Map<Int, List<CategoryDisplayEntry>> {
    if (sectionedItems.isEmpty()) return emptyMap()
    val foldersByCategory = subFolderManager.getAll().groupBy { it.categoryId }
    if (foldersByCategory.isEmpty()) return emptyMap()
    val result = LinkedHashMap<Int, List<CategoryDisplayEntry>>(foldersByCategory.size)
    sectionedItems.forEach { (categoryId, items) ->
        val folders = foldersByCategory[categoryId] ?: return@forEach
        result[categoryId] =
            resolveSubFolderEntriesForCategory(
                categoryId = categoryId,
                items = items,
                subFolderManager = subFolderManager,
                folders = folders,
                mangaOf = mangaOf,
            )
    }
    return result
}
