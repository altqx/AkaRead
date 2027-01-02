package app.akaread.data.cache

import android.content.Context
import android.text.format.Formatter
import app.akaread.util.storage.DiskUtil
import com.jakewharton.disklrucache.DiskLruCache
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.BufferedSource
import okio.buffer
import okio.sink
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.math.pow
import kotlin.math.roundToLong

class ChapterDiskCache(
    private val cacheRootDir: File,
    private val formatSize: (Long) -> String,
    private val json: Json,
    initialPreloadSize: Int,
    preloadSizeChanges: Flow<Int>,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val maxSizeBytesForPreload: (Int) -> Long = ::computeMaxCacheSize,
) {
    constructor(
        context: Context,
        json: Json,
        initialPreloadSize: Int,
        preloadSizeChanges: Flow<Int>,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    ) : this(
        cacheRootDir = File(context.cacheDir, PARAMETER_CACHE_DIRECTORY),
        formatSize = { bytes -> Formatter.formatFileSize(context, bytes) },
        json = json,
        initialPreloadSize = initialPreloadSize,
        preloadSizeChanges = preloadSizeChanges,
        scope = scope,
    )

    companion object {
        const val PARAMETER_CACHE_DIRECTORY = "chapter_disk_cache"
        const val PARAMETER_APP_VERSION = 1
        const val PARAMETER_VALUE_COUNT = 1
        const val PARAMETER_CACHE_SIZE = 50L * 1024 * 1024
        private const val KEY_LOCK_STRIPES = 64

        internal fun computeMaxCacheSize(cacheSize: Int): Long =
            // 4 pages = 115MB, 6 = ~150MB, 10 = ~200MB, 20 = ~300MB
            (PARAMETER_CACHE_SIZE * cacheSize.toFloat().pow(0.6f)).roundToLong()
    }

    private val cacheLock = ReentrantReadWriteLock()
    private val keyLocks = Array(KEY_LOCK_STRIPES) { Any() }
    private val committedKeys = ConcurrentHashMap.newKeySet<String>()
    private val committedUrlToKey = ConcurrentHashMap<String, String>()
    private val committedKeyToUrl = ConcurrentHashMap<String, String>()

    @Volatile
    private var currentCacheDir: File = cacheRootDir

    @Volatile
    private var maxCacheSizeBytes: Long = maxSizeBytesForPreload(initialPreloadSize)

    @Volatile
    private var mayHaveUnindexedDiskEntries: Boolean = false

    @Volatile
    private var hasEvicted: Boolean = false

    private var diskCache: DiskLruCache = openDiskCache(initialPreloadSize)

    private fun keyLock(key: String): Any = keyLocks[(key.hashCode() and Int.MAX_VALUE) % keyLocks.size]

    val cacheDir: File
        get() = cacheLock.read { diskCache.directory }

    private val realSize: Long
        get() = DiskUtil.getDirectorySize(cacheDir)

    val readableSize: String
        get() = formatSize(realSize)

    init {
        preloadSizeChanges
            .drop(1)
            .onEach { preloadSize ->
                cacheLock.write {
                    diskCache.close()
                    hasEvicted = true
                    diskCache = openDiskCache(preloadSize)
                }
            }.launchIn(scope)
    }

    private fun openDiskCache(cacheSize: Int): DiskLruCache {
        val maxBytes = maxSizeBytesForPreload(cacheSize)
        val opened =
            DiskLruCache.open(
                cacheRootDir,
                PARAMETER_APP_VERSION,
                PARAMETER_VALUE_COUNT,
                maxBytes,
            )
        currentCacheDir = opened.directory
        maxCacheSizeBytes = maxBytes
        mayHaveUnindexedDiskEntries = opened.size() > 0L
        return opened
    }

    fun clear(): Int =
        cacheLock.write {
            val files = diskCache.directory.listFiles().orEmpty()
            var deletedFiles = 0
            files.forEach { file ->
                if (removeFileFromCacheLocked(file.name)) {
                    deletedFiles++
                }
            }
            if (deletedFiles > 0) {
                diskCache.flush()
            }
            committedKeys.clear()
            committedUrlToKey.clear()
            committedKeyToUrl.clear()
            hasEvicted = false
            mayHaveUnindexedDiskEntries = false
            deletedFiles
        }

    fun removeFileFromCache(file: String): Boolean = cacheLock.write { removeFileFromCacheLocked(file) }

    private fun removeFileFromCacheLocked(file: String): Boolean {
        if (file == "journal" || file.startsWith("journal.")) {
            return false
        }
        return try {
            val key = file.substringBeforeLast(".")
            val removed = diskCache.remove(key)
            forgetCommittedKey(key)
            removed
        } catch (_: Exception) {
            false
        }
    }

    private fun recordCommittedKey(
        imageUrl: String,
        key: String,
    ) {
        committedKeys.add(key)
        committedUrlToKey[imageUrl] = key
        committedKeyToUrl[key] = imageUrl
    }

    private fun forgetCommittedKey(key: String) {
        committedKeys.remove(key)
        committedKeyToUrl.remove(key)?.let { committedUrlToKey.remove(it, key) }
    }

    fun getPageListFromCache(cacheKey: String): List<Page> {
        val key = DiskUtil.hashKeyForDisk(cacheKey)
        return cacheLock.read {
            val snapshot = diskCache.get(key) ?: throw IOException("Page list not in cache")
            snapshot.use {
                json.decodeFromString(it.getString(0))
            }
        }
    }

    fun putPageListToCache(
        cacheKey: String,
        pages: List<Page>,
    ) {
        val payloadBytes = json.encodeToString(pages).toByteArray()
        val key = DiskUtil.hashKeyForDisk(cacheKey)
        cacheLock.read {
            var editor: DiskLruCache.Editor? = null
            try {
                val sizeBefore = diskCache.size()
                editor = diskCache.edit(key) ?: return
                editor.newOutputStream(0).sink().buffer().use {
                    it.write(payloadBytes)
                    it.flush()
                }
                if (sizeBefore + payloadBytes.size > maxCacheSizeBytes) {
                    hasEvicted = true
                }
                editor.commit()
                if (diskCache.size() < sizeBefore + payloadBytes.size) {
                    hasEvicted = true
                }
                diskCache.flush()
            } catch (_: Exception) {
            } finally {
                editor?.abortUnlessCommitted()
            }
        }
    }

    fun isImageInCache(imageUrl: String): Boolean =
        cacheLock.read {
            val knownKey = committedUrlToKey[imageUrl]
            if (knownKey != null) {
                if (!hasEvicted) return true
                val file = File(currentCacheDir, "$knownKey.0")
                if (file.isFile && file.length() > 0L) {
                    return true
                }
                forgetCommittedKey(knownKey)
                return false
            }
            val key = DiskUtil.hashKeyForDisk(imageUrl)
            if (committedKeys.contains(key)) {
                if (!hasEvicted) {
                    recordCommittedKey(imageUrl, key)
                    return true
                }
                val file = File(currentCacheDir, "$key.0")
                if (file.isFile && file.length() > 0L) {
                    recordCommittedKey(imageUrl, key)
                    return true
                }
                forgetCommittedKey(key)
                return false
            }
            if (!mayHaveUnindexedDiskEntries) return false
            val file = File(currentCacheDir, "$key.0")
            if (file.isFile && file.length() > 0L) {
                recordCommittedKey(imageUrl, key)
                return true
            }
            false
        }

    fun getImageFile(imageUrl: String): File {
        val imageName = DiskUtil.hashKeyForDisk(imageUrl) + ".0"
        return cacheLock.read { File(diskCache.directory, imageName) }
    }

    @Throws(IOException::class)
    fun putImageToCache(
        imageUrl: String,
        source: BufferedSource,
    ) {
        val key = DiskUtil.hashKeyForDisk(imageUrl)
        source.use { input ->
            synchronized(keyLock(key)) {
                cacheLock.read {
                    var editor: DiskLruCache.Editor? = null
                    try {
                        val sizeBefore = diskCache.size()
                        editor = diskCache.edit(key) ?: throw IOException("Unable to edit key")
                        val bytesWritten =
                            editor.newOutputStream(0).sink().buffer().use { output ->
                                output.writeAll(input).also { output.flush() }
                            }
                        if (bytesWritten <= 0L) {
                            throw IOException("Empty image stream")
                        }
                        if (sizeBefore + bytesWritten > maxCacheSizeBytes) {
                            hasEvicted = true
                        }
                        editor.commit()
                        if (diskCache.size() < sizeBefore + bytesWritten) {
                            hasEvicted = true
                        }
                        recordCommittedKey(imageUrl, key)
                    } finally {
                        editor?.abortUnlessCommitted()
                    }
                }
            }
        }
    }
}
