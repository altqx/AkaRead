package app.akaread.ui.reader

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.annotation.ColorInt
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ca.mpreg.imagedecoder.ImageDecoder
import app.akaread.R
import app.akaread.core.database.repository.ReadingSessionRepository
import app.akaread.core.model.ReadingSession
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.toReadingModeFlag
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.data.download.model.Download
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.ocr.OcrSearchMatch
import app.akaread.data.ocr.SrsCard
import app.akaread.data.ocr.SrsRating
import app.akaread.data.preference.MARK_DUPLICATE_CHAPTER_READ_EXISTING
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.TrackService
import app.akaread.di.AppGraph
import app.akaread.source.LocalSource
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.source.isIncognitoModeForSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.ui.manga.syncDuplicateChapterReadProgress
import app.akaread.ui.reader.chapter.ReaderChapterItem
import app.akaread.ui.reader.loader.ChapterLoader
import app.akaread.ui.reader.loader.DownloadPageLoader
import app.akaread.ui.reader.loader.HttpPageLoader
import app.akaread.ui.reader.loader.PageLoadScheduler
import app.akaread.ui.library.smart.CategoryAutoMoveEngine
import app.akaread.ui.library.smart.CategoryPrivacyFlags
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.model.ViewerChapters
import app.akaread.ui.reader.ocr.OcrHitLookupResult
import app.akaread.ui.reader.ocr.ReaderOcrCoordinator
import app.akaread.ui.reader.settings.AutoWebtoonMode
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.ui.reader.settings.PageDimensions
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.settings.WebtoonAspectDetector
import app.akaread.ui.reader.settings.WebtoonDetectionResult
import app.akaread.ui.reader.viewer.GuidedViewConfig
import app.akaread.ui.reader.viewer.GuidedViewController
import app.akaread.ui.reader.viewer.GuidedViewState
import app.akaread.ui.reader.viewer.NormalizedCropRect
import app.akaread.ui.reader.viewer.PanelCropAndStitch
import app.akaread.ui.reader.viewer.PanelReadingDirection
import app.akaread.ui.reader.viewer.PanelRect
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.chapter.ChapterSort
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.chapter.syncChaptersWithSource
import app.akaread.util.chapter.updateTrackChapterRead
import app.akaread.util.isLocal
import app.akaread.util.storage.DiskUtil
import app.akaread.util.storage.archive.ArchivePasswordVault
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.isConnectedToWifi
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchNonCancellable
import app.akaread.util.system.localeContext
import app.akaread.util.system.withIOContext
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Date

