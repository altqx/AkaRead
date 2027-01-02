package app.akaread.ui.manga

import android.net.Uri
import android.os.Environment
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import app.akaread.R
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.Track
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.model.Download
import app.akaread.data.download.model.DownloadQueue
import app.akaread.data.image.coil.removeCoverFromMemory
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.EnhancedTrackService
import app.akaread.data.track.TrackService
import app.akaread.data.track.autoBindSourceTrackers
import app.akaread.data.track.model.AutoTrackState
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.source.SourceNotFoundException
import app.akaread.source.getExtension
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.base.presenter.BaseCoroutinePresenter
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.ui.manga.compose.formatLanguageDisplayName
import app.akaread.ui.manga.track.TrackItem
import app.akaread.ui.manga.track.TrackingBottomSheet
import app.akaread.ui.reader.viewer.ChapterGap
import app.akaread.ui.reader.viewer.chapterGaps
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.library.smart.CategoryAutoMoveEngine
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.chapter.ScanlatorPriorityEngine
import app.akaread.util.chapter.ChapterSort
import app.akaread.util.chapter.ChapterUtil
import app.akaread.util.chapter.isRestricted
import kotlinx.coroutines.CancellationException
import app.akaread.util.chapter.syncChaptersWithSource
import app.akaread.util.chapter.syncChaptersWithTrackServiceTwoWay
import app.akaread.util.chapter.updateTrackChapterMarkedAsRead
import app.akaread.util.filterNewChaptersForDownload
import app.akaread.util.isLocal
import app.akaread.util.lang.trimOrNull
import app.akaread.util.manga.FetchInterval
import app.akaread.util.manga.MangaShortcutManager
import app.akaread.util.manga.ReleaseSchedule
import app.akaread.util.shouldDownloadNewChapters
import app.akaread.util.storage.DiskUtil
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.withUIContext
import app.akaread.widget.TriStateCheckBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.Locale

