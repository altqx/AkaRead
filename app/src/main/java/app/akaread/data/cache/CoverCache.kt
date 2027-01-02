package app.akaread.data.cache

import android.content.Context
import android.graphics.BitmapFactory
import android.text.format.Formatter
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import app.akaread.data.image.coil.removeCoverFromMemory
import app.akaread.util.storage.DiskUtil
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.withIOContext
import app.akaread.di.AppGraph
import coil3.disk.DiskCache
import coil3.imageLoader
import coil3.memory.MemoryCache
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Class used to create cover cache.
 * It is used to store the covers of the library.
 * Names of files are created with the md5 of the thumbnail URL.
 *
 * @param context the application context.
 * @constructor creates an instance of the cover cache.
 */
class CoverCache(
    val context: Context,
) {
    companion object {
        private const val COVERS_DIR = "covers"
        private const val CUSTOM_COVERS_DIR = "covers/custom"
        private const val ONLINE_COVERS_DIR = "online_covers"
        private const val MAX_ONLINE_CACHE_SIZE = 50L * 1024L * 1024L

        internal fun isDecodableImage(file: File): Boolean =
            try {
                file.length() > 0 &&
                    (
                        ImageUtil.findImageType { file.inputStream() } != null ||
                            BitmapFactory
                                .Options()
                                .apply { inJustDecodeBounds = true }
                                .also { BitmapFactory.decodeFile(file.path, it) }
                                .let { it.outWidth > 0 && it.outHeight > 0 }
                    )
            } catch (_: Exception) {
                false
            }
    }

    private val storage =
        CoverCacheStorage(
            cacheDir = getCacheDir(COVERS_DIR),
            customCoverCacheDir = getCacheDir(CUSTOM_COVERS_DIR),
            onlineCoverDirectory = File(context.cacheDir, ONLINE_COVERS_DIR),
        )

    private var lastClean = 0L

    private val renewInterval = TimeUnit.HOURS.toMillis(1)

    fun getCoverCacheSize(): String = Formatter.formatFileSize(context, storage.coverCacheSizeBytes())

    @Deprecated("Use getCoverCacheSize()", ReplaceWith("getCoverCacheSize()"))
    fun getChapterCacheSize(): String = getCoverCacheSize()

    fun getOnlineCoverCacheSize(): String = Formatter.formatFileSize(context, storage.onlineCoverCacheSizeBytes())

    suspend fun deleteOldCovers(): Long {
        val db = AppGraph.get().databaseHelper
        val favoriteHashes =
            db
                .getFavoriteMangas()
                .executeOnIO()
                .mapNotNull { it.thumbnail_url?.let(DiskUtil::hashKeyForDisk) }
                .toHashSet()
        val deletedSize = storage.deleteOldCovers(favoriteHashes)
        Timber.d("Deleted %d bytes of old library covers", deletedSize)
        return deletedSize
    }

    /**
     * Clear out all online covers.
     */
    suspend fun deleteAllCachedCovers(): Long {
        val deletedSize = storage.deleteAllOnlineCovers()
        context.imageLoader.memoryCache?.clear()
        lastClean = System.currentTimeMillis()
        Timber.d("Deleted %d bytes of online covers", deletedSize)
        return deletedSize
    }

    /**
     * Clear out online covers until under [MAX_ONLINE_CACHE_SIZE].
     */
    suspend fun deleteCachedCovers() {
        withIOContext {
            if (lastClean + renewInterval < System.currentTimeMillis()) {
                try {
                    storage.trimOnlineCovers(MAX_ONLINE_CACHE_SIZE)
                } catch (e: Exception) {
                    Timber.e(e)
                }
                lastClean = System.currentTimeMillis()
            }
        }
    }

    /**
     * Returns the custom cover from cache.
     *
     * @param manga the manga.
     * @return cover image.
     */
    fun getCustomCoverFile(manga: Manga): File = storage.getCustomCoverFile(manga.id.toString())

    fun getCustomCoverLastModified(manga: Manga): Long? = storage.getCustomCoverLastModified(manga.id.toString())

    internal fun recordCustomCoverFile(file: File) {
        storage.recordCustomCover(file)
    }

    /**
     * Saves the given stream as the manga's custom cover to cache.
     *
     * @param manga the manga.
     * @param inputStream the stream to copy.
     * @throws IOException if there's any error.
     */
    @Throws(IOException::class)
    fun setCustomCoverToCache(
        manga: Manga,
        inputStream: InputStream,
    ) {
        val file = getCustomCoverFile(manga)
        file.parentFile?.mkdirs()
        file.outputStream().use {
            inputStream.copyTo(it)
        }
        storage.recordCustomCover(file)
        context.imageLoader.removeCoverFromMemory(manga)
    }

    /**
     * Delete custom cover of the manga from the cache.
     *
     * @param manga the manga.
     * @return whether the cover was deleted.
     */
    fun deleteCustomCover(manga: Manga): Boolean {
        val file = getCustomCoverFile(manga)
        val result = file.exists() && file.delete()
        storage.removeCustomCoverRecord(file)
        context.imageLoader.removeCoverFromMemory(manga)
        return result
    }

    /**
     * Returns the cover from cache.
     *
     * @param manga the manga whose cover file to resolve.
     * @return cover image.
     */
    fun getCoverFile(manga: Manga): File = storage.getCoverFile(manga.thumbnail_url, manga.favorite)

    /**
     * Deletes [file] if it is a downloaded cover (library or online cover cache). Custom covers
     * and files outside the cover caches are left alone.
     *
     * @return whether the file was deleted.
     */
    fun deleteCachedCoverFile(file: File): Boolean = storage.deleteCachedCoverFile(file)

    /**
     * Deletes [file] if it belongs to the managed cover caches and fails [isDecodable].
     *
     * @return whether a corrupt cover file was evicted.
     */
    fun evictIfCorrupt(
        file: File,
        isDecodable: (File) -> Boolean = CoverCache::isDecodableImage,
    ): Boolean = storage.evictIfCorrupt(file, isDecodable)

    /**
     * Evicts [manga]'s cached cover file and clears its memory cache entry if [isDecodable] fails.
     *
     * @return whether a corrupt cover file was evicted.
     */
    fun deleteCorruptCover(
        manga: Manga,
        isDecodable: (File) -> Boolean = CoverCache::isDecodableImage,
    ): Boolean {
        val deleted = storage.evictIfCorrupt(getCoverFile(manga), isDecodable)
        if (deleted) {
            context.imageLoader.removeCoverFromMemory(manga)
        }
        return deleted
    }

    /**
     * Removes a cover file that already failed decoding from this cache, falling back to Coil's
     * [diskCache] for [diskCacheKey].
     *
     * @return whether a cached copy was deleted.
     */
    fun deleteCorruptCoverFile(
        file: File,
        diskCacheKey: String? = null,
        diskCache: Lazy<DiskCache>? = null,
    ): Boolean =
        storage.deleteCachedCoverFile(file) ||
            (diskCacheKey != null && diskCache != null && diskCache.value.remove(diskCacheKey))

    fun deleteFromCache(name: String?) {
        if (name.isNullOrEmpty()) return
        val onlineFile = storage.getCoverFile(name, favorite = false)
        val favoriteFile = storage.getCoverFile(name, favorite = true)
        context.imageLoader.memoryCache?.remove(MemoryCache.Key(onlineFile.name))
        if (onlineFile.exists()) onlineFile.delete()
        if (favoriteFile.exists()) favoriteFile.delete()
    }

    /**
     * Delete the cover file from the disk cache and optional from memory cache.
     *
     * @param manga the manga whose cover to remove.
     * @param deleteCustom whether to also delete the custom cover.
     */
    fun deleteFromCache(
        manga: Manga,
        deleteCustom: Boolean = true,
    ) {
        if (manga.thumbnail_url.isNullOrEmpty()) return

        val file = getCoverFile(manga)
        if (deleteCustom) deleteCustomCover(manga)
        if (file.exists()) {
            context.imageLoader.removeCoverFromMemory(manga)
            file.delete()
        }
    }

    private fun getCacheDir(dir: String): File =
        context.getExternalFilesDir(null)?.let { File(it, dir) }
            ?: File(context.filesDir, dir)
}