class ReaderViewModel(
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val db: DatabaseHelper = AppGraph.get().databaseHelper,
    private val sourceManager: SourceManager = AppGraph.get().sourceManager,
    private val downloadManager: DownloadManager = AppGraph.get().downloadManager,
    private val coverCache: CoverCache = AppGraph.get().coverCache,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val chapterFilter: ChapterFilter = AppGraph.get().chapterFilter,
    private val categoryAutoMoveEngine: CategoryAutoMoveEngine = AppGraph.get().categoryAutoMoveEngine,
    private val mergedSeriesManager: MergedSeriesManager = AppGraph.get().mergedSeriesManager,
    private val readingSessionRepository: ReadingSessionRepository = AppGraph.get().readingSessionRepository,
    private val ocrCoordinator: ReaderOcrCoordinator = ReaderOcrCoordinator(),
    private val guidedViewController: GuidedViewController = GuidedViewController(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(State())
    val state = mutableState.asStateFlow()

    private val guidedViewGate = GuidedViewGenerationGate(guidedViewController)
    val guidedViewState: StateFlow<GuidedViewState> = guidedViewGate.state
    val ocrState = ocrCoordinator.state

    private val downloadProvider = DownloadProvider(preferences.context)

    private val eventChannel = Channel<Event>(Channel.BUFFERED)
    val eventFlow = eventChannel.receiveAsFlow()

    /**
     * The manga loaded in the reader. It can be null when instantiated for a short time.
     */
    val manga: Manga?
        get() = state.value.manga

    val source: Source?
        get() = manga?.source?.let { sourceManager.getOrStub(it) }

    /**
     * The chapter id of the currently loaded chapter. Used to restore from process kill.
     */
    private var chapterId = savedState.get<Long>("chapter_id") ?: -1L
        set(value) {
            savedState["chapter_id"] = value
            field = value
        }

    /**
     * The chapter loader for the loaded manga. It'll be null until [manga] is set.
     */
    private var loader: ChapterLoader? = null

    @Volatile
    private var activeChapter: ReaderChapter? = null

    private var chapterLoadJob: Job? = null

    private var nextChapterPreloadJob: Job? = null

    private var autoWebtoonProbeJob: Job? = null

    private var guidedViewJob: Job? = null

    private var ocrJob: Job? = null

    @Volatile
    private var pendingChapterProgressJob: Job? = null

    @Volatile
    private var transientChapterReadingMode: Int? = null

    @Volatile
    private var transientChapterId: Long? = null

    private val readingSessionTimer = ReadingSessionTimer(clockMs = { SystemClock.elapsedRealtime() })

    private val outlierSessionTracker =
        OutlierClampedSessionTracker(
            monotonicClockMs = { SystemClock.elapsedRealtime() },
            onBatchFlush = { session -> persistReadingSessionAsync(session) },
        )

    @Volatile
    private var isActivityResumed = false

    /**
     * Relay used when loading prev/next chapter needed to lock the UI (with a dialog).
     */
    private var finished = false
    @Volatile
    private var chapterToDownload: Download? = null

    /**
     * Chapter list for the active manga. It's retrieved lazily and should be accessed for the first
     * time in a background thread to avoid blocking the UI.
     */
    private val chapterList by lazy {
        val manga = manga!!
        val dbChapters = db.getChapters(manga).executeAsBlocking()

        val selectedChapter =
            dbChapters.find { it.id == chapterId }
                ?: error("Requested chapter of id $chapterId not found in chapter list")

        val filteredBySettings =
            chapterFilter.filterChaptersForReader(dbChapters, manga, selectedChapter)
        val chaptersForReader =
            if (isOfflineSession && manga.source != LocalSource.ID) {
                filteredBySettings.filter { ch ->
                    ch.id == selectedChapter.id || downloadManager.isChapterDownloaded(ch, manga, skipCache = false)
                }
            } else {
                filteredBySettings
            }
        val chapterSort = ChapterSort(manga, chapterFilter, preferences)
        chaptersForReader.sortedWith(chapterSort.sortComparator(true)).map(::ReaderChapter)
    }

    private var hasTrackers: Boolean = false

    @Volatile
    private var isInIncognitoCategory: Boolean = false

    @Volatile
    private var isOfflineSession: Boolean = false

    private val sessionPassphrases = mutableListOf<CharArray>()
    private val archivePasswordVault: ArchivePasswordVault by lazy { AppGraph.get().archivePasswordVault }

    private val checkTrackers: (Manga) -> Unit = { manga ->
        val tracks = db.getTracks(manga).executeAsBlocking()

        hasTrackers = tracks.size > 0
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            ocrCoordinator.reloadPersistedDictionaries(preferences.context)
        }
        var secondRun = false
        state
            .map { it.viewerChapters?.currChapter }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach { currentChapter ->
                chapterId = currentChapter.chapter.id!!
                if (secondRun || !currentChapter.chapter.read) {
                    currentChapter.requestedPage = currentChapter.chapter.last_page_read
                    currentChapter.requestedPageScrollFraction =
                        if (!currentChapter.chapter.read) {
                            currentChapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                } else {
                    currentChapter.requestedPageScrollFraction = 0f
                }
                secondRun = true
            }.launchIn(viewModelScope)
    }

    /**
     * Called when the user pressed the back button and is going to leave the reader. Used to
     * trigger deletion of the downloaded chapters.
     */
    fun onBackPressed() {
        if (finished) return
        finished = true
        chapterLoadJob?.cancel()
        nextChapterPreloadJob?.cancel()
        deletePendingChapters()
        val currentChapters = state.value.viewerChapters
        if (currentChapters != null) {
            currentChapters.unref()
            saveReadingProgress(currentChapters.currChapter)
            chapterToDownload?.let {
                downloadManager.addDownloadsToStartOfQueue(listOf(it))
            }
        } else {
            readingSessionTimer.reset()
            outlierSessionTracker.reset()
        }
    }

    /**
     * Called when the activity is saved and not changing configurations. It updates the database
     * to persist the current progress of the active chapter.
     */
    fun onSaveInstanceState() {
        val currentChapter = getCurrentChapter() ?: return
        currentChapter.requestedPage = currentChapter.chapter.last_page_read
        currentChapter.requestedPageScrollFraction = currentChapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
        launchIO {
            pendingChapterProgressJob?.join()
            saveChapterProgressBlocking(currentChapter)
        }
    }

    fun needsInit(): Boolean = manga == null

    suspend fun tryArchivePassphrase(
        password: CharArray,
        saveForArchive: Boolean = false,
        saveForSeries: Boolean = false,
        saveToVault: Boolean = false,
    ): Result<Boolean> {
        if (password.isEmpty()) return Result.failure(IllegalArgumentException("Empty password"))
        val candidate = password.copyOf()
        synchronized(sessionPassphrases) {
            sessionPassphrases.add(0, candidate)
        }
        val result = retryInitialChapter()
        if (result.getOrDefault(false)) {
            persistVerifiedPassphrase(
                password = candidate,
                saveForArchive = saveForArchive,
                saveForSeries = saveForSeries,
                saveToVault = saveToVault,
            )
        } else {
            synchronized(sessionPassphrases) {
                sessionPassphrases.remove(candidate)
            }
            candidate.fill('\u0000')
        }
        return result
    }

    private fun persistVerifiedPassphrase(
        password: CharArray,
        saveForArchive: Boolean,
        saveForSeries: Boolean,
        saveToVault: Boolean,
    ) {
        val currentManga = manga
        val currentChapter = chapterList.firstOrNull { it.chapter.id == chapterId }?.chapter
        if (saveForArchive && currentManga?.source == LocalSource.ID && currentChapter != null) {
            val localSource = sourceManager.get(LocalSource.ID) as? LocalSource
            val format = runCatching { localSource?.getFormat(currentChapter) }.getOrNull()
            if (format is LocalSource.Format.Archive) {
                runCatching { archivePasswordVault.saveForArchive(format.file.canonicalPath, password) }
            }
        }
        if (saveForSeries && currentManga != null) {
            runCatching { archivePasswordVault.saveForSeries(currentManga.url, password) }
        }
        if (saveToVault) {
            runCatching { archivePasswordVault.saveGlobalPassword(password, label = currentManga?.title.orEmpty()) }
        }
    }

    suspend fun retryInitialChapter(): Result<Boolean> {
        val currentLoader = loader ?: return Result.failure(IllegalStateException("Chapter loader not initialized"))
        val target = chapterList.firstOrNull { it.chapter.id == chapterId }
            ?: return Result.failure(IllegalStateException("Chapter not found"))
        return withIOContext {
            try {
                target.state = ReaderChapter.State.Wait
                loadChapter(currentLoader, target)
                Result.success(true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }
    }

    override fun onCleared() {
        destroyOcr()
        resetGuidedView()
        synchronized(sessionPassphrases) {
            sessionPassphrases.forEach { it.fill('\u0000') }
            sessionPassphrases.clear()
        }
        super.onCleared()
    }

    suspend fun init(
        mangaId: Long,
        initialChapterId: Long,
        offlineSession: Boolean = false,
    ): Result<Boolean> {
        if (!needsInit()) return Result.success(true)
        return withIOContext {
            try {
                isOfflineSession = offlineSession || preferences.offlineMode().get()
                val manga = db.getManga(mangaId).executeAsBlocking()
                if (manga != null) {
                    mutableState.update { it.copy(manga = manga) }
                    if (chapterId == -1L) {
                        chapterId = initialChapterId
                    }

                    checkTrackers(manga)
                    isInIncognitoCategory = CategoryPrivacyFlags.isSeriesInIncognitoCategory(db, manga)

                    NotificationReceiver.dismissNotification(
                        preferences.context,
                        manga.id!!.hashCode(),
                        Notifications.ID_NEW_CHAPTERS,
                    )

                    val source = sourceManager.awaitOrStub(manga.source)
                    val context = AppGraph.get().application
                    loader =
                        ChapterLoader(
                            context = context,
                            downloadManager = downloadManager,
                            downloadProvider = downloadProvider,
                            manga = manga,
                            source = source,
                            canLoadAhead = ::canLoadAhead,
                            isBeingRead = { it === activeChapter },
                            sessionPassphrases = {
                                synchronized(sessionPassphrases) {
                                    sessionPassphrases.map { it.copyOf() }
                                }
                            },
                        )

                    loadChapter(loader!!, chapterList.first { chapterId == it.chapter.id })
                    Result.success(true)
                } else {
                    Result.success(false)
                }
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                Result.failure(e)
            }
        }
    }

    suspend fun getChapters(): List<ReaderChapterItem> {
        val manga = manga ?: return emptyList()
        return withContext(Dispatchers.IO) {
            pendingChapterProgressJob?.join()
            val chapterSort = ChapterSort(manga, chapterFilter, preferences)
            val dbChapters = db.getChapters(manga).executeAsBlocking()
            val currentChapter = getCurrentChapter()?.chapter
            val currentId = currentChapter?.id ?: chapterId
            val sorted =
                chapterSort.getChaptersSorted(
                    dbChapters,
                    filterForReader = true,
                    currentChapter = currentChapter,
                )
            val visible =
                if (isOfflineSession && manga.source != LocalSource.ID) {
                    sorted.filter { ch ->
                        ch.id == currentId || downloadManager.isChapterDownloaded(ch, manga, skipCache = false)
                    }
                } else {
                    sorted
                }
            visible.map {
                ReaderChapterItem(
                    it,
                    manga,
                    it.id == currentId,
                )
            }
        }
    }

    fun canLoadUrl(uri: Uri): Boolean {
        val host = uri.host ?: return false
        val delegatedSource = sourceManager.getDelegatedSource(host) ?: return false
        return delegatedSource.canOpenUrl(uri)
    }

    fun intentPageNumber(url: Uri): Int? {
        val host = url.host ?: return null
        val delegatedSource =
            sourceManager.getDelegatedSource(host) ?: error(
                preferences.context.getString(R.string.source_not_installed),
            )
        return delegatedSource.pageNumber(url)?.minus(1)
    }

    @Suppress("DEPRECATION")
    suspend fun loadChapterURL(url: Uri) {
        val host = url.host ?: return
        val context = AppGraph.get().application
        val delegatedSource =
            sourceManager.getDelegatedSource(host) ?: error(
                context.getString(R.string.source_not_installed),
            )
        if (delegatedSource.delegate == null || !sourceManager.isLoaded) {
            sourceManager.awaitLoaded()
        }
        val chapterUrl = delegatedSource.chapterUrl(url)
        val sourceId =
            delegatedSource.delegate?.id ?: error(
                context.getString(R.string.source_not_installed),
            )
        if (chapterUrl != null) {
            val dbChapter =
                db.getChapters(chapterUrl).executeOnIO().find {
                    val source = db.getManga(it.manga_id!!).executeOnIO()?.source ?: return@find false
                    if (source == sourceId) {
                        true
                    } else {
                        val httpSource = sourceManager.getOrStub(source) as? HttpSource
                        val domainName = delegatedSource.domainName
                        httpSource?.baseUrl?.contains(domainName) == true
                    }
                }
            if (dbChapter?.manga_id?.let { init(it, dbChapter.id!!).isSuccess } == true) {
                return
            }
        }
        val info = delegatedSource.fetchMangaFromChapterUrl(url)
        if (info != null) {
            val (chapter, manga, chapters) = info
            val id = db.insertManga(manga).executeOnIO().insertedId()
            manga.id = id ?: manga.id
            chapter.manga_id = manga.id
            val matchingChapterId =
                db
                    .getChapters(manga)
                    .executeOnIO()
                    .find { it.url == chapter.url }
                    ?.id
            if (matchingChapterId != null) {
                withContext(Dispatchers.Main) {
                    this@ReaderViewModel.init(manga.id!!, matchingChapterId)
                }
            } else {
                val chapterId: Long
                if (chapters.isNotEmpty()) {
                    val newChapters =
                        syncChaptersWithSource(
                            db,
                            chapters,
                            manga,
                            delegatedSource.delegate!!,
                        ).first
                    chapterId = newChapters.find { it.url == chapter.url }?.id
                        ?: error(context.getString(R.string.chapter_not_found))
                } else {
                    chapter.date_fetch = Date().time
                    chapterId = db.insertChapter(chapter).executeOnIO().insertedId() ?: error(
                        context.getString(R.string.unknown_error),
                    )
                }
                withContext(Dispatchers.Main) {
                    init(manga.id!!, chapterId)
                }
            }
        } else {
            error(context.getString(R.string.unknown_error))
        }
    }

    /**
     * Called when the user changed to the given [chapter] when changing pages from the viewer.
     * It's used only to set this chapter as active.
     */
    private suspend fun loadNewChapter(chapter: ReaderChapter) {
        val loader = loader ?: return

        Timber.d("Loading ${chapter.chapter.url}")

        withIOContext {
            try {
                loadChapter(loader, chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                Timber.e(e)
            }
        }
    }

    /**
     * Loads the given [chapter] with this [loader] and updates the currently active chapters.
     * Callers must handle errors.
     */
    private suspend fun loadChapter(
        loader: ChapterLoader,
        chapter: ReaderChapter,
    ): ViewerChapters {
        loader.loadChapter(chapter)
        currentCoroutineContext().ensureActive()
        activeChapter = chapter
        resetGuidedView()
        loadMokuroSidecarForChapter(chapter)

        val hadTransientOnOtherChapter =
            transientChapterReadingMode != null && transientChapterId != chapter.chapter.id
        if (hadTransientOnOtherChapter) {
            transientChapterReadingMode = null
            transientChapterId = null
        }

        val chapterPos = chapterList.indexOf(chapter)
        val newChapters =
            ViewerChapters(
                chapter,
                chapterList.getOrNull(chapterPos - 1),
                chapterList.getOrNull(chapterPos + 1),
            )
        preloadNextChapterAfter(newChapters)

        withUIContext {
            currentCoroutineContext().ensureActive()
            mutableState.update {
                // Add new references first to avoid unnecessary recycling
                newChapters.ref()
                it.viewerChapters?.unref()

                chapterToDownload = deleteChapterFromDownloadQueue(newChapters.currChapter)
                it.copy(viewerChapters = newChapters)
            }
            if (isActivityResumed && !isIncognito()) {
                readingSessionTimer.restart()
                startOutlierSession(newChapters.currChapter)
            } else {
                readingSessionTimer.reset()
                outlierSessionTracker.reset()
            }
        }
        if (hadTransientOnOtherChapter) {
            eventChannel.send(Event.ReloadMangaAndChapters)
        }
        scheduleAutoWebtoonProbe(chapter)
        return newChapters
    }

    /**
     * Called when the user is going to load the prev/next chapter through the menu button.
     */
    suspend fun loadChapter(chapter: ReaderChapter): Int? {
        val loader = loader ?: return -1
        chapterLoadJob?.cancel()
        val currentChapter = getCurrentChapter()
        if (currentChapter != null && currentChapter != chapter) {
            currentChapter.requestedPage = currentChapter.chapter.last_page_read
            currentChapter.requestedPageScrollFraction = currentChapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
            val incognito = isIncognito()
            val sessionReadDuration = readingSessionTimer.flush(keepRunning = false, incognito = incognito)
            val clampedSession = outlierSessionTracker.flush(keepRunning = false, incognito = incognito)
            withIOContext {
                pendingChapterProgressJob?.join()
                saveReadingProgressBlocking(currentChapter, incognito, sessionReadDuration, clampedSession)
            }
        }

        Timber.d("Loading adjacent ${chapter.chapter.url}")
        var lastPage: Int? = if (chapter.chapter.pages_left <= 1) 0 else chapter.chapter.last_page_read
        chapter.requestedPageScrollFraction =
            if (chapter.chapter.pages_left <= 1) {
                0f
            } else if (!chapter.chapter.read) {
                chapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
            } else {
                0f
            }
        mutableState.update { it.copy(isLoadingAdjacentChapter = true) }
        try {
            withIOContext {
                loadChapter(loader, chapter)
            }
            if (chapter.chapter.pages_left <= 1) {
                chapter.requestedPageScrollFraction = 0f
            }
        } catch (e: Throwable) {
            if (e is CancellationException) {
                throw e
            }
            Timber.e(e)
            lastPage = null
        } finally {
            mutableState.update { it.copy(isLoadingAdjacentChapter = false) }
        }
        return lastPage
    }

    fun toggleBookmark(chapter: Chapter) {
        chapter.bookmark = !chapter.bookmark
        val previous = pendingChapterProgressJob
        pendingChapterProgressJob =
            launchIO {
                previous?.join()
                db.updateChapterProgress(chapter).executeAsBlocking()
            }
    }

    fun toggleRead(chapter: Chapter) {
        chapter.read = !chapter.read
        val isRead = chapter.read
        val currentManga = manga
        val previous = pendingChapterProgressJob
        pendingChapterProgressJob =
            launchIO {
                previous?.join()
                db.updateChapterProgress(chapter).executeAsBlocking()
                if (isRead) {
                    categoryAutoMoveEngine.applyIfNeeded(db, currentManga)
                    if (preferences.removeAfterMarkedAsRead()) {
                        enqueueDeleteReadChapters(ReaderChapter(chapter))
                    } else {
                        deleteChapterIfNeeded(ReaderChapter(chapter))
                    }
                }
            }
    }

    private fun preloadNextChapterAfter(chapters: ViewerChapters) {
        nextChapterPreloadJob?.cancel()
        val nextChapter = chapters.nextChapter ?: return
        nextChapterPreloadJob =
            viewModelScope.launch(Dispatchers.IO) {
                if (!canLoadAhead()) return@launch
                val current = chapters.currChapter
                if (current.pageLoader is HttpPageLoader) {
                    current.pages.orEmpty().forEach { page ->
                        page.statusFlow.first { it == Page.State.READY || it == Page.State.ERROR }
                    }
                }
                preload(nextChapter)
            }
    }

    private fun canLoadAhead(): Boolean =
        !PageLoadScheduler.isLoadAheadCapped(
            loadAheadOnlyOverWifi = preferences.loadAheadOnlyOverWifi().get(),
            isConnectedToWifi = preferences.context.isConnectedToWifi(),
            isActiveNetworkMetered = preferences.context.connectivityManager.isActiveNetworkMetered,
        )

    /**
     * Called when the viewers decide it's a good time to preload a [chapter] and improve the UX so
     * that the user doesn't have to wait too long to continue reading.
     */
    private suspend fun preload(chapter: ReaderChapter) {
        if (chapter.pageLoader is HttpPageLoader) {
            val manga = manga ?: return
            val isDownloaded = downloadManager.isChapterDownloaded(chapter.chapter, manga)
            if (isDownloaded) {
                chapter.state = ReaderChapter.State.Wait
            }
        }

        if (chapter.state != ReaderChapter.State.Wait && chapter.state !is ReaderChapter.State.Error) {
            return
        }

        Timber.d("Preloading ${chapter.chapter.url}")

        val loader = loader ?: return
        withIOContext {
            try {
                loader.loadChapter(chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                return@withIOContext
            }
            eventChannel.send(Event.ReloadViewerChapters)
        }
    }

    fun adjacentChapter(next: Boolean): ReaderChapter? {
        val chapters = state.value.viewerChapters
        return if (next) chapters?.nextChapter else chapters?.prevChapter
    }

    /**
     * Called every time a page changes on the reader. Used to mark the flag of chapters being
     * read, update tracking services, enqueue downloaded chapter deletion, and updating the active chapter if this
     * [page]'s chapter is different from the currently active.
     */
    fun onPageSelected(
        page: ReaderPage,
        hasExtraPage: Boolean,
    ) {
        resetGuidedView()
        val currentChapters = state.value.viewerChapters ?: return

        val selectedChapter = page.chapter
        val pages = selectedChapter.pages ?: return
        activeChapter = selectedChapter
        selectedChapter.pageLoader?.onPageSelected(page)

        val pageChanged = page.index != selectedChapter.chapter.last_page_read
        if (pageChanged && selectedChapter == currentChapters.currChapter) {
            outlierSessionTracker.onPageSelected(page.index)
        }
        selectedChapter.chapter.last_page_read = page.index
        if (pageChanged && selectedChapter.requestedPage != page.index) {
            selectedChapter.chapter.last_page_scroll_fraction = 0f
        }
        selectedChapter.chapter.pages_left = pages.size - page.index
        val shouldTrack = !isIncognito() || hasTrackers
        if (shouldTrack &&
            // For double pages, check if the second to last page is doubled up
            (
                (pages.lastIndex == page.index && page.firstHalf != true) ||
                    (hasExtraPage && pages.lastIndex.minus(1) == page.index)
            )
        ) {
            selectedChapter.chapter.read = true
            selectedChapter.chapter.last_page_scroll_fraction = 0f
            updateTrackChapterAfterReading(selectedChapter)
            deleteChapterIfNeeded(selectedChapter)
            markDuplicateChaptersAsRead(selectedChapter)
        }

        if (selectedChapter != currentChapters.currChapter) {
            Timber.d("Setting ${selectedChapter.chapter.url} as active")
            saveReadingProgress(currentChapters.currChapter)
            chapterLoadJob?.cancel()
            chapterLoadJob =
                viewModelScope.launch {
                    loadNewChapter(selectedChapter)
                }
        }
        val inDownloadRange = page.number.toDouble() / pages.size > 0.2
        if (inDownloadRange) {
            downloadNextChapters()
        }
    }

    fun onContinuousScrollPositionChanged(
        page: ReaderPage,
        inPageFraction: Float,
    ) {
        val fraction = if (inPageFraction.isFinite()) inPageFraction.coerceIn(0f, 1f) else 0f
        val readerChapter = page.chapter
        readerChapter.requestedPage = page.index
        readerChapter.requestedPageScrollFraction = fraction
        readerChapter.chapter.last_page_read = page.index
        readerChapter.chapter.last_page_scroll_fraction = if (readerChapter.chapter.read) 0f else fraction
    }

    fun updateCurrentSubPagePosition(position: Pair<Int, Float>?) {
        position ?: return
        val currChapter = getCurrentChapter() ?: return
        val (pageIndex, rawFraction) = position
        val maxIndex = currChapter.pages?.lastIndex
        val clampedIndex =
            if (maxIndex != null && maxIndex >= 0) {
                pageIndex.coerceIn(0, maxIndex)
            } else {
                pageIndex.coerceAtLeast(0)
            }
        val fraction = if (rawFraction.isFinite()) rawFraction.coerceIn(0f, 1f) else 0f
        currChapter.requestedPage = clampedIndex
        currChapter.requestedPageScrollFraction = fraction
        currChapter.chapter.last_page_read = clampedIndex
        currChapter.chapter.last_page_scroll_fraction = if (currChapter.chapter.read) 0f else fraction
    }

    private fun downloadNextChapters() {
        if (isOfflineSession) return
        val manga = manga ?: return
        if (getCurrentChapter()?.pageLoader !is DownloadPageLoader) return
        val nextChapter =
            state.value.viewerChapters
                ?.nextChapter
                ?.chapter ?: return
        val chaptersNumberToDownload = preferences.autoDownloadWhileReading().get()
        if (chaptersNumberToDownload == 0 || !manga.favorite) return
        val isNextChapterDownloaded = downloadManager.isChapterDownloaded(nextChapter, manga)
        if (isNextChapterDownloaded) {
            downloadAutoNextChapters(chaptersNumberToDownload, nextChapter.id)
        }
    }

    private fun downloadAutoNextChapters(
        choice: Int,
        nextChapterId: Long?,
    ) {
        val chaptersToDownload = getNextUnreadChaptersSorted(nextChapterId).take(choice - 1)
        if (chaptersToDownload.isNotEmpty()) {
            downloadChapters(chaptersToDownload)
        }
    }

    private fun getNextUnreadChaptersSorted(nextChapterId: Long?): List<ChapterItem> {
        val chapterSort = ChapterSort(manga!!, chapterFilter, preferences)
        return chapterList
            .map { ChapterItem(it.chapter, manga!!) }
            .filter { !it.read || it.id == nextChapterId }
            .sortedWith(chapterSort.sortComparator(true))
            .takeLastWhile { it.id != nextChapterId }
    }

    /**
     * Downloads the given list of chapters with the manager.
     * @param chapters the list of chapters to download.
     */
    private fun downloadChapters(chapters: List<ChapterItem>) {
        downloadManager.downloadChapters(manga!!, chapters.filter { !it.isDownloaded })
    }

    /**
     * Removes [currentChapter] from download queue
     * if setting is enabled and [currentChapter] is queued for download
     */
    private fun deleteChapterFromDownloadQueue(currentChapter: ReaderChapter): Download? =
        downloadManager.getChapterDownloadOrNull(currentChapter.chapter)?.apply {
            downloadManager.deletePendingDownloads(this)
        }

    /**
     * Determines if deleting option is enabled and nth to last chapter actually exists.
     * If both conditions are satisfied enqueues chapter for delete
     * @param currentChapter current chapter, which is going to be marked as read.
     */
    private fun deleteChapterIfNeeded(currentChapter: ReaderChapter) {
        val currentChapterPosition = chapterList.indexOf(currentChapter)
        val removeAfterReadSlots = preferences.removeAfterReadSlots().get()
        val chapterToDelete = chapterList.getOrNull(currentChapterPosition - removeAfterReadSlots)

        val pendingDownload = chapterToDownload
        if (removeAfterReadSlots != 0 && pendingDownload != null) {
            downloadManager.addDownloadsToStartOfQueue(listOf(pendingDownload))
        } else {
            chapterToDownload = null
        }
        if (removeAfterReadSlots != -1 && chapterToDelete != null) {
            val currentManga = manga ?: return
            val excludedCategories = preferences.removeExcludeCategories().get().map(String::toInt)
            launchIO {
                if (excludedCategories.any()) {
                    val categories =
                        db
                            .getCategoriesForManga(currentManga)
                            .executeAsBlocking()
                            .mapNotNull { it.id }
                            .ifEmpty { listOf(0) }

                    if (categories.any { it in excludedCategories }) return@launchIO
                }

                enqueueDeleteReadChapters(chapterToDelete)
            }
        }
    }

    /**
     * Marks other unread chapters sharing the same chapter number as [readerChapter] as read,
     * if the user has enabled that behavior in the library settings.
     */
    private fun markDuplicateChaptersAsRead(readerChapter: ReaderChapter) {
        val manga = manga ?: return
        if (isIncognito()) return
        val markDuplicateAsRead =
            preferences.syncReadAcrossDuplicateChapters().get() ||
                preferences.markDuplicateReadChapterAsRead().get().contains(MARK_DUPLICATE_CHAPTER_READ_EXISTING)
        if (!markDuplicateAsRead || !readerChapter.chapter.isRecognizedNumber) return

        launchIO {
            val duplicateUnreadChapters =
                syncDuplicateChapterReadProgress(
                    db = db,
                    mergedSeriesManager = mergedSeriesManager,
                    manga = manga,
                    updatedChapters = listOf(readerChapter.chapter),
                )
            if (duplicateUnreadChapters.isEmpty()) return@launchIO

            if (preferences.removeAfterReadSlots().get() != -1) {
                val downloadedDuplicates =
                    duplicateUnreadChapters.filter { it.manga_id == manga.id && downloadManager.isChapterDownloaded(it, manga) }
                if (downloadedDuplicates.isNotEmpty()) {
                    downloadManager.enqueueDeleteChapters(downloadedDuplicates, manga)
                }
            }
        }
    }

    private fun saveReadingProgress(readerChapter: ReaderChapter) {
        readerChapter.requestedPage = readerChapter.chapter.last_page_read
        readerChapter.requestedPageScrollFraction = readerChapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
        val incognito = isIncognito()
        val sessionReadDuration = readingSessionTimer.flush(keepRunning = false, incognito = incognito)
        val clampedSession = outlierSessionTracker.flush(keepRunning = false, incognito = incognito)
        launchIO {
            pendingChapterProgressJob?.join()
            saveReadingProgressBlocking(readerChapter, incognito, sessionReadDuration, clampedSession)
        }
    }

    private fun saveReadingProgressBlocking(
        readerChapter: ReaderChapter,
        incognito: Boolean,
        sessionReadDuration: Long,
        clampedSession: ReadingSession? = null,
    ) {
        db.inTransaction {
            saveChapterProgressBlocking(readerChapter)
            saveChapterHistoryBlocking(readerChapter, incognito, sessionReadDuration, clampedSession)
        }
    }

    fun saveCurrentChapterReadingProgress() {
        isActivityResumed = false
        val currentChapter = getCurrentChapter()
        if (currentChapter != null) {
            saveReadingProgress(currentChapter)
        } else {
            readingSessionTimer.pause()
            outlierSessionTracker.pause()
        }
    }

    private fun saveChapterProgressBlocking(readerChapter: ReaderChapter) {
        db.getChapter(readerChapter.chapter.id!!).executeAsBlocking()?.let { dbChapter ->
            readerChapter.chapter.bookmark = dbChapter.bookmark
        }
        if (!isIncognito() || hasTrackers) {
            db.updateChapterProgress(readerChapter.chapter).executeAsBlocking()
            if (readerChapter.chapter.read) {
                categoryAutoMoveEngine.applyIfNeeded(db, manga)
            }
        }
    }

    private fun saveChapterHistoryBlocking(
        readerChapter: ReaderChapter,
        incognito: Boolean,
        sessionReadDuration: Long,
        clampedSession: ReadingSession? = null,
    ) {
        if (!incognito) {
            val readAt = Date().time
            val history =
                History.create(readerChapter.chapter).apply {
                    last_read = readAt
                    time_read = sessionReadDuration
                }
            db.upsertHistoryReadingProgress(history).executeAsBlocking()
            if (clampedSession != null) {
                readingSessionRepository.insertBlocking(clampedSession)
            }
        }
    }

    private fun startOutlierSession(readerChapter: ReaderChapter) {
        val seriesId = manga?.id ?: return
        val chapterId = readerChapter.chapter.id ?: return
        val previous =
            outlierSessionTracker.startChapter(
                seriesId = seriesId,
                chapterId = chapterId,
                initialPageIndex = readerChapter.chapter.last_page_read,
                isSeriesCompleted = manga?.status == SManga.COMPLETED,
                freezeFinishedSeries = preferences.freezeFinishedSeriesStats().get(),
                incognito = isIncognito(),
            )
        if (previous != null) {
            persistReadingSessionAsync(previous)
        }
    }

    private fun persistReadingSessionAsync(session: ReadingSession) {
        if (isIncognito()) return
        launchIO {
            readingSessionRepository.insert(session)
        }
    }

    fun onReaderResumed() {
        isActivityResumed = true
        val currentChapter = getCurrentChapter()
        if (currentChapter != null && !isIncognito()) {
            readingSessionTimer.resume()
            outlierSessionTracker.resume()
        } else if (isIncognito()) {
            readingSessionTimer.reset()
            outlierSessionTracker.reset()
        }
    }

    fun onIncognitoModeChanged() {
        if (isIncognito()) {
            readingSessionTimer.reset()
            outlierSessionTracker.reset()
        } else if (isActivityResumed && getCurrentChapter() != null) {
            readingSessionTimer.resume()
            outlierSessionTracker.resume()
        }
    }

    private fun isIncognito(): Boolean =
        CategoryPrivacyFlags.shouldSuppressHistory(
            globalOrSourceIncognito = isIncognitoModeForSource(manga?.source, preferences),
            isInIncognitoCategory = isInIncognitoCategory,
        )

    /**
     * Called from the activity to preload the given [chapter].
     */
    suspend fun preloadChapter(chapter: ReaderChapter) {
        preload(chapter)
    }

    /**
     * Returns the currently active chapter.
     */
    fun getCurrentChapter(): ReaderChapter? = state.value.viewerChapters?.currChapter

    fun getChapterUrl(mainChapter: Chapter? = null): String? {
        val manga = manga ?: return null
        val source = getSource() ?: return null
        val chapter = mainChapter ?: getCurrentChapter()?.chapter ?: return null
        val chapterUrl =
            try {
                source.getChapterUrl(chapter)
            } catch (_: Exception) {
                null
            }
        return chapterUrl.takeIf { !it.isNullOrBlank() }
            ?: try {
                source.getChapterUrl(manga, chapter)
            } catch (_: Exception) {
                null
            }
    }

    fun getSource() = manga?.source?.let { sourceManager.getOrStub(it) } as? HttpSource

    /**
     * Returns the viewer position used by this manga or the default one.
     */
    fun getMangaReadingMode(): Int {
        val default = preferences.defaultReadingMode()
        val manga = manga ?: return default
        val sourceReadingMode = manga.readingMode
        if (manga.viewer_flags == -1) {
            manga.viewer_flags = 0
            if (sourceReadingMode == null) {
                val readerType = manga.defaultReaderType()
                val cantSwitchToLTR =
                    (
                        readerType == ReadingModeType.LEFT_TO_RIGHT.flagValue &&
                            default != ReadingModeType.RIGHT_TO_LEFT.flagValue
                    )
                manga.readingModeType = if (cantSwitchToLTR) 0 else readerType
            }
            viewModelScope.launch(Dispatchers.IO) {
                db.updateViewerFlags(manga).executeAsBlocking()
            }
        }
        val activeTransient = transientChapterReadingMode
        return when {
            manga.readingModeType != 0 -> manga.readingModeType
            activeTransient != null && transientChapterId == activeChapter?.chapter?.id -> activeTransient
            sourceReadingMode != null -> sourceReadingMode.toReadingModeFlag()
            else -> default
        }
    }

    /**
     * Updates the viewer position for the open manga.
     */
    fun setMangaReadingMode(readingModeType: Int) {
        updateMangaReadingModeFlags(preserveScrollFraction = true) { manga ->
            manga.readingModeType = readingModeType
            if (ReadingModeType.isWebtoonType(readingModeType)) {
                manga.isAutoWebtoonDeclined = false
            }
        }
    }

    fun declineAutoWebtoonForSeries(clearPersistedWebtoon: Boolean) {
        updateMangaReadingModeFlags(preserveScrollFraction = false) { manga ->
            manga.isAutoWebtoonDeclined = true
            if (clearPersistedWebtoon && ReadingModeType.isWebtoonType(manga.readingModeType)) {
                manga.readingModeType = ReadingModeType.DEFAULT.flagValue
            }
        }
    }

    private fun updateMangaReadingModeFlags(
        preserveScrollFraction: Boolean,
        mutateManga: (Manga) -> Unit,
    ) {
        val manga = manga ?: return
        autoWebtoonProbeJob?.cancel()
        transientChapterReadingMode = null
        transientChapterId = null
        mutateManga(manga)

        viewModelScope.launch(Dispatchers.IO) {
            db.updateViewerFlags(manga).executeAsBlocking()
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                val currChapter = currChapters.currChapter
                currChapter.requestedPage = currChapter.chapter.last_page_read
                currChapter.requestedPageScrollFraction =
                    if (preserveScrollFraction && !currChapter.chapter.read) {
                        currChapter.chapter.last_page_scroll_fraction.coerceIn(0f, 1f)
                    } else {
                        0f
                    }

                mutableState.update {
                    it.copy(
                        manga = db.getManga(manga.id!!).executeAsBlocking(),
                        viewerChapters = currChapters,
                    )
                }
                eventChannel.send(Event.ReloadMangaAndChapters)
            }
        }
    }

    private fun scheduleAutoWebtoonProbe(chapter: ReaderChapter) {
        autoWebtoonProbeJob?.cancel()
        val currentManga = manga ?: return
        val mode = AutoWebtoonMode.fromPreference(preferences.autoDetectWebtoonMode().get())
        val shouldProbe =
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = mode,
                effectiveReadingModeFlag = getMangaReadingMode(),
                explicitSeriesReadingModeFlag = currentManga.readingModeType,
                sourceReadingModePresent = currentManga.readingMode != null,
                overrideSourceHint = preferences.autoWebtoonOverrideSourceHint().get(),
                seriesDeclined = currentManga.isAutoWebtoonDeclined,
            )
        if (!shouldProbe) return

        val pages = chapter.pages.orEmpty()
        if (pages.isEmpty()) return

        val threshold = WebtoonAspectDetector.clampThreshold(preferences.autoWebtoonAspectThreshold().get())
        val chapterIdSnapshot = chapter.chapter.id

        autoWebtoonProbeJob =
            viewModelScope.launch(Dispatchers.IO) {
                val sampled = mutableListOf<PageDimensions>()
                for (page in pages.take(WebtoonAspectDetector.MAX_SAMPLE_PAGES)) {
                    ensureActive()
                    if (activeChapter?.chapter?.id != chapterIdSnapshot) return@launch
                    val finalState =
                        if (page.status == Page.State.READY || page.status == Page.State.ERROR) {
                            page.status
                        } else {
                            page.statusFlow.first { it == Page.State.READY || it == Page.State.ERROR }
                        }
                    if (finalState != Page.State.READY) continue
                    val dims = decodePageDimensions(page) ?: continue
                    sampled.add(dims)
                    when (WebtoonAspectDetector.evaluate(sampled, pages.size, threshold)) {
                        is WebtoonDetectionResult.WebtoonDetected -> {
                            applyAutoDetectedWebtoon(chapter, mode)
                            return@launch
                        }
                        is WebtoonDetectionResult.StandardPaged -> return@launch
                        WebtoonDetectionResult.Undecided -> Unit
                    }
                }
            }
    }

    private suspend fun decodePageDimensions(page: ReaderPage): PageDimensions? {
        val loaderDims =
            try {
                page.chapter.pageLoader?.getPageDimensions(page.index)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        if (loaderDims != null && loaderDims.first > 0 && loaderDims.second > 0) {
            return PageDimensions(pageIndex = page.index, width = loaderDims.first, height = loaderDims.second)
        }
        currentCoroutineContext().ensureActive()
        val streamProvider = page.stream ?: return null
        val dims =
            try {
                streamProvider().use { input ->
                    ImageDecoder.open(input).use { decoder ->
                        decoder.width to decoder.height
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
                ?: try {
                    streamProvider().use { input ->
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(input, null, options)
                        options.outWidth to options.outHeight
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                ?: return null
        if (dims.first <= 0 || dims.second <= 0) return null
        return PageDimensions(pageIndex = page.index, width = dims.first, height = dims.second)
    }

    private suspend fun applyAutoDetectedWebtoon(
        chapter: ReaderChapter,
        mode: AutoWebtoonMode,
    ) {
        val currentManga = manga ?: return
        if (activeChapter?.chapter?.id != chapter.chapter.id) return
        if (currentManga.readingModeType != 0 || currentManga.isAutoWebtoonDeclined) return

        val persistSeries = mode == AutoWebtoonMode.PERSIST_SERIES
        if (persistSeries) {
            currentManga.readingModeType = ReadingModeType.WEBTOON.flagValue
            db.updateViewerFlags(currentManga).executeAsBlocking()
        } else {
            transientChapterReadingMode = ReadingModeType.WEBTOON.flagValue
            transientChapterId = chapter.chapter.id
        }

        val currChapters = state.value.viewerChapters ?: return
        val currChapter = currChapters.currChapter
        currChapter.requestedPage = currChapter.chapter.last_page_read
        currChapter.requestedPageScrollFraction = 0f

        if (persistSeries) {
            mutableState.update {
                it.copy(
                    manga = db.getManga(currentManga.id!!).executeAsBlocking(),
                    viewerChapters = currChapters,
                )
            }
        }
        eventChannel.send(Event.ReloadMangaAndChapters)
        eventChannel.send(Event.AutoSwitchedToWebtoon(persistedForSeries = persistSeries))
    }

    /**
     * Returns the orientation type used by this manga or the default one.
     */
    fun getMangaOrientationType(): Int {
        val default = preferences.defaultOrientationType().get()
        return when (manga?.orientationType) {
            OrientationType.DEFAULT.flagValue -> default
            else -> manga?.orientationType ?: default
        }
    }

    /**
     * Updates the orientation type for the open manga.
     */
    fun setMangaOrientationType(rotationType: Int) {
        val manga = manga ?: return
        manga.orientationType = rotationType

        Timber.i("Manga orientation is ${manga.orientationType}")

        viewModelScope.launchIO {
            db.updateViewerFlags(manga).executeAsBlocking()
            val currChapters = state.value.viewerChapters
            if (currChapters != null) {
                mutableState.update {
                    it.copy(
                        manga = db.getManga(manga.id!!).executeAsBlocking(),
                        viewerChapters = currChapters,
                    )
                }
                eventChannel.send(Event.SetOrientation(getMangaOrientationType()))
                eventChannel.send(Event.ReloadViewerChapters)
            }
        }
    }

    private fun decodePageBitmap(bytes: ByteArray): Bitmap {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { return it }
        return ImageDecoder.open(ByteArrayInputStream(bytes)).use { it.decodeToBitmap() }
    }

    private fun decodeGuidedViewBitmap(
        bytes: ByteArray,
        maxEdgePx: Int = 1024,
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= maxEdgePx || bounds.outHeight / (sampleSize * 2) >= maxEdgePx) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.let { return it }
        }
        return decodePageBitmap(bytes)
    }

    fun analyzePageForGuidedView(
        page: ReaderPage,
        readingDirection: PanelReadingDirection,
    ) {
        guidedViewJob?.cancel()
        guidedViewJob = null
        val generation = guidedViewGate.beginGeneration()
        if (!preferences.guidedViewEnabled().get()) {
            return
        }
        guidedViewJob =
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val status =
                        if (page.status == Page.State.READY || page.status == Page.State.ERROR) {
                            page.status
                        } else {
                            page.statusFlow.first { it == Page.State.READY || it == Page.State.ERROR }
                        }
                    if (status != Page.State.READY) return@launch
                    ensureActive()
                    val bytes = page.stream?.invoke()?.use { it.readBytes() } ?: return@launch
                    ensureActive()
                    val bitmap = decodeGuidedViewBitmap(bytes)
                    val candidateController = GuidedViewController()
                    val detectedState =
                        try {
                            candidateController.analyzeBitmap(
                                pageIndex = page.index,
                                bitmap = bitmap,
                                config = GuidedViewConfig(readingDirection = readingDirection),
                            )
                        } finally {
                            if (!bitmap.isRecycled) {
                                bitmap.recycle()
                            }
                        }
                    guidedViewGate.publishIfCurrent(
                        generation = generation,
                        isCoroutineActive = isActive,
                        candidateController = candidateController,
                        detectedState = detectedState,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Timber.w(e, "Guided view panel analysis failed for page %d", page.index)
                }
            }
    }

    fun nextGuidedPanel(): PanelRect? = guidedViewGate.nextPanel()

    fun previousGuidedPanel(): PanelRect? = guidedViewGate.previousPanel()

    fun resetGuidedView() {
        guidedViewJob?.cancel()
        guidedViewJob = null
        guidedViewGate.reset()
    }

    private fun loadMokuroSidecarForChapter(chapter: ReaderChapter) {
        ocrCoordinator.resetChapter()
        val currentManga = manga ?: return
        if (currentManga.source != LocalSource.ID) return
        val localSource = sourceManager.get(LocalSource.ID) as? LocalSource ?: return
        val chapterFile =
            runCatching { localSource.getFormat(chapter.chapter) }
                .getOrNull()
                ?.let { format ->
                    when (format) {
                        is LocalSource.Format.Directory -> format.file
                        is LocalSource.Format.Archive -> format.file
                        is LocalSource.Format.Epub -> format.file
                        is LocalSource.Format.Pdf -> format.file
                    }
                }
                ?: return
        ocrCoordinator.loadLocalChapterSidecar(chapterFile)
    }

    fun lookupOcrAt(
        page: ReaderPage,
        normalizedX: Float,
        normalizedY: Float,
        viewportWidth: Float = 0f,
        viewportHeight: Float = 0f,
    ) {
        ocrJob?.cancel()
        ocrJob =
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    ocrCoordinator.reloadPersistedDictionaries(preferences.context)
                    val pageKey = page.pageFileName ?: page.url.takeIf { it.isNotBlank() }
                    var result =
                        ocrCoordinator.hitTestAndLookup(
                            pageIndex = page.index,
                            normalizedX = normalizedX,
                            normalizedY = normalizedY,
                            pageKey = pageKey,
                            viewportWidth = viewportWidth,
                            viewportHeight = viewportHeight,
                        )
                    if (result == null) {
                        val bytes =
                            if (page.status == Page.State.READY) {
                                page.stream?.invoke()?.use { it.readBytes() }
                            } else {
                                null
                            }
                        ensureActive()
                        ocrCoordinator.recognizePage(
                            pageIndex = page.index,
                            imageBytes = bytes,
                            pageKey = pageKey,
                        )
                        result =
                            ocrCoordinator.hitTestAndLookup(
                                pageIndex = page.index,
                                normalizedX = normalizedX,
                                normalizedY = normalizedY,
                                pageKey = pageKey,
                                viewportWidth = viewportWidth,
                                viewportHeight = viewportHeight,
                            )
                    }
                    eventChannel.send(Event.OcrLookupResult(result))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Timber.w(e, "OCR lookup failed for page %d", page.index)
                    eventChannel.send(Event.OcrLookupResult(null))
                }
            }
    }

    fun searchChapterOcr(query: String): List<OcrSearchMatch> = ocrCoordinator.searchChapter(query)

    fun addSrsCardFromLookup(lookup: OcrHitLookupResult): SrsCard? {
        val card =
            ocrCoordinator.addSrsCardFromLookup(
                lookup = lookup,
                seriesTitle = manga?.title.orEmpty(),
                chapterName = getCurrentChapter()?.chapter?.name.orEmpty(),
            ) ?: return null
        viewModelScope.launch {
            eventChannel.send(Event.SrsCardAdded(card))
        }
        return card
    }

    fun reviewSrsCard(
        cardId: String,
        rating: SrsRating,
    ): SrsCard? = ocrCoordinator.reviewSrsCard(cardId, rating)

    fun exportSrsAnkiTsv(): String = ocrCoordinator.exportAnkiTsv()

    fun exportSrsCsv(): String = ocrCoordinator.exportCsv()

    fun clearOcrLookup() {
        ocrCoordinator.clearActiveLookup()
    }

    fun destroyOcr() {
        ocrJob?.cancel()
        ocrJob = null
        ocrCoordinator.destroy()
    }

    private fun buildPageFilename(
        context: Context,
        manga: Manga,
        chapter: Chapter,
        pageSuffix: String,
        extension: String,
    ): String =
        DiskUtil.buildValidFilename(
            "${manga.title} - ${chapter.preferredChapterName(context, manga, preferences)}".take(225),
        ) + " - $pageSuffix.$extension"

    private fun buildPicturesRelativePath(
        context: Context,
        manga: Manga,
    ): String =
        buildString {
            append(Environment.DIRECTORY_PICTURES)
            append(File.separator)
            append(context.getString(R.string.app_name))
            if (preferences.folderPerManga().get()) {
                append(File.separator)
                append(DiskUtil.buildValidFilename(manga.title))
            }
        }

    private fun buildLegacyPicturesDir(
        context: Context,
        manga: Manga,
    ): File {
        @Suppress("DEPRECATION")
        val baseDir =
            Environment.getExternalStorageDirectory().absolutePath +
                File.separator + Environment.DIRECTORY_PICTURES +
                File.separator + context.getString(R.string.app_name)
        return if (preferences.folderPerManga().get()) {
            File(baseDir + File.separator + DiskUtil.buildValidFilename(manga.title))
        } else {
            File(baseDir)
        }
    }

    private fun saveToMediaStore(
        context: Context,
        filename: String,
        mimeType: String,
        relativePath: String,
        write: (OutputStream) -> Unit,
    ): Uri {
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Failed to create MediaStore entry for $filename")
        try {
            val output =
                resolver.openOutputStream(uri)
                    ?: throw IOException("Failed to open output stream for $uri")
            output.use(write)
            val completed = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, completed, null, null)
            return uri
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
    }

    private fun saveImage(
        page: ReaderPage,
        directory: File,
        manga: Manga,
    ): File {
        val stream = page.stream ?: throw IOException("Page stream unavailable")
        val type = ImageUtil.findImageType(stream) ?: throw IOException("Not an image")
        val context = AppGraph.get().application

        directory.mkdirs()

        val filename = buildPageFilename(context, manga, page.chapter.chapter, "${page.number}", type.extension)
        val destFile = File(directory, filename)
        stream().use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return destFile
    }

    private fun mergePages(
        page1: ReaderPage,
        page2: ReaderPage,
        isLTR: Boolean,
        @ColorInt bg: Int,
    ): InputStream {
        val stream1 = page1.stream ?: throw IOException("Page stream unavailable")
        ImageUtil.findImageType(stream1) ?: throw IOException("Not an image")
        val stream2 = page2.stream ?: throw IOException("Page stream unavailable")
        ImageUtil.findImageType(stream2) ?: throw IOException("Not an image")

        val imageBytes = stream1().use { it.readBytes() }
        val imageBytes2 = stream2().use { it.readBytes() }

        var imageBitmap: Bitmap? = null
        var imageBitmap2: Bitmap? = null
        return try {
            imageBitmap = decodePageBitmap(imageBytes)
            imageBitmap2 = decodePageBitmap(imageBytes2)
            ImageUtil.mergeBitmaps(imageBitmap, imageBitmap2, isLTR, bg)
        } finally {
            imageBitmap?.let { if (!it.isRecycled) it.recycle() }
            imageBitmap2?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun saveImages(
        page1: ReaderPage,
        page2: ReaderPage,
        isLTR: Boolean,
        @ColorInt bg: Int,
        directory: File,
        manga: Manga,
    ): File {
        val context = AppGraph.get().application
        directory.mkdirs()
        val filename =
            buildPageFilename(context, manga, page1.chapter.chapter, "${page1.number}-${page2.number}", "jpg")
        val destFile = File(directory, filename)
        mergePages(page1, page2, isLTR, bg).use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return destFile
    }

    private fun launchSaveImage(
        manga: Manga,
        saveToQ: (Context, String) -> Uri,
        saveLegacy: (File) -> File,
    ) {
        val context = AppGraph.get().application
        val notifier = SaveImageNotifier(context.localeContext)
        notifier.onClear()

        viewModelScope.launchNonCancellable {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val uri = saveToQ(context, buildPicturesRelativePath(context, manga))
                    notifier.onComplete(uri)
                    eventChannel.send(Event.SavedImage(SaveImageResult.Success(uri)))
                } else {
                    val file = saveLegacy(buildLegacyPicturesDir(context, manga))
                    DiskUtil.scanMedia(context, file)
                    notifier.onComplete(file)
                    eventChannel.send(Event.SavedImage(SaveImageResult.Success(file.getUriCompat(context))))
                }
            } catch (e: Exception) {
                notifier.onError(e.message)
                eventChannel.send(Event.SavedImage(SaveImageResult.Error(e)))
            }
        }
    }

    fun saveImage(page: ReaderPage) {
        if (page.status != Page.State.READY) return
        val manga = manga ?: return
        launchSaveImage(
            manga = manga,
            saveToQ = { context, relativePath ->
                val stream = page.stream ?: throw IOException("Page stream unavailable")
                val type = ImageUtil.findImageType(stream) ?: throw IOException("Not an image")
                val filename =
                    buildPageFilename(context, manga, page.chapter.chapter, "${page.number}", type.extension)
                saveToMediaStore(context, filename, type.mime, relativePath) { output ->
                    stream().use { input -> input.copyTo(output) }
                }
            },
            saveLegacy = { directory -> saveImage(page, directory, manga) },
        )
    }

    fun saveImages(
        firstPage: ReaderPage,
        secondPage: ReaderPage,
        isLTR: Boolean,
        @ColorInt bg: Int,
    ) {
        if (firstPage.status != Page.State.READY || secondPage.status != Page.State.READY) return
        val manga = manga ?: return
        launchSaveImage(
            manga = manga,
            saveToQ = { context, relativePath ->
                val filename =
                    buildPageFilename(
                        context,
                        manga,
                        firstPage.chapter.chapter,
                        "${firstPage.number}-${secondPage.number}",
                        "jpg",
                    )
                saveToMediaStore(context, filename, "image/jpeg", relativePath) { output ->
                    mergePages(firstPage, secondPage, isLTR, bg).use { input -> input.copyTo(output) }
                }
            },
            saveLegacy = { directory -> saveImages(firstPage, secondPage, isLTR, bg, directory, manga) },
        )
    }

    private fun launchSharedImageTask(
        sendErrorEvent: Boolean = true,
        block: suspend (Context, File) -> Event,
    ) {
        val context = AppGraph.get().application
        val destDir = File(context.cacheDir, "shared_image")

        viewModelScope.launchNonCancellable {
            try {
                destDir.deleteRecursively()
                eventChannel.send(block(context, destDir))
            } catch (e: Exception) {
                Timber.e(e)
                if (sendErrorEvent) {
                    eventChannel.send(Event.ShareImageError(e))
                }
            }
        }
    }

    fun shareImage(page: ReaderPage) {
        if (page.status != Page.State.READY) return
        val manga = manga ?: return
        launchSharedImageTask { _, destDir ->
            Event.ShareImage(saveImage(page, destDir, manga), page)
        }
    }

    fun copyImage(page: ReaderPage) {
        if (page.status != Page.State.READY) return
        val manga = manga ?: return
        launchSharedImageTask(sendErrorEvent = false) { _, destDir ->
            Event.CopyImage(saveImage(page, destDir, manga))
        }
    }

    fun shareImages(
        firstPage: ReaderPage,
        secondPage: ReaderPage,
        isLTR: Boolean,
        @ColorInt bg: Int,
    ) {
        if (firstPage.status != Page.State.READY || secondPage.status != Page.State.READY) return
        val manga = manga ?: return
        launchSharedImageTask { _, destDir ->
            Event.ShareImage(saveImages(firstPage, secondPage, isLTR, bg, destDir, manga), firstPage, secondPage)
        }
    }

    fun shareCroppedPage(
        page: ReaderPage,
        cropRect: NormalizedCropRect,
        @ColorInt bg: Int = Color.BLACK,
    ) {
        shareCroppedPages(listOf(page), cropRect, bg)
    }

    fun shareCroppedPages(
        pages: List<ReaderPage>,
        cropRect: NormalizedCropRect,
        @ColorInt bg: Int = Color.BLACK,
    ) {
        shareProcessedPages(pages = pages, minPages = 1, bg = bg, cropRect = cropRect)
    }

    private fun shareProcessedPages(
        pages: List<ReaderPage>,
        minPages: Int,
        @ColorInt bg: Int,
        cropRect: NormalizedCropRect?,
    ) {
        val readyPages =
            pages
                .filter { it.status == Page.State.READY && it.stream != null }
                .take(PanelCropAndStitch.DEFAULT_MAX_STRIPS)
        if (readyPages.size < minPages) return
        val manga = manga ?: return

        launchSharedImageTask { context, destDir ->
            val decoded = mutableListOf<Bitmap>()
            var stitched: Bitmap? = null
            var croppedBitmap: Bitmap? = null
            try {
                destDir.mkdirs()
                val finalBitmap =
                    if (cropRect != null && readyPages.size == 1) {
                        val bytes =
                            readyPages.first().stream?.invoke()?.use { it.readBytes() }
                                ?: throw IOException("Missing page stream")
                        croppedBitmap = decodeCroppedRegionOrNull(bytes, cropRect)
                        if (croppedBitmap == null) {
                            val source = decodePageBitmap(bytes)
                            decoded.add(source)
                            croppedBitmap = PanelCropAndStitch.cropBitmap(source, cropRect)
                        }
                        croppedBitmap ?: throw IOException("Failed to crop panel")
                    } else {
                        for (page in readyPages) {
                            val bytes = page.stream?.invoke()?.use { it.readBytes() } ?: continue
                            decoded.add(decodePageBitmap(bytes))
                        }
                        stitched =
                            PanelCropAndStitch.stitchBitmapsVertically(decoded, backgroundColor = bg)
                                ?: throw IOException("Failed to stitch strips")
                        if (cropRect != null) {
                            croppedBitmap = PanelCropAndStitch.cropBitmap(stitched, cropRect)
                            croppedBitmap ?: throw IOException("Failed to crop panel")
                        } else {
                            stitched
                        }
                    }
                val first = readyPages.first()
                val last = readyPages.last()
                val baseTag = if (readyPages.size == 1) "${first.number}" else "${first.number}-${last.number}"
                val pageTag = if (cropRect != null) "$baseTag-crop" else baseTag
                val filename = buildPageFilename(context, manga, first.chapter.chapter, pageTag, "png")
                val destFile = File(destDir, filename)
                destFile.outputStream().use { out ->
                    finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                Event.ShareImage(destFile, first, if (readyPages.size > 1) last else null)
            } finally {
                croppedBitmap?.let { bmp ->
                    if (!bmp.isRecycled && bmp !== stitched && decoded.none { it === bmp }) {
                        bmp.recycle()
                    }
                }
                stitched?.let { if (!it.isRecycled) it.recycle() }
                decoded.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun decodeCroppedRegionOrNull(
        bytes: ByteArray,
        cropRect: NormalizedCropRect,
    ): Bitmap? =
        runCatching {
            val decoder =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    android.graphics.BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
                } else {
                    android.graphics.BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
                } ?: return null
            try {
                val pixelRect = PanelCropAndStitch.clampPixelCropRect(cropRect, decoder.width, decoder.height) ?: return null
                decoder.decodeRegion(
                    android.graphics.Rect(pixelRect.left, pixelRect.top, pixelRect.right, pixelRect.bottom),
                    BitmapFactory.Options(),
                )
            } finally {
                decoder.recycle()
            }
        }.getOrNull()

    fun shareStitchedPages(
        pages: List<ReaderPage>,
        @ColorInt bg: Int,
    ) {
        shareProcessedPages(pages = pages, minPages = 2, bg = bg, cropRect = null)
    }

    /**
     * Sets the image of this [page] as cover and notifies the UI of the result.
     */
    fun setAsCover(page: ReaderPage) {
        if (page.status != Page.State.READY) return
        val manga = manga ?: return
        val stream = page.stream ?: return

        viewModelScope.launchNonCancellable {
            val result =
                try {
                    if (manga.isLocal()) {
                        val context = AppGraph.get().application
                        coverCache.deleteFromCache(manga)
                        LocalSource.updateCover(context, manga, stream())
                        SetAsCoverResult.Success
                    } else {
                        if (manga.favorite) {
                            coverCache.setCustomCoverToCache(manga, stream())
                            SetAsCoverResult.Success
                        } else {
                            SetAsCoverResult.AddToLibraryFirst
                        }
                    }
                } catch (e: Exception) {
                    SetAsCoverResult.Error
                }
            eventChannel.send(Event.SetCoverResult(result))
        }
    }

    /**
     * Results of the set as cover feature.
     */
    enum class SetAsCoverResult {
        Success,
        AddToLibraryFirst,
        Error,
    }

    /**
     * Results of the save image feature.
     */
    sealed class SaveImageResult {
        class Success(
            val uri: Uri,
        ) : SaveImageResult()

        class Error(
            val error: Throwable,
        ) : SaveImageResult()
    }

    /**
     * Starts the service that updates the last chapter read in sync services. This operation
     * will run in a background thread and errors are ignored.
     */
    private fun updateTrackChapterAfterReading(readerChapter: ReaderChapter) {
        if (isOfflineSession || !preferences.autoUpdateTrack()) return

        launchIO {
            val newChapterRead = readerChapter.chapter.chapter_number
            val errors = updateTrackChapterRead(db, preferences, manga?.id, newChapterRead, true)
            if (errors.isNotEmpty()) {
                eventChannel.send(Event.ShareTrackingError(errors))
            }
        }
    }

    /**
     * Enqueues this [chapter] to be deleted when [deletePendingChapters] is called. The download
     * manager handles persisting it across process deaths.
     */
    private fun enqueueDeleteReadChapters(chapter: ReaderChapter) {
        if (isOfflineSession || !chapter.chapter.read) return
        val manga = manga ?: return

        launchIO {
            runCatching {
                downloadManager.enqueueDeleteChapters(listOf(chapter.chapter), manga)
            }
        }
    }

    /**
     * Deletes all the pending chapters. This operation will run in a background thread and errors
     * are ignored.
     */
    private fun deletePendingChapters() {
        launchIO {
            runCatching {
                downloadManager.deletePendingChapters()
            }
        }
    }

    data class State(
        val manga: Manga? = null,
        val viewerChapters: ViewerChapters? = null,
        val isLoadingAdjacentChapter: Boolean = false,
    )

    sealed class Event {
        object ReloadViewerChapters : Event()

        object ReloadMangaAndChapters : Event()

        data class SetOrientation(
            val orientation: Int,
        ) : Event()

        data class SetCoverResult(
            val result: SetAsCoverResult,
        ) : Event()

        data class SavedImage(
            val result: SaveImageResult,
        ) : Event()

        data class ShareImage(
            val file: File,
            val page: ReaderPage,
            val extraPage: ReaderPage? = null,
        ) : Event()

        data class ShareImageError(
            val error: Throwable,
        ) : Event()

        data class CopyImage(
            val file: File,
        ) : Event()

        data class ShareTrackingError(
            val errors: List<Pair<TrackService, String?>>,
        ) : Event()

        data class AutoSwitchedToWebtoon(
            val persistedForSeries: Boolean,
        ) : Event()

        data class OcrLookupResult(
            val result: OcrHitLookupResult?,
        ) : Event()

        data class SrsCardAdded(
            val card: SrsCard,
        ) : Event()
    }
}

internal class GuidedViewGenerationGate(
    private val guidedViewController: GuidedViewController = GuidedViewController(),
) {
    private val lock = Any()
    private var activeController: GuidedViewController = guidedViewController
    private var guidedViewGeneration: Long = 0L
    private val mutableState = MutableStateFlow(GuidedViewState())
    val state: StateFlow<GuidedViewState> = mutableState.asStateFlow()

    val currentGeneration: Long
        get() = synchronized(lock) { guidedViewGeneration }

    fun beginGeneration(): Long =
        synchronized(lock) {
            guidedViewGeneration += 1L
            guidedViewController.reset()
            activeController.reset()
            activeController = guidedViewController
            mutableState.value = GuidedViewState()
            guidedViewGeneration
        }

    fun publishIfCurrent(
        generation: Long,
        isCoroutineActive: Boolean,
        candidateController: GuidedViewController,
        detectedState: GuidedViewState,
    ): Boolean =
        synchronized(lock) {
            if (!isCoroutineActive || generation != guidedViewGeneration) {
                return false
            }
            activeController = candidateController
            mutableState.value = detectedState
            true
        }

    fun nextPanel(): PanelRect? =
        synchronized(lock) {
            val panel = activeController.nextPanel() ?: return null
            mutableState.value = activeController.current
            panel
        }

    fun previousPanel(): PanelRect? =
        synchronized(lock) {
            val panel = activeController.previousPanel() ?: return null
            mutableState.value = activeController.current
            panel
        }

    fun reset(): Long = beginGeneration()
}
