package eu.kanade.tachiyomi.ui.reader.loader

import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.util.system.connectivityManager
import eu.kanade.tachiyomi.util.system.isConnectedToWifi
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.withIOContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

/**
 * Loader used to load chapters from an online source.
 */
class HttpPageLoader(
    private val chapter: ReaderChapter,
    private val source: HttpSource,
    private val chapterCache: ChapterCache = Injekt.get(),
    private val preferences: PreferencesHelper = Injekt.get(),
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
        val pages =
            try {
                chapterCache.getPageListFromCache(chapter.chapter)
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }
                source.getPageList(chapter.chapter)
            }
        return pages
            .mapIndexed { index, page ->
                // Don't trust sources and use our own indexing
                ReaderPage(index, page.url, page.imageUrl)
            }.also {
                selectedIndex = if (it.isEmpty()) -1 else chapter.requestedPage.coerceIn(0, it.lastIndex)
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
                if (currentSelected != page.index) {
                    downloadJobs[currentSelected]?.join()
                }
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
                    for (wave in waves) {
                        if (!isBeingRead()) break
                        val jobs = wave.mapNotNull { index -> launchLoadOnce(pages[index]) }
                        jobs.joinAll()
                    }
                }
        }
    }

    private fun launchLoadOnce(page: ReaderPage): Job? {
        if (isRecycled) return null
        val pageIndex = page.index
        val previous = downloadJobs[pageIndex]
        if (previous != null && !previous.isCancelled && !previous.isCompleted) return previous
        if (previous == null && page.status != Page.State.QUEUE && page.status != Page.State.ERROR) return null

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
        if (!claimed) {
            job.cancel()
            return launchLoadOnce(page)
        }
        job.invokeOnCompletion { downloadJobs.remove(pageIndex, job) }
        job.start()
        return job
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
}
