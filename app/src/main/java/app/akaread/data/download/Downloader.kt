package app.akaread.data.download

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import app.akaread.R
import app.akaread.data.cache.ChapterCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.model.Download
import app.akaread.data.download.model.DownloadQueue
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.merged.MergeSettings
import app.akaread.data.merged.MergedChapterEntry
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.data.metadata.COMIC_INFO_FILE
import app.akaread.data.metadata.getComicInfo
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.network.HttpException
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.reader.audio.ReaderAudioManifest
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.chapter.ScanlatorPriorityStore
import app.akaread.util.chapter.isAccessible
import app.akaread.util.storage.DiskUtil
import app.akaread.util.storage.DiskUtil.NOMEDIA_FILE
import app.akaread.util.storage.archive.ZipWriter
import app.akaread.util.storage.archive.openFileDescriptorOrNull
import app.akaread.util.storage.saveTo
import app.akaread.util.system.ImageUtil
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapMerge
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.Response
import timber.log.Timber
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.ZonedDateTime
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.time.Duration.Companion.seconds

/**
 * This class is the one in charge of downloading chapters.
 *
 * Its [queue] contains the list of chapters to download. In order to download them, the downloader
 * job must be running - it picks what to work on off the queue's own state, so adding to the queue
 * is enough to have it start on them.
 *
 * The queue manipulation must be done in one thread (currently the main thread) to avoid unexpected
 * behavior, but it's safe to read it from multiple threads.
 *
 * @param context the application context.
 * @param provider the downloads directory provider.
 * @param cache the downloads cache, used to add the downloads to the cache after their completion.
 * @param sourceManager the source manager.
 */