internal class CoverCacheStorage(
    private val cacheDir: File,
    private val customCoverCacheDir: File,
    private val onlineCoverDirectory: File,
) {
    private val cacheDirCanonical = canonicalOrSelf(cacheDir)
    private val onlineCoverDirCanonical = canonicalOrSelf(onlineCoverDirectory)

    @Volatile
    private var customCoverTimestamps: ConcurrentHashMap<String, Long>? = null

    private fun ensureCustomCoverIndex(): ConcurrentHashMap<String, Long> {
        customCoverTimestamps?.let { return it }
        return synchronized(this) {
            customCoverTimestamps?.let { return@synchronized it }
            val index = ConcurrentHashMap<String, Long>()
            customCoverCacheDir.listFiles()?.forEach { file ->
                if (file.isFile) {
                    index[file.name] = file.lastModified()
                }
            }
            customCoverTimestamps = index
            index
        }
    }

    fun getCustomCoverLastModified(mangaIdKey: String): Long? {
        val index = ensureCustomCoverIndex()
        if (index.isEmpty()) return null
        return index[DiskUtil.hashKeyForDisk(mangaIdKey)]
    }

    fun recordCustomCover(file: File) {
        ensureCustomCoverIndex()[file.name] = file.lastModified()
    }

    fun removeCustomCoverRecord(file: File) {
        customCoverTimestamps?.remove(file.name)
    }

    fun coverCacheSizeBytes(): Long = DiskUtil.getDirectorySize(cacheDir)

    fun onlineCoverCacheSizeBytes(): Long = DiskUtil.getDirectorySize(onlineCoverDirectory)

    fun getCoverFile(
        thumbnailUrl: String?,
        favorite: Boolean,
    ): File {
        val hashKey = DiskUtil.hashKeyForDisk(thumbnailUrl.orEmpty())
        return if (favorite) {
            File(cacheDir, hashKey)
        } else {
            File(onlineCoverDirectory, hashKey)
        }
    }

    fun getCustomCoverFile(mangaIdKey: String): File = File(customCoverCacheDir, DiskUtil.hashKeyForDisk(mangaIdKey))

    fun deleteOldCovers(favoriteHashes: Set<String>): Long {
        var deletedSize = 0L
        val files = cacheDir.listFiles() ?: return 0L
        for (file in files) {
            if (file.isFile && file.name !in favoriteHashes) {
                val length = file.length()
                if (file.delete()) {
                    deletedSize += length
                }
            }
        }
        return deletedSize
    }

    fun deleteAllOnlineCovers(): Long {
        var deletedSize = 0L
        val files = onlineCoverDirectory.listFiles() ?: return 0L
        for (file in files) {
            val length = file.length()
            if (file.delete()) {
                deletedSize += length
            }
        }
        return deletedSize
    }

    fun trimOnlineCovers(maxSizeBytes: Long): Long {
        val files = onlineCoverDirectory.listFiles() ?: return 0L
        val entries = ArrayList<OnlineCoverEntry>(files.size)
        var totalSize = 0L
        for (file in files) {
            val entry = statOnlineCover(file) ?: continue
            entries.add(entry)
            totalSize += entry.length
        }
        if (totalSize <= maxSizeBytes) return 0L
        entries.sortWith(compareBy<OnlineCoverEntry> { it.lastModified })
        var deletedSize = 0L
        for (entry in entries) {
            if (entry.file.delete()) {
                deletedSize += entry.length
            }
            if (totalSize - deletedSize <= maxSizeBytes) break
        }
        return deletedSize
    }

    private fun statOnlineCover(file: File): OnlineCoverEntry? =
        try {
            val attrs = Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
            if (!attrs.isRegularFile) {
                null
            } else {
                OnlineCoverEntry(
                    file = file,
                    lastModified = attrs.lastModifiedTime().toMillis(),
                    length = attrs.size(),
                )
            }
        } catch (_: IOException) {
            null
        }

    private class OnlineCoverEntry(
        val file: File,
        val lastModified: Long,
        val length: Long,
    )

    fun deleteCachedCoverFile(file: File): Boolean = file.isFile && isManagedCoverFile(file) && file.delete()

    fun evictIfCorrupt(
        file: File,
        isDecodable: (File) -> Boolean,
    ): Boolean {
        if (!file.isFile || !isManagedCoverFile(file)) return false
        if (isDecodable(file)) return false
        return file.delete()
    }

    private fun isManagedCoverFile(file: File): Boolean {
        val parent = file.parentFile?.let(::canonicalOrSelf) ?: return false
        return parent == cacheDirCanonical || parent == onlineCoverDirCanonical
    }

    private fun canonicalOrSelf(file: File): File = runCatching { file.canonicalFile }.getOrDefault(file)
}
