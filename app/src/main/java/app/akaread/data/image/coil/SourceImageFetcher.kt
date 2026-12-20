package app.akaread.data.image.coil

import app.akaread.di.fromAppGraph
import app.akaread.source.SourceManager
import app.akaread.util.storage.DiskUtil
import app.akaread.util.system.ImageUtil
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.Options
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Headers
import okhttp3.Request
import okhttp3.Response
import okio.Path.Companion.toOkioPath
import timber.log.Timber
import java.io.File
import java.io.IOException

class SourceImageKeyer : Keyer<SourceImage> {
    override fun key(
        data: SourceImage,
        options: Options,
    ): String? = keyFor(data)

    companion object {
        fun keyFor(data: SourceImage): String? {
            if (data.url.isBlank()) return null
            return "src-img:${data.sourceId}:${DiskUtil.hashKeyForDisk(data.url)}"
        }
    }
}

class SourceImageFetcher(
    private val data: SourceImage,
    private val options: Options,
    private val callFactoryLazy: Lazy<Call.Factory>,
    private val diskCacheLazy: Lazy<DiskCache?>,
    private val sourceManager: SourceManager,
) : Fetcher {
    private val diskCacheKey: String? by lazy { options.diskCacheKey ?: SourceImageKeyer.keyFor(data) }
    private var cachedCopyWasCorrupt = false

    override suspend fun fetch(): FetchResult {
        val url = data.url
        return when (resolveResourceType(url)) {
            Type.URL -> httpLoader(url)
            Type.File -> fileLoader(File(url.removePrefix("file://")))
            null -> error("Invalid image")
        }
    }

    private suspend fun httpLoader(url: String): FetchResult {
        var snapshot = readFromDiskCache()
        if (snapshot != null && snapshot.data.toFile().length() <= 0L) {
            runCatching { snapshot.close() }
            snapshot = null
            diskCacheKey?.let { diskCacheLazy.value?.remove(it) }
            cachedCopyWasCorrupt = true
        }
        try {
            if (snapshot != null) {
                return SourceFetchResult(
                    source = snapshot.toImageSource(),
                    mimeType = "image/*",
                    dataSource = DataSource.DISK,
                )
            }

            val response = executeNetworkRequest(url)
            val responseBody = response.body
            try {
                check(isImageResponse(response)) { "Source image response is not an image" }
                val mimeType =
                    responseBody
                        .contentType()
                        ?.takeIf { it.type == "image" }
                        ?.let { "${it.type}/${it.subtype}" }
                        ?: "image/*"

                snapshot = writeToDiskCache(response)
                if (snapshot != null) {
                    return SourceFetchResult(
                        source = snapshot.toImageSource(),
                        mimeType = mimeType,
                        dataSource = DataSource.NETWORK,
                    )
                }

                return SourceFetchResult(
                    source = ImageSource(source = responseBody.source(), fileSystem = options.fileSystem),
                    mimeType = mimeType,
                    dataSource = if (response.cacheResponse != null) DataSource.DISK else DataSource.NETWORK,
                )
            } catch (e: Exception) {
                runCatching { responseBody.close() }
                throw e
            }
        } catch (e: Exception) {
            runCatching { snapshot?.close() }
            throw e
        }
    }

    private suspend fun resolveSource(): HttpSource? {
        val resolved =
            sourceManager.get(data.sourceId) ?: run {
                if (!sourceManager.isLoaded) {
                    sourceManager.awaitLoaded()
                }
                sourceManager.get(data.sourceId)
            }
        return resolved as? HttpSource
    }

    private suspend fun executeNetworkRequest(url: String): Response {
        val source = resolveSource()
        val client =
            try {
                source?.client
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                Timber.w(t, "Failed to get client from source %d", data.sourceId)
                null
            } ?: callFactoryLazy.value

        val response = client.newCall(newRequest(url, source)).await()
        if (!response.isSuccessful || response.code == 304) {
            runCatching { response.body.close() }
            throw IOException("HTTP ${response.code}: ${response.message}")
        }
        return response
    }

    private fun newRequest(
        url: String,
        source: HttpSource?,
    ): Request {
        val headers =
            try {
                source?.headers
            } catch (t: Throwable) {
                if (t is VirtualMachineError && t !is StackOverflowError) throw t
                Timber.w(t, "Failed to get headers from source %d", data.sourceId)
                null
            } ?: options.httpHeaders.toOkHttpHeaders()

        val request =
            Request
                .Builder()
                .url(url)
                .headers(headers)

        val diskRead = options.diskCachePolicy.readEnabled
        val networkRead = options.networkCachePolicy.readEnabled
        when {
            cachedCopyWasCorrupt && networkRead -> {
                request.cacheControl(CacheControl.FORCE_NETWORK)
            }
            !networkRead && diskRead -> {
                request.cacheControl(CacheControl.FORCE_CACHE)
            }
            networkRead && !diskRead -> {
                request.cacheControl(
                    if (options.diskCachePolicy.writeEnabled) {
                        CacheControl.FORCE_NETWORK
                    } else {
                        CACHE_CONTROL_FORCE_NETWORK_NO_CACHE
                    },
                )
            }
            !networkRead && !diskRead -> {
                request.cacheControl(CACHE_CONTROL_NO_NETWORK_NO_CACHE)
            }
        }

        return request.build()
    }

    private fun readFromDiskCache(): DiskCache.Snapshot? =
        if (options.diskCachePolicy.readEnabled) {
            diskCacheKey?.let { diskCacheLazy.value?.openSnapshot(it) }
        } else {
            null
        }

    private fun writeToDiskCache(response: Response): DiskCache.Snapshot? {
        if (!options.diskCachePolicy.writeEnabled) return null
        val cacheKey = diskCacheKey ?: return null
        val diskCache = diskCacheLazy.value ?: return null
        val editor = diskCache.openEditor(cacheKey) ?: return null
        try {
            var bytesWritten = 0L
            response.body.use { body ->
                diskCache.fileSystem.write(editor.data) {
                    bytesWritten = body.source().readAll(this)
                }
            }
            if (bytesWritten <= 0L) {
                throw IOException("Empty source image response")
            }
            return editor.commitAndOpenSnapshot()
        } catch (e: Exception) {
            runCatching { editor.abort() }
            throw e
        }
    }

    private fun isImageResponse(response: Response): Boolean {
        val contentType = response.body.contentType()
        if (contentType?.type == "image") return true
        return try {
            ImageUtil.findImageType(response.peekBody(64).byteStream()) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun DiskCache.Snapshot.toImageSource(): ImageSource =
        ImageSource(
            file = data,
            fileSystem = diskCacheLazy.value?.fileSystem ?: options.fileSystem,
            diskCacheKey = diskCacheKey,
            closeable = this,
        )

    private fun fileLoader(file: File): FetchResult =
        SourceFetchResult(
            source = ImageSource(file = file.toOkioPath(), fileSystem = options.fileSystem, diskCacheKey = diskCacheKey),
            mimeType = "image/*",
            dataSource = DataSource.DISK,
        )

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

    private fun resolveResourceType(url: String?): Type? =
        when {
            url.isNullOrBlank() -> null
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> Type.URL
            url.startsWith("/") || url.startsWith("file://") -> Type.File
            else -> null
        }

    class Factory(
        private val callFactoryLazy: Lazy<Call.Factory>,
        private val diskCacheLazy: Lazy<DiskCache?>,
    ) : Fetcher.Factory<SourceImage> {
        private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

        override fun create(
            data: SourceImage,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher = SourceImageFetcher(data, options, callFactoryLazy, diskCacheLazy, sourceManager)
    }

    private enum class Type {
        File,
        URL,
    }

    companion object {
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
