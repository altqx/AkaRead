package app.akaread.data.download

import android.content.Context
import android.util.AtomicFile
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import app.akaread.core.database.entity.DownloadIndexEntity
import app.akaread.core.database.repository.DownloadIndexRepository
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.storage.StorageManager
import app.akaread.source.SourceManager
import app.akaread.util.storage.DiskUtil
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import timber.log.Timber
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32

/**
 * Cache where we dump the downloads directory from the filesystem. This class is needed because
 * directory checking is expensive and it slowdowns the app. The cache is invalidated by the time
 * defined in [renewInterval] as we don't have any control over the filesystem and the user can
 * delete the folders at any time without the app noticing.
 *
 * @param context the application context.
 * @param provider the downloads directories provider.
 * @param sourceManager the source manager.
 * @param preferences the preferences of the app.
 */
class DownloadCache(
    private val context: Context,
    private val provider: DownloadProvider,
    private val sourceManager: SourceManager,
    private val preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
    private val protoBuf: ProtoBuf = AppGraph.get().protoBuf,
    private val storageManager: StorageManager = AppGraph.get().storageManager,
    private val downloadIndexRepository: DownloadIndexRepository = AppGraph.get().downloadIndexRepository,
) {
    /**
     * The interval after which this cache should be invalidated. 1 hour shouldn't cause major
     * issues, as the cache is only used for UI feedback.
     */
    private val renewInterval = TimeUnit.HOURS.toMillis(1)

    /**
     * The last time the cache was refreshed.
     */
    @Volatile
    private var lastRenew = 0L

    /**
     * The in-flight renewal job, if any. Guards against overlapping tree walks when
     * [checkRenew] and [forceRenewCache] are triggered close together from different threads.
     */
    @Volatile
    private var renewJob: Job? = null

    /**
     * Serialises [renew] against the incremental mutators. [renew] replaces whole per-manga sets
     * from a directory listing, so an [addChapter] landing mid-scan would be dropped by a listing
     * that predates the file - which is why [checkRenew] and the mutators shared a monitor before
     * renewal moved off the caller's thread. Reads are deliberately left unguarded; they only
     * touch [ConcurrentHashMap] and must never block the thread binding the UI.
     */
    private val renewLock = Any()

    private var cacheEpoch = 0L

    private var activeScanMutations: MutableList<CacheMutation>? = null

    /**
     * File names are stored lowercased so lookups can use direct hash membership instead of
     * case-insensitive linear scans. Both the outer map and the per-manga sets are backed by
     * [ConcurrentHashMap] since reads happen on whichever thread is binding UI while writes
     * happen from the downloader and the renewal job.
     */
    private val mangaFiles = ConcurrentHashMap<Long, MutableSet<String>>()

    private val mangaDownloadCounts = ConcurrentHashMap<Long, Int>()

    private fun countDownloadedFiles(files: Set<String>): Int = files.count { !it.endsWith(Downloader.TMP_DIR_SUFFIX) }

    private fun updateDownloadCount(mangaId: Long) {
        val files = mangaFiles[mangaId]
        val count = if (files.isNullOrEmpty()) 0 else countDownloadedFiles(files)
        if (count > 0) {
            mangaDownloadCounts[mangaId] = count
        } else {
            mangaDownloadCounts.remove(mangaId)
        }
    }

    private fun newFileSet(): MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _isInitialized = MutableStateFlow(false)

    /**
     * True once the first scan of the downloads directory has completed. Reads made before this
     * flips true (e.g. right after a cold app start) reflect an empty cache, not "nothing is
     * downloaded" - callers that need to distinguish those two cases should check this first.
     */
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _isInitializing = MutableStateFlow(false)

    /**
     * True while a downloads directory scan is actively running.
     */
    val isInitializing: StateFlow<Boolean> = _isInitializing.asStateFlow()

    // SupervisorJob so a failure in one child (a renewal that hits a revoked SAF grant, a
    // missing directory, a DB error) doesn't cancel this scope and silently kill every future
    // renewal, disk write and preference collector for the rest of the process' life.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val diskCacheFile: AtomicFile by lazy {
        AtomicFile(File(context.cacheDir, DownloadCacheSnapshot.CACHE_FILE_NAME))
    }

    init {
        scope.launch {
            val loadedFromDb = loadDatabaseIndex()
            if (!loadedFromDb && !preferences.downloadIndexMigrated().get()) {
                launchRenewIfNeeded(force = true)
            }
        }
        merge(
            storageManager.changes,
            preferences
                .downloadsDirectory()
                .asFlow()
                .drop(1)
                .map { },
        ).onEach {
            val jobToCancel =
                synchronized(this@DownloadCache) {
                    renewJob.also { renewJob = null }
                }
            synchronized(renewLock) {
                cacheEpoch++
                activeScanMutations = null
                lastRenew = 0L
                mangaFiles.clear()
                mangaDownloadCounts.clear()
                _isInitialized.value = false
                diskCacheFile.delete()
            }
            runCatching { downloadIndexRepository.deleteAll() }
            jobToCancel?.cancel()
            forceRenewCache()
        }.launchIn(scope)
    }

    private suspend fun loadDatabaseIndex(): Boolean =
        try {
            val entries = downloadIndexRepository.getAll()
            val migrated = preferences.downloadIndexMigrated().get()
            if (entries.isEmpty() && !migrated) {
                false
            } else {
                synchronized(renewLock) {
                    mangaFiles.clear()
                    mangaDownloadCounts.clear()
                    entries.forEach { entry ->
                        val mangaId = entry.mangaId ?: return@forEach
                        val fileSet = mangaFiles.getOrPut(mangaId) { newFileSet() }
                        fileSet.add(entry.chapterDir)
                    }
                    mangaFiles.keys.forEach(::updateDownloadCount)
                    lastRenew = System.currentTimeMillis()
                    _isInitialized.value = true
                }
                diskCacheFile.delete()
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to hydrate download index from database")
            false
        }

    private fun currentDownloadsDirectoryKey(): String =
        storageManager.getDownloadsDirectory()?.uri?.toString()
            ?: preferences.downloadsDirectory().get()

    private fun loadDiskCache() {
        try {
            val bytes = diskCacheFile.openRead().use { it.readBytes() }
            val snapshot = DownloadCacheSnapshot.decodeOrNull(bytes, protoBuf)
            if (snapshot == null) {
                diskCacheFile.delete()
                return
            }
            if (!snapshot.isFreshFor(currentDownloadsDirectoryKey(), System.currentTimeMillis(), renewInterval)) {
                return
            }
            snapshot.mangaFiles.forEach { (id, files) ->
                val fileSet = files.toCollection(newFileSet())
                mangaFiles[id] = fileSet
                val count = countDownloadedFiles(fileSet)
                if (count > 0) mangaDownloadCounts[id] = count
            }
            lastRenew = snapshot.scannedAt
            _isInitialized.value = true
        } catch (_: FileNotFoundException) {
            return
        } catch (_: Exception) {
            diskCacheFile.delete()
        }
    }

    private var persistJob: Job? = null

    @Synchronized
    private fun persistToDiskDebounced() {
        persistJob?.cancel()
        persistJob =
            scope.launch {
                delay(1000)
                ensureActive()
                try {
                    val snapshot =
                        synchronized(renewLock) {
                            if (lastRenew == 0L) return@launch
                            DownloadCacheSnapshot(
                                directory = currentDownloadsDirectoryKey(),
                                scannedAt = lastRenew,
                                mangaFiles = mangaFiles.mapValues { it.value.toList() },
                            )
                        }
                    val bytes = snapshot.encode(protoBuf)
                    ensureActive()
                    val outputStream = diskCacheFile.startWrite()
                    try {
                        outputStream.write(bytes)
                        diskCacheFile.finishWrite(outputStream)
                    } catch (e: Throwable) {
                        diskCacheFile.failWrite(outputStream)
                        throw e
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
    }

    /**
     * Returns the downloads directory from the user's preferences.
     */
    private fun getDirectoryFromPreference(): UniFile? =
        storageManager.getDownloadsDirectory()
            ?: preferences
                .downloadsDirectory()
                .get()
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { UniFile.fromUri(context, it.toUri()) }.getOrNull() }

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
        skipCache: Boolean,
    ): Boolean {
        if (skipCache) {
            val source = sourceManager.get(manga.source) ?: return false
            return provider.findChapterDir(chapter, manga, source) != null
        }

        checkRenew()

        val files = mangaFiles[manga.id ?: return false] ?: return false
        return provider.getValidChapterDirNames(chapter).any { chapName ->
            val lowerName = chapName.lowercase()
            files.contains(lowerName) || files.contains("$lowerName.cbz")
        }
    }

    /**
     * Returns the amount of downloaded chapters for a manga.
     *
     * @param manga the manga to check.
     */
    fun getDownloadCount(
        manga: Manga,
        forceCheckFolder: Boolean = false,
    ): Int {
        checkRenew()

        if (forceCheckFolder) {
            val source = sourceManager.get(manga.source) ?: return 0
            val mangaDir = provider.findMangaDir(manga, source)

            if (mangaDir != null) {
                val listFiles =
                    mangaDir.listFiles { _, filename ->
                        !filename.endsWith(Downloader.TMP_DIR_SUFFIX, ignoreCase = true) &&
                            !filename.equals(DiskUtil.NOMEDIA_FILE, ignoreCase = true)
                    }
                if (!listFiles.isNullOrEmpty()) {
                    return listFiles.size
                }
            }
            return 0
        } else {
            val mangaId = manga.id ?: return 0
            return mangaDownloadCounts[mangaId] ?: 0
        }
    }

    private fun checkRenew() {
        if (!_isInitialized.value && renewJob?.isActive != true) {
            launchRenewIfNeeded(force = false)
        }
    }

    fun forceRenewCache() = launchRenewIfNeeded(force = true)

    suspend fun awaitInitialScan() {
        if (!_isInitialized.value) {
            val loaded = loadDatabaseIndex()
            if (!loaded) {
                launchRenewIfNeeded(force = true)
            }
        }
        isInitialized.first { it }
    }

    private fun launchRenewIfNeeded(force: Boolean) {
        if (renewJob?.isActive == true) return
        if (!force && _isInitialized.value) return
        synchronized(this) {
            if (renewJob?.isActive == true) return
            if (!force && _isInitialized.value) return
            _isInitializing.value = true
            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        renew()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        synchronized(renewLock) {
                            lastRenew = 0L
                        }
                        Timber.e(e, "Failed to renew the download cache")
                    } finally {
                        synchronized(this@DownloadCache) {
                            if (renewJob === coroutineContext[Job]) {
                                _isInitializing.value = false
                                _isInitialized.value = true
                                renewJob = null
                            }
                        }
                    }
                }
            renewJob = job
            job.start()
        }
    }

    private suspend fun renew(): Boolean {
        sourceManager.awaitLoaded()
        val mutations = ArrayList<CacheMutation>()
        val epoch =
            synchronized(renewLock) {
                activeScanMutations = mutations
                cacheEpoch
            }
        try {
            val downloadsDir = getDirectoryFromPreference() ?: return false
            val disallowNonAscii = preferences.disallowNonAsciiFilenames().get()
            val onlineSources = sourceManager.getOnlineSources()
            val sourceIdByDirName = HashMap<String, Long>(onlineSources.size * 2)
            onlineSources.forEach { source ->
                provider.getValidSourceDirNames(source, disallowNonAscii).forEach { dirName ->
                    sourceIdByDirName.putIfAbsent(dirName.lowercase(), source.id)
                }
            }

            val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
            val knownMangaBySource =
                db
                    .getMangas()
                    .executeAsBlocking()
                    .groupBy { it.source }
                    .mapValues { (_, mangas) ->
                        mangas.mapNotNull { manga ->
                            val id = manga.id ?: return@mapNotNull null
                            Triple(id, manga.favorite, provider.getValidMangaDirNames(manga, disallowNonAscii).toSet())
                        }
                    }

            val dbEntries =
                scanDownloadIndexEntries(
                    downloadsDir = downloadsDir,
                    sourceIdByDirName = sourceIdByDirName,
                    knownMangaBySource = knownMangaBySource,
                    nowMs = System.currentTimeMillis(),
                )

            val scannedByMangaId = LinkedHashMap<Long, MutableSet<String>>()
            dbEntries.forEach { entry ->
                val mangaId = entry.mangaId ?: return@forEach
                scannedByMangaId.getOrPut(mangaId) { LinkedHashSet() }.add(entry.chapterDir)
            }

            val mergedDbEntries: List<DownloadIndexEntity>
            synchronized(renewLock) {
                if (activeScanMutations !== mutations || epoch != cacheEpoch) {
                    return false
                }
                val scannedIds = scannedByMangaId.keys
                mangaFiles.keys.retainAll(scannedIds)
                mangaDownloadCounts.keys.retainAll(scannedIds)
                scannedByMangaId.forEach { (id, files) ->
                    val fileSet = files.toCollection(newFileSet())
                    mangaFiles[id] = fileSet
                    val count = countDownloadedFiles(fileSet)
                    if (count > 0) {
                        mangaDownloadCounts[id] = count
                    } else {
                        mangaDownloadCounts.remove(id)
                    }
                }
                val entriesByKey =
                    LinkedHashMap<Triple<Long, String, String>, DownloadIndexEntity>(dbEntries.size + mutations.size)
                dbEntries.forEach { entry ->
                    entriesByKey[Triple(entry.sourceId, entry.mangaDir, entry.chapterDir)] = entry
                }
                mutations.forEach { mutation ->
                    when (mutation) {
                        is CacheMutation.AddChapter -> {
                            mangaFiles.getOrPut(mutation.mangaId) { newFileSet() }.add(mutation.name)
                            updateDownloadCount(mutation.mangaId)
                            val entry = mutation.entity
                            entriesByKey[Triple(entry.sourceId, entry.mangaDir, entry.chapterDir)] = entry
                        }
                        is CacheMutation.RemoveNames -> {
                            mangaFiles[mutation.mangaId]?.removeAll(mutation.names)
                            updateDownloadCount(mutation.mangaId)
                            val normalizedRemoved = mutation.names.map(::normalizeChapterCacheKey).toSet()
                            entriesByKey.entries.removeAll { (_, e) ->
                                e.mangaId == mutation.mangaId && e.chapterDir in normalizedRemoved
                            }
                        }
                        is CacheMutation.RemoveManga -> {
                            mangaFiles.remove(mutation.mangaId)
                            mangaDownloadCounts.remove(mutation.mangaId)
                            entriesByKey.entries.removeAll { (_, e) -> e.mangaId == mutation.mangaId }
                        }
                        is CacheMutation.RemoveBySourceAndDir -> {
                            mutation.mangaId?.let { id ->
                                mangaFiles.remove(id)
                                mangaDownloadCounts.remove(id)
                            }
                            entriesByKey.entries.removeAll { (_, e) ->
                                e.sourceId == mutation.sourceId && e.mangaDir == mutation.mangaDir
                            }
                        }
                        is CacheMutation.RenameMangaDir -> {
                            val toUpdate =
                                entriesByKey.values.filter {
                                    it.sourceId == mutation.sourceId && it.mangaDir == mutation.oldMangaDir
                                }
                            toUpdate.forEach { old ->
                                entriesByKey.remove(Triple(old.sourceId, old.mangaDir, old.chapterDir))
                                val updated = old.copy(mangaDir = mutation.newMangaDir)
                                entriesByKey[Triple(updated.sourceId, updated.mangaDir, updated.chapterDir)] = updated
                            }
                        }
                    }
                }
                mergedDbEntries = entriesByKey.values.toList()
                lastRenew = System.currentTimeMillis()
                activeScanMutations = null
            }
            downloadIndexRepository.replaceAll(mergedDbEntries)
            preferences.downloadIndexMigrated().set(true)
            diskCacheFile.delete()
            return true
        } finally {
            synchronized(renewLock) {
                if (activeScanMutations === mutations) {
                    activeScanMutations = null
                }
            }
        }
    }

    fun addChapter(
        chapterDirName: String,
        manga: Manga,
        isCbz: Boolean = chapterDirName.endsWith(".cbz", ignoreCase = true),
        sizeBytes: Long = 0L,
        pageCount: Int = 0,
    ) {
        val id = manga.id ?: return
        val lowerName = normalizeChapterCacheKey(chapterDirName)
        val source = sourceManager.get(manga.source)
        val sourceDir = source?.let { provider.getSourceDirName(it) } ?: manga.source.toString()
        val mangaDir = provider.getMangaDirName(manga)
        val entry =
            DownloadIndexEntity(
                sourceId = manga.source,
                mangaId = id,
                sourceDir = sourceDir,
                mangaDir = mangaDir,
                chapterDir = lowerName,
                isCbz = isCbz,
                sizeBytes = sizeBytes.coerceAtLeast(0L),
                pageCount = pageCount.coerceAtLeast(0),
                updatedAt = System.currentTimeMillis(),
            )
        synchronized(renewLock) {
            mangaFiles
                .getOrPut(id) { newFileSet() }
                .add(lowerName)
            updateDownloadCount(id)
            activeScanMutations?.add(CacheMutation.AddChapter(id, lowerName, entry))
        }
        scope.launch {
            runCatching { downloadIndexRepository.upsert(entry) }
                .onFailure { Timber.e(it, "Failed to upsert download index entry") }
        }
    }

    fun removeChapters(
        chapters: List<Chapter>,
        manga: Manga,
    ) {
        val id = manga.id ?: return
        val lowerNames =
            chapters
                .flatMap { provider.getValidChapterDirNames(it) }
                .flatMap {
                    val normalized = normalizeChapterCacheKey(it)
                    listOf(normalized, "$normalized.cbz")
                }.toSet()
        if (lowerNames.isEmpty()) return
        synchronized(renewLock) {
            mangaFiles[id]?.removeAll(lowerNames)
            updateDownloadCount(id)
            activeScanMutations?.add(CacheMutation.RemoveNames(id, lowerNames))
        }
        val normalizedNames = lowerNames.map(::normalizeChapterCacheKey).distinct()
        scope.launch {
            runCatching { downloadIndexRepository.deleteByMangaIdAndChapterDirs(id, normalizedNames) }
                .onFailure { Timber.e(it, "Failed to delete chapters from download index") }
        }
    }

    fun removeFolders(
        folders: List<String>,
        manga: Manga,
    ) {
        val id = manga.id ?: return
        val lowerNames =
            folders
                .flatMap {
                    val normalized = normalizeChapterCacheKey(it)
                    listOf(normalized, "$normalized.cbz")
                }.toSet()
        if (lowerNames.isEmpty()) return
        synchronized(renewLock) {
            mangaFiles[id]?.removeAll(lowerNames)
            updateDownloadCount(id)
            activeScanMutations?.add(CacheMutation.RemoveNames(id, lowerNames))
        }
        val normalizedNames = lowerNames.map(::normalizeChapterCacheKey).distinct()
        scope.launch {
            runCatching { downloadIndexRepository.deleteByMangaIdAndChapterDirs(id, normalizedNames) }
                .onFailure { Timber.e(it, "Failed to delete folders from download index") }
        }
    }

    fun renameMangaDir(
        sourceId: Long,
        oldMangaDir: String,
        newMangaDir: String,
    ) {
        synchronized(renewLock) {
            activeScanMutations?.add(CacheMutation.RenameMangaDir(sourceId, oldMangaDir, newMangaDir))
        }
        scope.launch {
            runCatching { downloadIndexRepository.renameMangaDir(sourceId, oldMangaDir, newMangaDir) }
                .onFailure { Timber.e(it, "Failed to rename manga dir in download index") }
        }
    }

    fun removeBySourceAndMangaDir(
        sourceId: Long,
        mangaDir: String,
        mangaId: Long?,
    ) {
        synchronized(renewLock) {
            if (mangaId != null) {
                mangaFiles.remove(mangaId)
                mangaDownloadCounts.remove(mangaId)
            }
            activeScanMutations?.add(CacheMutation.RemoveBySourceAndDir(sourceId, mangaDir, mangaId))
        }
        scope.launch {
            runCatching { downloadIndexRepository.deleteBySourceAndMangaDir(sourceId, mangaDir) }
                .onFailure { Timber.e(it, "Failed to remove series directory from download index") }
        }
    }

    fun removeManga(manga: Manga) {
        val id = manga.id ?: return
        synchronized(renewLock) {
            mangaFiles.remove(id)
            mangaDownloadCounts.remove(id)
            activeScanMutations?.add(CacheMutation.RemoveManga(id))
        }
        scope.launch {
            runCatching { downloadIndexRepository.deleteByMangaId(id) }
                .onFailure { Timber.e(it, "Failed to delete manga from download index") }
        }
    }

    private suspend fun scanDownloadIndexEntries(
        downloadsDir: UniFile,
        sourceIdByDirName: Map<String, Long>,
        knownMangaBySource: Map<Long, List<Triple<Long, Boolean, Set<String>>>>,
        nowMs: Long,
    ): List<DownloadIndexEntity> =
        coroutineScope {
            val semaphore = Semaphore(DEFAULT_SCAN_CONCURRENCY)
            val sourceDirs = downloadsDir.listFiles().orEmpty()
            val deferredBySource =
                sourceDirs.map { sourceDir ->
                    async(Dispatchers.IO) {
                        val sourceDirName = sourceDir.name ?: return@async emptyList<DownloadIndexEntity>()
                        val sourceId = sourceIdByDirName[sourceDirName.lowercase()] ?: return@async emptyList()
                        val mangaIdByDirName = LinkedHashMap<String, Long>()
                        knownMangaBySource[sourceId]
                            .orEmpty()
                            .sortedByDescending { it.second }
                            .forEach { (id, _, dirNames) ->
                                dirNames.forEach { name ->
                                    mangaIdByDirName.putIfAbsent(name.lowercase(), id)
                                }
                            }
                        val mangaDirs = semaphore.withPermit { sourceDir.listFiles().orEmpty().asList() }
                        val chapterJobs =
                            mangaDirs.map { mangaDir ->
                                async(Dispatchers.IO) {
                                    val mangaDirName = mangaDir.name ?: return@async emptyList<DownloadIndexEntity>()
                                    if (!mangaDir.isDirectory || mangaDirName.startsWith('.')) return@async emptyList()
                                    val mangaId = mangaIdByDirName[mangaDirName.lowercase()]
                                    val chapterFiles = semaphore.withPermit { mangaDir.listFiles().orEmpty().asList() }
                                    chapterFiles.mapNotNull { chapterFile ->
                                        val rawName = chapterFile.name ?: return@mapNotNull null
                                        if (rawName.equals(DiskUtil.NOMEDIA_FILE, ignoreCase = true) ||
                                            rawName.endsWith(Downloader.TMP_DIR_SUFFIX, ignoreCase = true) ||
                                            rawName.startsWith('.')
                                        ) {
                                            return@mapNotNull null
                                        }
                                        val isCbz = chapterFile.isFile && rawName.endsWith(".cbz", ignoreCase = true)
                                        val (sizeBytes, pageCount) =
                                            if (isCbz) {
                                                chapterFile.length().coerceAtLeast(0L) to 0
                                            } else if (chapterFile.isDirectory) {
                                                measureDirectoryArtifact(chapterFile)
                                            } else {
                                                chapterFile.length().coerceAtLeast(0L) to 0
                                            }
                                        DownloadIndexEntity(
                                            sourceId = sourceId,
                                            mangaId = mangaId,
                                            sourceDir = sourceDirName,
                                            mangaDir = mangaDirName,
                                            chapterDir = normalizeChapterCacheKey(rawName),
                                            isCbz = isCbz,
                                            sizeBytes = sizeBytes,
                                            pageCount = pageCount,
                                            updatedAt = nowMs,
                                        )
                                    }
                                }
                            }
                        chapterJobs.awaitAll().flatten()
                    }
                }
            deferredBySource.awaitAll().flatten()
        }

    private fun measureDirectoryArtifact(dir: UniFile): Pair<Long, Int> {
        var bytes = 0L
        var pages = 0
        for (child in dir.listFiles().orEmpty()) {
            val name = child.name.orEmpty()
            if (child.isDirectory) {
                val (subBytes, _) = measureDirectoryArtifact(child)
                bytes += subBytes
            } else if (child.isFile) {
                bytes += child.length().coerceAtLeast(0L)
                if (!name.startsWith('.') && !name.endsWith(".tmp", ignoreCase = true) && !name.endsWith(".xml", ignoreCase = true)) {
                    pages++
                }
            }
        }
        return bytes to pages
    }

    private sealed class CacheMutation {
        data class AddChapter(
            val mangaId: Long,
            val name: String,
            val entity: DownloadIndexEntity,
        ) : CacheMutation()

        data class RemoveNames(
            val mangaId: Long,
            val names: Set<String>,
        ) : CacheMutation()

        data class RemoveManga(
            val mangaId: Long,
        ) : CacheMutation()

        data class RemoveBySourceAndDir(
            val sourceId: Long,
            val mangaDir: String,
            val mangaId: Long?,
        ) : CacheMutation()

        data class RenameMangaDir(
            val sourceId: Long,
            val oldMangaDir: String,
            val newMangaDir: String,
        ) : CacheMutation()
    }

    /**
     * Returns a new map containing only the key entries of [transform] that are not null.
     */
    private inline fun <K, V, R> Map<out K, V>.mapNotNullKeys(transform: (Map.Entry<K?, V>) -> R?): Map<R, V> {
        val destination = LinkedHashMap<R, V>()
        forEach { element -> transform(element)?.let { destination.put(it, element.value) } }
        return destination
    }

    /**
     * Returns a map from a list containing only the key entries of [transform] that are not null.
     */
    private inline fun <T, K, V> Array<T>.associateNotNullKeys(transform: (T) -> Pair<K?, V>): Map<K, V> {
        val destination = LinkedHashMap<K, V>()
        for (element in this) {
            val (key, value) = transform(element)
            if (key != null) {
                destination[key] = value
            }
        }
        return destination
    }
}

