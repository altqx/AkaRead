package app.akaread.data.download

import android.content.Context
import com.hippo.unifile.UniFile
import app.akaread.R
import app.akaread.core.database.dao.SeriesStorageBreakdownRow
import app.akaread.core.database.repository.DownloadIndexRepository
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.model.Download
import app.akaread.data.download.model.DownloadQueue
import app.akaread.data.merged.MergeSettings
import app.akaread.data.merged.MergedChapterEntry
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.LocalSource
import app.akaread.source.SourceManager
import app.akaread.ui.migration.DownloadMigrationHelper
import app.akaread.ui.migration.DownloadMigrationHelper.toMatchCandidate
import app.akaread.ui.migration.DownloadMigrationResult
import app.akaread.di.fromAppGraph
import app.akaread.util.chapter.ScanlatorPriorityStore
import app.akaread.util.chapter.isAccessible
import app.akaread.util.system.ImageUtil
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.Locale

/**
 * This class is used to manage chapter downloads in the application. It must be instantiated once
 * and retrieved through dependency injection. You can use this class to queue new chapters or query
 * downloaded chapters.
 *
 * @param context the application context.
 */
class DownloadManager(
    val context: Context,
) {
    private val sourceManager by fromAppGraph { it.sourceManager }

    private val preferences by fromAppGraph { it.preferencesHelper }

    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    private val mergedSeriesManager: MergedSeriesManager by fromAppGraph { it.mergedSeriesManager }

    private val scanlatorPriorityStore: ScanlatorPriorityStore by fromAppGraph { it.scanlatorPriorityStore }

    private val downloadFallbackResolver: DownloadFallbackResolver by fromAppGraph { it.downloadFallbackResolver }

    private val downloadIndexRepository: DownloadIndexRepository by fromAppGraph { it.downloadIndexRepository }

    private val provider = DownloadProvider(context)

    private val cache = DownloadCache(context, provider, sourceManager)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val downloader = Downloader(context, provider, cache, sourceManager)

    val isRunning: Boolean get() = downloader.isRunning

    /** True once the download cache's first directory scan has completed. */
    val isCacheInitialized: Boolean get() = cache.isInitialized.value

    /** True while the download cache is scanning the downloads directory. */
    val isInitializing: StateFlow<Boolean> get() = cache.isInitializing

    /** Suspends until the download cache's first directory scan has completed. */
    suspend fun awaitDownloadCacheReady() = cache.awaitInitialScan()

    suspend fun awaitRestored() = downloader.awaitRestored()

    private val pendingDeleter by lazy { DownloadPendingDeleter(context) }

    /**
     * Downloads queue, where the pending chapters are stored.
     */
    val queue: DownloadQueue
        get() = downloader.queue

    /**
     * Tells the downloader to begin downloads.
     *
     * @return true if it's started, false otherwise (empty queue).
     */
    fun startDownloads(): Boolean {
        val hasStarted = downloader.start()
        DownloadJob.callListeners(downloadManager = this)
        return hasStarted
    }

    /**
     * Tells the downloader to stop downloads.
     *
     * @param reason an optional reason for being stopped, used to notify the user.
     */
    fun stopDownloads(reason: String? = null) = downloader.stop(reason)

    /**
     * Tells the downloader to pause downloads.
     */
    fun pauseDownloads() {
        downloader.pause()
        downloader.stop()
    }

    internal fun pauseDownloader() {
        downloader.pause()
    }

    /**
     * Empties the download queue.
     *
     * @param isNotification value that determines if status is set (needed for view updates)
     */
    fun clearQueue(isNotification: Boolean = false) {
        val pending = downloader.queue.toList()
        downloader.clearQueue(isNotification)
        DownloadJob.stop(context)
        DownloadJob.callListeners(false, this)
        if (pending.isNotEmpty()) {
            val downloadsByManga = pending.groupBy { it.manga.id }
            scope.launch { deleteGroupedChapterFilesAndNotify(downloadsByManga) }
        }
    }

    fun startDownloadNow(chapter: Chapter) {
        val download = downloader.queue.findByChapterId(chapter.id) ?: return
        if (download.status == Download.State.ERROR) {
            download.status = Download.State.QUEUE
        }
        val queue = downloader.queue.toMutableList()
        queue.remove(download)
        queue.add(0, download)
        reorderQueue(queue)
        if (isPaused()) {
            if (DownloadJob.isActivelyRunning()) {
                downloader.start()
                DownloadJob.callListeners(true, this)
            } else {
                DownloadJob.start(context)
            }
        }
    }

    /**
     * Reorders the download queue.
     *
     * @param downloads value to set the download queue to
     */
    fun reorderQueue(downloads: List<Download>) {
        if (downloads.isEmpty()) {
            downloader.clearQueue()
            DownloadJob.stop(context)
            DownloadJob.callListeners(false, this)
            return
        }
        downloader.queue.replaceAll(downloads)
        if (!isPaused()) {
            DownloadJob.callListeners(true, this)
        }
    }

    fun moveDownload(
        download: Download,
        toTop: Boolean,
    ) {
        reorderQueue(moveItemInSourceSection(downloader.queue.toList(), download, toTop) { it.source.id })
    }

    fun moveSeries(
        download: Download,
        toTop: Boolean,
    ) {
        val mangaId = download.manga.id ?: return
        reorderQueue(moveSeriesInQueue(downloader.queue.toList(), mangaId, toTop) { it.manga.id ?: -1L })
    }

    fun cancelSeries(download: Download) {
        val mangaId = download.manga.id ?: return
        val (_, removed) = removeSeriesFromQueue(downloader.queue.toList(), mangaId) { it.manga.id ?: -1L }
        if (removed.isNotEmpty()) {
            deletePendingDownloads(*removed.toTypedArray())
        }
    }

    fun sortQueue(sort: DownloadQueueSort) {
        reorderQueue(
            sortDownloadsWithinSources(
                items = downloader.queue.toList(),
                sort = sort,
                sourceId = { it.source.id },
                dateUpload = { it.chapter.date_upload },
                chapterNumber = { it.chapter.chapter_number },
            ),
        )
    }

    fun reorderQueueByChapterIds(orderedChapterIds: List<Long>) {
        reorderQueue(
            reorderItemsByKeys(
                items = downloader.queue.toList(),
                orderedKeys = orderedChapterIds,
                key = { it.chapter.id ?: 0L },
            ),
        )
    }

    fun isPaused() = !downloader.isRunning

    fun hasQueue() = downloader.queue.isNotEmpty()

    /**
     * Tells the downloader to enqueue the given list of chapters.
     *
     * @param manga the manga of the chapters.
     * @param chapters the list of chapters to enqueue.
     * @param autoStart whether to start the downloader after enqueing the chapters.
     */
    fun downloadChapters(
        manga: Manga,
        chapters: List<Chapter>,
        autoStart: Boolean = true,
        bypassSchedule: Boolean = false,
    ) {
        val accessible = chapters.filter { it.isAccessible() }
        if (accessible.isEmpty()) return
        downloader.queueChapters(manga, accessible, autoStart, bypassSchedule)
    }

    fun startDownloadsNow() {
        ScheduledDownloadWorker.cancel(context)
        DownloadJob.start(context, respectSchedule = false)
    }

    fun findTempChapterDir(
        chapter: Chapter,
        manga: Manga,
        source: Source,
    ): UniFile? = provider.findTempChapterDir(chapter, manga, source)

    fun observeSeriesStorageBreakdown() = downloadIndexRepository.observeSeriesBreakdown()

    fun observeSourceStorageBreakdown() = downloadIndexRepository.observeSourceBreakdown()

    fun observeTotalDownloadBytes() = downloadIndexRepository.observeTotalBytes()

    fun onMangaFolderRenamed(
        sourceId: Long,
        oldMangaDir: String,
        newMangaDir: String,
    ) {
        cache.renameMangaDir(sourceId, oldMangaDir, newMangaDir)
    }

    fun deleteDownloadsByBreakdownRow(row: SeriesStorageBreakdownRow) {
        scope.launch {
            val source = sourceManager.get(row.sourceId)
            val manga = row.mangaId?.let { db.getManga(it).executeAsBlocking() }
            if (manga != null && source != null) {
                deleteManga(manga, source)
            } else {
                val targetDir =
                    source?.let { provider.findSourceDir(it)?.findFile(row.mangaDir, true) }
                        ?: provider.findSeriesDirByNames(row.sourceDir, row.mangaDir)
                targetDir?.delete()
                cache.removeBySourceAndMangaDir(row.sourceId, row.mangaDir, row.mangaId)
            }
        }
    }

    fun resolveFallbackCandidates(
        manga: Manga,
        failedChapter: Chapter,
        attemptedKeys: Set<FallbackAttemptKey> = emptySet(),
    ): List<DownloadFallbackCandidate<Chapter>> =
        resolveMergedFallbackCandidates(
            manga = manga,
            failedChapter = failedChapter,
            attemptedKeys = attemptedKeys,
            db = db,
            mergedSeriesManager = mergedSeriesManager,
            scanlatorPriorityStore = scanlatorPriorityStore,
            preferences = preferences,
            downloadFallbackResolver = downloadFallbackResolver,
        ).candidates

    /**
     * Tells the downloader to enqueue the given list of downloads at the start of the queue.
     *
     * @param downloads the list of downloads to enqueue.
     */
    fun addDownloadsToStartOfQueue(downloads: List<Download>) {
        val accessible = downloads.filter { it.chapter.isAccessible() }
        if (accessible.isEmpty()) return
        val currentQueue = queue.toList()
        val existingIds = currentQueue.mapNotNull { it.chapter.id }.toHashSet()
        val seenIncoming = HashSet<Long>()
        val uniqueNew =
            accessible.filter { download ->
                val id = download.chapter.id
                id == null || (id !in existingIds && seenIncoming.add(id))
            }
        if (uniqueNew.isEmpty()) return
        reorderQueue(uniqueNew + currentQueue)
        if (isPaused()) {
            if (DownloadJob.isActivelyRunning()) {
                downloader.start()
                DownloadJob.callListeners(true, this)
            } else {
                DownloadJob.start(context)
            }
        }
    }

    /**
     * Builds the page list of a downloaded chapter.
     *
     * @param source the source of the chapter.
     * @param manga the manga of the chapter.
     * @param chapter the downloaded chapter.
     * @return the list of pages from the chapter.
     */
    fun buildPageList(
        source: Source,
        manga: Manga,
        chapter: Chapter,
    ): List<Page> {
        val chapterDir = provider.findChapterDir(chapter, manga, source)
        val files =
            chapterDir
                ?.listFiles()
                .orEmpty()
                .filter { file ->
                    file.isFile && isSupportedPageFile(file)
                }

        if (files.isEmpty()) {
            throw Exception(context.getString(R.string.no_pages_found))
        }

        return files
            .sortedBy { it.name }
            .mapIndexed { i, file ->
                Page(i, uri = file.uri).apply { status = Page.State.READY }
            }
    }

    private fun isSupportedPageFile(file: UniFile): Boolean {
        val name = file.name ?: return false
        if (name.startsWith('.') || name.endsWith(".tmp", ignoreCase = true)) return false
        if ("image" in file.type.orEmpty()) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext in LocalSource.SUPPORTED_IMAGE_EXTENSIONS) return true
        return runCatching { ImageUtil.isImage(name) { file.openInputStream() } }.getOrDefault(false)
    }

    /**
     * Returns true if the chapter is downloaded.
     *
     * @param chapter the chapter to check.
     * @param manga the manga of the chapter.
     * @param skipCache whether to skip the directory cache and check in the filesystem.
     */
    fun isChapterDownloaded(
        chapter: Chapter,
        manga: Manga,
        skipCache: Boolean = false,
    ): Boolean = cache.isChapterDownloaded(chapter, manga, skipCache)

    /**
     * Returns the download from queue if the chapter is queued for download
     * else it will return null which means that the chapter is not queued for download
     *
     * @param chapter the chapter to check.
     */
    fun getChapterDownloadOrNull(chapter: Chapter): Download? =
        downloader.queue
            .findByChapterId(chapter.id)
            ?.takeIf { it.chapter.manga_id == chapter.manga_id }

    /**
     * Returns the amount of downloaded chapters for a manga.
     *
     * @param manga the manga to check.
     */
    fun getDownloadCount(manga: Manga): Int = cache.getDownloadCount(manga)

    /**
     * Calls delete chapter, which deletes temp downloads
     *  @param downloads list of downloads to cancel
     */
    fun deletePendingDownloads(vararg downloads: Download) {
        if (downloads.isEmpty()) return
        val downloadsByManga = downloads.groupBy { it.manga.id }
        val allChapters = downloads.map { it.chapter }
        scope.launch {
            downloader.queue.remove(allChapters)
            downloader.cancelActiveDownloads(allChapters)
            if (downloader.queue.isEmpty()) {
                downloader.stop()
            }
            deleteGroupedChapterFilesAndNotify(downloadsByManga)
        }
    }

    private fun deleteGroupedChapterFilesAndNotify(downloadsByManga: Map<Long?, List<Download>>) {
        for ((_, group) in downloadsByManga) {
            val manga = group.first().manga
            val source = group.first().source
            val chapters = group.map { it.chapter }
            deleteChapterFilesAndUpdateCache(chapters, manga, source)
        }
        queue.updateListeners()
    }

    /**
     * Deletes the directories of a list of partially downloaded chapters.
     *
     * @param chapters the list of chapters to delete.
     * @param manga the manga of the chapters.
     * @param source the source of the chapters.
     */
    fun deleteChapters(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
        force: Boolean = false,
    ) {
        val filteredChapters = if (force) chapters else getChaptersToDelete(chapters)
        if (filteredChapters.isEmpty()) return
        scope.launch {
            downloader.queue.remove(filteredChapters)
            downloader.cancelActiveDownloads(filteredChapters)
            if (downloader.queue.isEmpty()) {
                downloader.stop()
            }
            deleteChapterFilesAndUpdateCache(filteredChapters, manga, source)
            queue.updateListeners()
        }
    }

    private fun deleteChapterFilesAndUpdateCache(
        chapters: List<Chapter>,
        manga: Manga,
        source: Source,
    ) {
        val chapterDirs =
            provider.findChapterDirs(chapters, manga, source) +
                provider.findTempChapterDirs(
                    chapters,
                    manga,
                    source,
                )
        chapterDirs.forEach { it.delete() }
        cache.removeChapters(chapters, manga)
        val mangaDir = chapterDirs.firstOrNull()?.parentFile ?: provider.findMangaDir(manga, source)
        val remaining = mangaDir?.listFiles()
        if (remaining != null && remaining.isEmpty()) {
            mangaDir.delete()
        }
    }

    fun renameMangaFolder(
        from: String,
        to: String,
        sourceId: Long,
    ) {
        provider.renameMangaFolder(from, to, sourceId)
    }

    /**
     * return the list of all manga folders
     */
    fun getMangaFolders(source: Source): List<UniFile> = provider.findSourceDir(source)?.listFiles()?.toList() ?: emptyList()

    /**
     * Deletes the directories of chapters that were read or have no match
     *
     * @param chapters the list of chapters to delete.
     * @param manga the manga of the chapters.
     * @param source the source of the chapters.
     */
    fun cleanupChapters(
        allChapters: List<Chapter>,
        manga: Manga,
        source: Source,
        removeRead: Boolean,
        removeNonFavorite: Boolean,
    ): Int {
        var cleaned = 0

        if (removeNonFavorite && !manga.favorite) {
            val mangaFolder = provider.getMangaDir(manga, source)
            cleaned += 1 + (mangaFolder.listFiles()?.size ?: 0)
            mangaFolder.delete()
            cache.removeManga(manga)
            return cleaned
        }

        val filesWithNoChapter = provider.findUnmatchedChapterDirs(allChapters, manga, source)
        cleaned += filesWithNoChapter.size
        cache.removeFolders(filesWithNoChapter.mapNotNull { it.name }, manga)
        filesWithNoChapter.forEach { it.delete() }

        if (removeRead) {
            val readChapters = allChapters.filter { it.read }
            val readChapterDirs = provider.findChapterDirs(readChapters, manga, source)
            readChapterDirs.forEach { it.delete() }
            cleaned += readChapterDirs.size
            cache.removeChapters(readChapters, manga)
        }

        if (cache.getDownloadCount(manga) == 0) {
            val mangaFolder = provider.getMangaDir(manga, source)
            val size = mangaFolder.listFiles()?.size ?: 0
            if (size == 0) {
                mangaFolder.delete()
                cache.removeManga(manga)
            } else {
                Timber.e("Cache and download folder doesn't match for %s", manga.title)
            }
        }
        return cleaned
    }

    /**
     * Deletes the directory of a downloaded manga.
     *
     * @param manga the manga to delete.
     * @param source the source of the manga.
     */
    fun deleteManga(
        manga: Manga,
        source: Source,
    ) {
        downloader.clearQueue(manga, true)
        provider.findMangaDir(manga, source)?.delete()
        cache.removeManga(manga)
        queue.updateListeners()
    }

    fun migrateDownloadsInPlace(
        prevManga: Manga,
        prevSource: Source,
        newManga: Manga,
        newSource: Source,
        prevChapters: List<Chapter>,
        newChapters: List<Chapter>,
    ): DownloadMigrationResult {
        val oldCandidates = prevChapters.map { it.toMatchCandidate() }
        val newCandidates = newChapters.map { it.toMatchCandidate() }
        val plan = DownloadMigrationHelper.planMigration(oldCandidates, newCandidates)
        val oldDir = provider.findMangaDir(prevManga, prevSource)
            ?: return DownloadMigrationResult(movedCount = 0, failedCount = 0, plan = plan)
        if (plan.matches.isEmpty()) {
            return DownloadMigrationResult(movedCount = 0, failedCount = 0, plan = plan)
        }
        val newDir = provider.getMangaDir(newManga, newSource)
        val prevById = prevChapters.associateBy { it.id ?: -1L }
        val newById = newChapters.associateBy { it.id ?: -1L }
        val result =
            DownloadMigrationHelper.migrateUniFileDownloadsInPlace(
                oldSeriesDir = oldDir,
                newSeriesDir = newDir,
                plan = plan,
                oldArtifactNames = { candidate ->
                    prevById[candidate.id]?.let { provider.getValidChapterDirNames(it) }.orEmpty()
                },
                newArtifactName = { candidate ->
                    newById[candidate.id]?.let { provider.getChapterDirName(it) } ?: candidate.name
                },
            )
        if (result.movedCount > 0) {
            cache.removeManga(prevManga)
            refreshCache()
        }
        return result
    }

    /**
     * Adds a list of chapters to be deleted later.
     *
     * @param chapters the list of chapters to delete.
     * @param manga the manga of the chapters.
     */
    fun enqueueDeleteChapters(
        chapters: List<Chapter>,
        manga: Manga,
    ) {
        pendingDeleter.addChapters(getChaptersToDelete(chapters), manga)
    }

    /**
     * Triggers the execution of the deletion of pending chapters.
     */
    fun deletePendingChapters() {
        scope.launch {
            sourceManager.awaitLoaded()
            val pendingChapters = pendingDeleter.getPendingChapters()
            for ((manga, chapters) in pendingChapters) {
                val source = sourceManager.get(manga.source) ?: continue
                deleteChapters(chapters, manga, source)
                pendingDeleter.removeChapters(manga, chapters)
            }
        }
    }

    /**
     * Renames an already downloaded chapter
     *
     * @param manga the manga of the chapter.
     * @param oldChapter the existing chapter with the old name.
     * @param newChapter the target chapter with the new name.
     */
    fun renameChapter(
        source: Source,
        manga: Manga,
        oldChapter: Chapter,
        newChapter: Chapter,
    ) {
        runCatching {
            val oldNames = provider.getValidChapterDirNames(oldChapter).flatMap { listOf(it, "$it.cbz") }
            var newName = provider.getChapterDirName(newChapter)
            val mangaDir = provider.findMangaDir(manga, source) ?: return
            val filesByName =
                mangaDir
                    .listFiles()
                    .orEmpty()
                    .mapNotNull { file -> file.name?.let { it to file } }
                    .toMap()

            val oldDownload =
                oldNames
                    .asSequence()
                    .mapNotNull { filesByName[it] }
                    .firstOrNull() ?: return

            if (oldDownload.isFile && oldDownload.name?.endsWith(".cbz", ignoreCase = true) == true) {
                newName += ".cbz"
            }

            if (oldDownload.name == newName) return

            if (oldDownload.renameTo(newName)) {
                val renamedArtifact = mangaDir.findFile(newName, true) ?: oldDownload
                val isCbz = renamedArtifact.isFile && newName.endsWith(".cbz", ignoreCase = true)
                val (sizeBytes, pageCount) = measureArtifactSizeAndPages(renamedArtifact, isCbz)
                cache.removeChapters(listOf(oldChapter), manga)
                cache.addChapter(
                    chapterDirName = newName,
                    manga = manga,
                    isCbz = isCbz,
                    sizeBytes = sizeBytes,
                    pageCount = pageCount,
                )
            } else {
                Timber.e("Could not rename downloaded chapter: ${oldNames.joinToString()}")
            }
        }.onFailure {
            Timber.e(it, "Failed to rename downloaded chapter")
        }
    }

    private fun measureArtifactSizeAndPages(
        artifact: UniFile,
        isCbz: Boolean,
    ): Pair<Long, Int> {
        if (isCbz || artifact.isFile) {
            return artifact.length().coerceAtLeast(0L) to 0
        }
        if (!artifact.isDirectory) return 0L to 0
        var bytes = 0L
        var pages = 0
        artifact.listFiles().orEmpty().forEach { child ->
            val name = child.name.orEmpty()
            if (child.isDirectory) {
                bytes += measureArtifactSizeAndPages(child, isCbz = false).first
            } else if (child.isFile) {
                bytes += child.length().coerceAtLeast(0L)
                if (!name.startsWith('.') && !name.endsWith(".tmp", ignoreCase = true) && !name.endsWith(".xml", ignoreCase = true)) {
                    pages++
                }
            }
        }
        return bytes to pages
    }

    fun refreshCache() {
        cache.forceRenewCache()
    }

    fun addListener(listener: DownloadQueue.DownloadListener) = queue.addListener(listener)

    fun removeListener(listener: DownloadQueue.DownloadListener) = queue.removeListener(listener)

    private fun getChaptersToDelete(chapters: List<Chapter>): List<Chapter> =
        if (!preferences.removeBookmarkedChapters().get()) {
            chapters.filterNot { it.bookmark }
        } else {
            chapters
        }

    internal data class ResolvedFallbackCandidates(
        val candidates: List<DownloadFallbackCandidate<Chapter>>,
        val mangaBySourceAndUrl: Map<Pair<Long, String>, Manga>,
    )

    internal companion object {
        fun resolveMergedFallbackCandidates(
            manga: Manga,
            failedChapter: Chapter,
            primarySourceId: Long = manga.source,
            attemptedKeys: Set<FallbackAttemptKey> = emptySet(),
            db: DatabaseHelper,
            mergedSeriesManager: MergedSeriesManager,
            scanlatorPriorityStore: ScanlatorPriorityStore,
            preferences: PreferencesHelper,
            downloadFallbackResolver: DownloadFallbackResolver,
        ): ResolvedFallbackCandidates {
            val mergedConfig = mergedSeriesManager.findConfigContaining(manga.url, manga.source)
            val mergeSettings = mergedConfig?.settings ?: MergeSettings()
            val scanlatorConfig =
                scanlatorPriorityStore.getConfig(
                    seriesKey = ScanlatorPriorityStore.seriesKey(manga.source, manga.url),
                    fallbackGlobalExcludeBlank = preferences.excludeBlankScanlators().get(),
                )
            val entries = mutableListOf<MergedChapterEntry<Chapter>>()
            val mangaBySourceAndUrl = HashMap<Pair<Long, String>, Manga>()

            mangaBySourceAndUrl[manga.source to manga.url] = manga
            db.getChapters(manga).executeAsBlocking().forEach { chapter ->
                entries +=
                    MergedChapterEntry(
                        chapter = chapter,
                        sourceId = manga.source,
                        seriesUrl = manga.url,
                        sourcePriorityIndex = mergeSettings.priorityIndexOf(manga.source, 0),
                    )
            }

            if (mergedConfig != null && mergeSettings.downloadFallbackEnabled) {
                val linkedTargets =
                    buildList {
                        add(mergedConfig.primaryUrl to mergedConfig.primarySourceId)
                        mergedConfig.orderedEnabledReferences().forEach { add(it.url to it.sourceId) }
                    }
                linkedTargets.forEachIndexed { index, (url, sourceId) ->
                    if (url == manga.url && sourceId == manga.source) return@forEachIndexed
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
                    failedChapter = failedChapter,
                    primarySourceId = primarySourceId,
                    availableEntries = entries,
                    attemptedKeys = attemptedKeys,
                    mergeSettings = mergeSettings,
                    scanlatorConfig = scanlatorConfig,
                )
            return ResolvedFallbackCandidates(
                candidates = candidates,
                mangaBySourceAndUrl = mangaBySourceAndUrl,
            )
        }
    }
}
