package app.akaread.data.image.coil

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.core.content.getSystemService
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import eu.kanade.tachiyomi.network.NetworkHelper
import app.akaread.di.AppGraph

class CoilSetup(
    context: Context,
) {
    init {
        SingletonImageLoader.setSafe {
            val callFactoryInit = { AppGraph.get().networkHelper.client }
            val diskCacheInit = { CoilDiskCache.get(context) }
            ImageLoader
                .Builder(context)
                .apply {
                    components {
                        add(OkHttpNetworkFetcherFactory(callFactoryInit))
                        add(AkaImageDecoder.Factory())
                        add(MangaCoverFetcher.Factory(lazy(callFactoryInit), lazy(diskCacheInit)))
                        add(MangaCoverKeyer())
                        add(SourceImageFetcher.Factory(lazy(callFactoryInit), lazy(diskCacheInit)))
                        add(SourceImageKeyer())
                    }
                    diskCache(diskCacheInit)
                    eventListenerFactory(CoverDecodeErrorListener.Factory(lazy(diskCacheInit)))
                    memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
                    crossfade(true)
                    allowRgb565(context.getSystemService<ActivityManager>()!!.isLowRamDevice)
                    // Android 8.0/8.1 crash when a hardware bitmap is drawn to the software
                    // https://github.com/coil-kt/coil/issues/159
                    allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                }.build()
        }
    }
}

/**
 * Direct copy of Coil's internal SingletonDiskCache so that [MangaCoverFetcher] can access it.
 */
internal object CoilDiskCache {
    private const val FOLDER_NAME = "image_cache"
    private var instance: DiskCache? = null

    @Synchronized
    fun get(context: Context): DiskCache =
        instance ?: run {
            val safeCacheDir = context.cacheDir.apply { mkdirs() }
            // Create the singleton disk cache instance.
            DiskCache
                .Builder()
                .directory(safeCacheDir.resolve(FOLDER_NAME))
                .build()
                .also { instance = it }
        }
}