internal const val DEFAULT_SCAN_CONCURRENCY = 4

internal fun normalizeChapterCacheKey(name: String): String = name.lowercase().removeSuffix(".cbz")

@Serializable
internal data class DownloadCacheSnapshot(
    val directory: String,
    val scannedAt: Long,
    val mangaFiles: Map<Long, List<String>> = emptyMap(),
) {
    fun encode(protoBuf: ProtoBuf): ByteArray {
        val payload = protoBuf.encodeToByteArray(this)
        val crc = computeCrc32(payload, 0, payload.size)
        return ByteBuffer
            .allocate(HEADER_SIZE + payload.size)
            .putInt(FORMAT_VERSION)
            .putInt(crc)
            .put(payload)
            .array()
    }

    fun isFreshFor(
        directoryKey: String,
        nowMs: Long,
        renewIntervalMs: Long,
    ): Boolean = directory == directoryKey && (nowMs - scannedAt) in 0L until renewIntervalMs

    companion object {
        const val CACHE_FILE_NAME = "dl_index_cache_v3"
        private const val FORMAT_VERSION = 3
        private const val HEADER_SIZE = Int.SIZE_BYTES * 2

        fun decodeOrNull(
            bytes: ByteArray,
            protoBuf: ProtoBuf,
        ): DownloadCacheSnapshot? {
            if (bytes.size <= HEADER_SIZE) return null
            val buffer = ByteBuffer.wrap(bytes)
            if (buffer.getInt() != FORMAT_VERSION) return null
            val expectedCrc = buffer.getInt()
            val payloadLength = bytes.size - HEADER_SIZE
            if (computeCrc32(bytes, HEADER_SIZE, payloadLength) != expectedCrc) return null
            return try {
                val payload = bytes.copyOfRange(HEADER_SIZE, bytes.size)
                protoBuf.decodeFromByteArray<DownloadCacheSnapshot>(payload)
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IndexOutOfBoundsException) {
                null
            } catch (_: NegativeArraySizeException) {
                null
            }
        }

        private fun computeCrc32(
            bytes: ByteArray,
            offset: Int,
            length: Int,
        ): Int =
            CRC32()
                .apply { update(bytes, offset, length) }
                .value
                .toInt()
    }
}

