package app.akaread.ui.migration.manga.process

import android.view.MenuItem
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import eu.davidea.flexibleadapter.FlexibleAdapter
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.library.CustomMangaManager.Companion.toJson
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.track.EnhancedTrackService
import eu.kanade.tachiyomi.source.Source
import app.akaread.source.SourceManager
import app.akaread.ui.migration.MigrationFlags
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.Date

class MigrationProcessAdapter(
    val controller: MigrationListController,
) : FlexibleAdapter<MigrationProcessItem>(null, controller, true) {
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    var items: List<MigrationProcessItem> = emptyList()
    val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
    val coverCache: CoverCache by fromAppGraph { it.coverCache }
    val customMangaManager: CustomMangaManager by fromAppGraph { it.customMangaManager }
    val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    var showOutline = preferences.outlineOnCovers().get()
    val menuItemListener: MigrationProcessInterface = controller

    private val enhancedServices by lazy { AppGraph.get().trackManager.services.filterIsInstance<EnhancedTrackService>() }

    override fun updateDataSet(items: List<MigrationProcessItem>?) {
        this.items = items ?: emptyList()
        super.updateDataSet(items)
    }

    interface MigrationProcessInterface {
        fun onMenuItemClick(
            position: Int,
            item: MenuItem,
        )

        fun enableButtons()

        fun removeManga(item: MigrationProcessItem)

        fun noMigration()

        fun updateCount()
    }

    fun sourceFinished() {
        menuItemListener.updateCount()
        if (itemCount == 0) menuItemListener.noMigration()
        if (allMangasDone()) menuItemListener.enableButtons()
    }

    fun allMangasDone() =
        (
            items.all {
                it.manga.migrationStatus !=
                    MigrationStatus
                        .RUNNUNG
            } &&
                items.any { it.manga.migrationStatus == MigrationStatus.MANGA_FOUND }
        )

    fun mangasSkipped() = (items.count { it.manga.migrationStatus == MigrationStatus.MANGA_NOT_FOUND })

    suspend fun performMigrations(
        copy: Boolean,
        onProgress: suspend (BatchMigrationProgress) -> Unit = {},
    ): BatchMigrationResult {
        val itemsToMigrate =
            withContext(Dispatchers.Main) {
                currentItems.filter {
                    it.manga.searchResult.initialized && it.manga.searchResult.content != null
                }
            }
        return withContext(Dispatchers.IO) {
            executeBatchMigration(
                items = itemsToMigrate,
                titleProvider = { item ->
                    item.manga
                        .manga()
                        ?.title
                        .orEmpty()
                },
                onProgress = onProgress,
                onError = { item, error ->
                    Timber.e(error, "Failed to migrate manga %d", item.manga.mangaId)
                },
                migrateItem = { migratingManga ->
                    val manga = migratingManga.manga
                    val targetId = manga.searchResult.get() ?: return@executeBatchMigration
                    val toMangaObj = db.getManga(targetId).executeAsBlocking() ?: return@executeBatchMigration
                    val prevManga = manga.manga() ?: return@executeBatchMigration
                    val source = sourceManager.get(toMangaObj.source) ?: return@executeBatchMigration
                    val prevSource = sourceManager.get(prevManga.source)
                    db.inTransaction {
                        migrateMangaInternal(
                            prevSource,
                            source,
                            prevManga,
                            toMangaObj,
                            !copy,
                        )
                    }
                },
            )
        }
    }

    fun migrateManga(
        position: Int,
        copy: Boolean,
    ) {
        launchUI {
            val manga = getItem(position)?.manga ?: return@launchUI
            val migrated =
                withContext(Dispatchers.IO) {
                    try {
                        val targetId = manga.searchResult.get() ?: return@withContext false
                        val toMangaObj = db.getManga(targetId).executeAsBlocking() ?: return@withContext false
                        val prevManga = manga.manga() ?: return@withContext false
                        val source = sourceManager.get(toMangaObj.source) ?: return@withContext false
                        val prevSource = sourceManager.get(prevManga.source)
                        db.inTransaction {
                            migrateMangaInternal(
                                prevSource,
                                source,
                                prevManga,
                                toMangaObj,
                                !copy,
                            )
                        }
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to migrate manga %d", manga.mangaId)
                        false
                    }
                }
            if (migrated) {
                removeManga(position)
            }
        }
    }

    fun removeManga(position: Int) {
        val item = getItem(position) ?: return
        menuItemListener.removeManga(item)
        item.manga.migrationJob.cancel()
        removeItem(position)
        items = currentItems
        sourceFinished()
    }

    private fun migrateMangaInternal(
        prevSource: Source?,
        source: Source,
        prevManga: Manga,
        manga: Manga,
        replace: Boolean,
    ) {
        if (controller.config == null) return
        val flags = preferences.migrateFlags().get()
        migrateMangaInternal(
            flags = flags,
            db = db,
            enhancedServices = enhancedServices,
            coverCache = coverCache,
            customMangaManager = customMangaManager,
            downloadManager = downloadManager,
            prevSource = prevSource,
            source = source,
            prevManga = prevManga,
            manga = manga,
            replace = replace,
        )
    }

    data class BatchMigrationProgress(
        val completed: Int,
        val total: Int,
        val currentTitle: String = "",
        val failedCount: Int = 0,
    )

    data class BatchMigrationResult(
        val completed: Int,
        val failed: Int,
    )

    companion object {
        fun shouldHideWithoutUpdates(
            sourceLatestChapter: Float?,
            targetLatestChapter: Float?,
        ): Boolean = (targetLatestChapter ?: -1f) <= (sourceLatestChapter ?: -1f)

        suspend fun <T> executeBatchMigration(
            items: List<T>,
            titleProvider: suspend (T) -> String = { "" },
            onProgress: suspend (BatchMigrationProgress) -> Unit = {},
            onError: (T, Exception) -> Unit = { _, _ -> },
            migrateItem: suspend (T) -> Unit,
        ): BatchMigrationResult {
            val total = items.size
            var completed = 0
            var failed = 0
            for (item in items) {
                currentCoroutineContext().ensureActive()
                val title =
                    try {
                        titleProvider(item)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        ""
                    }
                onProgress(
                    BatchMigrationProgress(
                        completed = completed,
                        total = total,
                        currentTitle = title,
                        failedCount = failed,
                    ),
                )
                try {
                    migrateItem(item)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    onError(item, e)
                }
                completed++
                onProgress(
                    BatchMigrationProgress(
                        completed = completed,
                        total = total,
                        currentTitle = title,
                        failedCount = failed,
                    ),
                )
            }
            return BatchMigrationResult(completed = completed, failed = failed)
        }

        internal fun matchMigratedChapters(
            prevMangaChapters: List<Chapter>,
            targetChapters: List<Chapter>,
            prevHistoryList: List<History>,
        ): List<History> {
            var maxChapterRead = 0f
            var hasReadChapter = false
            val prevByNumber = HashMap<Float, Chapter>(prevMangaChapters.size)
            for (prevChapter in prevMangaChapters) {
                if (prevChapter.read) {
                    if (!hasReadChapter || prevChapter.chapter_number > maxChapterRead) {
                        maxChapterRead = prevChapter.chapter_number
                        hasReadChapter = true
                    }
                }
                if (prevChapter.isRecognizedNumber) {
                    prevByNumber.putIfAbsent(normalizeChapterNumberKey(prevChapter.chapter_number), prevChapter)
                }
            }

            val prevHistoryByChapterId = HashMap<Long, History>(prevHistoryList.size)
            for (history in prevHistoryList) {
                prevHistoryByChapterId.putIfAbsent(history.chapter_id, history)
            }

            val historyList = ArrayList<History>(prevHistoryList.size.coerceAtMost(targetChapters.size))
            for (chapter in targetChapters) {
                if (chapter.isRecognizedNumber) {
                    val prevChapter = prevByNumber[normalizeChapterNumberKey(chapter.chapter_number)]
                    if (prevChapter != null) {
                        chapter.bookmark = prevChapter.bookmark
                        chapter.read = prevChapter.read
                        chapter.date_fetch = prevChapter.date_fetch
                        val prevChapterId = prevChapter.id
                        if (prevChapterId != null) {
                            prevHistoryByChapterId[prevChapterId]?.let { prevHistory ->
                                historyList.add(
                                    History
                                        .create(chapter)
                                        .apply {
                                            last_read = prevHistory.last_read
                                            time_read = prevHistory.time_read
                                        },
                                )
                            }
                        }
                    } else if (chapter.chapter_number <= maxChapterRead) {
                        chapter.read = true
                    }
                }
            }
            return historyList
        }

        private fun normalizeChapterNumberKey(number: Float): Float = if (number == 0f) 0f else number

        fun migrateMangaInternal(
            flags: Int,
            db: DatabaseHelper,
            enhancedServices: List<EnhancedTrackService>,
            coverCache: CoverCache,
            customMangaManager: CustomMangaManager,
            downloadManager: DownloadManager,
            prevSource: Source?,
            source: Source,
            prevManga: Manga,
            manga: Manga,
            replace: Boolean,
        ) {
            var loadedPrevChapters: List<Chapter>? = null
            var loadedTargetChapters: List<Chapter>? = null
            if (MigrationFlags.hasChapters(flags)) {
                val prevMangaChapters = db.getChapters(prevManga).executeAsBlocking()
                val dbChapters = db.getChapters(manga).executeAsBlocking()
                loadedPrevChapters = prevMangaChapters
                loadedTargetChapters = dbChapters
                val prevHistoryList = db.getHistoryByMangaId(prevManga.id!!).executeAsBlocking()
                val historyList = matchMigratedChapters(prevMangaChapters, dbChapters, prevHistoryList)
                db.insertChapters(dbChapters).executeAsBlocking()
                if (historyList.isNotEmpty()) {
                    db.upsertHistoryLastRead(historyList).executeAsBlocking()
                }
            }
            if (MigrationFlags.hasCategories(flags)) {
                val categories = db.getCategoriesForManga(prevManga).executeAsBlocking()
                val mangaCategories = categories.map { MangaCategory.create(manga, it) }
                db.setMangaCategories(mangaCategories, listOf(manga))
            }
            if (MigrationFlags.hasTracks(flags)) {
                val existingTrackIds =
                    db
                        .getTracks(manga)
                        .executeAsBlocking()
                        .associate { it.sync_id to it.id }
                val tracksToUpdate =
                    db.getTracks(prevManga).executeAsBlocking().mapNotNull { track ->
                        track.id = existingTrackIds[track.sync_id]
                        track.manga_id = manga.id!!

                        val service =
                            enhancedServices
                                .firstOrNull { it.isTrackFrom(track, prevManga, prevSource) }
                        if (service != null) {
                            service.migrateTrack(track, manga, source)
                        } else {
                            track
                        }
                    }
                if (tracksToUpdate.isNotEmpty()) {
                    db.insertTracks(tracksToUpdate).executeAsBlocking()
                }
            }
            if (replace) {
                prevManga.favorite = false
                db.updateMangaFavorite(prevManga).executeAsBlocking()
            }
            if (replace && prevSource != null) {
                if (MigrationFlags.hasRemoveDownload(flags)) {
                    launchIO {
                        downloadManager.deleteManga(prevManga, prevSource)
                    }
                } else {
                    val prevChaptersSnapshot = loadedPrevChapters ?: db.getChapters(prevManga).executeAsBlocking()
                    val newChaptersSnapshot = loadedTargetChapters ?: db.getChapters(manga).executeAsBlocking()
                    launchIO {
                        downloadManager.migrateDownloadsInPlace(
                            prevManga = prevManga,
                            prevSource = prevSource,
                            newManga = manga,
                            newSource = source,
                            prevChapters = prevChaptersSnapshot,
                            newChapters = newChaptersSnapshot,
                        )
                    }
                }
            }
            manga.favorite = true
            manga.chapter_flags = prevManga.chapter_flags
            manga.viewer_flags = prevManga.viewer_flags
            if (replace) {
                manga.date_added = prevManga.date_added
            } else {
                manga.date_added = Date().time
            }

            if (MigrationFlags.hasCustomMangaInfo(flags)) {
                val customCoverFile = coverCache.getCustomCoverFile(prevManga)
                if (customCoverFile.exists()) {
                    customCoverFile.inputStream().use { inputStream ->
                        coverCache.setCustomCoverToCache(manga, inputStream)
                    }
                }
                customMangaManager.getManga(prevManga)?.let { customManga ->
                    customManga.id = manga.id!!
                    customMangaManager.saveMangaInfo(customManga.toJson())
                }
            }

            db.inTransaction {
                if (MigrationFlags.hasNotes(flags) && prevManga.notes.isNotBlank()) {
                    manga.notes = prevManga.notes
                    db.updateMangaNotes(manga).executeAsBlocking()
                }

                db.updateMangaFavorite(manga).executeAsBlocking()
                db.updateMangaAdded(manga).executeAsBlocking()
                db.updateMangaTitle(manga).executeAsBlocking()
                db.updateChapterFlags(manga).executeAsBlocking()
                db.updateViewerFlags(manga).executeAsBlocking()
            }
        }
    }
}
