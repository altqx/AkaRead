package app.akaread.data.image.coil

import android.webkit.MimeTypeMap
import coil3.Extras
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.getOrDefault
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.Options
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.models.Manga
import eu.kanade.tachiyomi.network.await
import app.akaread.source.SourceManager
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.util.manga.MangaCoverMetadata
import app.akaread.util.system.ImageUtil
import app.akaread.di.fromAppGraph
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Headers
import okhttp3.Request
import okhttp3.Response
import okhttp3.internal.closeQuietly
import okio.Path.Companion.toOkioPath
import okio.Source
import okio.buffer
import okio.sink
import okio.source
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class MangaCoverFetcher(
    private val manga: Manga,
    private val sourceLazy: Lazy<HttpSource?>,
    private val options: Options,
    private val coverCache: CoverCache,
    private val callFactoryLazy: Lazy<Call.Factory>,
    private val diskCacheLazy: Lazy<DiskCache>,
    private val sourceManager: SourceManager? = null,
) : Fetcher {
    private val diskCacheKey: String? by lazy { MangaCoverKeyer(coverCache).key(manga, options) }
    private lateinit var url: String

    /** Set when a cached copy turned out to be garbage, so the re-fetch skips the HTTP cache too. */
    private var cachedCopyWasCorrupt = false

    override suspend fun fetch(): FetchResult {
        val useCustomCover = options.extras.getOrDefault(useCustomCoverKey)
        val shouldFetchRemotely = options.networkCachePolicy.readEnabled && !options.diskCachePolicy.readEnabled
        val customCoverFile = coverCache.getCustomCoverFile(manga)
        if (useCustomCover && (!shouldFetchRemotely || manga.thumbnail_url.isNullOrBlank()) && customCoverFile.exists()) {
            setRatioAndColorsInScope(manga, customCoverFile)
            return fileLoader(customCoverFile)
        }
        url = manga.thumbnail_url ?: error("No cover specified")
        return when (getResourceType(url)) {
            Type.URL -> httpLoader()
            Type.File -> {
                setRatioAndColorsInScope(manga, File(url.substringAfter("file://")))
                fileLoader(File(url.substringAfter("file://")))
            }
            null -> error("Invalid image")
        }
    }

    private suspend fun httpLoader(): FetchResult {
        val diskRead = options.diskCachePolicy.readEnabled
        val networkRead = options.networkCachePolicy.readEnabled
        val shouldFetchRemotely = networkRead && !diskRead
        val coverFile = coverCache.getCoverFile(manga)
        if (!shouldFetchRemotely && coverFile.exists() && options.diskCachePolicy.readEnabled) {
            if (coverFile.length() > 0L) {
                if (!manga.favorite) {
                    touchCoverIfStale(coverFile)
                }
                setRatioAndColorsInScope(manga, coverFile)
                return fileLoader(coverFile)
            }
            coverFile.delete()
            Timber.w("Deleted empty cached cover ${coverFile.name}")
            cachedCopyWasCorrupt = true
        }
        var snapshot = readFromDiskCache()
        if (snapshot != null && snapshot.data.toFile().length() <= 0L) {
            runCatching { snapshot.close() }
            snapshot = null
            diskCacheKey?.let { diskCacheLazy.value.remove(it) }
            cachedCopyWasCorrupt = true
        }
        try {
            // Fetch from disk cache
            if (snapshot != null) {
                val snapshotCoverCache = moveSnapshotToCoverCache(snapshot, coverFile)
                if (snapshotCoverCache != null) {
                    runCatching { snapshot.close() }
                    snapshot = null
                    // Read from cover cache after added to library, the file is new so whatever
                    // ratio/colors are stored for this manga are for its previous cover
                    setRatioAndColorsInScope(manga, snapshotCoverCache, force = true)
                    return fileLoader(snapshotCoverCache)
                }

                // Read from snapshot
                setRatioAndColorsInScope(manga)
                return SourceFetchResult(
                    source = snapshot.toImageSource(),
                    mimeType = "image/*",
                    dataSource = DataSource.DISK,
                )
            }

            // Fetch from network
            val response = executeNetworkRequest()
            val responseBody = checkNotNull(response.body) { "Null response source" }
            try {
                // Never persist a body that isn't an image (e.g. a Cloudflare/error page served
                // with 200), or every later load would read the broken copy from the cache.
                check(isImageResponse(response)) { "Cover response is not an image" }

                // Read from cover cache after library manga cover updated
                val responseCoverCache = writeResponseToCoverCache(response, coverFile)
                setRatioAndColorsInScope(manga, force = responseCoverCache != null)
                if (responseCoverCache != null) {
                    return fileLoader(responseCoverCache)
                }

                // Read from disk cache
                snapshot = writeToDiskCache(snapshot, response)
                if (snapshot != null) {
                    return SourceFetchResult(
                        source = snapshot.toImageSource(),
                        mimeType = "image/*",
                        dataSource = DataSource.NETWORK,
                    )
                }

                // Read from response if cache is unused or unusable
                return SourceFetchResult(
                    source = ImageSource(source = responseBody.source(), fileSystem = options.fileSystem),
                    mimeType = "image/*",
                    dataSource = if (response.cacheResponse != null) DataSource.DISK else DataSource.NETWORK,
                )
            } catch (e: Exception) {
                responseBody.closeQuietly()
                throw e
            }
        } catch (e: Exception) {
            runCatching { snapshot?.close() }
            throw e
        }
    }

    private suspend fun resolveSource(): HttpSource? {
        sourceLazy.value?.let { return it }
        val manager = sourceManager ?: return null
        manager.awaitLoaded()
        return manager.get(manga.source) as? HttpSource
    }

    private suspend fun executeNetworkRequest(): Response {
        val source = resolveSource()
        val client =
            try {
                source?.client
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                Timber.w(t, "Failed to get client from source ${manga.source}")
                null
            } ?: callFactoryLazy.value
        val response = client.newCall(newRequest(source)).await()
        if (!response.isSuccessful) {
            response.body?.closeQuietly()
            throw IOException("HTTP ${response.code}: ${response.message}")
        }
        return response
    }

    private fun newRequest(source: HttpSource?): Request {
        val headers =
            try {
                source?.headers
            } catch (t: Throwable) {
                if (t is VirtualMachineError) throw t
                Timber.w(t, "Failed to get headers from source ${manga.source}")
                null
            } ?: options.httpHeaders.toOkHttpHeaders()
        val request =
            Request
                .Builder()
                .url(url)
                .headers(headers)

        val diskRead = options.diskCachePolicy.readEnabled
        val networkRead = options.networkCachePolicy.readEnabled
        val onlyCache = !networkRead && diskRead
        val forceNetwork = networkRead && !diskRead
        when {
            cachedCopyWasCorrupt && networkRead -> {
                request.cacheControl(CacheControl.FORCE_NETWORK)
            }
            !networkRead && diskRead -> {
                request.cacheControl(CacheControl.FORCE_CACHE)
            }
            networkRead && !diskRead ->
                if (options.diskCachePolicy.writeEnabled) {
                    request.cacheControl(CacheControl.FORCE_NETWORK)
                } else {
                    request.cacheControl(CACHE_CONTROL_FORCE_NETWORK_NO_CACHE)
                }
            !networkRead && !diskRead -> {
                // This causes the request to fail with a 504 Unsatisfiable Request.
                request.cacheControl(CACHE_CONTROL_NO_NETWORK_NO_CACHE)
            }
        }

        return request.build()
    }

    private fun moveSnapshotToCoverCache(
        snapshot: DiskCache.Snapshot,
        cacheFile: File?,
    ): File? {
        if (cacheFile == null) return null
        return try {
            diskCacheLazy.value.run {
                fileSystem.source(snapshot.data).use { input ->
                    writeSourceToCoverCache(input, cacheFile)
                }
                diskCacheKey?.let { remove(it) }
            }
            cacheFile.takeIf { it.exists() }
        } catch (e: Exception) {
            Timber.e(e, "Failed to write snapshot data to cover cache ${cacheFile.name}")
            null
        }
    }

    private fun touchCoverIfStale(coverFile: File) {
        val now = System.currentTimeMillis()
        if (tryAcquireCoverTouch(coverFile.path, now)) {
            coverFile.setLastModified(now)
        }
    }

    private fun writeResponseToCoverCache(
        response: Response,
        cacheFile: File?,
    ): File? {
        if (cacheFile == null || !options.diskCachePolicy.writeEnabled) return null
        val body = response.body ?: return null
        return try {
            body.use { responseBody ->
                writeSourceToCoverCache(responseBody.source(), cacheFile)
            }
            cacheFile.takeIf { it.exists() }
        } catch (e: Exception) {
            Timber.e(e, "Failed to write response data to cover cache ${cacheFile.name}")
            throw e
        }
    }

    private fun writeSourceToCoverCache(
        input: Source,
        cacheFile: File,
    ) {
        cacheFile.parentFile?.mkdirs()
        val tempFile = File.createTempFile(cacheFile.name, ".tmp", cacheFile.parentFile)
        try {
            tempFile.sink().buffer().use { output ->
                output.writeAll(input)
            }
            if (tempFile.length() == 0L) {
                tempFile.delete()
                throw IOException("Empty cover response")
            }
            if (!tempFile.renameTo(cacheFile)) {
                cacheFile.delete()
                if (!tempFile.renameTo(cacheFile)) {
                    throw IOException("Failed to move cover temp file to ${cacheFile.name}")
                }
            }
            recordCoverTouch(cacheFile.path, System.currentTimeMillis())
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun readFromDiskCache(): DiskCache.Snapshot? =
        if (options.diskCachePolicy.readEnabled) {
            diskCacheKey?.let { diskCacheLazy.value.openSnapshot(it) }
        } else {
            null
        }

    private fun writeToDiskCache(
        snapshot: DiskCache.Snapshot?,
        response: Response,
    ): DiskCache.Snapshot? {
        if (!options.diskCachePolicy.writeEnabled) {
            runCatching { snapshot?.close() }
            return null
        }
        val cacheKey =
            diskCacheKey ?: run {
                runCatching { snapshot?.close() }
                return null
            }
        val editor =
            if (snapshot != null) {
                snapshot.closeAndOpenEditor()
            } else {
                diskCacheLazy.value.openEditor(cacheKey)
            } ?: return null
        try {
            checkNotNull(response.body).use { body ->
                diskCacheLazy.value.fileSystem.write(editor.data) {
                    body.source().readAll(this)
                }
            }
            return editor.commitAndOpenSnapshot()
        } catch (e: Exception) {
            try {
                editor.abort()
            } catch (ignored: Exception) {
            }
            throw e
        }
    }

    private fun isImageResponse(response: Response): Boolean {
        val contentType = response.body?.contentType()
        if (contentType?.type == "image") return true
        return try {
            ImageUtil.findImageType(response.peekBody(64).byteStream()) != null
        } catch (e: Exception) {
            false
        }
    }

    private fun DiskCache.Snapshot.toImageSource(): ImageSource =
        ImageSource(file = data, fileSystem = diskCacheLazy.value.fileSystem, diskCacheKey = diskCacheKey, closeable = this)

    private fun NetworkHeaders.toOkHttpHeaders(): Headers =
        Headers
            .Builder()
            .apply {
                for ((key, values) in asMap()) {
                    for (value in values) {
                        addUnsafeNonAscii(key, value)
                    }
                }
            }.build()

    private fun setRatioAndColorsInScope(
        manga: Manga,
        ogFile: File? = null,
        force: Boolean = false,
    ) {
        if (!shouldExtractCoverMetadata(manga, force)) return
        MangaCoverMetadata.setRatioAndColorsAsync(manga, ogFile, force)
    }

    /** Modified from [MimeTypeMap.getFileExtensionFromUrl] to be more permissive with special characters. */
    private fun MimeTypeMap.getMimeTypeFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) {
            return null
        }

        val extension =
            url
                .substringBeforeLast('#') // Strip the fragment.
                .substringBeforeLast('?') // Strip the query.
                .substringAfterLast('/') // Get the last path segment.
                .substringAfterLast('.', missingDelimiterValue = "") // Get the file extension.

        return getMimeTypeFromExtension(extension)
    }

    private fun fileLoader(file: File): FetchResult =
        SourceFetchResult(
            source = ImageSource(file = file.toOkioPath(), fileSystem = options.fileSystem, diskCacheKey = diskCacheKey),
            mimeType = "image/*",
            dataSource = DataSource.DISK,
        )

    private fun getResourceType(cover: String?): Type? =
        when {
            cover.isNullOrBlank() -> null
            cover.startsWith("http") || cover.startsWith("Custom-", true) -> Type.URL
            cover.startsWith("/") || cover.startsWith("file://") -> Type.File
            else -> null
        }

    class Factory(
        private val callFactoryLazy: Lazy<Call.Factory>,
        private val diskCacheLazy: Lazy<DiskCache>,
    ) : Fetcher.Factory<Manga> {
        private val coverCache: CoverCache by fromAppGraph { it.coverCache }
        private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

        override fun create(
            data: Manga,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher {
            val source = lazy { sourceManager.get(data.source) as? HttpSource }
            return MangaCoverFetcher(data, source, options, coverCache, callFactoryLazy, diskCacheLazy, sourceManager)
        }
    }

    private enum class Type {
        File,
        URL,
    }

    companion object {
        val useCustomCoverKey = Extras.Key(true)

        internal const val MAX_TOUCH_CACHE_ENTRIES = 2_048
        private val TOUCH_INTERVAL_MS = TimeUnit.HOURS.toMillis(1)
        private val lastTouchByPath = ConcurrentHashMap<String, Long>()

        internal fun shouldExtractCoverMetadata(
            manga: Manga,
            force: Boolean = false,
        ): Boolean = manga.favorite && manga.id != null && (force || !MangaCoverMetadata.hasCompleteMetadata(manga))

        internal fun tryAcquireCoverTouch(
            path: String,
            now: Long,
        ): Boolean {
            val lastTouch = lastTouchByPath[path] ?: 0L
            if (now - lastTouch < TOUCH_INTERVAL_MS) return false
            pruneTouchCacheIfNeeded(now)
            lastTouchByPath[path] = now
            return true
        }

        internal fun recordCoverTouch(
            path: String,
            now: Long,
        ) {
            pruneTouchCacheIfNeeded(now)
            lastTouchByPath[path] = now
        }

        internal fun touchCacheSize(): Int = lastTouchByPath.size

        internal fun clearTouchCache() {
            lastTouchByPath.clear()
        }

        private fun pruneTouchCacheIfNeeded(now: Long) {
            if (lastTouchByPath.size < MAX_TOUCH_CACHE_ENTRIES) return
            lastTouchByPath.entries.removeIf { now - it.value >= TOUCH_INTERVAL_MS }
            if (lastTouchByPath.size >= MAX_TOUCH_CACHE_ENTRIES) {
                lastTouchByPath.clear()
            }
        }

        private val CACHE_CONTROL_FORCE_NETWORK_NO_CACHE =
            CacheControl
                .Builder()
                .noCache()
                .noStore()
                .build()
        private val CACHE_CONTROL_NO_NETWORK_NO_CACHE =
            CacheControl
                .Builder()
                .noCache()
                .onlyIfCached()
                .build()
    }
}

fun ImageRequest.Builder.useCustomCover(value: Boolean) =
    apply {
        extras[MangaCoverFetcher.useCustomCoverKey] = value
    }