class Downloader(
    private val context: Context,
    private val provider: DownloadProvider,
    private val cache: DownloadCache,
    private val sourceManager: SourceManager,
    private val eventSink: DownloadEventSink = DownloadNotifier(context),
) {
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val chapterCache: ChapterCache by fromAppGraph { it.chapterCache }
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val mergedSeriesManager: MergedSeriesManager by fromAppGraph { it.mergedSeriesManager }
    private val scanlatorPriorityStore: ScanlatorPriorityStore by fromAppGraph { it.scanlatorPriorityStore }
    private val downloadFallbackResolver: DownloadFallbackResolver by fromAppGraph { it.downloadFallbackResolver }

    private val attemptedFallbackKeys = ConcurrentHashMap<Pair<String, Float>, MutableSet<FallbackAttemptKey>>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Store for persisting downloads across restarts.
     */
    private val store by lazy { DownloadStore(context, sourceManager) }

    /**
     * Queue where active downloads are kept.
     */
    val queue = DownloadQueue(storeProvider = { store }, scope = scope)

    private var pausedNotificationJob: Job? = null

    /**
     * Job deciding what to download and running it.
     */
    private var downloaderJob: Job? = null

    private val activeDownloadJobs = ConcurrentHashMap<Long, Job>()

    /**
     * Whether the downloader is running.
     */
    val isRunning: Boolean
        get() = downloaderJob?.isActive == true

    /**
     * Whether the downloader is paused
     */
    @Volatile
    var isPaused: Boolean = false

    private val restoreDone = CompletableDeferred<Unit>()

    init {
        scope.launch {
            try {
                sourceManager.awaitLoaded()
                val chapters = store.restore()
                withContext(Dispatchers.Main.immediate) {
                    val existing = mutableListOf<Download>()
                    val toAdd = mutableListOf<Download>()
                    for (download in chapters) {
                        val queued = queue.findByChapterId(download.chapter.id)
                        if (queued == null) {
                            toAdd.add(download)
                        } else {
                            existing.add(queued)
                        }
                    }
                    if (toAdd.isNotEmpty()) {
                        queue.addAll(toAdd)
                    }
                    if (existing.isNotEmpty()) {
                        store.addAll(existing)
                    }
                    DownloadJob.callListeners()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to restore download queue")
            } finally {
                restoreDone.complete(Unit)
            }
        }
    }

    suspend fun awaitRestored() {
        restoreDone.await()
    }

    /**
     * Starts the downloader. It doesn't do anything if it's already running or there isn't anything
     * to download.
     *
     * @return true if the downloader is started, false otherwise.
     */
    fun start(): Boolean {
        if (isRunning || queue.isEmpty()) {
            return false
        }

        val pending = queue.filter { it.status != Download.State.DOWNLOADED }
        pending.forEach { if (it.status != Download.State.QUEUE) it.status = Download.State.QUEUE }

        isPaused = false
        pausedNotificationJob?.cancel()
        pausedNotificationJob = null

        // Statuses first: the job picks its first batch off the queue as it starts
        launchDownloaderJob()
        return pending.isNotEmpty()
    }

    /**
     * Stops the downloader.
     */
    fun stop(reason: String? = null) {
        cancelDownloaderJob()
        pausedNotificationJob?.cancel()
        pausedNotificationJob = null
        queue
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.ERROR }

        if (reason != null) {
            eventSink.onWarning(reason)
            return
        }

        DownloadJob.stop(context)
        if (isPaused && queue.isNotEmpty()) {
            pausedNotificationJob =
                scope.launch {
                    delay(150)
                    eventSink.onDownloadPaused()
                }
        } else if (queue.isEmpty()) {
            eventSink.onQueueEmpty()
        } else {
            eventSink.dismiss()
        }
        DownloadJob.callListeners(false)
        isPaused = false
    }

    /**
     * Pauses the downloader
     */
    fun pause() {
        cancelDownloaderJob()
        queue
            .filter { it.status == Download.State.DOWNLOADING }
            .forEach { it.status = Download.State.QUEUE }
        isPaused = true
    }

    /**
     * Removes everything from the queue.
     *
     * @param isNotification value that determines if status is set (needed for view updates)
     */
    fun clearQueue(isNotification: Boolean = false) {
        cancelDownloaderJob()
        pausedNotificationJob?.cancel()
        pausedNotificationJob = null

        // Needed to update the chapter view
        if (isNotification) {
            queue
                .filter { it.status == Download.State.QUEUE }
                .forEach { it.status = Download.State.NOT_DOWNLOADED }
        }
        queue.clear()
        attemptedFallbackKeys.clear()
        eventSink.onQueueEmpty()
    }

    /**
     * Removes everything from the queue for a certain manga
     *
     * @param isNotification value that determines if status is set (needed for view updates)
     */
    fun clearQueue(
        manga: Manga,
        isNotification: Boolean = false,
    ) {
        // Needed to update the chapter view
        if (isNotification) {
            queue
                .filter { it.status == Download.State.QUEUE && it.manga.id == manga.id }
                .forEach { it.status = Download.State.NOT_DOWNLOADED }
        }
        queue.remove(manga)
        if (queue.isEmpty()) {
            stop()
        } else {
            eventSink.dismiss()
        }
    }

    /**
     * Selects up to two chapters from each active source. Recomputed whenever the
     * queue changes, the setting changes, or an active download errors - that last one frees up
     * its source for the next chapter without the queue itself having changed.
     */
    private fun launchDownloaderJob() {
        if (isRunning) return

        downloaderJob =
            scope.launch {
                val chaptersPerSource = if (preferences.parallelChapterDownloads().get()) 2 else 1
                val pageLimit = preferences.numberOfConcurrentPageDownloads().get().coerceIn(1, 15)
                val pageSlots = mutableMapOf<Long, Semaphore>()
                val activeDownloadsFlow =
                    combine(
                        queue.state,
                        preferences.numberOfConcurrentSourceDownloads().asFlow(),
                    ) { queued, parallelCount -> queued to parallelCount }
                        .transformLatest { (queued, parallelCount) ->
                            while (true) {
                                val activeDownloads =
                                    queued
                                        .asSequence()
                                        .filter { it.status == Download.State.QUEUE || it.status == Download.State.DOWNLOADING }
                                        .selectDownloads(parallelCount, chaptersPerSource) { it.source.id }
                                emit(activeDownloads)

                                if (activeDownloads.isEmpty()) break
                                // Suspend until one of them errors, then re-pick
                                combine(activeDownloads.map(Download::statusFlow)) { states ->
                                    states.contains(Download.State.ERROR)
                                }.filter { it }
                                    .first()
                            }
                        }.distinctUntilChanged()

                // supervisorScope so one failed chapter doesn't take the rest down with it
                supervisorScope {
                    val downloadJobs = mutableMapOf<Download, Job>()

                    activeDownloadsFlow.collect { activeDownloads ->
                        val toStop = downloadJobs.filterKeys { it !in activeDownloads }
                        toStop.forEach { (download, job) ->
                            job.cancelAndJoin()
                            if (download.status == Download.State.DOWNLOADING) download.status = Download.State.QUEUE
                            downloadJobs.remove(download)
                        }

                        activeDownloads
                            .filter { it !in downloadJobs }
                            .forEach { download ->
                                val slots = pageSlots.getOrPut(download.source.id) { Semaphore(pageLimit) }
                                val job = launchDownloadJob(download, slots, pageLimit)
                                downloadJobs[download] = job
                                download.chapter.id?.let { id ->
                                    activeDownloadJobs[id] = job
                                    job.invokeOnCompletion { activeDownloadJobs.remove(id, job) }
                                }
                            }
                    }
                }
            }
    }

    private fun CoroutineScope.launchDownloadJob(
        download: Download,
        pageSlots: Semaphore,
        pageLimit: Int,
    ) = launch(Dispatchers.IO) {
        try {
            downloadChapter(download, pageSlots, pageLimit)
            val fallbackDownload =
                if (download.status == Download.State.ERROR) {
                    resolveFallbackDownload(download)
                } else {
                    null
                }
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                if (fallbackDownload != null) {
                    queue.remove(download)
                    if (queue.findByChapterId(fallbackDownload.chapter.id) == null) {
                        queue.addAll(listOf(fallbackDownload))
                    }
                } else {
                    if (download.status == Download.State.DOWNLOADED) {
                        clearFallbackAttempts(download)
                    }
                    completeDownload(download)
                }
            }
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            Timber.e(e)
            eventSink.onError(e.message)
            stop()
        }
    }

    private fun fallbackTrackingKey(download: Download): Pair<String, Float> {
        val mergedConfig = mergedSeriesManager.findConfigContaining(download.manga.url, download.manga.source)
        val groupKey =
            if (mergedConfig != null) {
                "${mergedConfig.primarySourceId}:${mergedConfig.primaryUrl}"
            } else {
                "${download.manga.source}:${download.manga.url}"
            }
        return groupKey to download.chapter.chapter_number
    }

    private fun clearFallbackAttempts(download: Download) {
        if (!download.chapter.isRecognizedNumber) return
        attemptedFallbackKeys.remove(fallbackTrackingKey(download))
    }

    private fun resolveFallbackDownload(failedDownload: Download): Download? {
        if (!preferences.enableDownloadFallback().get()) return null
        if (!failedDownload.chapter.isRecognizedNumber) return null

        val trackingKey = fallbackTrackingKey(failedDownload)
        val attempted =
            attemptedFallbackKeys.computeIfAbsent(trackingKey) { ConcurrentHashMap.newKeySet() }
        attempted.add(FallbackAttemptKey(failedDownload.source.id, failedDownload.chapter.url))

        val mergedConfig =
            mergedSeriesManager.findConfigContaining(failedDownload.manga.url, failedDownload.manga.source)
        val mergeSettings = mergedConfig?.settings ?: MergeSettings()
        val seriesKey = ScanlatorPriorityStore.seriesKey(failedDownload.manga.source, failedDownload.manga.url)
        val scanlatorConfig =
            scanlatorPriorityStore.getConfig(
                seriesKey = seriesKey,
                fallbackGlobalExcludeBlank = preferences.excludeBlankScanlators().get(),
            )

        val entries = mutableListOf<MergedChapterEntry<Chapter>>()
        val mangaBySourceAndUrl = HashMap<Pair<Long, String>, Manga>()

        mangaBySourceAndUrl[failedDownload.manga.source to failedDownload.manga.url] = failedDownload.manga
        db.getChapters(failedDownload.manga).executeAsBlocking().forEach { chapter ->
            entries +=
                MergedChapterEntry(
                    chapter = chapter,
                    sourceId = failedDownload.manga.source,
                    seriesUrl = failedDownload.manga.url,
                    sourcePriorityIndex = mergeSettings.priorityIndexOf(failedDownload.manga.source, 0),
                )
        }

        if (mergedConfig != null && mergeSettings.downloadFallbackEnabled) {
            val linkedTargets =
                buildList {
                    add(mergedConfig.primaryUrl to mergedConfig.primarySourceId)
                    mergedConfig.orderedEnabledReferences().forEach { add(it.url to it.sourceId) }
                }
            linkedTargets.forEachIndexed { index, (url, sourceId) ->
                if (url == failedDownload.manga.url && sourceId == failedDownload.manga.source) return@forEachIndexed
                val linkedManga = db.getManga(url, sourceId).executeAsBlocking() ?: return@forEachIndexed
                mangaBySourceAndUrl[sourceId to url] = linkedManga
                db.getChapters(linkedManga).executeAsBlocking().forEach { chapter ->
                    entries +=
                        MergedChapterEntry(
                            chapter = chapter,
                            sourceId = sourceId,
                            seriesUrl = url,
                            sourcePriorityIndex = mergeSettings.priorityIndexOf(sourceId, index + 1),
                        )
                }
            }
        }

        val candidates =
            downloadFallbackResolver.resolveCandidates(
                failedChapter = failedDownload.chapter,
                primarySourceId = failedDownload.source.id,
                availableEntries = entries,
                attemptedKeys = attempted,
                mergeSettings = mergeSettings,
                scanlatorConfig = scanlatorConfig,
            )

        for (candidate in candidates) {
            val candidateSource = sourceManager.get(candidate.sourceId) as? HttpSource ?: continue
            val candidateManga = mangaBySourceAndUrl[candidate.sourceId to candidate.seriesUrl] ?: continue
            if (provider.findChapterDir(candidate.chapter, candidateManga, candidateSource) != null) continue
            attempted.add(candidate.attemptKey)
            return Download(candidateSource, candidateManga, candidate.chapter)
        }
        return null
    }

    internal suspend fun cancelActiveDownloads(chapters: List<Chapter>) {
        val jobs = chapters.mapNotNull { it.id?.let { id -> activeDownloadJobs.remove(id) } }
        jobs.forEach { it.cancelAndJoin() }
    }

    /**
     * Stops the job that decides what to download, cancelling anything in flight.
     */
    private fun cancelDownloaderJob() {
        downloaderJob?.cancel()
        downloaderJob = null
        activeDownloadJobs.clear()
    }

    /**
     * Creates a download object for every chapter and adds them to the downloads queue.
     *
     * @param manga the manga of the chapters to download.
     * @param chapters the list of chapters to download.
     * @param autoStart whether to start the downloader after enqueing the chapters.
     */
    fun queueChapters(
        manga: Manga,
        chapters: List<Chapter>,
        autoStart: Boolean,
        bypassSchedule: Boolean = false,
    ) = scope.launch {
        if (chapters.isEmpty()) {
            return@launch
        }

        awaitRestored()
        val source = sourceManager.get(manga.source) as? HttpSource ?: return@launch
        val chaptersWithoutDir =
            provider
                .filterChaptersWithoutDir(chapters, manga, source)
                .sortedByDescending { it.source_order }

        val (wasEmpty, chaptersToQueue) =
            withContext(Dispatchers.Main.immediate) {
                val emptyBeforeAdd = queue.isEmpty()
                val pending =
                    chaptersWithoutDir
                        .filter { chapter -> queue.findByChapterId(chapter.id) == null }
                        .map { Download(source, manga, it) }
                if (pending.isNotEmpty()) {
                    queue.addAll(pending)
                }
                emptyBeforeAdd to pending
            }

        if (chaptersToQueue.isNotEmpty()) {
            if (autoStart && wasEmpty) {
                val scheduleEnabled = !bypassSchedule && preferences.downloadScheduleEnabled().get()
                if (scheduleEnabled) {
                    val windowState =
                        DownloadScheduleCalculator.evaluate(
                            now = ZonedDateTime.now(),
                            startMinutes = preferences.downloadScheduleStartMinutes().get(),
                            endMinutes = preferences.downloadScheduleEndMinutes().get(),
                        )
                    if (windowState.isInsideWindow) {
                        DownloadJob.start(context, respectSchedule = true)
                    } else {
                        ScheduledDownloadWorker.scheduleNextWindow(context, preferences, windowState.delayUntilStartMs)
                        eventSink.onDownloadPaused()
                    }
                } else {
                    DownloadJob.start(context, respectSchedule = false)
                }
            } else if (!isRunning && !LibraryUpdateJob.isRunning(context)) {
                eventSink.onDownloadPaused()
            }
        }
    }

    /**
     * Downloads a chapter.
     *
     * Must leave [download] in either DOWNLOADED or ERROR on every path out. Anything at or below
     * DOWNLOADING still counts as active to [launchDownloaderJob], so returning in one of those
     * states stalls that source for good - nothing would remove it from the queue or signal it.
     *
     * @param download the chapter to be downloaded.
     */
    private suspend fun downloadChapter(
        download: Download,
        pageSlots: Semaphore,
        pageLimit: Int,
    ) {
        val chapName = download.chapter.preferredChapterName(context, download.manga, preferences)
        if (!download.chapter.isAccessible()) {
            download.status = Download.State.ERROR
            return
        }

        try {
            val mangaDir = provider.getMangaDir(download.manga, download.source)
            val availSpace = DiskUtil.getAvailableStorageSpace(context, mangaDir)
            if (availSpace != -1L && availSpace < MIN_DISK_SPACE) {
                download.status = Download.State.ERROR
                eventSink.onError(context.getString(R.string.couldnt_download_low_space), chapName)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                mangaDir.uri.scheme == "file" &&
                !Environment.isExternalStorageManager()
            ) {
                val intent =
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        "package:${context.packageName}".toUri(),
                    )

                download.status = Download.State.ERROR
                eventSink.onError(
                    context.getString(R.string.external_storage_download_notice),
                    chapName,
                    download.manga.title,
                    intent,
                )
                return
            }
            val chapterDirname = provider.getChapterDirName(download.chapter)
            val tmpDir =
                mangaDir.createDirectory(chapterDirname + TMP_DIR_SUFFIX)
                    ?: throw IOException("Failed to create temp chapter directory")

            val pageList =
                download.pages ?: run {
                    val pages = download.source.getPageList(download.chapter)

                    if (pages.isEmpty()) {
                        throw Exception(context.getString(R.string.no_pages_found))
                    }
                    val reIndexedPages =
                        pages.mapIndexed { index, page ->
                            Page(
                                index,
                                page.url,
                                page.imageUrl,
                                page.uri,
                            ).apply {
                                musicKey = page.musicKey
                            }
                        }
                    download.pages = reIndexedPages
                    reIndexedPages
                }

            download.status = Download.State.DOWNLOADING

            pageList.filter { it.imageUrl.isNullOrEmpty() }.forEach { page ->
                page.status = Page.State.LOAD_PAGE
                try {
                    page.imageUrl = download.source.getImageUrl(page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    page.status = Page.State.ERROR
                    eventSink.onError(e.message, chapName, download.manga.title)
                }
            }

            val splitTallImages = preferences.splitTallImages().get()
            val tmpDirIndex = TmpDirFileIndex.fromFiles(tmpDir.listFiles().orEmpty().asList()) { it.name }
            pageList
                .asFlow()
                .flatMapMerge(concurrency = pageLimit) { page ->
                    flow {
                        pageSlots.withPermit {
                            getOrDownloadImage(page, download, tmpDir, tmpDirIndex, chapName, splitTallImages)
                        }
                        emit(page)
                    }.flowOn(Dispatchers.IO)
                }.collect {
                    eventSink.onProgressChange(download)
                }

            if (download.downloadedImages == pageList.size) {
                downloadChapterAudio(download, pageList, tmpDir)
            }

            ensureSuccessfulDownload(download, mangaDir, tmpDir, chapterDirname)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            Timber.e(error)
            download.status = Download.State.ERROR
            eventSink.onError(error.message, chapName, download.manga.title)
        }
    }

    /**
     * Returns the observable which gets the image from the filesystem if it exists or downloads it
     * otherwise.
     *
     * @param page the page to download.
     * @param download the download of the page.
     * @param tmpDir the temporary directory of the download.
     */
    private suspend fun getOrDownloadImage(
        page: Page,
        download: Download,
        tmpDir: UniFile,
        tmpDirIndex: TmpDirFileIndex<UniFile>,
        chapName: String = download.chapter.preferredChapterName(context, download.manga, preferences),
        splitTallImages: Boolean = preferences.splitTallImages().get(),
    ) {
        val imageUrl = page.imageUrl
        if (imageUrl.isNullOrEmpty()) {
            return
        }

        val pageCount = download.pages?.size ?: 0
        val filename = formatPageNumber(page.number, pageCount)
        val tmpFile = tmpDirIndex.findTempFile(filename)
        val imageFile = tmpDirIndex.findImageFile(filename)
        if (imageFile != null && tmpFile != null) {
            tmpFile.delete()
            tmpDirIndex.removeTempFile(filename)
        }

        try {
            val file =
                when {
                    imageFile != null -> imageFile
                    chapterCache.isImageInCache(imageUrl) ->
                        moveImageFromCache(
                            chapterCache.getImageFile(imageUrl),
                            tmpDir,
                            filename,
                            tmpDirIndex,
                        )
                    else -> downloadImage(page, download.source, tmpDir, filename, tmpDirIndex)
                }

            // When the page is ready, set page path, progress (just in case) and status
            val success =
                if (splitTallImages) {
                    val splitCandidate = if (imageFile != null) imageFile else file
                    splitTallImageIfNeeded(page, tmpDir, pageCount, splitCandidate)
                } else {
                    true
                }
            if (!success) {
                eventSink.onError(
                    context.getString(R.string.download_notifier_split_failed),
                    chapName,
                    download.manga.title,
                )
            }
            page.uri = file.uri
            page.progress = 100
            page.status = Page.State.READY
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            // Mark this page as error and allow to download the remaining
            page.progress = 0
            page.status = Page.State.ERROR
            eventSink.onError(e.message, chapName, download.manga.title)
        }
    }

    /**
     * Downloads the image from network to a file in tmpDir.
     *
     * @param page the page to download.
     * @param source the source of the page.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the image.
     */
    private suspend fun downloadImage(
        page: Page,
        source: HttpSource,
        tmpDir: UniFile,
        filename: String,
        tmpDirIndex: TmpDirFileIndex<UniFile>,
    ): UniFile {
        page.status = Page.State.DOWNLOAD_IMAGE
        page.progress = 0
        return flow {
            var file: UniFile? = tmpDirIndex.findTempFile(filename)

            fun requireFile(): UniFile =
                file ?: tmpDir.createFile("$filename.tmp")?.also {
                    file = it
                    tmpDirIndex.putTempFile(filename, it)
                } ?: throw IOException("Failed to create temp file")

            val extension =
                fetchAndWriteResumableImage(
                    existingSize = { file?.length()?.takeIf { it > 0L } ?: 0L },
                    openOutput = { append -> requireFile().openOutputStream(append) },
                    deleteTemp = {
                        file?.delete()
                        tmpDirIndex.removeTempFile(filename)
                        file = null
                    },
                    resetTemp = {
                        file?.delete()
                        tmpDirIndex.removeTempFile(filename)
                        file = null
                    },
                    fetch = { existingSize -> source.getImage(page, existingSize) },
                    hasValidImageHeader = {
                        file?.let { tmp ->
                            ImageUtil.findImageType { tmp.openInputStream() } != null
                        } ?: false
                    },
                    getExtension = { response -> getImageExtension(response, requireFile()) },
                )
            val completedFile = requireFile()
            val finalName = "$filename.$extension"
            if (!completedFile.renameTo(finalName)) {
                throw IOException("Failed to rename downloaded image")
            }
            tmpDirIndex.onTempRenamedToImage(filename, finalName, completedFile)
            emit(completedFile)
        }
            // Retry 3 times, waiting 2, 4 and 8 seconds between attempts.
            .retryWhen { _, attempt ->
                if (attempt < 3) {
                    delay((2L shl attempt.toInt()).seconds)
                    true
                } else {
                    false
                }
            }.first()
    }

    /**
     * Copies the image from cache to file in tmpDir.
     *
     * @param cacheFile the file from cache.
     * @param tmpDir the temporary directory of the download.
     * @param filename the filename of the image.
     */
    private fun moveImageFromCache(
        cacheFile: File,
        tmpDir: UniFile,
        filename: String,
        tmpDirIndex: TmpDirFileIndex<UniFile>,
    ): UniFile {
        tmpDirIndex.findTempFile(filename)?.delete()
        tmpDirIndex.removeTempFile(filename)
        val tmpFile =
            tmpDir.createFile("$filename.tmp")
                ?: throw IOException("Failed to create temp file")
        tmpDirIndex.putTempFile(filename, tmpFile)
        try {
            cacheFile.inputStream().use { input ->
                tmpFile.openOutputStream().use { output ->
                    input.copyTo(output)
                }
            }
            val extension =
                cacheFile.inputStream().buffered().use { ImageUtil.findImageType(it) }
                    ?: throw IOException("Unsupported or corrupt cached image")
            val finalName = "$filename.${extension.extension}"
            if (!tmpFile.renameTo(finalName)) {
                throw IOException("Failed to rename cached image")
            }
            tmpDirIndex.onTempRenamedToImage(filename, finalName, tmpFile)
        } catch (e: Throwable) {
            runCatching { tmpFile.delete() }
            tmpDirIndex.removeTempFile(filename)
            throw e
        }
        chapterCache.removeFileFromCache(cacheFile.name)
        return tmpFile
    }

    /**
     * Returns the extension of the downloaded image from the network response, or if it's null,
     * analyze the file. If everything fails, assume it's a jpg.
     *
     * @param response the network response of the image.
     * @param file the file where the image is already downloaded.
     */
    private fun getImageExtension(
        response: Response,
        file: UniFile,
    ): String {
        // Read content type if it's an image, some servers don't send the right content type.
        val mime =
            response.body
                .contentType()
                ?.takeIf { it.type == "image" }
                ?.let { ct -> "${ct.type}/${ct.subtype}" }
                // Else guess from the uri.
                ?: context.contentResolver.getType(file.uri)
                // Else read magic numbers.
                ?: ImageUtil.findImageType { file.openInputStream() }?.mime

        return ImageUtil.getExtensionFromMimeType(mime)
    }

    private fun splitTallImageIfNeeded(
        page: Page,
        tmpDir: UniFile,
        pageCount: Int,
        knownFile: UniFile? = null,
    ): Boolean {
        val filename = formatPageNumber(page.number, pageCount)
        val imageFile =
            knownFile?.takeIf { file ->
                val name = file.name
                name != null && !name.endsWith(".tmp") && name.startsWith(filename)
            }
                ?: tmpDir.listFiles()?.find { it.name?.startsWith(filename) == true }
                ?: throw Error(context.getString(R.string.download_notifier_split_page_not_found, page.number))
        val imageName = imageFile.name ?: return false
        if (imageName.contains("__")) return true

        return try {
            ImageUtil.splitTallImage(tmpDir, imageFile, filename)
        } catch (e: Exception) {
            Timber.e(e)
            false
        }
    }

    private suspend fun downloadChapterAudio(
        download: Download,
        pages: List<Page>,
        tmpDir: UniFile,
    ) {
        val representativePagesByKey = LinkedHashMap<String, Page>()
        for (page in pages) {
            val key = page.musicKey?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            representativePagesByKey.putIfAbsent(key, page)
        }
        if (representativePagesByKey.isEmpty()) return

        val audioDir =
            tmpDir.findFile(OFFLINE_AUDIO_DIR_NAME)
                ?: tmpDir.createDirectory(OFFLINE_AUDIO_DIR_NAME)
                ?: return
        val trackPathsByKey = LinkedHashMap<String, String>()

        for ((key, representativePage) in representativePagesByKey) {
            val hash = DiskUtil.hashKeyForDisk(key)
            val existingFile =
                audioDir.listFiles()?.firstOrNull { entry ->
                    val name = entry.name.orEmpty()
                    entry.isFile && !name.endsWith(".tmp") && name.startsWith("$hash.") && entry.length() > 0L
                }
            if (existingFile != null) {
                trackPathsByKey[key] = "$OFFLINE_AUDIO_DIR_NAME/${existingFile.name}"
                continue
            }

            try {
                val musicPage =
                    Page(representativePage.index, representativePage.url, representativePage.imageUrl).apply {
                        musicKey = key
                    }
                download.source.getMusic(musicPage).use { response ->
                    if (!response.isSuccessful) return@use
                    val ext =
                        inferAudioExtension(
                            contentType = response.body.contentType()?.let { "${it.type}/${it.subtype}" },
                            url = response.request.url.toString(),
                            musicKey = key,
                        )
                    val tmpFileName = "$hash.$ext.tmp"
                    audioDir.findFile(tmpFileName)?.delete()
                    val tmpFile = audioDir.createFile(tmpFileName) ?: return@use
                    var bytesWritten = 0L
                    try {
                        response.body.byteStream().use { input ->
                            tmpFile.openOutputStream().use { output ->
                                bytesWritten = input.copyTo(output)
                            }
                        }
                        if (bytesWritten <= 0L) {
                            tmpFile.delete()
                            return@use
                        }
                        val finalName = "$hash.$ext"
                        audioDir.findFile(finalName)?.delete()
                        if (!tmpFile.renameTo(finalName)) {
                            tmpFile.delete()
                            return@use
                        }
                        trackPathsByKey[key] = "$OFFLINE_AUDIO_DIR_NAME/$finalName"
                    } catch (e: Throwable) {
                        runCatching { tmpFile.delete() }
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e is VirtualMachineError && e !is StackOverflowError) throw e
                Timber.w(e, "Failed to download offline chapter audio for source %d", download.source.id)
            }
        }

        val sidecarJson = buildOfflineBgmSidecarJson(pages, trackPathsByKey)
        if (sidecarJson != null) {
            try {
                tmpDir.findFile(ReaderAudioManifest.BGM_SIDECAR)?.delete()
                tmpDir.createFile(ReaderAudioManifest.BGM_SIDECAR)?.openOutputStream()?.use { output ->
                    output.write(sidecarJson.toByteArray(Charsets.UTF_8))
                }
            } catch (e: Throwable) {
                Timber.w(e, "Failed to write %s for chapter download", ReaderAudioManifest.BGM_SIDECAR)
                runCatching { tmpDir.findFile(ReaderAudioManifest.BGM_SIDECAR)?.delete() }
            }
        } else {
            runCatching { tmpDir.findFile(ReaderAudioManifest.BGM_SIDECAR)?.delete() }
            if (audioDir.listFiles().isNullOrEmpty()) {
                runCatching { audioDir.delete() }
            }
        }
    }

    /**
     * Checks if the download was successful.
     *
     * @param download the download to check.
     * @param mangaDir the manga directory of the download.
     * @param tmpDir the directory where the download is currently stored.
     * @param dirname the real (non temporary) directory name of the download.
     */
    private fun ensureSuccessfulDownload(
        download: Download,
        mangaDir: UniFile,
        tmpDir: UniFile,
        dirname: String,
    ) {
        val downloadPageCount = download.pages.orEmpty().size
        if (downloadPageCount == 0 || download.downloadedImages != downloadPageCount) {
            // Release this queue slot even when a single page failed.
            download.status = Download.State.ERROR
            return
        }
        // Ensure that the chapter folder has all the pages
        val downloadedImagesCount =
            tmpDir.listFiles().orEmpty().count {
                val fileName = it.name.orEmpty()
                when {
                    !it.isFile -> false
                    fileName == COMIC_INFO_FILE ||
                        fileName == NOMEDIA_FILE ||
                        fileName == ReaderAudioManifest.BGM_SIDECAR ||
                        fileName == OFFLINE_AUDIO_DIR_NAME -> false
                    fileName.endsWith(".tmp") -> false
                    // Only count the first split page and not the others
                    fileName.contains("__") && !fileName.endsWith("__001.jpg") -> false
                    else -> true
                }
            }

        download.status =
            if (downloadedImagesCount == downloadPageCount) {
                // Before archiving, so it ends up inside the CBZ too
                if (preferences.saveComicInfo().get()) {
                    createComicInfoFile(tmpDir, download)
                } else {
                    // Don't leave a stale one from an earlier attempt
                    tmpDir.findFile(COMIC_INFO_FILE)?.delete()
                }

                // Only rename the directory if it's downloaded
                val asCbz = preferences.saveChaptersAsCBZ().get()
                val sizeBytes =
                    if (asCbz) {
                        archiveChapter(mangaDir, dirname, tmpDir)
                        mangaDir.findFile("$dirname.cbz")?.length()?.coerceAtLeast(0L) ?: 0L
                    } else {
                        check(tmpDir.renameTo(dirname)) { "Failed to finalize chapter folder" }
                        val finalizedDir = mangaDir.findFile(dirname)
                        DiskUtil.createNoMediaFile(finalizedDir, context)
                        measureUniFileBytes(finalizedDir)
                    }
                cache.addChapter(
                    chapterDirName = dirname,
                    manga = download.manga,
                    isCbz = asCbz,
                    sizeBytes = sizeBytes,
                    pageCount = downloadPageCount,
                )

                Download.State.DOWNLOADED
            } else {
                Download.State.ERROR
            }
    }

    private fun measureUniFileBytes(file: UniFile?): Long {
        if (file == null) return 0L
        if (file.isFile) return file.length().coerceAtLeast(0L)
        if (!file.isDirectory) return 0L
        var total = 0L
        file.listFiles().orEmpty().forEach { child ->
            total += measureUniFileBytes(child)
        }
        return total
    }

    /**
     * Archive the chapter pages as a CBZ.
     */
    private fun archiveChapter(
        mangaDir: UniFile,
        dirname: String,
        tmpDir: UniFile,
    ) {
        val tmpArchiveName = "$dirname.cbz$TMP_DIR_SUFFIX"
        val finalArchiveName = "$dirname.cbz"
        mangaDir.findFile(tmpArchiveName)?.delete()
        val zip =
            mangaDir.createFile(tmpArchiveName)
                ?: throw IOException("Failed to create chapter archive")
        try {
            val hasSubdirectories = tmpDir.listFiles()?.any { it.isDirectory } == true
            if (!hasSubdirectories && preferences.inMemoryCbzPacking().get()) {
                archiveChapterInMemory(zip, tmpDir)
            } else {
                val zipPfd = if (hasSubdirectories) null else zip.openFileDescriptorOrNull(context, "wt")
                if (zipPfd != null) {
                    ZipWriter(context, zipPfd).use { writer ->
                        tmpDir.listFiles()?.forEach { file ->
                            if (file.isFile) {
                                writer.write(file)
                            }
                        }
                    }
                } else {
                    archiveChapterWithZipOutputStream(zip, tmpDir)
                }
            }
            mangaDir.findFile(finalArchiveName)?.delete()
            if (!zip.renameTo(finalArchiveName)) {
                throw IOException("Failed to finalize chapter archive")
            }
        } catch (e: Throwable) {
            runCatching { zip.delete() }
            throw e
        }
        tmpDir.delete()
    }

    private fun archiveChapterInMemory(
        zip: UniFile,
        tmpDir: UniFile,
    ) {
        val spillDir = java.io.File(context.cacheDir, "cbz_in_memory_spill")
        InMemoryCbzBuilder(spillDir = spillDir, budget = SharedCbzMemoryBudget.DEFAULT).use { builder ->
            tmpDir.listFiles()?.forEach { child ->
                val name = child.name ?: return@forEach
                if (!child.isFile) return@forEach
                val sizeHint = child.length().takeIf { it > 0L } ?: -1L
                child.openInputStream().use { input ->
                    builder.addEntry(name, input, sizeHint)
                }
            }
            zip.openOutputStream().use { out ->
                builder.writeTo(out)
            }
        }
    }

    private fun archiveChapterWithZipOutputStream(
        zip: UniFile,
        tmpDir: UniFile,
    ) {
        val buffer = ByteArray(8192)
        ZipOutputStream(BufferedOutputStream(zip.openOutputStream())).use { zipOut ->
            zipOut.setMethod(ZipEntry.STORED)
            writeDirectoryEntriesToZip(zipOut, tmpDir, prefix = "", buffer = buffer)
        }
    }

    private fun writeDirectoryEntriesToZip(
        zipOut: ZipOutputStream,
        dir: UniFile,
        prefix: String,
        buffer: ByteArray,
    ) {
        dir.listFiles()?.forEach { child ->
            val name = child.name ?: return@forEach
            if (child.isDirectory) {
                writeDirectoryEntriesToZip(zipOut, child, prefix = "$prefix$name/", buffer = buffer)
                return@forEach
            }
            if (!child.isFile) return@forEach
            val crc = CRC32()
            var size = 0L
            child.openInputStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    crc.update(buffer, 0, read)
                    size += read
                }
            }
            val entry =
                ZipEntry("$prefix$name").apply {
                    setCrc(crc.value)
                    compressedSize = size
                    setSize(size)
                }
            zipOut.putNextEntry(entry)
            child.openInputStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    zipOut.write(buffer, 0, read)
                }
            }
            zipOut.closeEntry()
        }
    }

    /**
     * Creates a ComicInfo.xml file with the manga and chapter metadata inside [dir].
     *
     * Metadata is a nice-to-have on top of the pages, so failing here is logged rather than
     * failing a chapter whose pages all downloaded fine.
     */
    private fun createComicInfoFile(
        dir: UniFile,
        download: Download,
    ) {
        try {
            val manga = download.manga
            val chapter = download.chapter
            val source = download.source
            val categories =
                runCatching { db.getCategoriesForManga(manga).executeAsBlocking().map { it.name } }
                    .onFailure { Timber.w(it) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
            val trackerUrls =
                runCatching { db.getTracks(manga).executeAsBlocking().map { it.tracking_url } }
                    .onFailure { Timber.w(it) }
                    .getOrDefault(emptyList())
            val chapterUrl =
                runCatching { source.getChapterUrl(chapter).takeIf { it.isNotBlank() } }.getOrNull()
                    ?: runCatching { source.getChapterUrl(manga, chapter) }.getOrNull()

            val comicInfo =
                getComicInfo(
                    manga = manga,
                    chapter = chapter,
                    urls = trackerUrls + listOfNotNull(chapterUrl),
                    categories = categories,
                    sourceName = source.name,
                    language = source.lang,
                    readingModeType = manga.readingModeType,
                    seriesType = runCatching { manga.seriesType(sourceManager = sourceManager) }.getOrNull(),
                )

            dir.findFile(COMIC_INFO_FILE)?.delete()
            dir.createFile(COMIC_INFO_FILE)?.openOutputStream()?.use {
                it.write(comicInfo.toXml().toByteArray(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            Timber.e(e, "Failed to write $COMIC_INFO_FILE")
            runCatching { dir.findFile(COMIC_INFO_FILE)?.delete() }
        }
    }

    /**
     * Completes a download. This method is called in the main thread.
     */
    private fun completeDownload(download: Download) {
        if (download.status == Download.State.DOWNLOADED) {
            queue.remove(download)
            eventSink.onDownloadCompleted(download)
        }
        if (areAllDownloadsFinished()) {
            stop()
        }
    }

    /**
     * Returns true if all the queued downloads are in DOWNLOADED or ERROR state.
     */
    private fun areAllDownloadsFinished(): Boolean = queue.none { it.status <= Download.State.DOWNLOADING }

    companion object {
        const val TMP_DIR_SUFFIX = "_tmp"
        const val OFFLINE_AUDIO_DIR_NAME = "audio"
        const val CHAPTERS_PER_SOURCE_QUEUE_WARNING_THRESHOLD = 15
        private const val DOWNLOADS_QUEUED_WARNING_THRESHOLD = 30

        // Arbitrary minimum required space to start a download: 200 MB
        const val MIN_DISK_SPACE = 200 * 1024 * 1024
    }
}

// Select in queue order without grouping the entire backlog on every completed chapter.
internal inline fun <T> Sequence<T>.selectDownloads(
    sourceLimit: Int,
    chaptersPerSource: Int,
    sourceId: (T) -> Long,
): List<T> {
    val limit = sourceLimit.coerceIn(1, 10)
    val counts = mutableMapOf<Long, Int>()
    val selected = mutableListOf<T>()
    for (chapter in this) {
        val id = sourceId(chapter)
        val count = counts[id] ?: 0
        if (count == 0 && counts.size == limit) continue
        if (count >= chaptersPerSource) continue
        counts[id] = count + 1
        selected += chapter
        if (selected.size == limit * chaptersPerSource) break
    }
    return selected
}

private val CONTENT_RANGE_REGEX = Regex("""bytes\s+(\d+)-(\d+|\*)/(\d+|\*)""", RegexOption.IGNORE_CASE)

internal fun isMatchingContentRange(
    contentRange: String?,
    expectedStart: Long,
): Boolean {
    if (contentRange.isNullOrBlank()) return true
    val match = CONTENT_RANGE_REGEX.matchEntire(contentRange.trim()) ?: return false
    return match.groupValues[1].toLongOrNull() == expectedStart
}

internal suspend fun fetchAndWriteResumableImage(
    existingSize: () -> Long,
    openOutput: (append: Boolean) -> OutputStream,
    deleteTemp: () -> Unit,
    resetTemp: () -> Unit,
    fetch: suspend (existingSize: Long) -> Response,
    hasValidImageHeader: () -> Boolean,
    getExtension: (response: Response) -> String,
): String {
    var retriedFresh = false
    while (true) {
        val currentSize = if (retriedFresh) 0L else existingSize().coerceAtLeast(0L)
        val response =
            try {
                fetch(currentSize)
            } catch (e: HttpException) {
                if (e.code == 416) {
                    deleteTemp()
                    if (currentSize > 0L && !retriedFresh) {
                        retriedFresh = true
                        continue
                    }
                }
                throw e
            }

        val extension =
            response.use { res ->
                val append = res.code == 206 && currentSize > 0L
                if (append && !isMatchingContentRange(res.header("Content-Range"), currentSize)) {
                    deleteTemp()
                    if (!retriedFresh) {
                        retriedFresh = true
                        return@use null
                    }
                    throw IOException("Mismatched Content-Range: ${res.header("Content-Range")}")
                }
                // Recreate instead of overwriting in place: SAF "w" may not truncate on all providers.
                if (!append && currentSize > 0L) {
                    resetTemp()
                }
                res.body.source().saveTo(openOutput(append))
                if (append && !hasValidImageHeader()) {
                    deleteTemp()
                    if (!retriedFresh) {
                        retriedFresh = true
                        return@use null
                    }
                    throw IOException("Invalid image data after resume")
                }
                getExtension(res)
            }

        if (extension != null) {
            return extension
        }
    }
}

internal fun formatPageNumber(
    pageNumber: Int,
    pageCount: Int,
): String {
    val digitCount = pageCount.toString().length.coerceAtLeast(3)
    return String.format(Locale.US, "%0${digitCount}d", pageNumber)
}

internal class TmpDirFileIndex<F : Any> private constructor(
    private val filesByName: ConcurrentHashMap<String, F>,
    private val imageFilesByPrefix: ConcurrentHashMap<String, F>,
) {
    fun findTempFile(filename: String): F? = filesByName["$filename.tmp"]

    fun findImageFile(filename: String): F? = imageFilesByPrefix[filename]

    fun putTempFile(
        filename: String,
        file: F,
    ) {
        filesByName["$filename.tmp"] = file
    }

    fun removeTempFile(filename: String) {
        filesByName.remove("$filename.tmp")
    }

    fun onTempRenamedToImage(
        filename: String,
        finalName: String,
        file: F,
    ) {
        filesByName.remove("$filename.tmp")
        filesByName[finalName] = file
        imageFilesByPrefix[filename] = file
    }

    companion object {
        fun <F : Any> fromFiles(
            files: List<F>,
            nameOf: (F) -> String?,
        ): TmpDirFileIndex<F> {
            val filesByName = ConcurrentHashMap<String, F>(files.size * 2)
            val imageFilesByPrefix = ConcurrentHashMap<String, F>(files.size * 2)
            for (entry in files) {
                val name = nameOf(entry)?.takeIf { it.isNotEmpty() } ?: continue
                filesByName[name] = entry
                if (!name.endsWith(".tmp")) {
                    val prefix = extractImagePagePrefix(name)
                    if (prefix != null) {
                        imageFilesByPrefix.putIfAbsent(prefix, entry)
                    }
                }
            }
            return TmpDirFileIndex(filesByName, imageFilesByPrefix)
        }

        internal fun extractImagePagePrefix(name: String): String? {
            val splitIdx = name.indexOf("__001")
            if (splitIdx > 0) return name.substring(0, splitIdx)
            val dotIdx = name.indexOf('.')
            if (dotIdx > 0) return name.substring(0, dotIdx)
            return null
        }
    }
}

private val SUPPORTED_OFFLINE_AUDIO_EXTENSIONS = setOf("mp3", "ogg", "m4a", "wav", "flac", "aac")

internal fun inferAudioExtension(
    contentType: String?,
    url: String? = null,
    musicKey: String? = null,
): String {
    when (contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US)) {
        "audio/mpeg", "audio/mp3" -> return "mp3"
        "audio/ogg", "application/ogg", "audio/opus" -> return "ogg"
        "audio/mp4", "audio/m4a", "audio/x-m4a" -> return "m4a"
        "audio/wav", "audio/x-wav", "audio/wave" -> return "wav"
        "audio/flac", "audio/x-flac" -> return "flac"
        "audio/aac", "audio/aacp" -> return "aac"
    }
    for (candidate in listOfNotNull(url, musicKey)) {
        val clean = candidate.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('/', clean).substringAfterLast('.', "").lowercase(Locale.US)
        if (ext in SUPPORTED_OFFLINE_AUDIO_EXTENSIONS) {
            return ext
        }
    }
    return "mp3"
}

internal fun buildOfflineBgmSidecarJson(
    pages: List<Page>,
    trackPathsByKey: Map<String, String>,
): String? {
    if (pages.isEmpty() || trackPathsByKey.isEmpty()) return null

    val resolvedByPage =
        pages
            .sortedBy { it.index }
            .mapNotNull { page ->
                val key = page.musicKey?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val path = trackPathsByKey[key]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                page.index to path
            }
    if (resolvedByPage.isEmpty()) return null

    data class TrackRange(
        val startIndex: Int,
        var endIndex: Int,
        val path: String,
    )

    val ranges = mutableListOf<TrackRange>()
    for ((index, path) in resolvedByPage) {
        val last = ranges.lastOrNull()
        if (last != null && last.path == path && index == last.endIndex + 1) {
            last.endIndex = index
        } else if (last != null && index == last.endIndex) {
            continue
        } else {
            ranges += TrackRange(index, index, path)
        }
    }

    return buildJsonObject {
        put("zeroBased", JsonPrimitive(true))
        for (range in ranges) {
            val key =
                if (range.startIndex == range.endIndex) {
                    range.startIndex.toString()
                } else {
                    "${range.startIndex}-${range.endIndex}"
                }
            put(key, JsonPrimitive(range.path))
        }
    }.toString()
}
