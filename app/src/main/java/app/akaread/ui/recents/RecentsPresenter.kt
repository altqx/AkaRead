package app.akaread.ui.recents

import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterHistory
import app.akaread.data.database.models.History
import app.akaread.data.database.models.HistoryImpl
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.model.Download
import app.akaread.data.download.model.DownloadQueue
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import app.akaread.presentation.browse.TriStateFilterState
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.ui.library.smart.CategoryAutoMoveEngine
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.chapter.ChapterFilter.Companion.filterChaptersByScanlators
import app.akaread.util.chapter.ChapterSort
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.toast
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

class RecentsPresenter(
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val chapterFilter: ChapterFilter = AppGraph.get().chapterFilter,
    private val categoryAutoMoveEngine: CategoryAutoMoveEngine = AppGraph.get().categoryAutoMoveEngine,
) : BaseCoroutinePresenter<RecentsController>(),
    DownloadQueue.DownloadListener {
    private var recentsJob: Job? = null
    private var libraryUpdateDebounceJob: Job? = null
    var recentItems = listOf<RecentMangaItem>()
        private set
    var query = ""
        set(value) {
            field = value
            resetOffsets()
        }
    private val newAdditionsHeader = RecentMangaHeaderItem(RecentMangaHeaderItem.NEWLY_ADDED)
    private val newChaptersHeader = RecentMangaHeaderItem(RecentMangaHeaderItem.NEW_CHAPTERS)
    private val continueReadingHeader =
        RecentMangaHeaderItem(RecentMangaHeaderItem.CONTINUE_READING)
    var finished = false
    private var shouldMoveToTop = false
    var viewType: RecentsViewType = RecentsViewType.valueOf(preferences.recentsViewType().get())
        private set
    var groupHistory: GroupType = preferences.groupChaptersHistory().get()
        private set
    val expandedSectionsMap = mutableMapOf<String, Boolean>()
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    private fun resetOffsets() {
        finished = false
        shouldMoveToTop = true
        pageOffset = 0
        expandedSectionsMap.clear()
    }

    private var pageOffset = 0
    var isLoading = false
        private set

    private val isOnFirstPage: Boolean
        get() = pageOffset == 0

    override fun onCreate() {
        super.onCreate()
        downloadManager.addListener(this)
        DownloadJob.downloadFlow.onEach(::downloadStatusChanged).launchIn(presenterScope)
        LibraryUpdateJob.updateFlow.onEach { withUIContext { onUpdateManga(it) } }.launchIn(presenterScope)
        if (lastRecents != null) {
            if (recentItems.isEmpty() && lastRecentsType == viewType) {
                recentItems = lastRecents ?: emptyList()
            }
            lastRecents = null
            lastRecentsType = null
        }
        getRecents()
        if (!downloadManager.isCacheInitialized) {
            presenterScope.launch {
                downloadManager.awaitDownloadCacheReady()
                if (viewType.isUpdates && preferences.filterUpdatesDownloaded().get() != TriStateFilterState.IGNORE) {
                    withUIContext {
                        resetOffsets()
                        getRecents()
                    }
                } else {
                    setDownloadedChapters(recentItems)
                    withContext(Dispatchers.Main) { view?.showLists(recentItems, false) }
                }
            }
        }
        listOf(
            preferences.groupChaptersHistory(),
            preferences.showReadInAllRecents(),
            preferences.sortFetchedTime(),
        ).forEach {
            it
                .asFlow()
                .drop(1)
                .onEach {
                    withUIContext {
                        resetOffsets()
                        getRecents()
                    }
                }.launchIn(presenterScope)
        }
        listOf(
            preferences.filterUpdatesDownloaded(),
            preferences.filterUpdatesUnread(),
            preferences.filterUpdatesStarted(),
            preferences.filterUpdatesBookmarked(),
        ).forEach {
            it
                .asFlow()
                .drop(1)
                .onEach {
                    if (viewType.isUpdates) {
                        withUIContext {
                            resetOffsets()
                            getRecents()
                        }
                    }
                }.launchIn(presenterScope)
        }
    }

    fun getRecents(updatePageCount: Boolean = false) {
        val oldQuery = query
        recentsJob?.cancel()
        recentsJob =
            presenterScope.launch {
                runRecents(oldQuery, updatePageCount)
            }
    }

    /**
     * Gets a set of recent entries based on preferred view type
     *
     * @param oldQuery used to determine while running this method the query has changed, and to cancel this
     * @param updatePageCount make true when fetching for more pages in the pagination scroll, otherwise make false to restart the list
     * @param retryCount used to not burden the db with infinite calls, should not be set as its a recursive param
     * @param itemCount also used in recursion to know how many items have been collected so far
     * @param limit used by the companion method to not recursively call this method, since the first batch is good enough
     * @param includeReadAnyway also used by companion method to include the read manga, by default only unread manga is used
     */
    private suspend fun runRecents(
        oldQuery: String = "",
        updatePageCount: Boolean = false,
        retryCount: Int = 0,
        itemCount: Int = 0,
        limit: Int = -1,
        includeReadAnyway: Boolean = false,
        pendingDownloadItems: MutableList<RecentMangaItem> = mutableListOf(),
        mutatedExistingItems: MutableSet<RecentMangaItem> = HashSet(),
    ) {
        if (retryCount > 5) {
            finished = true
            setDownloadedChapters(if (updatePageCount) pendingDownloadItems + mutatedExistingItems else recentItems)
            withContext(Dispatchers.Main) {
                view?.showLists(recentItems, false)
                isLoading = false
            }
            return
        }
        val wasOnFirstPage = isOnFirstPage
        val viewType = viewType

        val showRead = ((preferences.showReadInAllRecents().get() || query.isNotEmpty()) && limit != 0) || includeReadAnyway
        val isUngrouped = viewType != RecentsViewType.GroupedAll || query.isNotEmpty()
        val groupChaptersHistory = preferences.groupChaptersHistory().get()
        groupHistory = groupChaptersHistory
        var extraCount = 0
        val cReading: List<MangaChapterHistory> =
            when (viewType) {
                RecentsViewType.GroupedAll, RecentsViewType.UngroupedAll -> {
                    db
                        .getAllRecentsTypes(
                            query,
                            showRead,
                            isUngrouped,
                            pageOffset,
                            !updatePageCount && !isOnFirstPage,
                            if (limit == 0) {
                                if (includeReadAnyway) {
                                    50
                                } else {
                                    25
                                }
                            } else {
                                limit
                            },
                        ).executeOnIO()
                }
                RecentsViewType.History -> {
                    val items =
                        if (groupChaptersHistory == GroupType.BySeries) {
                            db.getRecentMangaLimit(
                                query,
                                pageOffset,
                                !updatePageCount && !isOnFirstPage,
                            )
                        } else {
                            db.getHistoryUngrouped(
                                query,
                                pageOffset,
                                !updatePageCount && !isOnFirstPage,
                            )
                        }
                    if (groupChaptersHistory.isByTime) {
                        dateFormat.applyPattern(
                            when (groupChaptersHistory) {
                                GroupType.ByWeek -> "yyyy-w"
                                else -> "yyyy-MM-dd"
                            },
                        )
                        val dayOfWeek = Calendar.getInstance().get(Calendar.DAY_OF_WEEK) % 7 + 1
                        dateFormat.calendar.firstDayOfWeek = dayOfWeek
                        items
                            .executeOnIO()
                            .groupBy {
                                val date = it.history.last_read
                                it.manga.id to if (date <= 0L) "-1" else dateFormat.format(Date(date))
                            }.mapNotNull { (key, mchs) ->
                                val manga = mchs.first().manga
                                val chapters =
                                    mchs
                                        .map { mch ->
                                            ChapterHistory(mch.chapter, mch.history)
                                        }.filterChaptersByScanlators(manga)
                                extraCount += mchs.size - chapters.size
                                if (chapters.isEmpty()) return@mapNotNull null
                                val lastAmount =
                                    if (groupChaptersHistory == GroupType.ByDay) {
                                        ENDLESS_LIMIT
                                    } else {
                                        recentItems.size
                                    }
                                val existingItem =
                                    recentItems
                                        .takeLast(lastAmount)
                                        .find {
                                            val date = Date(it.mch.history.last_read)
                                            key == it.manga_id to dateFormat.format(date)
                                        }?.takeIf { updatePageCount }
                                val sort =
                                    Comparator<ChapterHistory> { c1, c2 ->
                                        c2.history!!.last_read.compareTo(c1.history!!.last_read)
                                    }
                                val (sortedChapters, firstChapter, subCount) =
                                    setupExtraChapters(existingItem, chapters, sort)
                                if (existingItem != null) {
                                    mutatedExistingItems.add(existingItem)
                                }
                                extraCount += subCount
                                if (firstChapter == null) return@mapNotNull null
                                mchs.find { firstChapter.id == it.chapter.id }?.also {
                                    it.extraChapters = sortedChapters
                                }
                            }
                    } else {
                        items.executeOnIO()
                    }
                }
                RecentsViewType.Updates -> {
                    dateFormat.applyPattern("yyyy-MM-dd")
                    dateFormat.calendar.firstDayOfWeek =
                        Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
                    val updatesFilter = preferences.updatesFilterState()
                    db
                        .getRecentChapters(
                            query,
                            pageOffset,
                            !updatePageCount && !isOnFirstPage,
                        ).executeOnIO()
                        .groupBy {
                            val date = it.chapter.date_fetch
                            it.manga.id to if (date <= 0L) "-1" else dateFormat.format(Date(date))
                        }.mapNotNull { (key, mcs) ->
                            val manga = mcs.first().manga
                            val chapters =
                                mcs
                                    .map { ChapterHistory(it.chapter) }
                                    .filterChaptersByScanlators(manga)
                                    .let { list ->
                                        if (!updatesFilter.isActive) {
                                            list
                                        } else {
                                            list.filter { chapter ->
                                                matchesUpdatesFilter(
                                                    filter = updatesFilter,
                                                    isDownloaded = downloadManager.isChapterDownloaded(chapter, manga),
                                                    read = chapter.read,
                                                    lastPageRead = chapter.last_page_read,
                                                    bookmarked = chapter.bookmark,
                                                )
                                            }
                                        }
                                    }
                            extraCount += mcs.size - chapters.size
                            if (chapters.isEmpty()) return@mapNotNull null
                            val existingItem =
                                recentItems
                                    .takeLast(ENDLESS_LIMIT)
                                    .find {
                                        val date = Date(it.chapter.date_fetch)
                                        key == it.manga_id to dateFormat.format(date)
                                    }?.takeIf { updatePageCount }
                            val sort: Comparator<ChapterHistory> =
                                ChapterSort(manga, chapterFilter, preferences)
                                    .sortComparator(true)
                            val (sortedChapters, firstChapter, subCount) =
                                setupExtraChapters(existingItem, chapters, sort)
                            if (existingItem != null) {
                                mutatedExistingItems.add(existingItem)
                            }
                            extraCount += subCount
                            if (firstChapter == null) return@mapNotNull null
                            MangaChapterHistory(
                                manga,
                                firstChapter,
                                HistoryImpl().apply { last_read = firstChapter.date_fetch },
                                sortedChapters,
                            )
                        }
                }
            }
        val extraChapterCount = cReading.sumOf { it.extraChapters.size }
        if (cReading.size + extraChapterCount + extraCount < ENDLESS_LIMIT) {
            finished = true
        }

        if (pageOffset == 0 || updatePageCount) {
            pageOffset += cReading.size + extraChapterCount + extraCount
        }

        if (query != oldQuery) return
        val mangaList =
            cReading
                .distinctBy {
                    if (query.isEmpty() && viewType.isAll) it.manga.id else it.chapter.id
                }.filter { mch ->
                    if (updatePageCount && !isOnFirstPage && query.isEmpty()) {
                        if (viewType.isAll) {
                            recentItems.none { mch.manga.id == it.mch.manga.id }
                        } else {
                            recentItems.none { mch.chapter.id == it.mch.chapter.id }
                        }
                    } else {
                        true
                    }
                }
        val chaptersByManga =
            db
                .getChapters(mangaList.mapNotNull { it.manga.id }.distinct())
                .executeOnIO()
                .groupBy { it.manga_id }
        val pairs: List<Pair<MangaChapterHistory, Chapter>> =
            mangaList.mapNotNull {
                val mangaChapters = chaptersByManga[it.manga.id].orEmpty()
                val chapter: Chapter? =
                    when {
                        // If the chapter is read in history/all or this mch is for a newly added manga
                        (it.chapter.read && !viewType.isUpdates) || it.chapter.id == null -> {
                            val unreadChapterIsAlreadyInList by lazy {
                                val fIndex = mangaList.indexOfFirst { item -> item.manga.id == it.manga.id }
                                (
                                    updatePageCount && recentItems.any { item -> item.mch.manga.id == it.manga.id }
                                ) ||
                                    fIndex < mangaList.indexOf(it)
                            }
                            if (viewType.isHistory && unreadChapterIsAlreadyInList) {
                                it.chapter
                            } else {
                                val nextChapter =
                                    getNextChapter(it.manga, mangaChapters)
                                        ?: if (showRead && it.chapter.id != null) it.chapter else null
                                if (viewType.isHistory &&
                                    nextChapter?.id != null &&
                                    nextChapter.id != it.chapter.id
                                ) {
                                    it.extraChapters = listOf(ChapterHistory(it.chapter, it.history)) +
                                        it.extraChapters
                                }
                                nextChapter
                            }
                        }
                        // if in all view type and mch is a newly updated item
                        it.history.id == null && !viewType.isUpdates -> {
                            getFirstUpdatedChapter(it.manga, it.chapter, mangaChapters)
                                ?: if ((showRead && it.chapter.id != null)) it.chapter else null
                        }
                        else -> it.chapter
                    }
                if (chapter == null) {
                    if ((query.isNotEmpty() || !viewType.isAll) && it.chapter.id != null) {
                        Pair(it, it.chapter)
                    } else {
                        null
                    }
                } else {
                    Pair(it, chapter)
                }
            }
        val newItems =
            if (query.isEmpty() && !isUngrouped) {
                val nChaptersItems =
                    pairs
                        .asSequence()
                        .filter { it.first.history.id == null && it.first.chapter.id != null }
                        .sortedWith { f1, f2 ->
                            if (abs(f1.second.date_fetch - f2.second.date_fetch) <=
                                TimeUnit.HOURS.toMillis(12)
                            ) {
                                f2.second.date_upload.compareTo(f1.second.date_upload)
                            } else {
                                f2.second.date_fetch.compareTo(f1.second.date_fetch)
                            }
                        }.take(4)
                        .map {
                            RecentMangaItem(it.first, it.second, newChaptersHeader)
                        }.toMutableList()
                val cReadingItems =
                    pairs
                        .filter { it.first.history.id != null }
                        .take(9 - nChaptersItems.size)
                        .map {
                            RecentMangaItem(it.first, it.second, continueReadingHeader)
                        }.toMutableList()
                if (nChaptersItems.isNotEmpty()) {
                    nChaptersItems.add(RecentMangaItem(header = newChaptersHeader))
                }
                if (cReadingItems.isNotEmpty()) {
                    cReadingItems.add(RecentMangaItem(header = continueReadingHeader))
                }
                val nAdditionsItems =
                    pairs
                        .filter { it.first.chapter.id == null }
                        .take(4)
                        .map { RecentMangaItem(it.first, it.second, newAdditionsHeader) }
                listOf(nChaptersItems, cReadingItems, nAdditionsItems)
                    .sortedByDescending {
                        it
                            .firstOrNull()
                            ?.mch
                            ?.history
                            ?.last_read ?: 0L
                    }.flatten()
            } else {
                if (viewType.isUpdates) {
                    val map =
                        TreeMap<Date, MutableList<Pair<MangaChapterHistory, Chapter>>> { d1, d2 ->
                            d2.compareTo(d1)
                        }
                    val byDay = pairs.groupByTo(map) { getMapKey(it.first.history.last_read) }
                    byDay.flatMap {
                        val dateItem = DateItem(it.key, true)
                        val sortByFetched = preferences.sortFetchedTime().get()
                        it.value
                            .map { item -> RecentMangaItem(item.first, item.second, dateItem) }
                            .sortedByDescending { item ->
                                if (sortByFetched) item.date_fetch else item.date_upload
                            }
                    }
                } else {
                    pairs.map { RecentMangaItem(it.first, it.second, null) }
                }
            }

        recentItems =
            if (wasOnFirstPage || !updatePageCount) {
                newItems
            } else {
                recentItems + newItems
            }
        pendingDownloadItems.addAll(newItems)

        val newCount = itemCount + newItems.size + newItems.sumOf { it.mch.extraChapters.size } + extraCount
        val hasNewItems = newItems.isNotEmpty()
        if (updatePageCount &&
            (newCount < if (limit > 0) limit else 25) &&
            (viewType != RecentsViewType.GroupedAll || query.isNotEmpty()) &&
            limit != 0
        ) {
            runRecents(
                oldQuery,
                true,
                retryCount + 1,
                newCount,
                limit,
                pendingDownloadItems = pendingDownloadItems,
                mutatedExistingItems = mutatedExistingItems,
            )
            return
        }
        if (limit == -1) {
            val targetsToResolve =
                if (wasOnFirstPage || !updatePageCount) {
                    recentItems
                } else {
                    pendingDownloadItems + mutatedExistingItems
                }
            setDownloadedChapters(targetsToResolve)
            withContext(Dispatchers.Main) {
                view?.showLists(recentItems, hasNewItems, shouldMoveToTop)
                isLoading = false
                shouldMoveToTop = false
            }
        }
    }

    private fun setupExtraChapters(
        existingItem: RecentMangaItem?,
        chapters: List<ChapterHistory>,
        sort: Comparator<ChapterHistory>,
    ): Triple<MutableList<ChapterHistory>, Chapter?, Int> {
        var extraCount = 0
        val firstChapter: Chapter
        var sortedChapters: MutableList<ChapterHistory>
        val reverseRead = !viewType.isHistory
        if (existingItem != null) {
            extraCount += chapters.size
            val newChapters = existingItem.mch.extraChapters + chapters
            sortedChapters = newChapters.sortedWith(sort).toMutableList()
            sortedChapters =
                (
                    sortedChapters.filter { !it.read } +
                        sortedChapters
                            .filter { it.read }
                            .run { if (reverseRead) reversed() else this }
                ).toMutableList()
            existingItem.mch.extraChapters = sortedChapters
            return Triple(mutableListOf(), null, extraCount)
        }
        if (chapters.size == 1) {
            firstChapter = chapters.first()
            sortedChapters = mutableListOf()
        } else {
            sortedChapters = chapters.sortedWith(sort).toMutableList()
            firstChapter = sortedChapters.firstOrNull { !it.read }
                ?: sortedChapters.run { if (reverseRead) last() else first() }
            sortedChapters.last()
            sortedChapters.remove(firstChapter)
            sortedChapters =
                (
                    sortedChapters.filter { !it.read } +
                        sortedChapters
                            .filter { it.read }
                            .run { if (reverseRead) reversed() else this }
                ).toMutableList()
        }
        return Triple(sortedChapters, firstChapter, extraCount)
    }

    private fun getNextChapter(
        manga: Manga,
        chapters: List<Chapter>,
    ): Chapter? = ChapterSort(manga, chapterFilter, preferences).getNextUnreadChapter(chapters, false)

    private fun getFirstUpdatedChapter(
        manga: Manga,
        chapter: Chapter,
        chapters: List<Chapter>,
    ): Chapter? =
        chapters
            .filterChaptersByScanlators(manga)
            .sortedWith(ChapterSort(manga, chapterFilter, preferences).sortComparator(true))
            .find {
                !it.read && abs(it.date_fetch - chapter.date_fetch) <= TimeUnit.HOURS.toMillis(12)
            }

    override fun onDestroy() {
        super.onDestroy()
        downloadManager.removeListener(this)
        lastRecents = recentItems
        lastRecentsType = viewType
    }

    fun toggleGroupRecents(
        pref: RecentsViewType,
        updatePref: Boolean = true,
        getRecents: Boolean = true,
    ) {
        if (updatePref) {
            preferences.recentsViewType().set(pref.mainValue)
        }
        viewType = pref
        if (getRecents) {
            resetOffsets()
            getRecents()
        }
    }

    /**
     * Finds and assigns the list of downloaded chapters.
     *
     * @param chapters the list of chapter from the database.
     */
    private fun setDownloadedChapters(chapters: List<RecentMangaItem>) {
        val hasQueue = downloadManager.hasQueue()
        val cacheInitialized = downloadManager.isCacheInitialized
        for (item in chapters) {
            if (item.chapter.id == null) continue
            if (downloadManager.isChapterDownloaded(item.chapter, item.mch.manga)) {
                item.status = Download.State.DOWNLOADED
            } else if (hasQueue) {
                item.download = downloadManager.getChapterDownloadOrNull(item.chapter)
                item.status = item.download?.status ?: Download.State.default
            } else if (!cacheInitialized) {
                item.status = Download.State.PENDING
            } else {
                item.status = Download.State.NOT_DOWNLOADED
            }

            item.downloadInfo =
                item.mch.extraChapters.map { chapter ->
                    val downloadInfo = RecentMangaItem.DownloadInfo()
                    downloadInfo.chapterId = chapter.id
                    if (downloadManager.isChapterDownloaded(chapter, item.mch.manga)) {
                        downloadInfo.status = Download.State.DOWNLOADED
                    } else if (hasQueue) {
                        downloadInfo.download = downloadManager.getChapterDownloadOrNull(chapter)
                        downloadInfo.status = downloadInfo.download?.status ?: Download.State.default
                    } else if (!cacheInitialized) {
                        downloadInfo.status = Download.State.PENDING
                    } else {
                        downloadInfo.status = Download.State.NOT_DOWNLOADED
                    }
                    downloadInfo
                }
        }
    }

    override fun updateDownload(download: Download) {
        recentItems
            .find {
                download.chapter.id == it.chapter.id ||
                    download.chapter.id in it.mch.extraChapters.map { ch -> ch.id }
            }?.apply {
                if (chapter.id != download.chapter.id) {
                    val downloadInfo =
                        downloadInfo.find { it.chapterId == download.chapter.id }
                            ?: return@apply
                    downloadInfo.download = download
                } else {
                    this.download = download
                }
            }
        presenterScope.launchUI {
            view?.updateChapterDownload(download)
            view?.updateDownloadStatus(!downloadManager.isPaused())
        }
    }

    override fun updateDownloads() {
        presenterScope.launch {
            setDownloadedChapters(recentItems)
            withContext(Dispatchers.Main) {
                view?.showLists(recentItems, true)
                view?.updateDownloadStatus(!downloadManager.isPaused())
            }
        }
    }

    private fun downloadStatusChanged(downloading: Boolean) {
        presenterScope.launchUI {
            view?.updateDownloadStatus(downloading)
        }
    }

    private fun onUpdateManga(mangaId: Long?) {
        when (mangaId) {
            null -> {
                val hadPending = libraryUpdateDebounceJob?.isActive == true
                libraryUpdateDebounceJob?.cancel()
                libraryUpdateDebounceJob = null
                if (hadPending) {
                    getRecents()
                }
                view?.setRefreshing(false)
            }
            LibraryUpdateJob.STARTING_UPDATE_SOURCE -> {
                view?.setRefreshing(true)
            }
            else -> {
                libraryUpdateDebounceJob?.cancel()
                libraryUpdateDebounceJob =
                    presenterScope.launchUI {
                        delay(300)
                        getRecents()
                    }
            }
        }
    }

    /**
     * Deletes the given list of chapter.
     * @param chapter the chapter to delete.
     */
    fun deleteChapter(
        chapter: Chapter,
        manga: Manga,
        update: Boolean = true,
    ) {
        val source = AppGraph.get().sourceManager.getOrStub(manga.source)
        presenterScope.launchIO {
            downloadManager.deleteChapters(listOf(chapter), manga, source, true)
            if (viewType.isUpdates && preferences.filterUpdatesDownloaded().get() != TriStateFilterState.IGNORE) {
                withUIContext {
                    resetOffsets()
                    getRecents()
                }
            }
        }
        if (update) {
            val item =
                recentItems.find {
                    chapter.id == it.chapter.id ||
                        chapter.id in it.mch.extraChapters.map { ch -> ch.id }
                } ?: return
            item.apply {
                if (chapter.id != item.chapter.id) {
                    val extraChapter = mch.extraChapters.find { it.id == chapter.id } ?: return@apply
                    val downloadInfo = downloadInfo.find { it.chapterId == chapter.id } ?: return@apply
                    if (extraChapter.bookmark && !preferences.removeBookmarkedChapters().get()) {
                        return@apply
                    }
                    downloadInfo.status = Download.State.NOT_DOWNLOADED
                    downloadInfo.download = null
                } else {
                    if (chapter.bookmark && !preferences.removeBookmarkedChapters().get()) {
                        return@apply
                    }
                    status = Download.State.NOT_DOWNLOADED
                    download = null
                }
            }

            view?.showLists(recentItems, true)
        }
    }

    /**
     * Get date as time key
     *
     * @param date desired date
     * @return date as time key
     */
    private fun getMapKey(date: Long): Date {
        val cal = Calendar.getInstance()
        cal.time = Date(date)
        cal[Calendar.HOUR_OF_DAY] = 0
        cal[Calendar.MINUTE] = 0
        cal[Calendar.SECOND] = 0
        cal[Calendar.MILLISECOND] = 0
        return cal.time
    }

    /**
     * Downloads the given list of chapters with the manager.
     * @param chapter the chapter to download.
     */
    fun downloadChapter(
        manga: Manga,
        chapter: Chapter,
    ) {
        downloadManager.downloadChapters(manga, listOf(chapter))
    }

    fun startDownloadChapterNow(chapter: Chapter) {
        downloadManager.startDownloadNow(chapter)
    }

    /**
     * Mark the selected chapter list as read/unread.
     * @param read whether to mark chapters as read or unread.
     */
    fun markChapterRead(
        chapter: Chapter,
        read: Boolean,
        lastRead: Int? = null,
        pagesLeft: Int? = null,
    ) {
        presenterScope.launch(Dispatchers.IO) {
            chapter.apply {
                this.read = read
                if (!read) {
                    last_page_read = lastRead ?: 0
                    if (lastRead == null) {
                        last_page_scroll_fraction = 0f
                    }
                    pages_left = pagesLeft ?: 0
                }
            }
            db.updateChaptersProgress(listOf(chapter)).executeAsBlocking()
            if (read) {
                chapter.manga_id?.let { mangaId ->
                    val series = db.getManga(mangaId).executeAsBlocking()
                    categoryAutoMoveEngine.applyIfNeeded(db, series)
                }
            }
            withUIContext {
                getRecents()
            }
        }
    }

    fun markChaptersRead(
        entries: List<Pair<Manga, Chapter>>,
        read: Boolean,
    ) {
        if (entries.isEmpty()) return
        presenterScope.launch(Dispatchers.IO) {
            val chapters =
                entries.map { (_, chapter) ->
                    chapter.apply {
                        this.read = read
                        if (!read) {
                            last_page_read = 0
                            last_page_scroll_fraction = 0f
                            pages_left = 0
                        }
                    }
                }
            db.updateChaptersProgress(chapters).executeAsBlocking()
            if (read) {
                entries.distinctBy { it.first.id }.forEach { (series, _) ->
                    categoryAutoMoveEngine.applyIfNeeded(db, series)
                }
            }
            if (read && preferences.removeAfterMarkedAsRead()) {
                val sourceManager = AppGraph.get().sourceManager
                entries.groupBy { it.first.id }.values.forEach { group ->
                    val manga = group.first().first
                    val source = sourceManager.getOrStub(manga.source)
                    downloadManager.deleteChapters(group.map { it.second }, manga, source, false)
                }
            }
            withUIContext {
                getRecents()
            }
        }
    }

    fun bookmarkChapters(
        chapters: List<Chapter>,
        bookmarked: Boolean,
    ) {
        if (chapters.isEmpty()) return
        presenterScope.launch(Dispatchers.IO) {
            chapters.forEach { it.bookmark = bookmarked }
            db.updateChaptersProgress(chapters).executeAsBlocking()
            withUIContext {
                getRecents()
            }
        }
    }

    fun downloadChapters(entries: List<Pair<Manga, Chapter>>) {
        if (entries.isEmpty()) return
        presenterScope.launch(Dispatchers.IO) {
            entries.groupBy { it.first.id }.values.forEach { group ->
                val manga = group.first().first
                downloadManager.downloadChapters(manga, group.map { it.second })
            }
        }
    }

    fun deleteChapters(entries: List<Pair<Manga, Chapter>>) {
        if (entries.isEmpty()) return
        val sourceManager = AppGraph.get().sourceManager
        presenterScope.launch(Dispatchers.IO) {
            entries.groupBy { it.first.id }.values.forEach { group ->
                val manga = group.first().first
                val source = sourceManager.getOrStub(manga.source)
                downloadManager.deleteChapters(group.map { it.second }, manga, source, true)
            }
            val deletedIds = entries.mapNotNull { it.second.id }.toSet()
            val removeBookmarked = preferences.removeBookmarkedChapters().get()
            recentItems.forEach { item ->
                if (item.chapter.id in deletedIds && (!item.chapter.bookmark || removeBookmarked)) {
                    item.status = Download.State.NOT_DOWNLOADED
                    item.download = null
                }
                item.mch.extraChapters.forEach { extra ->
                    if (extra.id in deletedIds && (!extra.bookmark || removeBookmarked)) {
                        item.downloadInfo.find { it.chapterId == extra.id }?.apply {
                            status = Download.State.NOT_DOWNLOADED
                            download = null
                        }
                    }
                }
            }
            withContext(Dispatchers.Main) {
                view?.showLists(recentItems, true)
            }
        }
    }

    // History

    /**
     * Reset last read of chapter to 0L
     * @param history history belonging to chapter
     */
    fun removeFromHistory(history: History) {
        presenterScope.launchIO {
            history.last_read = 0L
            history.time_read = 0L
            db.upsertHistoryLastRead(history).executeAsBlocking()
            withUIContext {
                getRecents()
            }
        }
    }

    /**
     * Removes all chapters belonging to manga from history.
     * @param mangaId id of manga
     */
    fun removeAllFromHistory(mangaId: Long) {
        presenterScope.launchIO {
            val history = db.getHistoryByMangaId(mangaId).executeAsBlocking()
            history.forEach {
                it.last_read = 0L
                it.time_read = 0L
            }
            db.upsertHistoryLastRead(history).executeAsBlocking()
            withUIContext {
                getRecents()
            }
        }
    }

    fun requestNext() {
        if (!isLoading) {
            isLoading = true
            getRecents(true)
        }
    }

    fun deleteAllHistory() {
        presenterScope.launchIO {
            db.deleteHistory().executeAsBlocking()
            withUIContext {
                view?.activity?.toast(R.string.clear_history_completed)
                getRecents()
            }
        }
    }

    enum class GroupType {
        BySeries,
        ByWeek,
        ByDay,
        Never,
        ;

        val isByTime get() = this == ByWeek || this == ByDay
    }

    companion object {
        private var lastRecents: List<RecentMangaItem>? = null
        private var lastRecentsType: RecentsViewType? = null

        fun onLowMemory() {
            lastRecents = null
            lastRecentsType = null
        }

        const val ENDLESS_LIMIT = 50
        const val SHORT_LIMIT = 25

        suspend fun getRecentManga(
            includeRead: Boolean = false,
            customAmount: Int = 0,
        ): List<Pair<Manga, Long>> {
            val presenter = RecentsPresenter()
            presenter.viewType = RecentsViewType.UngroupedAll
            presenter.runRecents(
                updatePageCount = customAmount > 0,
                limit = (customAmount * 1.5).roundToInt(),
                includeReadAnyway = includeRead,
            )
            return presenter.recentItems
                .filter { it.mch.manga.id != null }
                .map { it.mch.manga to it.mch.history.last_read }
        }
    }
}
