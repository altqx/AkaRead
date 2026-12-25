package app.akaread.data.backup

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import app.akaread.R
import app.akaread.data.backup.models.BackupCategory
import app.akaread.data.backup.models.BackupExtensionStore
import app.akaread.data.backup.models.BackupHistory
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.backup.models.BackupProtoBuf
import app.akaread.data.backup.models.BackupSource
import app.akaread.data.backup.models.BackupSourcePreferences
import app.akaread.data.backup.models.BooleanPreferenceValue
import app.akaread.data.backup.models.BrokenBackupHistory
import app.akaread.data.backup.models.FloatPreferenceValue
import app.akaread.data.backup.models.IntPreferenceValue
import app.akaread.data.backup.models.LongPreferenceValue
import app.akaread.data.backup.models.StringPreferenceValue
import app.akaread.data.backup.models.StringSetPreferenceValue
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.encodeChapterRichMetadata
import app.akaread.data.database.encodeContentAccess
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.HistoryImpl
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.models.StubSource
import app.akaread.data.database.models.Track
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.data.preference.AndroidPreferenceStore
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.sync.SyncDeviceSkipList
import app.akaread.extension.ExtensionManager
import app.akaread.extension.ExtensionUpdateJob
import app.akaread.extension.model.RepoMetadata
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.sourcePreferences
import app.akaread.ui.library.LibrarySort
import app.akaread.util.BackupUtil
import app.akaread.util.chapter.ChapterUtil
import app.akaread.util.system.createFileInCacheDir
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import okio.sink
import okio.source
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

