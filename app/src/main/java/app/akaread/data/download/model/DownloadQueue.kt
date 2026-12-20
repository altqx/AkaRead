package app.akaread.data.download.model

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class DownloadQueue(
    private val storeProvider: () -> DownloadStore,
    private val queue: MutableList<Download> = CopyOnWriteArrayList<Download>(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : List<Download> by queue {
    constructor(
        store: DownloadStore,
        queue: MutableList<Download> = CopyOnWriteArrayList<Download>(),
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) : this({ store }, queue, scope)

    private val store: DownloadStore get() = storeProvider()

    private val queueLock = Any()

    private val _state = MutableStateFlow(emptyList<Download>())

    /** Emits the queue's contents on every change, so the downloader can re-pick what to run. */
    val state: StateFlow<List<Download>> = _state.asStateFlow()

    private val downloadListeners = CopyOnWriteArrayList<DownloadListener>()

    private val downloadsByChapterId = ConcurrentHashMap<Long, Download>()

    private val pageObservers = ConcurrentHashMap<Download, Job>()

    fun findByChapterId(chapterId: Long?): Download? =
        if (chapterId == null) null else downloadsByChapterId[chapterId]

    fun addAll(downloads: List<Download>) {
        if (downloads.isEmpty()) return
        synchronized(queueLock) {
            downloads.forEach { download ->
                download.setStatusCallback(::setPagesFor)
                download.status = Download.State.QUEUE
                download.chapter.id?.let { downloadsByChapterId[it] = download }
            }
            queue.addAll(downloads)
            store.addAll(downloads)
            _state.value = queue.toList()
        }
    }

    fun remove(download: Download) {
        synchronized(queueLock) {
            val removed = queue.remove(download)
            download.chapter.id?.let { downloadsByChapterId.remove(it, download) }
            store.remove(download)
            detach(download)
            if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                download.status = Download.State.NOT_DOWNLOADED
            }
            if (removed) {
                _state.value = queue.toList()
            }
        }
        callListeners(download)
    }

    fun updateListeners() {
        val listeners = downloadListeners.toList()
        listeners.forEach { it.updateDownloads() }
    }

    fun remove(chapter: Chapter) {
        findByChapterId(chapter.id)?.let { remove(it) }
    }

    fun remove(chapters: List<Chapter>) {
        if (chapters.isEmpty()) return
        val removed =
            synchronized(queueLock) {
                val targets = chapters.mapNotNull { findByChapterId(it.id) }.distinct()
                removeBatchLocked(targets)
            }
        removed.forEach(::callListeners)
    }

    fun remove(manga: Manga) {
        val removed =
            synchronized(queueLock) {
                val targets = queue.filter { it.manga.id == manga.id }
                removeBatchLocked(targets)
            }
        removed.forEach(::callListeners)
    }

    private fun removeBatchLocked(targets: List<Download>): List<Download> {
        if (targets.isEmpty()) return emptyList()
        if (targets.size == 1) {
            val download = targets[0]
            val removed = queue.remove(download)
            download.chapter.id?.let { downloadsByChapterId.remove(it, download) }
            store.remove(download)
            detach(download)
            if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                download.status = Download.State.NOT_DOWNLOADED
            }
            if (removed) {
                _state.value = queue.toList()
            }
            return targets
        }
        val targetSet = targets.toHashSet()
        queue.removeAll(targetSet)
        val remaining = queue.toList()
        targets.forEach { download ->
            download.chapter.id?.let { downloadsByChapterId.remove(it, download) }
            detach(download)
            if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                download.status = Download.State.NOT_DOWNLOADED
            }
        }
        store.clear()
        if (remaining.isNotEmpty()) {
            store.addAll(remaining)
        }
        _state.value = remaining
        return targets
    }

    fun clear() {
        val removed =
            synchronized(queueLock) {
                val snapshot = queue.toList()
                snapshot.forEach { download ->
                    detach(download)
                    if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                        download.status = Download.State.NOT_DOWNLOADED
                    }
                }
                downloadsByChapterId.clear()
                queue.clear()
                store.clear()
                _state.value = emptyList()
                snapshot
            }
        removed.forEach(::callListeners)
    }

    fun replaceAll(downloads: List<Download>) {
        val removed =
            synchronized(queueLock) {
                val retained = downloads.toHashSet()
                val dropped = queue.filter { it !in retained }
                dropped.forEach { download ->
                    detach(download)
                    if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                        download.status = Download.State.NOT_DOWNLOADED
                    }
                }
                downloadsByChapterId.clear()
                downloads.forEach { download ->
                    download.setStatusCallback(::setPagesFor)
                    if (download.status == Download.State.NOT_DOWNLOADED || download.status == Download.State.CHECKED) {
                        download.status = Download.State.QUEUE
                    }
                    download.chapter.id?.let { downloadsByChapterId[it] = download }
                }
                queue.clear()
                queue.addAll(downloads)
                store.clear()
                if (downloads.isNotEmpty()) {
                    store.addAll(downloads)
                }
                _state.value = queue.toList()
                dropped
            }
        removed.forEach(::callListeners)
        updateListeners()
    }

    private fun detach(download: Download) {
        download.setStatusCallback(null)
        pageObservers.remove(download)?.cancel()
    }

    private fun setPagesFor(download: Download) {
        val isQueued = download.chapter.id?.let { downloadsByChapterId[it] === download } ?: (download in queue)
        if (download.status == Download.State.DOWNLOADING && isQueued) {
            pageObservers.remove(download)?.cancel()
            val pages = download.pages.orEmpty()
            if (pages.isNotEmpty()) {
                val observerJob =
                    scope.launch {
                        for (page in pages) {
                            launch {
                                page.statusFlow.collect {
                                    if (downloadListeners.isNotEmpty()) {
                                        withContext(Dispatchers.Main.immediate) { callListeners(download) }
                                    }
                                }
                            }
                        }
                    }
                pageObservers.put(download, observerJob)?.cancel()
                val stillQueued = download.chapter.id?.let { downloadsByChapterId[it] === download } ?: (download in queue)
                if (!stillQueued && pageObservers.remove(download, observerJob)) {
                    observerJob.cancel()
                }
            }
        } else {
            pageObservers.remove(download)?.cancel()
        }
        if (download.status != Download.State.DOWNLOADED && downloadListeners.isNotEmpty()) {
            scope.launch(Dispatchers.Main.immediate) { callListeners(download) }
        }
    }

    private fun callListeners(download: Download) {
        if (downloadListeners.isEmpty()) return
        downloadListeners.forEach { it.updateDownload(download) }
    }

    fun addListener(listener: DownloadListener) {
        downloadListeners.add(listener)
    }

    fun removeListener(listener: DownloadListener) {
        downloadListeners.remove(listener)
    }

    interface DownloadListener {
        fun updateDownload(download: Download)

        fun updateDownloads()
    }
}
