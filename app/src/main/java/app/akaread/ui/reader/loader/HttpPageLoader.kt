package app.akaread.ui.reader.loader

import app.akaread.data.cache.ChapterCache
import app.akaread.data.download.PartialDownloadPages
import app.akaread.data.download.PartialPageFile
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.util.system.connectivityManager
import app.akaread.util.system.isConnectedToWifi
import app.akaread.util.system.launchIO
import app.akaread.util.system.withIOContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import eu.kanade.tachiyomi.network.HttpException
import timber.log.Timber
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Loader used to load chapters from an online source.
 */
class HttpPageLoader(
    private val chapter: ReaderChapter,
    private val source: HttpSource,
    private val chapterCache: ChapterCache = AppGraph.get().chapterCache,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val canLoadAhead: () -> Boolean = {
        !PageLoadScheduler.isLoadAheadCapped(
            loadAheadOnlyOverWifi = preferences.loadAheadOnlyOverWifi().get(),
            isConnectedToWifi = preferences.context.isConnectedToWifi(),
            isActiveNetworkMetered = preferences.context.connectivityManager.isActiveNetworkMetered,
        )
    },
    private val isBeingRead: () -> Boolean = { true },
    private val tempChapterDirProvider: () -> UniFile? = { null },
    private val hasActiveDownload: () -> Boolean = { false },
    private val finalizedPageStreamFallback: ((Int) -> java.io.InputStream?)? = null,
    clockMs: () -> Long = System::currentTimeMillis,
) : PageLoader() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val chunkProcessLock = Any()
    private val partialTempIndex =
        PartialTempPageIndex<UniFile, UniFile>(
            tempDirProvider = tempChapterDirProvider,
            hasActiveDownload = hasActiveDownload,
            listEntries = { dir ->
                dir.listFiles()?.mapNotNull { file -> file.name?.let { it to file } }
            },
            isFile = UniFile::isFile,
            clockMs = clockMs,
        )

    @Volatile
    private var chunkProcessJob: Job? = null

    private val downloadJobs = ConcurrentHashMap<Int, Job>()
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    private val audioDownloadLocks = ConcurrentHashMap<String, Mutex>()
    private val audioCacheDir: File by lazy { File(preferences.context.cacheDir, AUDIO_CACHE_DIR) }

    @Volatile
    private var selectedIndex = -1

    override fun recycle() {
        super.recycle()
        synchronized(chunkProcessLock) {
            chunkProcessJob?.cancel()
            chunkProcessJob = null
        }
        scope.cancel()
        downloadJobs.clear()

        // Cache current page list progress for online chapters to allow a faster reopen
        val pages = chapter.pages
        if (pages != null) {
            launchIO {
                try {
                    // Convert to pages without reader information
                    val pagesToSave =
                        pages.map {
                            Page(it.index, it.url, it.imageUrl).apply {
                                musicKey = it.musicKey
                            }
                        }
                    chapterCache.putPageListToCache(chapter.chapter, pagesToSave)
                } catch (e: Throwable) {
                    if (e is CancellationException) {
                        throw e
                    }
                }
            }
        }
    }

    override suspend fun getPages(): List<ReaderPage> {
        val cached =
            try {
                chapterCache.getPageListFromCache(chapter.chapter).takeIf { it.isNotEmpty() }
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                null
            }
        val pages =
            try {
                cached ?: fetchPageListWithRetry()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                val partialPages = loadOfflinePartialPages()
                if (partialPages.isNotEmpty()) {
                    selectedIndex = chapter.requestedPage.coerceIn(0, partialPages.lastIndex)
                    return partialPages
                }
                throw e
            }
        return pages
            .mapIndexed { index, page ->
                ReaderPage(index, page.url, page.imageUrl, musicKey = page.musicKey)
            }.also {
                selectedIndex = if (it.isEmpty()) -1 else chapter.requestedPage.coerceIn(0, it.lastIndex)
            }
    }

    private fun loadOfflinePartialPages(): List<ReaderPage> {
        val flattened = partialTempIndex.loadAllOrderedPages()
        if (flattened.isEmpty()) return emptyList()
        val resolver = preferences.context.contentResolver
        return flattened.mapIndexed { idx, item ->
            ReaderPage(index = idx, pageFileName = item.name).apply {
                uri = item.ref.uri
                stream = {
                    try {
                        resolver.openInputStream(item.ref.uri)
                            ?: finalizedPageStreamFallback?.invoke(idx)
                            ?: throw FileNotFoundException("Missing partial page stream: ${item.name}")
                    } catch (e: IOException) {
                        finalizedPageStreamFallback?.invoke(idx) ?: throw e
                    }
                }
                status = Page.State.READY
            }
        }
    }

    private fun findCompletedTempPageFile(pageIndex: Int): UniFile? = partialTempIndex.findCompletedPage(pageIndex)

    private suspend fun fetchPageListWithRetry(): List<Page> =
        try {
            source.getPageList(chapter.chapter)
        } catch (e: Throwable) {
            if (e is CancellationException || e is HttpException) {
                throw e
            }
            if (e is IOException) {
                delay(300L)
                source.getPageList(chapter.chapter)
            } else {
                throw e
            }
        }

    override suspend fun loadPage(page: ReaderPage) {
        withIOContext {
            if (isRecycled) return@withIOContext
            requeueIfNeeded(page)
            val currentSelected = selectedIndex
            if (currentSelected == page.index && chunkProcessJob == null) {
                scheduleAround(page)
            } else {
                launchLoadOnce(page)
            }
        }
    }

    override fun onPageSelected(page: ReaderPage) {
        if (isRecycled) return
        selectedIndex = page.index
        scope.launch {
            requeueIfNeeded(page)
            scheduleAround(page)
        }
    }

    override fun retryPage(page: ReaderPage) {
        if (isRecycled) return
        if (page.status == Page.State.ERROR) {
            page.status = Page.State.QUEUE
        }

        val pageIndex = page.index
        while (!isRecycled) {
            val previous = downloadJobs[pageIndex]
            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    previous?.join()
                    internalLoadPage(page, force = true)
                }
            val claimed =
                if (previous == null) {
                    downloadJobs.putIfAbsent(pageIndex, job) == null
                } else {
                    downloadJobs.replace(pageIndex, previous, job)
                }
            if (claimed) {
                previous?.cancel()
                job.invokeOnCompletion { downloadJobs.remove(pageIndex, job) }
                job.start()
                return
            }
            job.cancel()
        }
    }

    private fun requeueIfNeeded(page: ReaderPage) {
        val imageUrl = page.imageUrl
        if (page.status == Page.State.READY && page.uri == null && imageUrl != null && !chapterCache.isImageInCache(imageUrl)) {
            page.status = Page.State.QUEUE
        }
        if (page.status == Page.State.ERROR) {
            page.status = Page.State.QUEUE
        }
    }

    private fun scheduleAround(page: ReaderPage) {
        val targetIndex = page.index
        val pages = chapter.pages.orEmpty()
        if (pages.isEmpty() || isRecycled) return

        synchronized(chunkProcessLock) {
            if (targetIndex != selectedIndex || isRecycled) return
            launchLoadOnce(page)
            if (!isBeingRead()) return

            val window =
                PageLoadScheduler.computeLoadAheadWindow(
                    totalPages = pages.size,
                    currentIndex = targetIndex,
                    preloadSize = preferences.preloadSize().get(),
                    isLoadAheadCapped = !canLoadAhead(),
                )
            val orderedIndices =
                PageLoadScheduler.planPrioritizedIndices(
                    totalPages = pages.size,
                    currentIndex = targetIndex,
                    window = window,
                    isAlreadyReady = { index -> pages[index].status == Page.State.READY },
                )
            val waves =
                PageLoadScheduler.chunkedLoadWaves(
                    indices = orderedIndices,
                    startSize = 1,
                    maxSize = PageLoadScheduler.MAX_WAVE_SIZE,
                )
            val keepIndices =
                PageLoadScheduler.activeWaveIndices(waves) +
                    if (page.status != Page.State.READY) setOf(targetIndex) else emptySet()

            downloadJobs.entries.forEach { (index, job) ->
                if (index !in keepIndices) {
                    job.cancel()
                }
            }

            chunkProcessJob?.cancel()
            chunkProcessJob =
                scope.launch {
                    for (index in orderedIndices) {
                        if (!isBeingRead()) break
                        val targetPage = pages[index]
                        if (targetPage.status == Page.State.READY) continue
                        val existing = downloadJobs[index]
                        if (existing != null && !existing.isCancelled && !existing.isCompleted) continue
                        downloadSemaphore.acquire()
                        var claimed = false
                        try {
                            currentCoroutineContext().ensureActive()
                            claimed = tryLaunchPreload(targetPage) { downloadSemaphore.release() }
                        } finally {
                            if (!claimed) {
                                downloadSemaphore.release()
                            }
                        }
                    }
                }
        }
    }

    private fun launchLoadOnce(page: ReaderPage): Job? = launchLoad(page, onClaimedCompletion = null)?.first

    private fun tryLaunchPreload(
        page: ReaderPage,
        onClaimedCompletion: () -> Unit,
    ): Boolean = launchLoad(page, onClaimedCompletion)?.second == true

    private fun launchLoad(
        page: ReaderPage,
        onClaimedCompletion: (() -> Unit)?,
    ): Pair<Job, Boolean>? {
        if (isRecycled) return null
        val pageIndex = page.index
        while (true) {
            val previous = downloadJobs[pageIndex]
            if (previous != null && !previous.isCancelled && !previous.isCompleted) {
                return previous to false
            }
            if (previous == null && page.status != Page.State.QUEUE && page.status != Page.State.ERROR) {
                return null
            }

            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    previous?.join()
                    if (page.status == Page.State.QUEUE || page.status == Page.State.ERROR) {
                        internalLoadPage(page)
                    }
                }
            val claimed =
                if (previous == null) {
                    downloadJobs.putIfAbsent(pageIndex, job) == null
                } else {
                    downloadJobs.replace(pageIndex, previous, job)
                }
            if (claimed) {
                job.invokeOnCompletion {
                    downloadJobs.remove(pageIndex, job)
                    onClaimedCompletion?.invoke()
                }
                job.start()
                return job to true
            }
            job.cancel()
        }
    }

    private suspend fun internalLoadPage(
        page: ReaderPage,
        force: Boolean = false,
    ) {
        try {
            if (!force) {
                val partialFile = findCompletedTempPageFile(page.index)
                if (partialFile != null) {
                    val resolver = preferences.context.contentResolver
                    page.uri = partialFile.uri
                    page.stream = {
                        try {
                            resolver.openInputStream(partialFile.uri)
                                ?: finalizedPageStreamFallback?.invoke(page.index)
                                ?: throw FileNotFoundException("Partial download page moved: ${partialFile.name}")
                        } catch (e: IOException) {
                            finalizedPageStreamFallback?.invoke(page.index) ?: run {
                                page.uri = null
                                page.status = Page.State.QUEUE
                                launchLoadOnce(page)
                                throw e
                            }
                        }
                    }
                    page.status = Page.State.READY
                    return
                }
            }

            if (page.imageUrl.isNullOrEmpty()) {
                page.status = Page.State.LOAD_PAGE
                page.imageUrl = source.getImageUrl(page)
            }
            val imageUrl = page.imageUrl!!

            if (force || !chapterCache.isImageInCache(imageUrl)) {
                page.status = Page.State.DOWNLOAD_IMAGE
                val imageResponse = source.getImage(page)
                chapterCache.putImageToCache(imageUrl, imageResponse)
            }

            val file = chapterCache.getImageFile(imageUrl)
            page.stream = {
                try {
                    file.inputStream()
                } catch (e: FileNotFoundException) {
                    page.status = Page.State.QUEUE
                    launchLoadOnce(page)
                    throw e
                }
            }
            page.status = Page.State.READY
        } catch (e: Throwable) {
            if (e is CancellationException || !currentCoroutineContext().isActive) {
                // Reset cancelled preload pages so a later wave can pick them up again.
                page.status = Page.State.QUEUE
                currentCoroutineContext().ensureActive()
                throw e
            }
            page.status = Page.State.ERROR
        }
    }

    override suspend fun resolveAudioFile(
        page: ReaderPage,
        key: String,
    ): File? {
        if (isRecycled || key.isBlank()) return null
        val cacheKey = sha256Hex("${source.id}:$key")
        val mutex = audioDownloadLocks.computeIfAbsent(cacheKey) { Mutex() }
        return withIOContext {
            mutex.withLock {
                if (isRecycled) return@withLock null
                val extension = safeAudioExtension(key)
                val targetFile = File(audioCacheDir, "$cacheKey.$extension")
                if (targetFile.isFile && targetFile.length() > 0L) {
                    targetFile.setLastModified(System.currentTimeMillis())
                    return@withLock targetFile
                }

                if (!audioCacheDir.exists()) {
                    audioCacheDir.mkdirs()
                }
                val tmpFile = File(audioCacheDir, "$cacheKey.$extension.tmp")
                try {
                    val musicPage =
                        Page(page.index, page.url, page.imageUrl).apply {
                            musicKey = key
                        }
                    source.getMusic(musicPage).use { response ->
                        response.body.byteStream().use { input ->
                            tmpFile.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                    if (!tmpFile.isFile || tmpFile.length() <= 0L) {
                        tmpFile.delete()
                        return@withLock null
                    }
                    if (!tmpFile.renameTo(targetFile)) {
                        tmpFile.copyTo(targetFile, overwrite = true)
                        tmpFile.delete()
                    }
                    pruneAudioCacheIfNeeded(audioCacheDir, keepFile = targetFile)
                    targetFile
                } catch (e: CancellationException) {
                    tmpFile.delete()
                    throw e
                } catch (e: Throwable) {
                    tmpFile.delete()
                    Timber.w(e, "Failed to fetch reader audio for source %d", source.id)
                    null
                }
            }
        }
    }

    private fun safeAudioExtension(key: String): String {
        val clean = key.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        return if (ext in SAFE_AUDIO_EXTENSIONS) ext else "audio"
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (byte in digest) {
                val unsigned = byte.toInt() and 0xFF
                append(HEX_CHARS[unsigned ushr 4])
                append(HEX_CHARS[unsigned and 0x0F])
            }
        }
    }

    private fun pruneAudioCacheIfNeeded(
        dir: File,
        keepFile: File,
    ) {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= MAX_AUDIO_CACHE_BYTES) return

        val ordered = files.sortedBy { it.lastModified() }
        for (candidate in ordered) {
            if (totalBytes <= MAX_AUDIO_CACHE_BYTES) break
            if (candidate.name == keepFile.name) continue
            val size = candidate.length()
            if (candidate.delete()) {
                totalBytes -= size
            }
        }
    }

    private companion object {
        const val MAX_CONCURRENT_DOWNLOADS = 4
        const val AUDIO_CACHE_DIR = "reader_audio_cache"
        const val MAX_AUDIO_CACHE_BYTES = 50L * 1024 * 1024
        val SAFE_AUDIO_EXTENSIONS = setOf("mp3", "ogg", "m4a", "aac", "wav", "opus", "flac", "webm")
        const val HEX_CHARS = "0123456789abcdef"
    }
}

