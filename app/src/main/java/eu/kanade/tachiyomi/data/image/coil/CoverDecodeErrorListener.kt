package eu.kanade.tachiyomi.data.image.coil

import coil3.EventListener
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.util.system.launchIO
import okio.Path
import timber.log.Timber
import uy.kohesive.injekt.injectLazy

/**
 * Makes a cover that fails to decode not stick.
 *
 * [MangaCoverFetcher] persists covers to the [CoverCache] (library/online covers) or Coil's disk
 * cache and serves them from there on every later load. If the persisted bytes are corrupt
 * (truncated download, garbage with a valid header...), every load fails in the decoder, and
 * nothing ever replaced the file except the manga details page force-refreshing the cover. Here,
 * when a manga cover request fails *after* its data was fetched (i.e. while decoding), the cached
 * copy it was decoded from is deleted, so the next bind fetches it from the network again.
 */
class CoverDecodeErrorListener(
    private val diskCacheLazy: Lazy<DiskCache>,
) : EventListener() {
    private val coverCache: CoverCache by injectLazy()

    private var fetchedFile: Path? = null
    private var diskCacheKey: String? = null
    private var decoding = false

    override fun fetchEnd(
        request: ImageRequest,
        fetcher: Fetcher,
        options: Options,
        result: FetchResult?,
    ) {
        val source = (result as? SourceFetchResult)?.source ?: return
        fetchedFile = runCatching { source.fileOrNull() }.getOrNull()
        diskCacheKey = (request.data as? Manga)?.let { MangaCoverKeyer().key(it, options) }
        decoding = true
    }

    override fun decodeStart(
        request: ImageRequest,
        decoder: Decoder,
        options: Options,
    ) {
        decoding = true
    }

    override fun decodeEnd(
        request: ImageRequest,
        decoder: Decoder,
        options: Options,
        result: DecodeResult?,
    ) {
        decoding = false
    }

    override fun onError(
        request: ImageRequest,
        result: ErrorResult,
    ) {
        if (!decoding) return
        decoding = false
        // Running out of memory says nothing about the file, keep it
        if (result.throwable is OutOfMemoryError) return
        val path = fetchedFile ?: return
        val key = diskCacheKey
        launchIO {
            try {
                val file = path.toFile()
                val deleted =
                    coverCache.deleteCachedCoverFile(file) ||
                        // Otherwise it came from Coil's disk cache (or wasn't a cached copy at
                        // all, e.g. a custom cover, in which case this is a harmless no-op).
                        (key != null && diskCacheLazy.value.remove(key))
                if (deleted) {
                    Timber.w(result.throwable, "Removed cover that failed to decode: ${file.name}")
                }
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
    }

    class Factory(
        private val diskCacheLazy: Lazy<DiskCache>,
    ) : EventListener.Factory {
        override fun create(request: ImageRequest): EventListener =
            if (request.data is Manga) CoverDecodeErrorListener(diskCacheLazy) else EventListener.NONE
    }
}