class BackupRestorer(
    val context: Context,
    val notifier: BackupNotifier,
) {
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val customMangaManager: CustomMangaManager by fromAppGraph { it.customMangaManager }
    private val mergedSeriesManager: MergedSeriesManager by fromAppGraph { it.mergedSeriesManager }
    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }
    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
    private val preferenceStore: PreferenceStore = AppGraph.get().preferenceStore
    private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }
    private val parser = BackupProtoBuf

    private var restoreAmount = 0
    private var restoreProgress = 0
    private var lastProgressEmitMs: Long? = null

    /**
     * Mapping of source ID to source name from backup data
     */
    private var sourceMapping: Map<Long, String> = emptyMap()

    private val errors = mutableListOf<Pair<Date, String>>()

    suspend fun restoreBackup(
        uri: Uri,
        flags: Int,
        passphrase: CharArray? = null,
        excludeDeviceSpecificPrefs: Boolean = false,
        extraSkipKeys: Set<String> = emptySet(),
    ): Boolean {
        val startTime = System.currentTimeMillis()
        restoreProgress = 0
        lastProgressEmitMs = null
        errors.clear()

        if (!performRestore(uri, flags, passphrase, excludeDeviceSpecificPrefs, extraSkipKeys)) {
            return false
        }

        runCatching {
            extensionManager.runSourceMigratorsForAllInstalled()
        }.onFailure { e ->
            if (e is CancellationException) throw e
            Timber.e(e, "Failed to run source migrators after backup restore")
        }

        val endTime = System.currentTimeMillis()
        val time = endTime - startTime

        val logFile = writeErrorLog()

        notifier.showRestoreComplete(time, errors.size, logFile.parent, logFile.name)
        return true
    }

    @SuppressLint("Recycle")
    private fun <T> withBackupReader(
        uri: Uri,
        passphrase: CharArray? = null,
        block: (BackupReader) -> T,
    ): T {
        val rawSource =
            (
                context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open backup file")
            ).source()
                .buffer()
        return BackupUtil
            .openBackupSource(rawSource, passphrase) {
                context.getString(R.string.invalid_backup_file_json)
            }.use { source ->
                block(BackupReader(source, parser))
            }
    }

    private suspend fun performRestore(
        uri: Uri,
        flags: Int,
        passphrase: CharArray? = null,
        excludeDeviceSpecificPrefs: Boolean = false,
        extraSkipKeys: Set<String> = emptySet(),
    ): Boolean {
        val restoreLibrary = flags and BackupConst.RESTORE_LIBRARY_MASK == BackupConst.RESTORE_LIBRARY
        val restoreCategories = flags and BackupConst.RESTORE_CATEGORY_MASK == BackupConst.RESTORE_CATEGORY
        val restoreAppPrefs = flags and BackupConst.RESTORE_APP_PREFS_MASK == BackupConst.RESTORE_APP_PREFS
        val restoreExtensionRepos = flags and BackupConst.RESTORE_EXTENSION_REPOS_MASK == BackupConst.RESTORE_EXTENSION_REPOS
        val restoreSourcePrefs = flags and BackupConst.RESTORE_SOURCE_PREFS_MASK == BackupConst.RESTORE_SOURCE_PREFS

        var mangaCount = 0
        var spooledBackupFile: File? =
            if (restoreLibrary) {
                runCatching { File.createTempFile("akaread_restore_", ".pb", context.cacheDir) }.getOrNull()
            } else {
                null
            }

        try {
            val backup =
                withBackupSource(uri, passphrase) { decodedSource ->
                    val spoolSink = spooledBackupFile?.let { runCatching { it.sink().buffer() }.getOrNull() }
                    var spoolFailed = false
                    val readerSource =
                        if (spoolSink != null) {
                            SpoolingSource(decodedSource, spoolSink) {
                                spoolFailed = true
                            }.buffer()
                        } else {
                            decodedSource
                        }
                    try {
                        val reader = BackupReader(readerSource, parser)
                        while (reader.nextEntry()) {
                            mangaCount++
                            reader.skipEntry()
                        }
                        reader.readMetadata()
                    } finally {
                        if (spoolSink != null) {
                            runCatching { spoolSink.close() }.onFailure { spoolFailed = true }
                        }
                        if (spoolFailed) {
                            spooledBackupFile?.delete()
                            spooledBackupFile = null
                        }
                    }
                }

            restoreAmount =
                (if (restoreLibrary) mangaCount else 0) +
                (if (restoreCategories) 1 else 0) +
                (if (restoreAppPrefs) 1 else 0) +
                (if (restoreExtensionRepos) 1 else 0) +
                (if (restoreSourcePrefs) 1 else 0)

            if (restoreCategories && backup.backupCategories.isNotEmpty()) {
                restoreCategories(backup.backupCategories)
            }

            val backupMaps = backup.backupBrokenSources.map { BackupSource(it.name, it.sourceId) } + backup.backupSources
            sourceMapping = backupMaps.associate { it.sourceId to it.name }
            sourceManager.registerStubSources(
                backupMaps
                    .associateBy { it.sourceId }
                    .values
                    .map { StubSource(id = it.sourceId, lang = it.language, name = it.name) },
            )

            return coroutineScope {
                if (restoreAppPrefs) {
                    restoreAppPreferences(
                        backup.backupPreferences,
                        backup.backupCategories,
                        excludeDeviceSpecificPrefs,
                        extraSkipKeys,
                    )
                }
                if (restoreExtensionRepos) {
                    restoreExtensionRepoPreferences(backup.backupPreferences, backup.backupExtensionStores)
                }
                if (restoreSourcePrefs) restoreSourcePreferences(backup.backupSourcePreferences)

                if (restoreLibrary) {
                    if (backup.backupMergedSeries.isNotEmpty()) {
                        mergedSeriesManager.restoreBackupEntries(backup.backupMergedSeries)
                    }
                    val categoryByBackupOrder =
                        if (restoreCategories && backup.backupCategories.isNotEmpty()) {
                            buildCategoryOrderMap(
                                backupCategories = backup.backupCategories,
                                dbCategories = db.getCategories().executeAsBlocking(),
                            )
                        } else {
                            emptyMap()
                        }
                    val pendingCustomMangas = ArrayList<CustomMangaManager.MangaJson>()
                    val mangaChunk = ArrayList<BackupManga>(100)
                    val cancelled =
                        try {
                            val runLibraryPass: (BackupReader) -> Boolean = { reader ->
                                var isCancelled = false
                                while (reader.nextEntry()) {
                                    if (!isActive) {
                                        isCancelled = true
                                        break
                                    }
                                    mangaChunk.add(reader.readEntry())
                                    if (mangaChunk.size >= 100) {
                                        if (!restoreMangaChunk(mangaChunk, categoryByBackupOrder, pendingCustomMangas)) {
                                            isCancelled = true
                                            break
                                        }
                                        mangaChunk.clear()
                                    }
                                }
                                if (!isCancelled &&
                                    mangaChunk.isNotEmpty() &&
                                    !restoreMangaChunk(mangaChunk, categoryByBackupOrder, pendingCustomMangas)
                                ) {
                                    isCancelled = true
                                }
                                isCancelled
                            }
                            val spooled = spooledBackupFile
                            if (spooled != null && spooled.isFile) {
                                spooled.source().buffer().use { source ->
                                    runLibraryPass(BackupReader(source, parser))
                                }
                            } else {
                                withBackupReader(uri, passphrase, runLibraryPass)
                            }
                        } finally {
                            if (pendingCustomMangas.isNotEmpty()) {
                                customMangaManager.saveMangaInfos(pendingCustomMangas)
                            }
                        }
                    if (cancelled) {
                        return@coroutineScope false
                    }

                    try {
                        downloadManager.refreshCache()
                    } catch (e: Exception) {
                        Timber.e(e, "Failed to refresh download cache after restore")
                    }
                }
                true
            }
        } finally {
            spooledBackupFile?.delete()
        }
    }

    @SuppressLint("Recycle")
    private fun <T> withBackupSource(
        uri: Uri,
        passphrase: CharArray? = null,
        block: (BufferedSource) -> T,
    ): T {
        val rawSource =
            (
                context.contentResolver.openInputStream(uri)
                    ?: throw IOException("Unable to open backup file")
            ).source()
                .buffer()
        return BackupUtil
            .openBackupSource(rawSource, passphrase) {
                context.getString(R.string.invalid_backup_file_json)
            }.use(block)
    }

    private fun CoroutineScope.restoreMangaChunk(
        mangaChunk: List<BackupManga>,
        categoryByBackupOrder: Map<Int, Category>,
        pendingCustomMangas: MutableList<CustomMangaManager.MangaJson>,
    ): Boolean {
        if (!isActive) {
            return false
        }

        val chunkStartProgress = restoreProgress
        val chunkStartErrors = errors.size
        val chunkCustomMangas = ArrayList<CustomMangaManager.MangaJson>()
        val restoredAsBatch =
            try {
                db.inTransaction {
                    mangaChunk.forEach { restoreManga(it, categoryByBackupOrder, chunkCustomMangas) }
                }
                true
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Timber.w(e, "Batch restore failed, retrying entry by entry")
                false
            }

        if (restoredAsBatch) {
            if (chunkCustomMangas.isNotEmpty()) {
                pendingCustomMangas.addAll(chunkCustomMangas)
            }
            return true
        }

        restoreProgress = chunkStartProgress
        while (errors.size > chunkStartErrors) {
            errors.removeAt(errors.lastIndex)
        }
        mangaChunk.forEach { backupManga ->
            if (!isActive) {
                return false
            }
            val singleCustomMangas = ArrayList<CustomMangaManager.MangaJson>(1)
            try {
                db.inTransaction {
                    restoreManga(backupManga, categoryByBackupOrder, singleCustomMangas)
                }
                if (singleCustomMangas.isNotEmpty()) {
                    pendingCustomMangas.addAll(singleCustomMangas)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val sourceName = sourceMapping[backupManga.source] ?: backupManga.source.toString()
                errors.add(Date() to "${backupManga.title} [$sourceName]: ${e.message}")
                restoreProgress += 1
                showRestoreProgress(restoreProgress, restoreAmount, backupManga.title)
            }
        }
        return true
    }

    private fun restoreCategories(backupCategories: List<BackupCategory>) {
        db.inTransaction {
            // Get categories from file and from db
            val dbCategories = db.getCategories().executeAsBlocking()

            // Iterate over them
            backupCategories.map { it.getCategoryImpl() }.forEach { category ->
                // Used to know if the category is already in the db
                var found = false
                for (dbCategory in dbCategories) {
                    // If the category is already in the db, assign the id to the file's category
                    // and do nothing
                    if (category.name == dbCategory.name) {
                        category.id = dbCategory.id
                        found = true
                        break
                    }
                }
                // If the category isn't in the db, remove the id and insert a new category
                // Store the inserted id in the category
                if (!found) {
                    // Let the db assign the id
                    category.id = null
                    val result = db.insertCategory(category).executeAsBlocking()
                    category.id = result.insertedId()?.toInt()
                }
            }
        }

        restoreProgress += 1
        showRestoreProgress(restoreProgress, restoreAmount, context.getString(R.string.categories))
    }

    private fun restoreManga(
        backupManga: BackupManga,
        categoryByBackupOrder: Map<Int, Category>,
        pendingCustomMangas: MutableList<CustomMangaManager.MangaJson>,
    ) {
        val manga = backupManga.getMangaImpl()
        val chapters = backupManga.getChaptersImpl()
        val categories = backupManga.categories
        val history = mergeBackupHistory(backupManga.brokenHistory, backupManga.history)
        val tracks = backupManga.getTrackingImpl()
        val customManga = backupManga.getCustomMangaInfo()
        val filteredScanlators = backupManga.excludedScanlators

        try {
            val dbManga = db.getManga(manga.url, manga.source).executeAsBlocking()
            if (dbManga == null) {
                manga.source_migrator_version = 0
                restoreExistingManga(
                    manga,
                    chapters,
                    categories,
                    history,
                    tracks,
                    categoryByBackupOrder,
                    filteredScanlators,
                    customManga,
                    pendingCustomMangas,
                )
            } else {
                val backupMemo = manga.memo
                val backupStats = manga.stats
                manga.id = dbManga.id
                manga.filtered_scanlators = dbManga.filtered_scanlators
                manga.copyFrom(dbManga)
                manga.source_migrator_version = 0
                manga.favorite = manga.favorite || dbManga.favorite
                manga.last_update = max(manga.last_update, dbManga.last_update)
                manga.hide_title = dbManga.hide_title
                if (manga.date_added == 0L) {
                    manga.date_added = dbManga.date_added
                }
                if (manga.fetch_interval == 0) {
                    manga.fetch_interval = dbManga.fetch_interval
                }
                if (manga.next_update == 0L) {
                    manga.next_update = dbManga.next_update
                }
                if (dbManga.memo.isEmpty() && backupMemo.isNotEmpty()) {
                    manga.memo = backupMemo
                }
                if (dbManga.stats == SManga.Stats() && backupStats != SManga.Stats()) {
                    manga.stats = backupStats
                }
                if (manga.notes.isBlank()) {
                    manga.notes = dbManga.notes
                }
                db.insertManga(manga).executeAsBlocking()
                restoreNewManga(
                    manga,
                    chapters,
                    categories,
                    history,
                    tracks,
                    categoryByBackupOrder,
                    filteredScanlators,
                    customManga,
                    pendingCustomMangas,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val sourceName = sourceMapping[manga.source] ?: manga.source.toString()
            errors.add(Date() to "${manga.title} [$sourceName]: ${e.message}")
        }

        restoreProgress += 1
        showRestoreProgress(restoreProgress, restoreAmount, manga.title)
        LibraryUpdateJob.updateMutableFlow.tryEmit(manga.id)
    }

    private fun restoreExistingManga(
        manga: Manga,
        chapters: List<Chapter>,
        categories: List<Int>,
        history: List<BackupHistory>,
        tracks: List<Track>,
        categoryByBackupOrder: Map<Int, Category>,
        filteredScanlators: List<String>,
        customManga: CustomMangaManager.MangaJson?,
        pendingCustomMangas: MutableList<CustomMangaManager.MangaJson>,
    ) {
        val fetchedManga =
            manga.also {
                it.initialized = it.description != null
                it.id = db.insertManga(it).executeAsBlocking().insertedId()
            }
        fetchedManga.id ?: return

        val chapterIdByUrl = restoreChapters(fetchedManga, chapters, isNewManga = true)
        restoreExtras(
            manga = fetchedManga,
            categories = categories,
            history = history,
            tracks = tracks,
            categoryByBackupOrder = categoryByBackupOrder,
            filteredScanlators = filteredScanlators,
            customManga = customManga,
            chapterIdByUrl = chapterIdByUrl,
            isNewManga = true,
            pendingCustomMangas = pendingCustomMangas,
        )
    }

    private fun restoreNewManga(
        backupManga: Manga,
        chapters: List<Chapter>,
        categories: List<Int>,
        history: List<BackupHistory>,
        tracks: List<Track>,
        categoryByBackupOrder: Map<Int, Category>,
        filteredScanlators: List<String>,
        customManga: CustomMangaManager.MangaJson?,
        pendingCustomMangas: MutableList<CustomMangaManager.MangaJson>,
    ) {
        val chapterIdByUrl = restoreChapters(backupManga, chapters, isNewManga = false)
        restoreExtras(
            manga = backupManga,
            categories = categories,
            history = history,
            tracks = tracks,
            categoryByBackupOrder = categoryByBackupOrder,
            filteredScanlators = filteredScanlators,
            customManga = customManga,
            chapterIdByUrl = chapterIdByUrl,
            isNewManga = false,
            pendingCustomMangas = pendingCustomMangas,
        )
    }

    private fun restoreChapters(
        manga: Manga,
        chapters: List<Chapter>,
        isNewManga: Boolean = false,
    ): Map<String, Long> {
        val dbChapters = if (isNewManga) emptyList() else db.getChapters(manga).executeAsBlocking()
        val dbChaptersByUrl = HashMap<String, Chapter>(dbChapters.size)
        val chapterIdByUrl = HashMap<String, Long>(dbChapters.size + chapters.size)
        for (dbChapter in dbChapters) {
            dbChaptersByUrl.putIfAbsent(dbChapter.url, dbChapter)
            dbChapter.id?.let { id -> chapterIdByUrl.putIfAbsent(dbChapter.url, id) }
        }

        val chaptersToUpdate = ArrayList<Chapter>()
        val chaptersToInsert = ArrayList<Chapter>()
        for (chapter in chapters) {
            val dbChapter = dbChaptersByUrl[chapter.url]
            chapter.manga_id = manga.id
            if (dbChapter != null) {
                mergeBackupChapterWithDb(chapter, dbChapter)
                if (hasRestoredChapterChanges(chapter, dbChapter)) {
                    chaptersToUpdate.add(chapter)
                    dbChaptersByUrl[chapter.url] = chapter
                }
            } else {
                chaptersToInsert.add(chapter)
            }
        }

        if (chaptersToUpdate.isNotEmpty()) {
            val dao = db.roomDb.chapterDao()
            for (chapter in chaptersToUpdate) {
                val chapterId = chapter.id ?: continue
                dao.updateRestoredByIdBlocking(
                    id = chapterId,
                    read = chapter.read,
                    bookmark = chapter.bookmark,
                    lastPageRead = chapter.last_page_read,
                    pagesLeft = chapter.pages_left,
                    chapterNumber = chapter.chapter_number,
                    memo = chapter.memo,
                    thumbnailUrl = chapter.thumbnail_url,
                    hasMusic = chapter.hasMusic,
                    contentAccess = encodeContentAccess(chapter.contentAccess),
                    richMetadata = encodeChapterRichMetadata(chapter),
                )
            }
        }
        if (chaptersToInsert.isNotEmpty()) {
            val insertResults = db.insertChapters(chaptersToInsert).executeAsBlocking().results()
            for (chapter in chaptersToInsert) {
                val insertedId = insertResults[chapter]?.insertedId() ?: chapter.id
                if (insertedId != null) {
                    chapter.id = insertedId
                    chapterIdByUrl.putIfAbsent(chapter.url, insertedId)
                }
            }
        }
        return chapterIdByUrl
    }

    private fun restoreExtras(
        manga: Manga,
        categories: List<Int>,
        history: List<BackupHistory>,
        tracks: List<Track>,
        categoryByBackupOrder: Map<Int, Category>,
        filteredScanlators: List<String>,
        customManga: CustomMangaManager.MangaJson?,
        chapterIdByUrl: Map<String, Long>,
        isNewManga: Boolean,
        pendingCustomMangas: MutableList<CustomMangaManager.MangaJson>,
    ) {
        restoreCategories(manga, categories, categoryByBackupOrder, isNewManga)
        restoreHistoryForManga(manga, history, chapterIdByUrl, isNewManga)
        restoreTrackForManga(manga, tracks, isNewManga)
        restoreFilteredScanlatorsForManga(manga, filteredScanlators)
        if (customManga != null) {
            customManga.id = manga.id!!
            pendingCustomMangas.add(customManga)
        }
    }

    private fun restoreCategories(
        manga: Manga,
        categories: List<Int>,
        categoryByBackupOrder: Map<Int, Category>,
        isNewManga: Boolean,
    ) {
        if (categories.isEmpty() || categoryByBackupOrder.isEmpty()) return
        val mangaCategoriesToUpdate = ArrayList<MangaCategory>(categories.size)
        for (backupCategoryOrder in categories) {
            categoryByBackupOrder[backupCategoryOrder]?.let { dbCategory ->
                mangaCategoriesToUpdate += MangaCategory.create(manga, dbCategory)
            }
        }

        if (mangaCategoriesToUpdate.isNotEmpty()) {
            if (!isNewManga) {
                db.deleteOldMangasCategories(listOf(manga)).executeAsBlocking()
            }
            db.insertMangasCategories(mangaCategoriesToUpdate).executeAsBlocking()
        }
    }

    internal fun restoreHistoryForManga(
        manga: Manga,
        history: List<BackupHistory>,
        chapterIdByUrl: Map<String, Long>? = null,
        isNewManga: Boolean = false,
    ) {
        val mangaId = manga.id ?: return
        if (history.isEmpty()) return
        val historyByChapterId =
            if (isNewManga) {
                emptyMap()
            } else {
                db
                    .getHistoryByMangaId(mangaId)
                    .executeAsBlocking()
                    .associateBy { it.chapter_id }
            }
        val historyToBeUpdated = ArrayList<History>(history.size)
        for ((url, lastRead, readDuration) in history) {
            val chapterId =
                if (chapterIdByUrl != null) {
                    chapterIdByUrl[url]
                } else {
                    db.getChapter(url, mangaId).executeAsBlocking()?.id
                } ?: continue
            val dbHistory = historyByChapterId[chapterId]
            if (dbHistory != null) {
                val mergedLastRead = max(lastRead, dbHistory.last_read)
                val mergedTimeRead = max(readDuration, dbHistory.time_read)
                if (mergedLastRead != dbHistory.last_read || mergedTimeRead != dbHistory.time_read) {
                    dbHistory.last_read = mergedLastRead
                    dbHistory.time_read = mergedTimeRead
                    historyToBeUpdated.add(dbHistory)
                }
            } else {
                historyToBeUpdated.add(
                    HistoryImpl().apply {
                        chapter_id = chapterId
                        last_read = lastRead
                        time_read = readDuration
                    },
                )
            }
        }
        if (historyToBeUpdated.isNotEmpty()) {
            db.upsertHistoryLastRead(historyToBeUpdated).executeAsBlocking()
        }
    }

    private fun restoreTrackForManga(
        manga: Manga,
        tracks: List<Track>,
        isNewManga: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        tracks.forEach { it.manga_id = manga.id!! }

        val dbTracks = if (isNewManga) emptyList() else db.getTracks(manga).executeAsBlocking()
        val trackToUpdate = ArrayList<Track>(tracks.size)

        tracks.forEach { track ->
            var isInDatabase = false
            for (dbTrack in dbTracks) {
                if (track.sync_id == dbTrack.sync_id) {
                    if (track.media_id != dbTrack.media_id) {
                        dbTrack.media_id = track.media_id
                    }
                    if (track.library_id != dbTrack.library_id) {
                        dbTrack.library_id = track.library_id
                    }
                    dbTrack.private = dbTrack.private || track.private
                    dbTrack.last_chapter_read = max(dbTrack.last_chapter_read, track.last_chapter_read)
                    isInDatabase = true
                    trackToUpdate.add(dbTrack)
                    break
                }
            }
            if (!isInDatabase) {
                track.id = null
                trackToUpdate.add(track)
            }
        }
        if (trackToUpdate.isNotEmpty()) {
            db.insertTracks(trackToUpdate).executeAsBlocking()
        }
    }

    private fun restoreFilteredScanlatorsForManga(
        manga: Manga,
        filteredScanlators: List<String>,
    ) {
        if (filteredScanlators.isEmpty()) return

        val actualList =
            ChapterUtil.getExcludedScanlators(manga.filtered_scanlators) +
                filteredScanlators.flatMap { ChapterUtil.scanlatorsOrUnknown(it) }
        manga.filtered_scanlators = ChapterUtil.getScanlatorString(actualList.toSet())
        db.updateMangaFilteredScanlators(manga).executeAsBlocking()
    }

    private fun restoreAppPreferences(
        preferences: List<BackupPreference>,
        backupCategories: List<BackupCategory>,
        excludeDeviceSpecificPrefs: Boolean = false,
        extraSkipKeys: Set<String> = emptySet(),
    ) {
        val filtered =
            if (excludeDeviceSpecificPrefs) {
                SyncDeviceSkipList.filterForSyncImport(preferences, extraExcludedKeys = extraSkipKeys)
            } else {
                preferences.filter { BackupConst.isAppPreference(it.key) }
            }
        val localCategoryIdsByName =
            db
                .getCategories()
                .executeAsBlocking()
                .mapNotNull { category -> category.id?.let { category.name to it } }
                .toMap()
        restorePreferences(
            toRestore = filtered,
            preferenceStore = preferenceStore,
            backupCategories = backupCategories,
            localCategoryIdsByName = localCategoryIdsByName,
            remapCategories = true,
        )

        ExtensionUpdateJob.setupTask(context)
        LibraryUpdateJob.setupTask(context)
        BackupCreatorJob.setupTask(context)

        restoreProgress += 1
        showRestoreProgress(restoreProgress, restoreAmount, context.getString(R.string.app_settings))
    }

    private fun restoreExtensionRepoPreferences(
        backupPreferences: List<BackupPreference>,
        backupExtensionStores: List<BackupExtensionStore>,
    ) {
        val existingRepos = preferences.extensionRepos().get()
        val existingMetadata = preferences.extensionRepoMetadata().get()
        val filtered = backupPreferences.filter { it.key in BackupConst.EXTENSION_REPO_PREFERENCE_KEYS }
        restorePreferences(filtered, preferenceStore)
        val currentRepos = preferences.extensionRepos().get()
        val currentMetadata = preferences.extensionRepoMetadata().get()
        val (mergedRepos, mergedMetadata) =
            mergeExtensionStores(
                existingRepos = existingRepos + currentRepos,
                existingMetadata = currentMetadata + existingMetadata,
                stores = backupExtensionStores,
            )
        if (mergedRepos != currentRepos) {
            preferences.extensionRepos().set(mergedRepos)
        }
        if (mergedMetadata != currentMetadata) {
            preferences.extensionRepoMetadata().set(mergedMetadata)
        }

        restoreProgress += 1
        showRestoreProgress(restoreProgress, restoreAmount, context.getString(R.string.extension_repos))
    }

    private fun restoreSourcePreferences(preferences: List<BackupSourcePreferences>) {
        preferences.forEach {
            val sourcePrefs = AndroidPreferenceStore(context, sourcePreferences(it.sourceKey))
            restorePreferences(it.prefs, sourcePrefs)
        }

        restoreProgress += 1
        showRestoreProgress(restoreProgress, restoreAmount, context.getString(R.string.source_settings))
    }

    private fun restorePreferences(
        toRestore: List<BackupPreference>,
        preferenceStore: PreferenceStore,
        backupCategories: List<BackupCategory> = emptyList(),
        localCategoryIdsByName: Map<String, Int> = emptyMap(),
        remapCategories: Boolean = false,
    ) {
        val prefs = preferenceStore.getAll()
        toRestore.forEach { (key, value) ->
            // j2k fork differences
            if (key == "library_sorting_mode" &&
                value is StringPreferenceValue &&
                prefs[key] is Int?
            ) {
                val intValue = LibrarySort.deserialize(value.value)
                preferenceStore.getInt(key).set(intValue.mainValue)
                return@forEach
            }
            // Upstream (Mihon) stores these chapter filter/sort keys as Long, but J2K
            // stores them as Int. When a key hasn't been written locally yet, the type
            // check below can't tell the two forks apart (prefs[key] is null for both),
            // so a Mihon backup would otherwise write a raw Long into a slot J2K reads
            // with getInt(), causing a ClassCastException on next read.
            if (key in mihonLongToJ2kIntPreferenceKeys && value is LongPreferenceValue) {
                preferenceStore.getInt(key).set(value.value.toInt())
                return@forEach
            }
            // Upstream stores the installer choice as a String enum name, J2K stores it
            // as an Int (see ExtensionInstaller.PACKAGE_INSTALLER/SHIZUKU/PRIVATE/LEGACY).
            if (key == "extension_installer" && value is StringPreferenceValue) {
                val intValue =
                    when (value.value) {
                        "SHIZUKU" -> ExtensionInstaller.SHIZUKU
                        "PRIVATE" -> ExtensionInstaller.PRIVATE
                        "LEGACY" -> ExtensionInstaller.LEGACY
                        else -> ExtensionInstaller.PACKAGE_INSTALLER
                    }
                preferenceStore.getInt(key).set(intValue)
                return@forEach
            }
            // end j2k fork differences
            when (value) {
                is IntPreferenceValue -> {
                    if (prefs[key] is Int?) {
                        val newValue =
                            if (remapCategories && key == PreferenceKeys.defaultCategory) {
                                remapDefaultCategoryId(value.value, backupCategories, localCategoryIdsByName)
                            } else {
                                value.value
                            }
                        newValue?.let { preferenceStore.getInt(key).set(it) }
                    }
                }
                is LongPreferenceValue -> {
                    if (prefs[key] is Long?) {
                        preferenceStore.getLong(key).set(value.value)
                    }
                }
                is FloatPreferenceValue -> {
                    if (prefs[key] is Float?) {
                        preferenceStore.getFloat(key).set(value.value)
                    }
                }
                is StringPreferenceValue -> {
                    if (prefs[key] is String?) {
                        preferenceStore.getString(key).set(value.value)
                    }
                }
                is BooleanPreferenceValue -> {
                    if (prefs[key] is Boolean?) {
                        preferenceStore.getBoolean(key).set(value.value)
                    }
                }
                is StringSetPreferenceValue -> {
                    if (prefs[key] is Set<*>?) {
                        if (remapCategories && key in CATEGORY_ID_PREFERENCE_KEYS) {
                            val remapped = remapCategoryIds(value.value, backupCategories, localCategoryIdsByName)
                            if (remapped.isNotEmpty()) {
                                val pref = preferenceStore.getStringSet(key)
                                pref.set(pref.get() + remapped)
                            }
                        } else {
                            preferenceStore.getStringSet(key).set(value.value)
                        }
                    }
                }
            }
        }
    }

    /**
     * Called to update dialog in [BackupConst]
     *
     * @param progress restore progress
     * @param amount total restoreAmount of manga
     * @param title title of restored manga
     */
    private fun showRestoreProgress(
        progress: Int,
        amount: Int,
        title: String,
    ) {
        val now = SystemClock.elapsedRealtime()
        if (!shouldEmitRestoreProgress(progress, amount, now, lastProgressEmitMs)) {
            return
        }
        lastProgressEmitMs = now
        notifier.showRestoreProgress(title, progress, amount)
    }

    private class SpoolingSource(
        delegate: BufferedSource,
        private val sink: BufferedSink,
        private val onSpoolFailure: () -> Unit,
    ) : ForwardingSource(delegate) {
        private var failed = false

        override fun read(
            target: Buffer,
            byteCount: Long,
        ): Long {
            val bytesRead = super.read(target, byteCount)
            if (bytesRead > 0L && !failed) {
                try {
                    target.copyTo(sink.buffer, target.size - bytesRead, bytesRead)
                    sink.emitCompleteSegments()
                } catch (_: IOException) {
                    failed = true
                    onSpoolFailure()
                }
            }
            return bytesRead
        }
    }

    internal fun writeErrorLog(fatalError: String? = null): File {
        try {
            val entries =
                if (!fatalError.isNullOrBlank()) {
                    errors + (Date() to fatalError)
                } else {
                    errors
                }
            if (entries.isNotEmpty()) {
                val file = context.createFileInCacheDir("akaread_restore.txt")
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

                file.bufferedWriter().use { out ->
                    entries.forEach { (date, message) ->
                        out.write("[${sdf.format(date)}] $message\n")
                    }
                }
                return file
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed writing restore error log")
        }
        return File("")
    }

    companion object {
        internal const val RESTORE_PROGRESS_INTERVAL_MS = 500L

        internal fun shouldEmitRestoreProgress(
            progress: Int,
            amount: Int,
            nowMs: Long,
            lastEmitMs: Long?,
            minIntervalMs: Long = RESTORE_PROGRESS_INTERVAL_MS,
        ): Boolean {
            if (lastEmitMs == null) return true
            if (progress <= 1 || progress >= amount) return true
            return nowMs - lastEmitMs >= minIntervalMs
        }

        internal fun buildCategoryOrderMap(
            backupCategories: List<BackupCategory>,
            dbCategories: List<Category>,
        ): Map<Int, Category> {
            if (backupCategories.isEmpty() || dbCategories.isEmpty()) return emptyMap()
            val backupByOrder = HashMap<Int, BackupCategory>(backupCategories.size)
            for (backupCategory in backupCategories) {
                backupByOrder.putIfAbsent(backupCategory.order, backupCategory)
            }
            val dbByName = HashMap<String, Category>(dbCategories.size)
            for (dbCategory in dbCategories) {
                dbByName.putIfAbsent(dbCategory.name, dbCategory)
            }
            val resolved = HashMap<Int, Category>(backupByOrder.size)
            for ((order, backupCategory) in backupByOrder) {
                dbByName[backupCategory.name]?.let { resolved[order] = it }
            }
            return resolved
        }

        internal fun hasRestoredChapterChanges(
            merged: Chapter,
            dbChapter: Chapter,
        ): Boolean =
            merged.read != dbChapter.read ||
                merged.bookmark != dbChapter.bookmark ||
                merged.last_page_read != dbChapter.last_page_read ||
                merged.pages_left != dbChapter.pages_left ||
                merged.chapter_number.toBits() != dbChapter.chapter_number.toBits() ||
                merged.memo != dbChapter.memo ||
                merged.thumbnail_url != dbChapter.thumbnail_url ||
                merged.hasMusic != dbChapter.hasMusic ||
                merged.contentAccess != dbChapter.contentAccess ||
                merged.thumbnail != dbChapter.thumbnail ||
                merged.volume != dbChapter.volume ||
                merged.number != dbChapter.number ||
                merged.language != dbChapter.language ||
                merged.note != dbChapter.note ||
                merged.stats != dbChapter.stats ||
                merged.last_page_scroll_fraction.toBits() != dbChapter.last_page_scroll_fraction.toBits()

        internal fun mergeBackupChapterWithDb(
            backupChapter: Chapter,
            dbChapter: Chapter,
        ) {
            val backupMemo = backupChapter.memo
            val backupThumbnail = backupChapter.thumbnail
            val backupHasMusic = backupChapter.hasMusic
            val backupContentAccess = backupChapter.contentAccess
            val backupVolume = backupChapter.volume
            val backupNumber = backupChapter.number
            val backupLanguage = backupChapter.language
            val backupNote = backupChapter.note
            val backupStats = backupChapter.stats

            backupChapter.id = dbChapter.id
            backupChapter.copyFrom(dbChapter as SChapter)
            if (dbChapter.read && !backupChapter.read) {
                backupChapter.read = dbChapter.read
                backupChapter.last_page_read = dbChapter.last_page_read
                backupChapter.last_page_scroll_fraction = dbChapter.last_page_scroll_fraction
                backupChapter.pages_left = dbChapter.pages_left
            } else if (backupChapter.last_page_read == 0 && dbChapter.last_page_read != 0) {
                backupChapter.last_page_read = dbChapter.last_page_read
                backupChapter.last_page_scroll_fraction = dbChapter.last_page_scroll_fraction
                backupChapter.pages_left = dbChapter.pages_left
            } else if (backupChapter.last_page_read == dbChapter.last_page_read) {
                if (backupChapter.pages_left == 0 && dbChapter.pages_left != 0) {
                    backupChapter.pages_left = dbChapter.pages_left
                }
                if (!backupChapter.read && backupChapter.last_page_scroll_fraction == 0f && dbChapter.last_page_scroll_fraction > 0f) {
                    backupChapter.last_page_scroll_fraction = dbChapter.last_page_scroll_fraction
                }
            }
            if (!backupChapter.bookmark && dbChapter.bookmark) {
                backupChapter.bookmark = dbChapter.bookmark
            }

            if (backupChapter.memo.isEmpty() && backupMemo.isNotEmpty()) {
                backupChapter.memo = backupMemo
            }
            if (backupThumbnail != null) {
                val existingThumbnail = backupChapter.thumbnail
                if (existingThumbnail == null) {
                    backupChapter.thumbnail = backupThumbnail
                } else if (
                    existingThumbnail.url == backupThumbnail.url &&
                    existingThumbnail.aspectRatio == 1.0 &&
                    backupThumbnail.aspectRatio != 1.0
                ) {
                    backupChapter.thumbnail = backupThumbnail
                }
            }
            backupChapter.hasMusic = backupChapter.hasMusic || backupHasMusic
            if (backupChapter.contentAccess == SChapter.ContentAccess.Open &&
                backupContentAccess != SChapter.ContentAccess.Open
            ) {
                backupChapter.contentAccess = backupContentAccess
            }
            if (backupChapter.volume.isNullOrBlank() && !backupVolume.isNullOrBlank()) {
                backupChapter.volume = backupVolume
            }
            if (backupChapter.number.isNullOrBlank() && !backupNumber.isNullOrBlank()) {
                backupChapter.number = backupNumber
            }
            if (backupChapter.language.isNullOrBlank() && !backupLanguage.isNullOrBlank()) {
                backupChapter.language = backupLanguage
            }
            if (backupChapter.note.isNullOrBlank() && !backupNote.isNullOrBlank()) {
                backupChapter.note = backupNote
            }
            if (backupStats != SChapter.Stats()) {
                backupChapter.stats =
                    SChapter.Stats(
                        views = backupChapter.stats.views ?: backupStats.views,
                        likes = backupChapter.stats.likes ?: backupStats.likes,
                    )
            }
        }
        internal val CATEGORY_ID_PREFERENCE_KEYS =
            setOf(
                "library_update_categories",
                "library_update_categories_exclude",
                "download_new_categories",
                "download_new_categories_exclude",
                "remove_exclude_categories",
                "collapsed_categories",
            )

        // Keys upstream (Mihon) stores as Long that J2K stores as Int.
        private val mihonLongToJ2kIntPreferenceKeys =
            setOf(
                PreferenceKeys.defaultChapterFilterByRead,
                PreferenceKeys.defaultChapterFilterByDownloaded,
                PreferenceKeys.defaultChapterFilterByBookmarked,
                PreferenceKeys.defaultChapterSortBySourceOrNumber,
                PreferenceKeys.defaultChapterSortByAscendingOrDescending,
            )

        internal fun mergeBackupHistory(
            brokenHistory: List<BrokenBackupHistory>,
            history: List<BackupHistory>,
        ): List<BackupHistory> {
            if (brokenHistory.isEmpty() && history.isEmpty()) return emptyList()
            val merged = LinkedHashMap<String, BackupHistory>(brokenHistory.size + history.size)

            fun mergeEntry(
                url: String,
                lastRead: Long,
                readDuration: Long,
            ) {
                val existing = merged[url]
                if (existing == null) {
                    merged[url] = BackupHistory(url, lastRead, readDuration)
                } else {
                    merged[url] =
                        BackupHistory(
                            url = url,
                            lastRead = max(existing.lastRead, lastRead),
                            readDuration = max(existing.readDuration, readDuration),
                        )
                }
            }

            brokenHistory.forEach { mergeEntry(it.url, it.lastRead, it.readDuration) }
            history.forEach { mergeEntry(it.url, it.lastRead, it.readDuration) }
            return merged.values.toList()
        }

        internal fun mergeExtensionStores(
            existingRepos: Set<String>,
            existingMetadata: Map<String, RepoMetadata>,
            stores: List<BackupExtensionStore>,
        ): Pair<Set<String>, Map<String, RepoMetadata>> {
            val mergedRepos = existingRepos.toMutableSet()
            val mergedMetadata = existingMetadata.toMutableMap()
            stores.forEach { store ->
                val url = store.indexUrl.trim()
                if (url.isBlank()) return@forEach
                mergedRepos.add(url)
                if (url !in mergedMetadata) {
                    store.toRepoMetadata()?.let { mergedMetadata[url] = it }
                }
            }
            return mergedRepos to mergedMetadata
        }

        internal fun remapDefaultCategoryId(
            backupId: Int,
            backupCategories: List<BackupCategory>,
            localCategoryIdsByName: Map<String, Int>,
        ): Int? {
            if (backupId <= 0) return backupId
            val categoryName =
                backupCategories
                    .firstOrNull { it.id == backupId.toLong() }
                    ?.name
                    ?: return null
            return localCategoryIdsByName[categoryName]
        }

        internal fun remapCategoryIds(
            backupIds: Set<String>,
            backupCategories: List<BackupCategory>,
            localCategoryIdsByName: Map<String, Int>,
        ): Set<String> {
            val backupCategoriesById =
                backupCategories
                    .filter { it.id > 0L }
                    .associateBy { it.id.toString() }
            return backupIds
                .mapNotNull { rawId ->
                    if (rawId == "0") {
                        "0"
                    } else {
                        backupCategoriesById[rawId]?.name?.let { name ->
                            localCategoryIdsByName[name]?.toString()
                        }
                    }
                }.toSet()
        }
    }
}