class MangaDetailsPresenter(
    val manga: Manga,
    @field:Volatile
    var source: Source,
    val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    val coverCache: CoverCache = AppGraph.get().coverCache,
    val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    chapterFilter: ChapterFilter = AppGraph.get().chapterFilter,
) : BaseCoroutinePresenter<MangaDetailsController>(),
    DownloadQueue.DownloadListener {
    private val customMangaManager: CustomMangaManager by fromAppGraph { it.customMangaManager }
    private val mangaShortcutManager: MangaShortcutManager by fromAppGraph { it.mangaShortcutManager }
    private val categoryAutoMoveEngine: CategoryAutoMoveEngine by fromAppGraph { it.categoryAutoMoveEngine }
    private val mergedSeriesManager: MergedSeriesManager by fromAppGraph { it.mergedSeriesManager }
    val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    private val chapterSort = ChapterSort(manga, chapterFilter, preferences)
    val extension
        get() = (source as? HttpSource)?.getExtension()

    var isLockedFromSearch = false
    var hasRequested = false
    var isLoading = false

    @Volatile
    var scrollType = 0

    private val chaptersMutex = Mutex()

    private val loggedServices by lazy { AppGraph.get().trackManager.services.filter { it.isLogged } }
    private var tracks = emptyList<Track>()

    var trackList: List<TrackItem> = emptyList()

    @Volatile
    var chapters: List<ChapterItem> = emptyList()
        private set

    @Volatile
    private var chaptersById: Map<Long, ChapterItem> = emptyMap()

    fun chapterById(id: Long): ChapterItem? = chaptersById[id]

    private fun setVisibleChapters(next: List<ChapterItem>) {
        chaptersById = indexChaptersById(next)
        chapters = next
    }

    @Volatile
    internal var missingChapters: List<ChapterGap> = emptyList()
        private set

    @Volatile
    var allChapters: List<ChapterItem> = emptyList()
        private set

    var allHistory: List<History> = emptyList()
        private set

    val headerItem by lazy {
        MangaHeaderItem(
            manga,
            view?.fromCatalogue == true && preferences.expandSourceMangaDescription().get(),
        )
    }
    var tabletChapterHeaderItem: MangaHeaderItem? = null

    @Volatile
    var allChapterScanlators: Set<String> = emptySet()

    @Volatile
    var availableChapterLanguages: List<String> = emptyList()
        private set

    @Volatile
    var selectedChapterLanguages: Set<String> = emptySet()
        private set

    sealed interface RelatedLoadState {
        data object Hidden : RelatedLoadState

        data object Loading : RelatedLoadState

        data class Loaded(
            val items: List<RelatedMangaEntry>,
        ) : RelatedLoadState
    }

    data class RelatedMangaEntry(
        val sourceManga: SManga,
        val displayManga: Manga,
        val inLibrary: Boolean,
    )

    private var relatedLoader: (suspend () -> List<SManga>)? = null
    private var relatedJob: Job? = null
    var relatedState: RelatedLoadState = RelatedLoadState.Hidden
        private set

    fun onFirstLoad() {
        val controller = view ?: return
        headerItem.isTablet = controller.isTablet
        if (controller.isTablet) {
            tabletChapterHeaderItem = MangaHeaderItem(manga, false)
            tabletChapterHeaderItem?.isChapterHeader = true
        }
        isLockedFromSearch =
            controller.shouldLockIfNeeded &&
            SecureActivityDelegate.shouldBeLocked()
        headerItem.isLocked = isLockedFromSearch
        downloadManager.addListener(this)
        LibraryUpdateJob.updateFlow
            .filter { it == manga.id }
            .onEach { fetchChapters() }
            .launchIn(presenterScope)
        val needsRemoteRefresh = manga.isLocal() || !manga.initialized
        if (!manga.isLocal() && !manga.initialized) {
            isLoading = true
            controller.setRefresh(true)
            controller.updateHeader()
        }
        presenterScope.launch {
            tracks = withContext(Dispatchers.IO) { db.getTracks(manga).executeAsBlocking() }
            setTrackItems()
            if (needsRemoteRefresh) {
                ensureSourceLoaded()
                refreshAll()
            } else {
                getChapters()
                withContext(Dispatchers.Main) { view?.updateChapters(this@MangaDetailsPresenter.chapters) }
                getHistory()
                ensureSourceLoaded()
                probeRelatedMangaIfSupported()
            }
            refreshTracking(false)
        }
        if (!downloadManager.isCacheInitialized) {
            presenterScope.launch {
                downloadManager.awaitDownloadCacheReady()
                if (refreshChapterDownloadStatuses()) {
                    withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        downloadManager.removeListener(this)
    }

    fun fetchChapters(andTracking: Boolean = true) {
        presenterScope.launch {
            getChapters()
            if (andTracking) fetchTracks()
            withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
            getHistory()
        }
    }

    suspend fun getChaptersNow(): List<ChapterItem> = getChapters()

    private fun filterSelectedLanguages(
        selected: Set<String>,
        availableNormalized: Set<String>,
    ): Set<String> =
        if (selected.isEmpty()) {
            selected
        } else {
            selected.filterTo(mutableSetOf()) {
                it.replace('_', '-').lowercase(Locale.ROOT) in availableNormalized
            }
        }

    private suspend fun getChapters(): List<ChapterItem> =
        chaptersMutex.withLock {
            val loadedChapters = db.getChapters(manga).executeOnIO().map { it.toModel() }

            setDownloadedChapters(loadedChapters)
            val scanlators = loadedChapters.flatMap { ChapterUtil.scanlatorsOrUnknown(it.chapter.scanlator) }.toSet()
            val availableLanguages = ChapterFilter.availableLanguages(loadedChapters.map { it.chapter })
            val availableNormalized =
                availableLanguages.mapTo(mutableSetOf()) { it.replace('_', '-').lowercase(Locale.ROOT) }
            val showMissingWarnings = preferences.showChapterMissingWarnings().get()
            val sortDesc = sortDescending()
            val computedScrollType =
                if (isLockedFromSearch) scrollType else computeScrollType(loadedChapters)
            val initialFilteredSelected = filterSelectedLanguages(selectedChapterLanguages, availableNormalized)
            val initialVisible = applyChapterFilters(loadedChapters, initialFilteredSelected)
            val initialChaptersById = indexChaptersById(initialVisible)
            val initialMissing =
                if (showMissingWarnings) {
                    chapterGaps(initialVisible, loadedChapters.size, sortDesc)
                } else {
                    emptyList()
                }

            withContext(Dispatchers.Main.immediate) {
                val filteredSelected = filterSelectedLanguages(selectedChapterLanguages, availableNormalized)
                val visible =
                    if (filteredSelected == initialFilteredSelected) {
                        initialVisible
                    } else {
                        applyChapterFilters(loadedChapters, filteredSelected)
                    }
                val visibleById =
                    if (visible === initialVisible) {
                        initialChaptersById
                    } else {
                        indexChaptersById(visible)
                    }
                val missing =
                    if (visible === initialVisible) {
                        initialMissing
                    } else if (showMissingWarnings) {
                        chapterGaps(visible, loadedChapters.size, sortDesc)
                    } else {
                        emptyList()
                    }
                allChapterScanlators = scanlators
                availableChapterLanguages = availableLanguages
                selectedChapterLanguages = filteredSelected
                allChapters = loadedChapters
                scrollType = computedScrollType
                chaptersById = visibleById
                chapters = visible
                missingChapters = missing
                visible
            }
        }

    private suspend fun refreshChapterDownloadStatuses(): Boolean =
        chaptersMutex.withLock {
            val currentChapters = allChapters
            if (currentChapters.isEmpty()) return@withLock false
            setDownloadedChapters(currentChapters)
            val showMissingWarnings = preferences.showChapterMissingWarnings().get()
            val sortDesc = sortDescending()
            val computedScrollType =
                if (isLockedFromSearch) scrollType else computeScrollType(currentChapters)
            val selectedSnapshot = selectedChapterLanguages
            val initialVisible = applyChapterFilters(currentChapters, selectedSnapshot)
            val initialChaptersById = indexChaptersById(initialVisible)
            val initialMissing =
                if (showMissingWarnings) {
                    chapterGaps(initialVisible, currentChapters.size, sortDesc)
                } else {
                    emptyList()
                }

            withContext(Dispatchers.Main.immediate) {
                val latestSelected = selectedChapterLanguages
                val visible =
                    if (latestSelected == selectedSnapshot) {
                        initialVisible
                    } else {
                        applyChapterFilters(currentChapters, latestSelected)
                    }
                val visibleById =
                    if (visible === initialVisible) {
                        initialChaptersById
                    } else {
                        indexChaptersById(visible)
                    }
                val missing =
                    if (visible === initialVisible) {
                        initialMissing
                    } else if (showMissingWarnings) {
                        chapterGaps(visible, currentChapters.size, sortDesc)
                    } else {
                        emptyList()
                    }
                scrollType = computedScrollType
                chaptersById = visibleById
                chapters = visible
                missingChapters = missing
            }
            true
        }

    private fun getHistory() {
        presenterScope.launchIO {
            allHistory = manga.id?.let { db.getHistoryByMangaId(it).executeAsBlocking() }.orEmpty()
        }
    }

    /**
     * Finds and assigns the list of downloaded chapters.
     *
     * @param chapters the list of chapter from the database.
     */
    private fun setDownloadedChapters(chapters: List<ChapterItem>) {
        val hasQueue = downloadManager.hasQueue()
        val cacheInitialized = downloadManager.isCacheInitialized
        for (chapter in chapters) {
            if (downloadManager.isChapterDownloaded(chapter, manga)) {
                chapter.download = null
                chapter.status = Download.State.DOWNLOADED
            } else if (hasQueue) {
                val download = downloadManager.getChapterDownloadOrNull(chapter)
                chapter.download = download
                chapter.status = download?.status ?: Download.State.default
            } else if (!cacheInitialized) {
                chapter.download = null
                chapter.status = Download.State.PENDING
            } else {
                chapter.download = null
                chapter.status = Download.State.NOT_DOWNLOADED
            }
        }
    }

    override fun updateDownload(download: Download) {
        download.chapter.id?.let { chaptersById[it] }?.download = download
        presenterScope.launchUI {
            view?.updateChapterDownload(download)
        }
    }

    override fun updateDownloads() {
        presenterScope.launch(Dispatchers.Default) {
            getChapters()
            withContext(Dispatchers.Main) {
                view?.updateChapters(chapters)
            }
        }
    }

    /**
     * Converts a chapter from the database to an extended model, allowing to store new fields.
     */
    private fun Chapter.toModel(): ChapterItem {
        val model = ChapterItem(this, manga)
        model.isLocked = isLockedFromSearch
        return model
    }

    /**
     * Whether the sorting method is descending or ascending.
     */
    fun sortDescending() = manga.sortDescending(preferences)

    fun sortingOrder() = manga.chapterOrder(preferences)

    /**
     * Applies the view filters to the list of chapters obtained from the database.
     * @param chapterList the list of chapters from the database
     * @return an observable of the list of chapters filtered and sorted.
     */
    private fun applyChapterFilters(
        chapterList: List<ChapterItem>,
        selectedLanguages: Set<String> = selectedChapterLanguages,
    ): List<ChapterItem> {
        if (isLockedFromSearch) {
            return chapterList
        }
        val sorted = chapterSort.getChaptersSorted(chapterList)
        return if (selectedLanguages.isEmpty()) {
            sorted
        } else {
            with(ChapterFilter) {
                sorted.filterChaptersByLanguages(selectedLanguages)
            }
        }
    }

    fun getChapterUrl(chapter: Chapter): String? {
        val source = source as? HttpSource ?: return null
        val chapterUrl =
            try {
                source.getChapterUrl(chapter)
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                null
            }
        return chapterUrl.takeIf { !it.isNullOrBlank() }
            ?: try {
                source.getChapterUrl(manga, chapter)
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                null
            }
    }

    private fun computeScrollType(chapters: List<ChapterItem>): Int =
        when {
            ChapterUtil.hasMultipleVolumes(chapters) -> MULTIPLE_VOLUMES
            ChapterUtil.hasMultipleSeasons(chapters) -> MULTIPLE_SEASONS
            ChapterUtil.hasTensOfChapters(chapters) -> TENS_OF_CHAPTERS
            else -> 0
        }

    /**
     * Returns the next unread chapter or null if everything is read.
     */
    fun getNextUnreadChapter(): ChapterItem? = chapterSort.getNextUnreadChapter(chapters)

    fun anyRead(): Boolean = allChapters.any { it.read }

    fun hasBookmark(): Boolean = allChapters.any { it.bookmark }

    fun hasDownloads(): Boolean = allChapters.any { it.isDownloaded }

    fun hasChapterThumbnails(): Boolean =
        allChapters.any { !it.chapter.thumbnail?.url.isNullOrBlank() || !it.chapter.thumbnail_url.isNullOrBlank() }

    fun getUnreadChaptersSorted() =
        chapters
            .filter { !it.read && it.status == Download.State.NOT_DOWNLOADED && !it.chapter.isRestricted() }
            .distinctBy { it.name }
            .sortedWith(chapterSort.sortComparator(true))

    fun getBookmarkedChapters(): List<ChapterItem> =
        chapters.filter { it.bookmark && it.status == Download.State.NOT_DOWNLOADED && !it.chapter.isRestricted() }

    fun startDownloadingNow(chapter: Chapter) {
        downloadManager.startDownloadNow(chapter)
    }

    /**
     * Downloads the given list of chapters with the manager.
     * @param chapters the list of chapters to download.
     */
    fun downloadChapters(chapters: List<ChapterItem>) {
        downloadManager.downloadChapters(manga, chapters.filter { !it.isDownloaded && !it.chapter.isRestricted() })
    }

    /**
     * Deletes the given list of chapter.
     * @param chapter the chapter to delete.
     */
    fun deleteChapter(chapter: ChapterItem) {
        downloadManager.deleteChapters(listOf(chapter), manga, source, true)
        chapter.id?.let { chaptersById[it] }?.apply {
            if (chapter.chapter.bookmark && !preferences.removeBookmarkedChapters().get()) return@apply
            status = Download.State.QUEUE
            download = null
        }

        view?.updateChapters(this.chapters)
    }

    /**
     * Deletes the given list of chapter.
     * @param chapters the list of chapters to delete.
     */
    fun deleteChapters(
        chapters: List<ChapterItem>,
        update: Boolean = true,
        isEverything: Boolean = false,
    ) {
        launchIO {
            if (isEverything) {
                downloadManager.deleteManga(manga, source)
            } else {
                downloadManager.deleteChapters(chapters, manga, source)
            }
        }
        val removeBookmarked = isEverything || preferences.removeBookmarkedChapters().get()
        markDeletedChaptersQueued(this.chapters, chapters, removeBookmarked)

        if (update) view?.updateChapters(this.chapters)
    }

    fun refreshMangaFromDb(): Manga {
        val dbManga = db.getManga(manga.id!!).executeAsBlocking()
        manga.copyFrom(dbManga!!)
        return dbManga
    }

    private suspend fun ensureSourceLoaded(): Boolean {
        if (source !is SourceManager.StubSource || manga.isLocal()) return false
        val resolved = sourceManager.awaitOrStub(manga.source)
        if (resolved !is SourceManager.StubSource) {
            source = resolved
            setTrackItems()
            withContext(Dispatchers.Main) {
                view?.onSourceResolved(resolved)
            }
            return true
        }
        return false
    }

    /** Refresh Manga Info and Chapter List (not tracking) */
    fun refreshAll() {
        if (view?.isNotOnline() == true && !manga.isLocal()) {
            isLoading = false
            view?.setRefresh(false)
            return
        }
        presenterScope.launch {
            isLoading = true
            ensureSourceLoaded()
            var error: Throwable? = null
            val thumbnailUrl = manga.thumbnail_url
            val (networkManga, finChapters, fetchedRelated) =
                withContext(Dispatchers.IO) {
                    val existingChapters = db.getChapters(manga).executeAsBlocking()
                    val update =
                        try {
                            source.getMangaUpdate(
                                manga.copy(),
                                existingChapters,
                                fetchDetails = true,
                                fetchChapters = true,
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            if (t is VirtualMachineError && t !is StackOverflowError) throw t
                            error = t
                            null
                        }
                    if (update == null) {
                        Triple(null, emptyList(), null)
                    } else {
                        val fetchedManga =
                            try {
                                update.getManga()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                                error = t
                                null
                            }
                        val fetchedChapters =
                            try {
                                update.getChapters()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                                if (error == null) error = t
                                emptyList()
                            }
                        Triple(fetchedManga, fetchedChapters, update.related)
                    }
                }

            var shouldAutoBindTrackers = false
            if (networkManga != null) {
                manga.copyFrom(networkManga)
                manga.initialized = true

                if (thumbnailUrl != networkManga.thumbnail_url) {
                    coverCache.deleteFromCache(thumbnailUrl)
                }
                db.insertManga(manga).executeAsBlocking()
                shouldAutoBindTrackers = manga.favorite && manga.trackers.isNotEmpty()

                launchIO {
                    val request =
                        ImageRequest
                            .Builder(preferences.context)
                            .data(manga)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .diskCachePolicy(CachePolicy.WRITE_ONLY)
                            .build()

                    if (preferences.context.imageLoader.execute(request) is SuccessResult) {
                        preferences.context.imageLoader.removeCoverFromMemory(manga)
                        withContext(Dispatchers.Main) {
                            view?.setPaletteColor()
                        }
                    }
                }
            }
            if (finChapters.isNotEmpty()) {
                val newChapters = syncChaptersWithSource(db, finChapters, manga, source)
                if (newChapters.first.isNotEmpty()) {
                    if (manga.shouldDownloadNewChapters(db, preferences)) {
                        val chaptersToDownload =
                            manga.filterNewChaptersForDownload(
                                newChapters.first.sortedBy { it.chapter_number },
                                db,
                                preferences,
                            )
                        if (chaptersToDownload.isNotEmpty()) {
                            downloadChapters(chaptersToDownload.map { it.toModel() })
                        }
                    }
                    view?.view?.context?.let { mangaShortcutManager.updateShortcuts(it) }
                }
                if (newChapters.second.isNotEmpty()) {
                    val removedChapters =
                        filterRemovedDownloadedChapters(
                            visibleChapters = this@MangaDetailsPresenter.chapters,
                            removedChapters = newChapters.second,
                        )
                    if (removedChapters.isNotEmpty()) {
                        withContext(Dispatchers.Main) {
                            view?.showChaptersRemovedPopup(
                                removedChapters,
                            )
                        }
                    }
                }
                getChapters()
            }
            if (shouldAutoBindTrackers) {
                presenterScope.launchIO {
                    val boundCount =
                        autoBindSourceTrackers(
                            manga = manga,
                            db = db,
                            trackManager = AppGraph.get().trackManager,
                            preferences = preferences,
                        )
                    if (boundCount > 0) {
                        fetchTracks()
                    }
                }
            }
            isLoading = false
            if (error == null) {
                withContext(Dispatchers.Main) {
                    view?.updateChapters(this@MangaDetailsPresenter.chapters)
                }
            } else {
                withContext(Dispatchers.Main) {
                    view?.showError(
                        trimException(error),
                    )
                }
                return@launch
            }
            if (fetchedRelated != null) {
                loadRelatedManga(fetchedRelated)
            }
            getHistory()
        }
    }

    private fun probeRelatedMangaIfSupported() {
        val httpSource = source as? HttpSource ?: return
        if (!httpSource.overridesGetMangaUpdate || manga.isLocal()) return
        if (view?.isNotOnline(showSnackbar = false) == true) return
        presenterScope.launch(Dispatchers.IO) {
            val related =
                try {
                    httpSource
                        .getMangaUpdate(
                            manga.copy(),
                            allChapters.map { it.chapter },
                            fetchDetails = false,
                            fetchChapters = false,
                        ).related
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (t is VirtualMachineError && t !is StackOverflowError) throw t
                    null
                }
            if (related != null) {
                loadRelatedManga(related)
            }
        }
    }

    private fun loadRelatedManga(loader: suspend () -> List<SManga>) {
        relatedLoader = loader
        relatedJob?.cancel()
        relatedState = RelatedLoadState.Loading
        presenterScope.launch(Dispatchers.Main) {
            view?.updateRelatedManga()
        }
        relatedJob =
            presenterScope.launch(Dispatchers.IO) {
                val entries =
                    try {
                        loader()
                            .distinctBy { it.url }
                            .filter { it.url != manga.url }
                            .map { sManga ->
                                val dbManga = db.getManga(sManga.url, source.id).executeAsBlocking()
                                val displayManga =
                                    dbManga ?: Manga.create(sManga.url, sManga.title, source.id).apply {
                                        copyFrom(sManga)
                                    }
                                RelatedMangaEntry(
                                    sourceManga = sManga,
                                    displayManga = displayManga,
                                    inLibrary = dbManga?.favorite == true,
                                )
                            }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        if (t is VirtualMachineError && t !is StackOverflowError) throw t
                        emptyList()
                    }
                relatedState =
                    if (entries.isNotEmpty()) {
                        RelatedLoadState.Loaded(entries)
                    } else {
                        RelatedLoadState.Hidden
                    }
                withContext(Dispatchers.Main) {
                    view?.updateRelatedManga()
                }
            }
    }

    fun findRelatedSourceManga(url: String): SManga? =
        (relatedState as? RelatedLoadState.Loaded)
            ?.items
            ?.firstOrNull { it.sourceManga.url == url }
            ?.sourceManga

    suspend fun openRelatedManga(sManga: SManga): Manga =
        withContext(Dispatchers.IO) {
            var localManga = db.getManga(sManga.url, source.id).executeAsBlocking()
            if (localManga == null) {
                val newManga = Manga.create(sManga.url, sManga.title, source.id)
                newManga.copyFrom(sManga)
                val result = db.insertManga(newManga).executeAsBlocking()
                newManga.id = result.insertedId()
                localManga = newManga
            } else if (localManga.title.isBlank()) {
                localManga.title = sManga.title
                db.insertManga(localManga).executeAsBlocking()
            } else if (!localManga.favorite) {
                localManga.title = sManga.title
                val thumbnailUrl = sManga.thumbnail_url
                if (!thumbnailUrl.isNullOrBlank() && thumbnailUrl != localManga.thumbnail_url) {
                    localManga.thumbnail_url = thumbnailUrl
                    db.updateMangaThumbnail(localManga).executeAsBlocking()
                }
            }
            localManga
        }

    /**
     * Requests an updated list of chapters from the source.
     */
    fun fetchChaptersFromSource() {
        hasRequested = true
        isLoading = true

        presenterScope.launch(Dispatchers.IO) {
            try {
                ensureSourceLoaded()
                val existingChapters = db.getChapters(manga).executeAsBlocking()
                val chapters =
                    source
                        .getMangaUpdate(
                            manga,
                            existingChapters,
                            fetchDetails = false,
                            fetchChapters = true,
                        ).getChapters()
                syncChaptersWithSource(db, chapters, manga, source)

                getChapters()
                isLoading = false
                withContext(Dispatchers.Main) {
                    view?.updateChapters(this@MangaDetailsPresenter.chapters)
                }
                getHistory()
            } catch (e: CancellationException) {
                isLoading = false
                throw e
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                isLoading = false
                withContext(Dispatchers.Main) {
                    view?.showError(trimException(t))
                }
            }
        }
    }

    private fun trimException(e: Throwable): String =
        (
            if (e !is SourceNotFoundException &&
                e.message?.contains(": ") == true
            ) {
                e.message
                    ?.split(": ")
                    ?.drop(1)
                    ?.joinToString(": ")
            } else {
                e.message
            }
        ) ?: view?.view?.context?.getString(R.string.unknown_error) ?: ""

    /**
     * Bookmarks the given list of chapters.
     * @param selectedChapters the list of chapters to bookmark.
     */
    fun bookmarkChapters(
        selectedChapters: List<ChapterItem>,
        bookmarked: Boolean,
    ) {
        presenterScope.launch(Dispatchers.IO) {
            selectedChapters.forEach {
                it.bookmark = bookmarked
            }
            db.updateChaptersProgress(selectedChapters).executeAsBlocking()
            getChapters()
            withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
        }
    }

    /**
     * Mark the selected chapter list as read/unread.
     * @param selectedChapters the list of selected chapters.
     * @param read whether to mark chapters as read or unread.
     */
    fun markChaptersRead(
        selectedChapters: List<ChapterItem>,
        read: Boolean,
        deleteNow: Boolean = true,
        lastRead: Int? = null,
        pagesLeft: Int? = null,
    ) {
        presenterScope.launch(Dispatchers.IO) {
            selectedChapters.forEach {
                it.read = read
                if (!read) {
                    it.last_page_read = lastRead ?: 0
                    if (lastRead == null) {
                        it.last_page_scroll_fraction = 0f
                    }
                    it.pages_left = pagesLeft ?: 0
                }
            }
            db.updateChaptersProgress(selectedChapters).executeAsBlocking()
            if (preferences.syncReadAcrossDuplicateChapters().get()) {
                val peerChapters = db.getChapters(manga).executeAsBlocking().toMutableList()
                val mergedConfig = mergedSeriesManager.findConfigContaining(manga.url, manga.source)
                if (mergedConfig != null && mergedConfig.settings.syncReadAcrossMerged) {
                    val linkedTargets =
                        buildList {
                            add(mergedConfig.primaryUrl to mergedConfig.primarySourceId)
                            mergedConfig.references.forEach { add(it.url to it.sourceId) }
                        }
                    linkedTargets.forEach { (url, sourceId) ->
                        if (url == manga.url && sourceId == manga.source) return@forEach
                        val linkedManga = db.getManga(url, sourceId).executeAsBlocking() ?: return@forEach
                        peerChapters += db.getChapters(linkedManga).executeAsBlocking()
                    }
                }
                val syncedDuplicates =
                    ScanlatorPriorityEngine.syncReadFlagsAcrossDuplicates(
                        updatedChapters = selectedChapters,
                        allSeriesChapters = peerChapters,
                    )
                if (syncedDuplicates.isNotEmpty()) {
                    db.updateChaptersProgress(syncedDuplicates).executeAsBlocking()
                }
            }
            if (read) {
                categoryAutoMoveEngine.applyIfNeeded(db, manga)
            }
            if (read && deleteNow && preferences.removeAfterMarkedAsRead()) {
                deleteChapters(selectedChapters, false)
            }
            getChapters()
            withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
            if (read && deleteNow) {
                handleTrackOnMarkRead(selectedChapters)
            }
        }
    }

    fun onChaptersMarkedReadForTracking(selectedChapters: List<ChapterItem>) {
        presenterScope.launch {
            handleTrackOnMarkRead(selectedChapters)
        }
    }

    suspend fun handleTrackOnMarkRead(selectedChapters: List<ChapterItem>) {
        val latestReadChapter = selectedChapters.maxByOrNull { it.chapter_number }?.chapter ?: return
        when (preferences.autoUpdateTrackOnMarkRead().get()) {
            AutoTrackState.NEVER -> return
            AutoTrackState.ALWAYS -> {
                updateTrackChapterMarkedAsRead(db, preferences, latestReadChapter, manga.id) {
                    fetchTracks()
                }
            }
            AutoTrackState.ASK -> {
                val mangaId = manga.id ?: return
                val chapterNumber = latestReadChapter.chapter_number
                if (chapterNumber <= 0f) return
                val shouldPrompt =
                    withContext(Dispatchers.IO) {
                        val trackManager = AppGraph.get().trackManager
                        db.getTracks(mangaId).executeAsBlocking().any { track ->
                            val service = trackManager.getService(track.sync_id)
                            service != null && service.isLogged && chapterNumber > track.last_chapter_read
                        }
                    }
                if (shouldPrompt) {
                    withContext(Dispatchers.Main) {
                        view?.showTrackUpdatePrompt(latestReadChapter)
                    }
                }
            }
        }
    }

    /**
     * Sets the sorting order and requests an UI update.
     */
    fun setSortOrder(
        sort: Int,
        descend: Boolean,
    ) {
        manga.setChapterOrder(sort, if (descend) Manga.CHAPTER_SORT_DESC else Manga.CHAPTER_SORT_ASC)
        if (mangaSortMatchesDefault()) {
            manga.setSortToGlobal()
        }
        asyncUpdateMangaAndChapters()
    }

    fun setGlobalChapterSort(
        sort: Int,
        descend: Boolean,
        applyToAll: Boolean = false,
    ) {
        preferences.sortChapterOrder().set(sort)
        preferences.chaptersDescAsDefault().set(descend)
        if (applyToAll) {
            manga.chapter_flags = Manga.mergeChapterSortFlags(manga.chapter_flags, sort, descend)
            presenterScope.launch {
                withContext(Dispatchers.IO) {
                    db.inTransaction {
                        val favorites = db.getFavoriteMangas().executeAsBlocking()
                        favorites.forEach {
                            it.chapter_flags = Manga.mergeChapterSortFlags(it.chapter_flags, sort, descend)
                        }
                        if (favorites.isNotEmpty()) {
                            db.updateChapterFlags(favorites).executeAsBlocking()
                        }
                        if (manga.id != null && !manga.favorite) {
                            db.updateChapterFlags(manga).executeAsBlocking()
                        }
                    }
                }
                getChapters()
                withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
            }
        } else {
            manga.setSortToGlobal()
            asyncUpdateMangaAndChapters()
        }
    }

    fun mangaSortMatchesDefault(): Boolean =
        (
            manga.sortDescending == preferences.chaptersDescAsDefault().get() &&
                manga.sorting == preferences.sortChapterOrder().get()
        ) ||
            !manga.usesLocalSort

    fun mangaFilterMatchesDefault(): Boolean =
        manga.readFilter(preferences) == preferences.filterChapterByRead().get() &&
            manga.downloadedFilter(preferences) == preferences.filterChapterByDownloaded().get() &&
            manga.bookmarkedFilter(preferences) == preferences.filterChapterByBookmarked().get() &&
            manga.accessFilter(preferences) == preferences.filterChapterByAccess().get() &&
            manga.hideChapterTitle(preferences) == preferences.hideChapterTitlesByDefault().get() &&
            manga.showChapterThumbnails(preferences) == preferences.showChapterThumbnailsByDefault().get()

    fun resetSortingToDefault() {
        manga.setSortToGlobal()
        asyncUpdateMangaAndChapters()
    }

    /**
     * Removes all filters and requests an UI update.
     */
    fun setFilters(
        unread: TriStateCheckBox.State,
        downloaded: TriStateCheckBox.State,
        bookmarked: TriStateCheckBox.State,
        access: TriStateCheckBox.State = TriStateCheckBox.State.UNCHECKED,
    ) {
        manga.readFilter =
            when (unread) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_UNREAD
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_READ
                else -> Manga.SHOW_ALL
            }
        manga.downloadedFilter =
            when (downloaded) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_DOWNLOADED
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_NOT_DOWNLOADED
                else -> Manga.SHOW_ALL
            }
        manga.bookmarkedFilter =
            when (bookmarked) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_BOOKMARKED
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_NOT_BOOKMARKED
                else -> Manga.SHOW_ALL
            }
        manga.accessFilter =
            when (access) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_LOCKED
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_ACCESSIBLE
                else -> Manga.SHOW_ALL
            }
        manga.setFilterToLocal()
        if (mangaFilterMatchesDefault()) {
            manga.setFilterToGlobal()
        }
        asyncUpdateMangaAndChapters()
    }

    /**
     * Sets the active display mode.
     * @param hide set title to hidden
     */
    fun hideTitle(hide: Boolean) {
        manga.displayMode = if (hide) Manga.CHAPTER_DISPLAY_NUMBER else Manga.CHAPTER_DISPLAY_NAME
        manga.setFilterToLocal()
        if (mangaFilterMatchesDefault()) {
            manga.setFilterToGlobal()
        }
        db.updateChapterFlags(manga).executeAsBlocking()
        view?.refreshAdapter()
    }

    fun setShowChapterThumbnails(show: Boolean) {
        manga.setShowChapterThumbnails(show, preferences)
        db.updateChapterFlags(manga).executeAsBlocking()
        view?.refreshAdapter()
    }

    fun toggleChapterLanguage(language: String) {
        val normalized = language.trim().replace('_', '-').lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return
        selectedChapterLanguages =
            if (selectedChapterLanguages.any { it.replace('_', '-').lowercase(Locale.ROOT) == normalized }) {
                selectedChapterLanguages.filterNotTo(mutableSetOf()) {
                    it.replace('_', '-').lowercase(Locale.ROOT) == normalized
                }
            } else {
                selectedChapterLanguages + language
            }
        applyChapterFiltersAndNotify()
    }

    fun clearChapterLanguageFilter() {
        if (selectedChapterLanguages.isEmpty()) return
        selectedChapterLanguages = emptySet()
        applyChapterFiltersAndNotify()
    }

    private fun applyChapterFiltersAndNotify() {
        val currentChapters = allChapters
        if (!isLockedFromSearch) {
            scrollType = computeScrollType(currentChapters)
        }
        val visible = applyChapterFilters(currentChapters, selectedChapterLanguages)
        setVisibleChapters(visible)
        missingChapters =
            if (preferences.showChapterMissingWarnings().get()) {
                chapterGaps(visible, currentChapters.size, sortDescending())
            } else {
                emptyList()
            }
        view?.updateChapters(visible)
    }

    fun resetFilterToDefault() {
        selectedChapterLanguages = emptySet()
        manga.setFilterToGlobal()
        asyncUpdateMangaAndChapters()
    }

    fun setGlobalChapterFilters(
        unread: TriStateCheckBox.State,
        downloaded: TriStateCheckBox.State,
        bookmarked: TriStateCheckBox.State,
        access: TriStateCheckBox.State = TriStateCheckBox.State.UNCHECKED,
        applyToAll: Boolean = false,
    ) {
        val readFlag =
            when (unread) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_UNREAD
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_READ
                else -> Manga.SHOW_ALL
            }
        val downloadedFlag =
            when (downloaded) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_DOWNLOADED
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_NOT_DOWNLOADED
                else -> Manga.SHOW_ALL
            }
        val bookmarkedFlag =
            when (bookmarked) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_BOOKMARKED
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_NOT_BOOKMARKED
                else -> Manga.SHOW_ALL
            }
        val accessFlag =
            when (access) {
                TriStateCheckBox.State.CHECKED -> Manga.CHAPTER_SHOW_LOCKED
                TriStateCheckBox.State.IGNORE -> Manga.CHAPTER_SHOW_ACCESSIBLE
                else -> Manga.SHOW_ALL
            }
        val hideTitles = manga.hideChapterTitle(preferences)
        val showThumbnails = manga.showChapterThumbnails(preferences)
        preferences.filterChapterByRead().set(readFlag)
        preferences.filterChapterByDownloaded().set(downloadedFlag)
        preferences.filterChapterByBookmarked().set(bookmarkedFlag)
        preferences.filterChapterByAccess().set(accessFlag)
        preferences.hideChapterTitlesByDefault().set(hideTitles)
        preferences.showChapterThumbnailsByDefault().set(showThumbnails)
        if (applyToAll) {
            manga.chapter_flags =
                Manga.mergeChapterFilterFlags(
                    manga.chapter_flags,
                    readFlag,
                    downloadedFlag,
                    bookmarkedFlag,
                    hideTitles,
                    accessFlag,
                    showThumbnails,
                )
            presenterScope.launch {
                withContext(Dispatchers.IO) {
                    db.inTransaction {
                        val favorites = db.getFavoriteMangas().executeAsBlocking()
                        favorites.forEach {
                            it.chapter_flags =
                                Manga.mergeChapterFilterFlags(
                                    it.chapter_flags,
                                    readFlag,
                                    downloadedFlag,
                                    bookmarkedFlag,
                                    hideTitles,
                                    accessFlag,
                                    showThumbnails,
                                )
                        }
                        if (favorites.isNotEmpty()) {
                            db.updateChapterFlags(favorites).executeAsBlocking()
                        }
                        if (manga.id != null && !manga.favorite) {
                            db.updateChapterFlags(manga).executeAsBlocking()
                        }
                    }
                }
                getChapters()
                withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
            }
        } else {
            manga.setFilterToGlobal()
            asyncUpdateMangaAndChapters()
        }
    }

    private fun asyncUpdateMangaAndChapters(justChapters: Boolean = false) {
        presenterScope.launch {
            if (!justChapters) db.updateChapterFlags(manga).executeOnIO()
            getChapters()
            withContext(Dispatchers.Main) { view?.updateChapters(chapters) }
        }
    }

    fun currentFilters(): String {
        val context = view?.view?.context
        val filters = mutableListOf<String>()
        fun addRes(resId: Int?) {
            if (resId != null) {
                context?.getString(resId)?.takeIf(String::isNotEmpty)?.let(filters::add)
            }
        }
        addRes(if (manga.readFilter(preferences) == Manga.CHAPTER_SHOW_READ) R.string.read else null)
        addRes(if (manga.readFilter(preferences) == Manga.CHAPTER_SHOW_UNREAD) R.string.unread else null)
        addRes(if (manga.downloadedFilter(preferences) == Manga.CHAPTER_SHOW_DOWNLOADED) R.string.downloaded else null)
        addRes(if (manga.downloadedFilter(preferences) == Manga.CHAPTER_SHOW_NOT_DOWNLOADED) R.string.not_downloaded else null)
        addRes(if (manga.bookmarkedFilter(preferences) == Manga.CHAPTER_SHOW_BOOKMARKED) R.string.bookmarked else null)
        addRes(if (manga.bookmarkedFilter(preferences) == Manga.CHAPTER_SHOW_NOT_BOOKMARKED) R.string.not_bookmarked else null)
        addRes(if (manga.accessFilter(preferences) == Manga.CHAPTER_SHOW_LOCKED) R.string.chapter_filter_locked else null)
        addRes(if (manga.accessFilter(preferences) == Manga.CHAPTER_SHOW_ACCESSIBLE) R.string.chapter_filter_unlocked else null)
        addRes(if (manga.filtered_scanlators != null) R.string.scanlators else null)
        if (selectedChapterLanguages.isNotEmpty()) {
            filters.add(selectedChapterLanguages.joinToString(", ") { formatLanguageDisplayName(it) })
        }
        return filters.joinToString(", ")
    }

    fun setScanlatorFilter(filteredScanlators: Set<String>) {
        manga.filtered_scanlators =
            if (filteredScanlators.isEmpty()) {
                null
            } else {
                ChapterUtil.getScanlatorString(filteredScanlators)
            }
        db.updateMangaFilteredScanlators(manga).executeAsBlocking()
        if (manga.id != null) {
            val result =
                FetchInterval.calculate(
                    manga = manga,
                    chapters = allChapters.map { it.chapter },
                )
            manga.fetch_interval = result.fetchInterval
            manga.next_update = result.nextUpdate
            db.updateMangaFetchInterval(manga).executeAsBlocking()
        }
        asyncUpdateMangaAndChapters()
    }

    fun updateFetchInterval(intervalDays: Int) {
        if (manga.id == null) return
        val result =
            FetchInterval.calculateWithManualInterval(
                manga = manga,
                chapters = allChapters.map { it.chapter },
                intervalDays = intervalDays,
            )
        manga.fetch_interval = result.fetchInterval
        manga.next_update = result.nextUpdate
        db.updateMangaFetchInterval(manga).executeAsBlocking()
    }

    fun estimateReleaseSchedule(): ReleaseSchedule =
        FetchInterval.estimateSchedule(
            manga = manga,
            chapters = allChapters.map { it.chapter },
        )

    /**
     * Get user categories.
     *
     * @return List of categories, not including the default category
     */
    fun getCategories(): List<Category> = db.getCategories().executeAsBlocking()

    fun confirmDeletion() {
        launchIO {
            coverCache.deleteFromCache(manga)
            customMangaManager.saveMangaInfo(CustomMangaManager.MangaJson(manga.id!!))
            downloadManager.deleteManga(manga, source)
            asyncUpdateMangaAndChapters(true)
        }
    }

    fun shareManga() {
        val context = AppGraph.get().application

        val destDir = File(context.cacheDir, "shared_image")

        presenterScope.launchIO {
            destDir.deleteRecursively()
            val file =
                try {
                    saveCover(destDir)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e)
                    null
                }
            withUIContext {
                view?.shareManga(file)
            }
        }
    }

    fun updateManga(
        title: String?,
        author: String?,
        artist: String?,
        uri: Uri?,
        description: String?,
        tags: Array<String>?,
        status: Int?,
        seriesType: Int?,
        lang: String?,
        resetCover: Boolean = false,
    ) {
        if (manga.isLocal()) {
            manga.title = if (title.isNullOrBlank()) manga.url else title.trim()
            manga.author = author?.trimOrNull()
            manga.artist = artist?.trimOrNull()
            manga.description = description?.trimOrNull()
            val tagsString =
                tags?.joinToString(", ") { tag ->
                    tag.replaceFirstChar {
                        it.uppercase(Locale.getDefault())
                    }
                }
            manga.genre = if (tags.isNullOrEmpty()) null else tagsString?.trim()
            if (seriesType != null) {
                manga.genre =
                    setSeriesType(seriesType, manga.genre).joinToString(", ") {
                        it.replaceFirstChar { genre ->
                            genre.titlecase(Locale.getDefault())
                        }
                    }
                manga.viewer_flags = -1
                db.updateViewerFlags(manga).executeAsBlocking()
            }
            manga.status = status ?: SManga.UNKNOWN
            LocalSource(downloadManager.context).updateMangaInfo(manga, lang)
            db.updateMangaInfo(manga).executeAsBlocking()
        } else {
            var genre =
                if (!tags.isNullOrEmpty() && tags.joinToString(", ") != manga.originalGenre) {
                    tags
                        .map { tag -> tag.replaceFirstChar { it.titlecase(Locale.getDefault()) } }
                        .toTypedArray()
                } else {
                    null
                }
            if (seriesType != null) {
                genre = setSeriesType(seriesType, genre?.joinToString(", "))
                manga.viewer_flags = -1
                db.updateViewerFlags(manga).executeAsBlocking()
            }
            val manga =
                CustomMangaManager.MangaJson(
                    manga.id!!,
                    title?.trimOrNull(),
                    author?.trimOrNull(),
                    artist?.trimOrNull(),
                    description?.trimOrNull(),
                    genre,
                    if (status != this.manga.originalStatus) status else null,
                )
            customMangaManager.saveMangaInfo(manga)
        }
        if (uri != null) {
            editCoverWithStream(uri)
        } else if (resetCover) {
            coverCache.deleteCustomCover(manga)
            view?.setPaletteColor()
        }
        view?.updateHeader()
    }

    private fun setSeriesType(
        seriesType: Int,
        genres: String? = null,
    ): Array<String> {
        val tags = (genres ?: manga.genre)?.split(",")?.map { it.trim() }?.toMutableList() ?: mutableListOf()
        tags.removeAll { manga.isSeriesTag(it) }
        when (seriesType) {
            Manga.TYPE_MANGA -> tags.add("Manga")
            Manga.TYPE_MANHUA -> tags.add("Manhua")
            Manga.TYPE_MANHWA -> tags.add("Manhwa")
            Manga.TYPE_COMIC -> tags.add("Comic")
            Manga.TYPE_WEBTOON -> tags.add("Webtoon")
        }
        return tags.toTypedArray()
    }

    fun editCoverWithStream(uri: Uri): Boolean {
        val inputStream =
            downloadManager.context.contentResolver.openInputStream(uri) ?: return false
        if (manga.isLocal()) {
            LocalSource.updateCover(downloadManager.context, manga, inputStream)
            view?.setPaletteColor()
            return true
        }

        if (manga.favorite) {
            coverCache.setCustomCoverToCache(manga, inputStream)
            view?.setPaletteColor()
            return true
        }
        return false
    }

    fun hasCustomCover(): Boolean = manga.id != null && coverCache.getCustomCoverFile(manga).exists()

    fun deleteCustomCover(): Boolean {
        if (!hasCustomCover()) return false
        val deleted = coverCache.deleteCustomCover(manga)
        if (deleted) {
            view?.setPaletteColor()
            view?.updateHeader()
        }
        return deleted
    }

    fun shareCover(): File? =
        try {
            val destDir = File(coverCache.context.cacheDir, "shared_image")
            val file = saveCover(destDir)
            file
        } catch (_: Exception) {
            null
        }

    fun saveCover(): Boolean =
        try {
            val directory =
                if (preferences.folderPerManga().get()) {
                    val baseDir =
                        Environment.getExternalStorageDirectory().absolutePath +
                            File.separator + Environment.DIRECTORY_PICTURES +
                            File.separator + preferences.context.getString(R.string.app_name)

                    File(baseDir + File.separator + DiskUtil.buildValidFilename(manga.title))
                } else {
                    File(
                        Environment.getExternalStorageDirectory().absolutePath +
                            File.separator + Environment.DIRECTORY_PICTURES +
                            File.separator + preferences.context.getString(R.string.app_name),
                    )
                }
            val file = saveCover(directory)
            DiskUtil.scanMedia(preferences.context, file)
            true
        } catch (_: Exception) {
            false
        }

    private fun saveCover(directory: File): File {
        val cover = coverCache.getCustomCoverFile(manga).takeIf { it.exists() } ?: coverCache.getCoverFile(manga)
        val type =
            cover.inputStream().buffered().use { ImageUtil.findImageType(it) }
                ?: throw Exception("Not an image")

        directory.mkdirs()

        // Build destination file.
        val filename = DiskUtil.buildValidFilename("${manga.title}.${type.extension}")

        val destFile = File(directory, filename)
        cover.inputStream().use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return destFile
    }

    fun isTracked(): Boolean = loggedServices.any { service -> tracks.any { it.sync_id == service.id } }

    fun hasTrackers(): Boolean = loggedServices.isNotEmpty()

    // Tracking
    private fun setTrackItems() {
        trackList =
            loggedServices
                .filter { service ->
                    if (service !is EnhancedTrackService) return@filter true
                    service.accept(source)
                }.map { service ->
                    TrackItem(tracks.find { it.sync_id == service.id }, service)
                }
    }

    suspend fun fetchTracks() {
        tracks = withContext(Dispatchers.IO) { db.getTracks(manga).executeAsBlocking() }
        setTrackItems()
        withContext(Dispatchers.Main) { view?.refreshTracking(trackList) }
    }

    fun refreshTracking(
        showOfflineSnack: Boolean = false,
        trackIndex: Int? = null,
    ) {
        if (view?.isNotOnline(showOfflineSnack) == false) {
            presenterScope.launch {
                val asyncList =
                    (trackIndex?.let { listOf(trackList[it]) } ?: trackList.filter { it.track != null })
                        .map { item ->
                            async(Dispatchers.IO) {
                                val trackItem =
                                    try {
                                        item.service.refresh(item.track!!)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        trackError(e)
                                        null
                                    }
                                if (trackItem != null) {
                                    db.insertTrack(trackItem).executeAsBlocking()
                                    if (item.service is EnhancedTrackService || preferences.twowaySyncTracking()) {
                                        syncChaptersWithTrackServiceTwoWay(db, chapters, trackItem, item.service)
                                    }
                                    trackItem
                                } else {
                                    item.track
                                }
                            }
                        }
                asyncList.awaitAll()
                fetchTracks()
            }
        }
    }

    fun trackSearch(
        query: String,
        service: TrackService,
    ) {
        if (view?.isNotOnline() == false) {
            presenterScope.launch(Dispatchers.IO) {
                val results =
                    try {
                        service.search(query)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) { view?.trackSearchError(e) }
                        return@launch
                    }
                withContext(Dispatchers.Main) { view?.onTrackSearchResults(results) }
            }
        }
    }

    fun registerTracking(
        item: Track?,
        service: TrackService,
    ) {
        if (item != null) {
            item.manga_id = manga.id!!

            presenterScope.launch {
                val binding =
                    try {
                        service.bind(item)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        trackError(e)
                        null
                    }
                if (binding != null) {
                    withContext(Dispatchers.IO) {
                        val result = db.insertTrack(binding).executeAsBlocking()
                        binding.id = result.insertedId() ?: binding.id

                        if (service is EnhancedTrackService || preferences.twowaySyncTracking()) {
                            syncChaptersWithTrackServiceTwoWay(db, chapters, binding, service)
                        }
                    }
                }
                fetchTracks()
            }
        }
    }

    fun removeTracker(
        trackItem: TrackItem,
        removeFromService: Boolean,
    ) {
        presenterScope.launch {
            withContext(Dispatchers.IO) {
                db.deleteTrackForManga(manga, trackItem.service).executeAsBlocking()
                if (removeFromService && trackItem.service.canRemoveFromService()) {
                    trackItem.service.removeFromService(trackItem.track!!)
                }
            }
            fetchTracks()
        }
    }

    private fun updateRemote(
        track: Track,
        service: TrackService,
    ) {
        presenterScope.launch {
            val binding =
                try {
                    service.update(track)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    trackError(e)
                    null
                }
            if (binding != null) {
                withContext(Dispatchers.IO) { db.insertTrack(binding).executeAsBlocking() }
                fetchTracks()
            } else {
                trackRefreshDone()
            }
        }
    }

    private fun trackRefreshDone() {
        presenterScope.launch(Dispatchers.Main) { view?.trackRefreshDone() }
    }

    private fun trackError(error: Exception) {
        presenterScope.launch(Dispatchers.Main) { view?.trackRefreshError(error) }
    }

    fun setStatus(
        item: TrackItem,
        index: Int,
    ) {
        val track = item.track!!
        track.status = item.service.getStatusList()[index]
        if (item.service.isCompletedStatus(index) && track.total_chapters > 0) {
            track.last_chapter_read = track.total_chapters.toFloat()
        }
        updateRemote(track, item.service)
    }

    fun setScore(
        item: TrackItem,
        index: Int,
    ) {
        val track = item.track!!
        track.score = item.service.indexToScore(index)
        updateRemote(track, item.service)
    }

    fun setLastChapterRead(
        item: TrackItem,
        chapterNumber: Int,
    ) {
        val track = item.track!!
        track.last_chapter_read = chapterNumber.toFloat()
        updateRemote(track, item.service)
    }

    fun setTrackerStartDate(
        item: TrackItem,
        date: Long,
    ) {
        val track = item.track!!
        track.started_reading_date = date
        updateRemote(track, item.service)
    }

    fun setPrivate(
        item: TrackItem,
        private: Boolean,
    ) {
        val track = item.track!!
        track.private = private
        updateRemote(track, item.service)
    }

    fun setTrackerFinishDate(
        item: TrackItem,
        date: Long,
    ) {
        val track = item.track!!
        track.finished_reading_date = date
        updateRemote(track, item.service)
    }

    fun getSuggestedDate(readingDate: TrackingBottomSheet.ReadingDate): Long? {
        val chapters = db.getHistoryByMangaId(manga.id ?: 0L).executeAsBlocking()
        val date =
            when (readingDate) {
                TrackingBottomSheet.ReadingDate.Start -> chapters.minOfOrNull { it.last_read }
                TrackingBottomSheet.ReadingDate.Finish -> chapters.maxOfOrNull { it.last_read }
            } ?: return null
        return if (date <= 0L) null else date
    }

    companion object {
        const val MULTIPLE_VOLUMES = 1
        const val TENS_OF_CHAPTERS = 2
        const val MULTIPLE_SEASONS = 3
    }
}

