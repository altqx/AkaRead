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
    private val store: DownloadStore,
    private val queue: MutableList<Download> = CopyOnWriteArrayList<Download>(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : List<Download> by queue {
    private val _state = MutableStateFlow(emptyList<Download>())

    /** Emits the queue's contents on every change, so the downloader can re-pick what to run. */
    val state: StateFlow<List<Download>> = _state.asStateFlow()

    private val downloadListeners = CopyOnWriteArrayList<DownloadListener>()

    private val pageObservers = ConcurrentHashMap<Download, Job>()

    fun addAll(downloads: List<Download>) {
        downloads.forEach { download ->
            download.setStatusCallback(::setPagesFor)
            download.status = Download.State.QUEUE
        }
        queue.addAll(downloads)
        store.addAll(downloads)
        _state.value = queue.toList()
    }

    fun remove(download: Download) {
        val removed = queue.remove(download)
        store.remove(download)
        detach(download)
        if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
            download.status = Download.State.NOT_DOWNLOADED
        }
        downloadListeners.forEach { it.updateDownload(download) }
        if (removed) {
            _state.value = queue.toList()
        }
    }

    fun updateListeners() {
        val listeners = downloadListeners.toList()
        listeners.forEach { it.updateDownloads() }
    }

    fun remove(chapter: Chapter) {
        find { it.chapter.id == chapter.id }?.let { remove(it) }
    }

    fun remove(chapters: List<Chapter>) {
        for (chapter in chapters) {
            remove(chapter)
        }
    }

    fun remove(manga: Manga) {
        filter { it.manga.id == manga.id }.forEach { remove(it) }
    }

    fun clear() {
        queue.forEach { download ->
            detach(download)
            if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                download.status = Download.State.NOT_DOWNLOADED
            }
            downloadListeners.forEach { it.updateDownload(download) }
        }
        queue.clear()
        store.clear()
        _state.value = queue.toList()
    }

    fun replaceAll(downloads: List<Download>) {
        val retained = downloads.toSet()
        queue
            .filter { it !in retained }
            .forEach { download ->
                detach(download)
                if (download.status == Download.State.DOWNLOADING || download.status == Download.State.QUEUE) {
                    download.status = Download.State.NOT_DOWNLOADED
                }
                callListeners(download)
            }
        downloads.forEach { download ->
            download.setStatusCallback(::setPagesFor)
            if (download.status == Download.State.NOT_DOWNLOADED || download.status == Download.State.CHECKED) {
                download.status = Download.State.QUEUE
            }
        }
        queue.clear()
        queue.addAll(downloads)
        store.clear()
        store.addAll(downloads)
        _state.value = queue.toList()
        updateListeners()
    }

    private fun detach(download: Download) {
        download.setStatusCallback(null)
        pageObservers.remove(download)?.cancel()
    }

    private fun setPagesFor(download: Download) {
        pageObservers.remove(download)?.cancel()
        if (download.status == Download.State.DOWNLOADING && download in queue) {
            val observerJob =
                scope.launch {
                    for (page in download.pages.orEmpty()) {
                        launch {
                            page.statusFlow.collect {
                                withContext(Dispatchers.Main.immediate) { callListeners(download) }
                            }
                        }
                    }
                }
            pageObservers.put(download, observerJob)?.cancel()
            if (download !in queue) {
                if (pageObservers.remove(download, observerJob)) {
                    observerJob.cancel()
                }
            }
        }
        if (download.status != Download.State.DOWNLOADED) {
            scope.launch(Dispatchers.Main.immediate) { callListeners(download) }
        }
    }

    private fun callListeners(download: Download) {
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