internal class PartialTempPageIndex<D, F>(
    private val tempDirProvider: () -> D?,
    private val hasActiveDownload: () -> Boolean,
    private val listEntries: (D) -> List<Pair<String, F>>?,
    private val isFile: (F) -> Boolean,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val scanTtlMs: Long = DEFAULT_SCAN_TTL_MS,
) {
    private val lock = Any()

    @Volatile
    private var tempDirChecked = false

    @Volatile
    private var cachedTempDir: D? = null

    @Volatile
    private var lastDirProbeMs = 0L

    @Volatile
    private var cachedPages: Map<Int, List<PartialPageFile<F>>>? = null

    @Volatile
    private var lastScanMs = 0L

    fun findCompletedPage(pageIndex: Int): F? {
        cachedPages?.get(pageIndex)?.firstOrNull()?.ref?.let { return it }
        if (tempDirChecked && cachedTempDir == null && !hasActiveDownload()) {
            return null
        }
        if (cachedPages != null && !hasActiveDownload()) {
            return null
        }
        synchronized(lock) {
            cachedPages?.get(pageIndex)?.firstOrNull()?.ref?.let { return it }
            val tempDir = resolveTempDirLocked() ?: return null
            val snapshot = refreshSnapshotLocked(tempDir) ?: return null
            return snapshot[pageIndex]?.firstOrNull()?.ref
        }
    }

    fun loadAllOrderedPages(): List<PartialPageFile<F>> =
        synchronized(lock) {
            val tempDir = resolveTempDirLocked(forceProbe = true) ?: return emptyList()
            val snapshot = refreshSnapshotLocked(tempDir, forceRefresh = true) ?: return emptyList()
            snapshot.values.flatten()
        }

    private fun resolveTempDirLocked(forceProbe: Boolean = false): D? {
        cachedTempDir?.let { return it }
        if (!tempDirChecked || forceProbe) {
            cachedTempDir = tempDirProvider()
            tempDirChecked = true
            lastDirProbeMs = clockMs()
            return cachedTempDir
        }
        if (!hasActiveDownload()) return null
        val now = clockMs()
        if (now - lastDirProbeMs < scanTtlMs) return null
        cachedTempDir = tempDirProvider()
        lastDirProbeMs = now
        return cachedTempDir
    }

    private fun refreshSnapshotLocked(
        tempDir: D,
        forceRefresh: Boolean = false,
    ): Map<Int, List<PartialPageFile<F>>>? {
        val now = clockMs()
        val existing = cachedPages
        if (!forceRefresh && existing != null) {
            if (!hasActiveDownload() || now - lastScanMs < scanTtlMs) {
                return existing
            }
        }
        val entries = listEntries(tempDir)
        if (entries == null) {
            cachedTempDir = null
            cachedPages = null
            lastScanMs = now
            return null
        }
        val scanned = PartialDownloadPages.scanCompletedPages(entries, isFile = isFile)
        cachedPages = scanned
        lastScanMs = now
        return scanned
    }

    companion object {
        const val DEFAULT_SCAN_TTL_MS = 1_000L
    }
}
