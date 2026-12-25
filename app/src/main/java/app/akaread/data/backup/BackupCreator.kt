package app.akaread.data.backup

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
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
import app.akaread.data.backup.models.BackupProtoBuf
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
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.sync.SyncDeviceSkipList
import eu.kanade.tachiyomi.source.ConfigurableSource
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.preferenceKey
import eu.kanade.tachiyomi.source.sourcePreferences
import app.akaread.ui.library.LibrarySort
import app.akaread.di.AppGraph
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSink
import okio.Sink
import okio.buffer
import okio.sink
import okio.source
import timber.log.Timber
import java.io.FileOutputStream

class BackupCreator(
    val context: Context,
) {
    private val preferenceStore: PreferenceStore = AppGraph.get().preferenceStore
    val parser = BackupProtoBuf
    private val db: DatabaseHelper = AppGraph.get().databaseHelper
    private val sourceManager: SourceManager = AppGraph.get().sourceManager
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper
    private val customMangaManager: CustomMangaManager = AppGraph.get().customMangaManager
    private val mergedSeriesManager: MergedSeriesManager = AppGraph.get().mergedSeriesManager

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
        passphrase: CharArray? = null,
        excludeDeviceSpecificPrefs: Boolean = false,
        extraSkipKeys: Set<String> = emptySet(),
    ): String {
        var file: UniFile? = null
        var autoBackupDir: UniFile? = null
        try {
            file = (
                if (isAutoBackup) {
                    var dir = UniFile.fromUri(context, uri)
                    if (createAutomaticSubdir) {
                        dir = dir?.createDirectory("automatic")
                    }
                    autoBackupDir = dir
                    dir?.createFile(Backup.getBackupFilename())
                } else {
                    UniFile.fromUri(context, uri)
                }
            )
                ?: throw Exception("Couldn't create backup file")

            if (!file.isFile) {
                throw IllegalStateException("Failed to get handle on file")
            }

            val countingSink =
                CountingSink(
                    file
                        .openOutputStream()
                        .also {
                            (it as? FileOutputStream)?.channel?.truncate(0)
                        }.sink(),
                )
            val rawSink = countingSink.buffer()
            openBackupWriteSink(rawSink, passphrase)
                .use { sink ->
                    val writer = BackupWriter(sink, parser)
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
                            backupPreferences =
                                backupAppPreferences(flags, excludeDeviceSpecificPrefs, extraSkipKeys) +
                                    backupExtensionRepoPreferences(flags),
                            backupSourcePreferences = backupSourcePreferences(flags),
                            backupExtensionStores = backupExtensionStores(flags),
                            backupMergedSeries =
                                if (flags and BACKUP_LIBRARY_MASK == BACKUP_LIBRARY) {
                                    mergedSeriesManager.exportBackupEntries()
                                } else {
                                    emptyList()
                                },
                        )
                    if (!BackupFileValidator.hasRestorableContent(metadataPreview, databaseManga.isNotEmpty())) {
                        throw IllegalStateException(context.getString(R.string.empty_backup_error))
                    }

                    val includeChapters = flags and BACKUP_CHAPTER_MASK == BACKUP_CHAPTER
                    val includeHistory = flags and BACKUP_HISTORY_MASK == BACKUP_HISTORY
                    val includeCategories = flags and BACKUP_CATEGORY_MASK == BACKUP_CATEGORY
                    val includeTracks = flags and BACKUP_TRACK_MASK == BACKUP_TRACK

                    val categoryOrdersByMangaId =
                        if (databaseManga.isNotEmpty() && includeCategories && categories.isNotEmpty()) {
                            indexBackupCategoryOrdersByMangaId(categories, loadAllMangaCategories())
                        } else {
                            emptyMap()
                        }
                    val tracksByMangaId =
                        if (databaseManga.isNotEmpty() && includeTracks) {
                            db.getTracks().executeAsBlocking().groupBy { it.manga_id }
                        } else {
                            emptyMap()
                        }
                    val historyByChapterId =
                        if (databaseManga.isNotEmpty() && includeHistory) {
                            loadAllHistory().associateBy { it.chapter_id }
                        } else {
                            emptyMap()
                        }

                    val sourceIds = linkedSetOf<Long>()
                    databaseManga.chunked(MANGA_CHUNK_SIZE).forEach { chunk ->
                        val chunkMangaIds = chunk.mapNotNull { it.id }.distinct()
                        val chaptersByMangaId =
                            if (includeChapters || includeHistory) {
                                loadChaptersByMangaId(chunkMangaIds)
                            } else {
                                emptyMap()
                            }
                        val historyByMangaId =
                            if (includeHistory && chaptersByMangaId.isNotEmpty() && historyByChapterId.isNotEmpty()) {
                                buildChunkHistoryByMangaId(chaptersByMangaId, historyByChapterId)
                            } else {
                                emptyMap()
                            }
                        val chunkData =
                            BackupBatchData(
                                chaptersByMangaId = chaptersByMangaId,
                                categoryOrdersByMangaId = categoryOrdersByMangaId,
                                tracksByMangaId = tracksByMangaId,
                                historyByMangaId = historyByMangaId,
                            )
                        chunk.forEach { manga ->
                            sourceIds.add(manga.source)
                            writer.writeEntry(backupManga(manga, flags, chunkData))
                        }
                    }
                    writer.writeMetadata(
                        metadataPreview.copy(
                            backupSources = backupExtensionInfo(sourceIds),
                        ),
                    )
                    if (writer.isEmpty) {
                        throw IllegalStateException(context.getString(R.string.empty_backup_error))
                    }
                }
            val fileUri = file.uri

            val isEncrypted = passphrase != null && passphrase.isNotEmpty()
            val verifyStream =
                context.contentResolver.openInputStream(fileUri)
                    ?: throw IllegalStateException("Unable to open written backup file")
            verifyStream.source().buffer().use { source ->
                verifyWrittenBackup(
                    source = source,
                    encrypted = isEncrypted,
                    expectedBytes = countingSink.bytesWritten,
                )
            }

            if (isAutoBackup) {
                val numberOfBackups = preferences.numberOfBackups().get()
                val existingBackups =
                    autoBackupDir
                        ?.listFiles { _, filename -> Backup.filenameRegex.matches(filename) }
                        .orEmpty()
                val namesToDelete =
                    selectBackupsToPrune(
                        existingNames = existingBackups.mapNotNull { it.name },
                        newBackupName = file.name,
                        numberOfBackups = numberOfBackups,
                    ).toSet()
                existingBackups
                    .filter { it.uri != fileUri && it.name in namesToDelete }
                    .forEach { it.delete() }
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

    private fun buildChunkHistoryByMangaId(
        chaptersByMangaId: Map<Long, List<Chapter>>,
        historyByChapterId: Map<Long, History>,
    ): Map<Long, List<BackupHistory>> {
        val result = HashMap<Long, List<BackupHistory>>()
        chaptersByMangaId.forEach { (mangaId, chapters) ->
            val entries =
                chapters.mapNotNull { chapter ->
                    val chapterId = chapter.id ?: return@mapNotNull null
                    val entry = historyByChapterId[chapterId] ?: return@mapNotNull null
                    BackupHistory(chapter.url, entry.last_read, entry.time_read)
                }
            if (entries.isNotEmpty()) {
                result[mangaId] = entries
            }
        }
        return result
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

    private fun loadAllMangaCategories(): List<MangaCategory> = db.getAllMangaCategories().executeAsBlocking()

    private fun loadAllHistory(): List<History> = db.getAllHistory().executeAsBlocking()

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

    private fun backupAppPreferences(
        flags: Int,
        excludeDeviceSpecificPrefs: Boolean = false,
        extraSkipKeys: Set<String> = emptySet(),
    ): List<BackupPreference> {
        if (flags and BACKUP_APP_PREFS_MASK != BACKUP_APP_PREFS) return emptyList()
        val includePrivate = flags and BACKUP_PRIVATE_PREFS_MASK == BACKUP_PRIVATE_PREFS
        val exported =
            preferenceStore
                .getAll()
                .filterKeys(BackupConst::isAppPreference)
                .toBackupPreferences(includePrivate)
        return if (excludeDeviceSpecificPrefs) {
            SyncDeviceSkipList.filterForSyncExport(exported, includePrivate, extraSkipKeys)
        } else {
            exported
        }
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
            .filterKeys { (includePrivate || !BackupConst.isPrivatePreference(it)) && !BackupConst.isAppState(it) }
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
        const val MANGA_CHUNK_SIZE = 100
    }
}

private const val VERIFY_BUFFER_BYTES = 8 * 1024
private const val GZIP_MAGIC_0: Byte = 0x1f
private const val GZIP_MAGIC_1: Byte = 0x8b.toByte()
private const val GZIP_MIN_BYTES = 18L

private class CountingSink(
    delegate: Sink,
) : ForwardingSink(delegate) {
    var bytesWritten: Long = 0L
        private set

    override fun write(
        source: Buffer,
        byteCount: Long,
    ) {
        super.write(source, byteCount)
        bytesWritten += byteCount
    }
}

internal fun verifyWrittenBackup(
    source: BufferedSource,
    encrypted: Boolean,
    expectedBytes: Long? = null,
) {
    if (expectedBytes != null && expectedBytes <= 0L) {
        throw IllegalStateException("Backup file is empty")
    }
    val scratch = ByteArray(VERIFY_BUFFER_BYTES)
    val header = ByteArray(BackupCrypto.MAGIC_HEADER.size)
    var headerLen = 0
    var totalBytes = 0L
    val tail = ByteArray(4)

    while (true) {
        val read = source.read(scratch, 0, scratch.size)
        if (read <= 0) break
        if (headerLen < header.size) {
            val copyLen = minOf(read, header.size - headerLen)
            scratch.copyInto(header, destinationOffset = headerLen, startIndex = 0, endIndex = copyLen)
            headerLen += copyLen
        }
        if (read >= 4) {
            scratch.copyInto(tail, destinationOffset = 0, startIndex = read - 4, endIndex = read)
        } else {
            tail.copyInto(tail, destinationOffset = 0, startIndex = read, endIndex = 4)
            scratch.copyInto(tail, destinationOffset = 4 - read, startIndex = 0, endIndex = read)
        }
        totalBytes += read
    }

    if (totalBytes == 0L) {
        throw IllegalStateException("Backup file is empty")
    }
    if (expectedBytes != null && totalBytes != expectedBytes) {
        throw IllegalStateException("Backup file truncated: expected $expectedBytes bytes, read $totalBytes bytes")
    }

    if (encrypted) {
        if (headerLen < BackupCrypto.MAGIC_HEADER.size || !BackupCrypto.isEncrypted(header)) {
            throw IllegalStateException("Encrypted backup file has invalid header")
        }
        val minEncryptedBytes =
            BackupCrypto.MAGIC_HEADER.size +
                BackupCrypto.SALT_BYTES +
                BackupCrypto.IV_BYTES +
                (BackupCrypto.GCM_TAG_BITS / 8)
        if (totalBytes <= minEncryptedBytes) {
            throw IllegalStateException("Encrypted backup file is truncated")
        }
    } else {
        if (headerLen < 2 || header[0] != GZIP_MAGIC_0 || header[1] != GZIP_MAGIC_1) {
            throw IllegalStateException("Backup file has invalid gzip header")
        }
        if (totalBytes < GZIP_MIN_BYTES) {
            throw IllegalStateException("Backup file is truncated")
        }
        val isize =
            (tail[0].toInt() and 0xFF) or
                ((tail[1].toInt() and 0xFF) shl 8) or
                ((tail[2].toInt() and 0xFF) shl 16) or
                ((tail[3].toInt() and 0xFF) shl 24)
        if (totalBytes < 1024L && isize == 0) {
            throw IllegalStateException("Backup file has empty gzip payload")
        }
    }
}

internal fun selectBackupsToPrune(
    existingNames: List<String>,
    newBackupName: String?,
    numberOfBackups: Int,
): List<String> =
    existingNames
        .filterNot { it == newBackupName }
        .sortedDescending()
        .drop((numberOfBackups - 1).coerceAtLeast(0))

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
