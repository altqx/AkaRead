package app.akaread.data.backup

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import com.pushtorefresh.storio.sqlite.queries.Query
import app.akaread.R
import app.akaread.data.backup.BackupConst.BACKUP_APP_PREFS
import app.akaread.data.backup.BackupConst.BACKUP_APP_PREFS_MASK
import app.akaread.data.backup.BackupConst.BACKUP_CATEGORY
import app.akaread.data.backup.BackupConst.BACKUP_CATEGORY_MASK
import app.akaread.data.backup.BackupConst.BACKUP_CHAPTER
import app.akaread.data.backup.BackupConst.BACKUP_CHAPTER_MASK
import app.akaread.data.backup.BackupConst.BACKUP_CUSTOM_INFO
import app.akaread.data.backup.BackupConst.BACKUP_CUSTOM_INFO_MASK
import app.akaread.data.backup.BackupConst.BACKUP_EXTENSION_REPOS
import app.akaread.data.backup.BackupConst.BACKUP_EXTENSION_REPOS_MASK
import app.akaread.data.backup.BackupConst.BACKUP_HISTORY
import app.akaread.data.backup.BackupConst.BACKUP_HISTORY_MASK
import app.akaread.data.backup.BackupConst.BACKUP_LIBRARY
import app.akaread.data.backup.BackupConst.BACKUP_LIBRARY_MASK
import app.akaread.data.backup.BackupConst.BACKUP_PRIVATE_PREFS
import app.akaread.data.backup.BackupConst.BACKUP_PRIVATE_PREFS_MASK
import app.akaread.data.backup.BackupConst.BACKUP_READ_MANGA
import app.akaread.data.backup.BackupConst.BACKUP_READ_MANGA_MASK
import app.akaread.data.backup.BackupConst.BACKUP_SOURCE_PREFS
import app.akaread.data.backup.BackupConst.BACKUP_SOURCE_PREFS_MASK
import app.akaread.data.backup.BackupConst.BACKUP_TRACK
import app.akaread.data.backup.BackupConst.BACKUP_TRACK_MASK
import app.akaread.data.backup.models.Backup
import app.akaread.data.backup.models.BackupCategory
import app.akaread.data.backup.models.BackupChapter
import app.akaread.data.backup.models.BackupExtensionStore
import app.akaread.data.backup.models.BackupHistory
import app.akaread.data.backup.models.BackupManga
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.backup.models.BackupSource
import app.akaread.data.backup.models.BackupSourcePreferences
import app.akaread.data.backup.models.BackupTracking
import app.akaread.data.backup.models.BooleanPreferenceValue
import app.akaread.data.backup.models.FloatPreferenceValue
import app.akaread.data.backup.models.IntPreferenceValue
import app.akaread.data.backup.models.LongPreferenceValue
import app.akaread.data.backup.models.StringPreferenceValue
import app.akaread.data.backup.models.StringSetPreferenceValue
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.models.Track
import app.akaread.data.database.tables.HistoryTable
import app.akaread.data.database.tables.MangaCategoryTable
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.ConfigurableSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.preferenceKey
import eu.kanade.tachiyomi.source.sourcePreferences
import app.akaread.ui.library.LibrarySort
import kotlinx.serialization.protobuf.ProtoBuf
import okio.buffer
import okio.gzip
import okio.sink
import timber.log.Timber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.FileOutputStream

