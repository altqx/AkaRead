package app.akaread.ui.reader.loader

import app.akaread.data.cache.ChapterCache
import app.akaread.data.preference.PreferencesHelper
import app.akaread.di.AppGraph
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
import kotlinx.coroutines.sync.Semaphore
import eu.kanade.tachiyomi.network.HttpException
import java.io.FileNotFoundException
import java.io.IOException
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
) : PageLoader() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val chunkProcessLock = Any()

    @Volatile
    private var chunkProcessJob: Job? = null

    private val downloadJobs = ConcurrentHashMap<Int, Job>()
    private val downloadSemaphore = Semaphore(MAX_CONCURRENT_DOWNLOADS)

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
                    val pagesToSave = pages.map { Page(it.index, it.url, it.imageUrl) }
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
        val pages = cached ?: fetchPageListWithRetry()
        return pages
            .mapIndexed { index, page ->
                ReaderPage(index, page.url, page.imageUrl)
            }.also {
                selectedIndex = if (it.isEmpty()) -1 else chapter.requestedPage.coerceIn(0, it.lastIndex)
            }
    }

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
        val previous = downloadJobs[pageIndex]?.also { it.cancel() }
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                previous?.join()
                internalLoadPage(page, force = true)
            }
        downloadJobs[pageIndex] = job
        job.invokeOnCompletion { downloadJobs.remove(pageIndex, job) }
        job.start()
    }

    private fun requeueIfNeeded(page: ReaderPage) {
        val imageUrl = page.imageUrl
        if (page.status == Page.State.READY && imageUrl != null && !chapterCache.isImageInCache(imageUrl)) {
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

    private companion object {
        const val MAX_CONCURRENT_DOWNLOADS = 4
    }
}