internal data class ScannedSourceResult(
    val knownMangaIds: List<Long>,
    val filesByMangaId: Map<Long, Set<String>>,
)

internal suspend fun <D> scanSourceDirectoriesParallel(
    sourceDirGroups: Map<Long, List<D>>,
    knownMangaBySource: Map<Long, List<Triple<Long, Boolean, Set<String>>>>,
    listChildren: suspend (D) -> List<D>,
    dirName: (D) -> String?,
    maxConcurrency: Int = DEFAULT_SCAN_CONCURRENCY,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
): List<ScannedSourceResult> {
    if (sourceDirGroups.isEmpty()) return emptyList()
    val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
    val sourceLookups =
        sourceDirGroups.entries.mapNotNull { (sourceId, sourceDirs) ->
            val knownManga = knownMangaBySource[sourceId] ?: return@mapNotNull null
            val mangaIdByDirName = LinkedHashMap<String, Long>()
            knownManga
                .sortedByDescending { it.second }
                .forEach { (id, _, dirNames) ->
                    dirNames.forEach { name ->
                        mangaIdByDirName.putIfAbsent(name.lowercase(), id)
                    }
                }
            Triple(knownManga.map { it.first }, sourceDirs, mangaIdByDirName)
        }
    if (sourceLookups.isEmpty()) return emptyList()

    return coroutineScope {
        val matchedBySource =
            sourceLookups.map { (knownIds, sourceDirs, mangaIdByDirName) ->
                val deferredDirs =
                    sourceDirs.map { sourceDir ->
                        async(dispatcher) {
                            semaphore.withPermit { listChildren(sourceDir) }
                        }
                    }
                Triple(knownIds, mangaIdByDirName, deferredDirs)
            }

        val resolvedSources =
            matchedBySource.map { (knownIds, mangaIdByDirName, deferredDirs) ->
                val matchedDirs =
                    deferredDirs
                        .awaitAll()
                        .flatten()
                        .mapNotNull { mangaDir ->
                            val name = dirName(mangaDir) ?: return@mapNotNull null
                            val mangaId = mangaIdByDirName[name.lowercase()] ?: return@mapNotNull null
                            mangaId to mangaDir
                        }
                knownIds to matchedDirs
            }

        val chapterJobsBySource =
            resolvedSources.map { (knownIds, matchedDirs) ->
                val deferredChapters =
                    matchedDirs.map { (mangaId, mangaDir) ->
                        async(dispatcher) {
                            val chapterNames =
                                semaphore
                                    .withPermit { listChildren(mangaDir) }
                                    .mapNotNull { chapterFile ->
                                        val rawName = dirName(chapterFile) ?: return@mapNotNull null
                                        if (rawName.equals(DiskUtil.NOMEDIA_FILE, ignoreCase = true) ||
                                            rawName.endsWith(Downloader.TMP_DIR_SUFFIX, ignoreCase = true)
                                        ) {
                                            return@mapNotNull null
                                        }
                                        normalizeChapterCacheKey(rawName)
                                    }
                            mangaId to chapterNames
                        }
                    }
                knownIds to deferredChapters
            }

        chapterJobsBySource.map { (knownIds, deferredChapters) ->
            val filesByMangaId = LinkedHashMap<Long, MutableSet<String>>()
            deferredChapters.awaitAll().forEach { (mangaId, chapterNames) ->
                filesByMangaId.getOrPut(mangaId) { LinkedHashSet() }.addAll(chapterNames)
            }
            ScannedSourceResult(
                knownMangaIds = knownIds,
                filesByMangaId = filesByMangaId,
            )
        }
    }
}