class BackupCreator(
    val context: Context,
) {
    private val preferenceStore: PreferenceStore = Injekt.get()
    val parser = ProtoBuf
    private val db: DatabaseHelper = Injekt.get()
    private val sourceManager: SourceManager = Injekt.get()
    private val preferences: PreferencesHelper = Injekt.get()
    private val customMangaManager: CustomMangaManager = Injekt.get()

    /**
     * Create backup Json file from database
     *
     * @param uri path of Uri
     * @param isAutoBackup backup called from scheduled backup job
     */
    fun createBackup(
        uri: Uri,
        flags: Int,
        isAutoBackup: Boolean,
        createAutomaticSubdir: Boolean = true,
    ): String {
        var file: UniFile? = null
        try {
            file = (
                if (isAutoBackup) {
                    // Get dir of file and create
                    var dir = UniFile.fromUri(context, uri)
                    if (createAutomaticSubdir) {
                        dir = dir.createDirectory("automatic")
                    }

                    // Delete older backups
                    val numberOfBackups = preferences.numberOfBackups().get()
                    dir
                        .listFiles { _, filename -> Backup.filenameRegex.matches(filename) }
                        .orEmpty()
                        .sortedByDescending { it.name }
                        .drop(numberOfBackups - 1)
                        .forEach { it.delete() }

                    // Create new file to place backup
                    dir.createFile(Backup.getBackupFilename())
                } else {
                    UniFile.fromUri(context, uri)
                }
            )
                ?: throw Exception("Couldn't create backup file")

            if (!file.isFile) {
                throw IllegalStateException("Failed to get handle on file")
            }

            file
                .openOutputStream()
                .also {
                    // Force overwrite old file
                    (it as? FileOutputStream)?.channel?.truncate(0)
                }.sink()
                .gzip()
                .buffer()
                .use { sink ->
                    val writer = BackupWriter(sink, parser)
                    db.inTransaction {
                        val databaseManga =
                            if (flags and BACKUP_LIBRARY_MASK == BACKUP_LIBRARY) {
                                db.getFavoriteMangas().executeAsBlocking() +
                                    if (flags and BACKUP_READ_MANGA_MASK == BACKUP_READ_MANGA) {
                                        db.getReadNotInLibraryMangas().executeAsBlocking()
                                    } else {
                                        emptyList()
                                    }
                            } else {
                                emptyList()
                            }
                        val categories =
                            if (flags and BACKUP_CATEGORY_MASK == BACKUP_CATEGORY) {
                                db.getCategories().executeAsBlocking()
                            } else {
                                emptyList()
                            }
                        val metadataPreview =
                            Backup(
                                backupManga = emptyList(),
                                backupCategories = categories.map { BackupCategory.copyFrom(it) },
                                backupPreferences = backupAppPreferences(flags) + backupExtensionRepoPreferences(flags),
                                backupSourcePreferences = backupSourcePreferences(flags),
                                backupExtensionStores = backupExtensionStores(flags),
                            )
                        if (!BackupFileValidator.hasRestorableContent(metadataPreview, databaseManga.isNotEmpty())) {
                            throw IllegalStateException(context.getString(R.string.empty_backup_error))
                        }

                        val batchData = loadBackupBatchData(databaseManga, categories, flags)
                        val sourceIds = linkedSetOf<Long>()
                        databaseManga.forEach { manga ->
                            sourceIds.add(manga.source)
                            writer.writeEntry(backupManga(manga, flags, batchData))
                        }
                        writer.writeMetadata(
                            metadataPreview.copy(
                                backupSources = backupExtensionInfo(sourceIds),
                            ),
                        )
                    }
                    if (writer.isEmpty) {
                        throw IllegalStateException(context.getString(R.string.empty_backup_error))
                    }
                }
            val fileUri = file.uri

            // Make sure it's a valid backup file
            BackupFileValidator().validate(context, fileUri)

            if (isAutoBackup) {
                preferences.lastAutoBackupTimestamp().set(System.currentTimeMillis())
            }

            return fileUri.toString()
        } catch (e: Exception) {
            Timber.e(e)
            file?.delete()
            throw e
        }
    }

    private fun backupExtensionInfo(sourceIds: Collection<Long>): List<BackupSource> =
        sourceIds
            .map { sourceManager.getOrStub(it) }
            .map { BackupSource.copyFrom(it) }

    private fun loadBackupBatchData(
        databaseManga: List<Manga>,
        categories: List<Category>,
        flags: Int,
    ): BackupBatchData {
        if (databaseManga.isEmpty()) return BackupBatchData()
        val mangaIds = databaseManga.mapNotNull { it.id }.distinct()
        val includeChapters = flags and BACKUP_CHAPTER_MASK == BACKUP_CHAPTER
        val includeHistory = flags and BACKUP_HISTORY_MASK == BACKUP_HISTORY
        val includeCategories = flags and BACKUP_CATEGORY_MASK == BACKUP_CATEGORY
        val includeTracks = flags and BACKUP_TRACK_MASK == BACKUP_TRACK

        val chaptersByMangaId =
            if (includeChapters || includeHistory) {
                loadChaptersByMangaId(mangaIds)
            } else {
                emptyMap()
            }
        val categoryOrdersByMangaId =
            if (includeCategories && categories.isNotEmpty()) {
                indexBackupCategoryOrdersByMangaId(categories, loadAllMangaCategories())
            } else {
                emptyMap()
            }
        val tracksByMangaId =
            if (includeTracks) {
                db.getTracks().executeAsBlocking().groupBy { it.manga_id }
            } else {
                emptyMap()
            }
        val historyByMangaId =
            if (includeHistory && chaptersByMangaId.isNotEmpty()) {
                indexBackupHistoryByMangaId(chaptersByMangaId, loadAllHistory())
            } else {
                emptyMap()
            }

        return BackupBatchData(
            chaptersByMangaId = chaptersByMangaId,
            categoryOrdersByMangaId = categoryOrdersByMangaId,
            tracksByMangaId = tracksByMangaId,
            historyByMangaId = historyByMangaId,
        )
    }

    private fun loadChaptersByMangaId(mangaIds: List<Long>): Map<Long, List<Chapter>> {
        if (mangaIds.isEmpty()) return emptyMap()
        val result = HashMap<Long, MutableList<Chapter>>()
        // SQLite limits bound parameters to 999 prior to 3.32 (API 30).
        mangaIds.chunked(SQLITE_MAX_BIND_CHUNK).forEach { chunk ->
            db.getChapters(chunk).executeAsBlocking().forEach { chapter ->
                val mangaId = chapter.manga_id ?: return@forEach
                result.getOrPut(mangaId) { mutableListOf() }.add(chapter)
            }
        }
        return result
    }

    private fun loadAllMangaCategories(): List<MangaCategory> =
        db.db
            .get()
            .listOfObjects(MangaCategory::class.java)
            .withQuery(Query.builder().table(MangaCategoryTable.TABLE).build())
            .prepare()
            .executeAsBlocking()

    private fun loadAllHistory(): List<History> =
        db.db
            .get()
            .listOfObjects(History::class.java)
            .withQuery(Query.builder().table(HistoryTable.TABLE).build())
            .prepare()
            .executeAsBlocking()

    private fun backupManga(
        manga: Manga,
        options: Int,
        batchData: BackupBatchData,
    ): BackupManga {
        val mangaObject =
            BackupManga.copyFrom(
                manga,
                if (options and BACKUP_CUSTOM_INFO_MASK == BACKUP_CUSTOM_INFO) {
                    customMangaManager
                } else {
                    null
                },
            )
        val mangaId = manga.id ?: return mangaObject

        if (options and BACKUP_CHAPTER_MASK == BACKUP_CHAPTER) {
            val chapters = batchData.chaptersByMangaId[mangaId].orEmpty()
            if (chapters.isNotEmpty()) {
                mangaObject.chapters = chapters.map { BackupChapter.copyFrom(it) }
            }
        }

        if (options and BACKUP_CATEGORY_MASK == BACKUP_CATEGORY) {
            val categoriesForManga = batchData.categoryOrdersByMangaId[mangaId].orEmpty()
            if (categoriesForManga.isNotEmpty()) {
                mangaObject.categories = categoriesForManga
            }
        }

        if (options and BACKUP_TRACK_MASK == BACKUP_TRACK) {
            val tracks = batchData.tracksByMangaId[mangaId].orEmpty()
            if (tracks.isNotEmpty()) {
                mangaObject.tracking = tracks.map { BackupTracking.copyFrom(it) }
            }
        }

        if (options and BACKUP_HISTORY_MASK == BACKUP_HISTORY) {
            val history = batchData.historyByMangaId[mangaId].orEmpty()
            if (history.isNotEmpty()) {
                mangaObject.history = history
            }
        }

        return mangaObject
    }

    private fun backupAppPreferences(flags: Int): List<BackupPreference> {
        if (flags and BACKUP_APP_PREFS_MASK != BACKUP_APP_PREFS) return emptyList()
        val includePrivate = flags and BACKUP_PRIVATE_PREFS_MASK == BACKUP_PRIVATE_PREFS
        return preferenceStore
            .getAll()
            .filterKeys(BackupConst::isAppPreference)
            .toBackupPreferences(includePrivate)
    }

    private fun backupExtensionRepoPreferences(flags: Int): List<BackupPreference> {
        if (flags and BACKUP_EXTENSION_REPOS_MASK != BACKUP_EXTENSION_REPOS) return emptyList()
        return preferenceStore
            .getAll()
            .filterKeys { it in BackupConst.EXTENSION_REPO_PREFERENCE_KEYS }
            .toBackupPreferences(includePrivate = true)
    }

    private fun backupExtensionStores(flags: Int): List<BackupExtensionStore> {
        if (flags and BACKUP_EXTENSION_REPOS_MASK != BACKUP_EXTENSION_REPOS) return emptyList()
        val metadataByUrl = preferences.extensionRepoMetadata().get()
        return preferences.extensionRepos().get().map { indexUrl ->
            BackupExtensionStore.fromRepo(indexUrl, metadataByUrl[indexUrl])
        }
    }

    private fun backupSourcePreferences(flags: Int): List<BackupSourcePreferences> {
        if (flags and BACKUP_SOURCE_PREFS_MASK != BACKUP_SOURCE_PREFS) return emptyList()
        val includePrivate = flags and BACKUP_PRIVATE_PREFS_MASK == BACKUP_PRIVATE_PREFS
        return sourceManager
            .getOnlineSources()
            .filterIsInstance<ConfigurableSource>()
            .map {
                BackupSourcePreferences(
                    it.preferenceKey(),
                    it.sourcePreferences().all.toBackupPreferences(includePrivate),
                )
            }.filter { it.prefs.isNotEmpty() }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, *>.toBackupPreferences(includePrivate: Boolean): List<BackupPreference> {
        return this
            .filterKeys { (includePrivate || !Preference.isPrivate(it)) && !BackupConst.isAppState(it) }
            .mapNotNull { (key, value) ->
                // j2k fork differences
                if (key == "library_sorting_mode" && value is Int) {
                    val stringValue = (LibrarySort.valueOf(value) ?: LibrarySort.Title).serialize()
                    return@mapNotNull BackupPreference(key, StringPreferenceValue(stringValue))
                }
                // end j2k fork differences
                when (value) {
                    is Int -> BackupPreference(key, IntPreferenceValue(value))
                    is Long -> BackupPreference(key, LongPreferenceValue(value))
                    is Float -> BackupPreference(key, FloatPreferenceValue(value))
                    is String -> BackupPreference(key, StringPreferenceValue(value))
                    is Boolean -> BackupPreference(key, BooleanPreferenceValue(value))
                    is Set<*> ->
                        (value as? Set<String>)?.let {
                            BackupPreference(key, StringSetPreferenceValue(it))
                        }
                    else -> null
                }
            }
    }

    private companion object {
        const val SQLITE_MAX_BIND_CHUNK = 500
    }
}

private data class BackupBatchData(
    val chaptersByMangaId: Map<Long, List<Chapter>> = emptyMap(),
    val categoryOrdersByMangaId: Map<Long, List<Int>> = emptyMap(),
    val tracksByMangaId: Map<Long, List<Track>> = emptyMap(),
    val historyByMangaId: Map<Long, List<BackupHistory>> = emptyMap(),
)

internal fun indexBackupCategoryOrdersByMangaId(
    categories: List<Category>,
    mangaCategories: List<MangaCategory>,
): Map<Long, List<Int>> {
    if (categories.isEmpty() || mangaCategories.isEmpty()) return emptyMap()
    val orderByCategoryId =
        categories
            .mapNotNull { category ->
                val id = category.id ?: return@mapNotNull null
                id to category.order
            }.toMap()
    if (orderByCategoryId.isEmpty()) return emptyMap()
    val result = HashMap<Long, MutableList<Int>>()
    mangaCategories.forEach { mangaCategory ->
        val order = orderByCategoryId[mangaCategory.category_id] ?: return@forEach
        result.getOrPut(mangaCategory.manga_id) { mutableListOf() }.add(order)
    }
    return result
}

internal fun indexBackupHistoryByMangaId(
    chaptersByMangaId: Map<Long, List<Chapter>>,
    histories: List<History>,
): Map<Long, List<BackupHistory>> {
    if (chaptersByMangaId.isEmpty() || histories.isEmpty()) return emptyMap()
    val chaptersById = HashMap<Long, Chapter>()
    chaptersByMangaId.values.forEach { chapters ->
        chapters.forEach { chapter ->
            val chapterId = chapter.id ?: return@forEach
            chaptersById[chapterId] = chapter
        }
    }
    if (chaptersById.isEmpty()) return emptyMap()
    val result = HashMap<Long, MutableList<BackupHistory>>()
    histories.forEach { history ->
        val chapter = chaptersById[history.chapter_id] ?: return@forEach
        val mangaId = chapter.manga_id ?: return@forEach
        result
            .getOrPut(mangaId) { mutableListOf() }
            .add(BackupHistory(chapter.url, history.last_read, history.time_read))
    }
    return result
}