internal fun indexChaptersById(chapters: List<ChapterItem>): HashMap<Long, ChapterItem> {
    val index = HashMap<Long, ChapterItem>(chapters.size * 4 / 3 + 1)
    for (item in chapters) {
        val id = item.id ?: continue
        index.putIfAbsent(id, item)
    }
    return index
}

internal fun markDeletedChaptersQueued(
    visibleChapters: List<ChapterItem>,
    chaptersToDelete: List<ChapterItem>,
    removeBookmarked: Boolean,
) {
    if (visibleChapters.isEmpty() || chaptersToDelete.isEmpty()) return
    val targetIds = chaptersToDelete.mapNotNullTo(HashSet(chaptersToDelete.size * 4 / 3 + 1)) { it.id }
    if (targetIds.isEmpty()) return
    for (existing in visibleChapters) {
        val id = existing.id ?: continue
        if (id in targetIds) {
            if (existing.chapter.bookmark && !removeBookmarked) continue
            existing.status = Download.State.QUEUE
            existing.download = null
        }
    }
}

internal fun filterRemovedDownloadedChapters(
    visibleChapters: List<ChapterItem>,
    removedChapters: List<Chapter>,
): List<ChapterItem> {
    if (visibleChapters.isEmpty() || removedChapters.isEmpty()) return emptyList()
    val removedIds = removedChapters.mapNotNullTo(HashSet(removedChapters.size * 4 / 3 + 1)) { it.id }
    if (removedIds.isEmpty()) return emptyList()
    return visibleChapters.filter { it.id != null && it.id in removedIds && it.isDownloaded }
}
