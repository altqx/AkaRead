package app.akaread.data.cache

import android.content.Context
import app.akaread.data.database.models.Chapter
import app.akaread.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.Response
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.IOException

class ChapterCache(
    context: Context,
    json: Json = Injekt.get(),
    preferences: PreferencesHelper = Injekt.get(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    companion object {
        const val PARAMETER_CACHE_DIRECTORY = ChapterDiskCache.PARAMETER_CACHE_DIRECTORY
        const val PARAMETER_APP_VERSION = ChapterDiskCache.PARAMETER_APP_VERSION
        const val PARAMETER_VALUE_COUNT = ChapterDiskCache.PARAMETER_VALUE_COUNT
        const val PARAMETER_CACHE_SIZE = ChapterDiskCache.PARAMETER_CACHE_SIZE
    }

    private val delegate =
        ChapterDiskCache(
            context = context,
            json = json,
            initialPreloadSize = preferences.preloadSize().get(),
            preloadSizeChanges = preferences.preloadSize().asFlow(),
            scope = scope,
        )

    val cacheDir: File
        get() = delegate.cacheDir

    val readableSize: String
        get() = delegate.readableSize

    fun clear(): Int = delegate.clear()

    fun removeFileFromCache(file: String): Boolean = delegate.removeFileFromCache(file)

    fun getPageListFromCache(chapter: Chapter): List<Page> = delegate.getPageListFromCache(getKey(chapter))

    fun putPageListToCache(
        chapter: Chapter,
        pages: List<Page>,
    ) {
        delegate.putPageListToCache(getKey(chapter), pages)
    }

    fun isImageInCache(imageUrl: String): Boolean = delegate.isImageInCache(imageUrl)

    fun getImageFile(imageUrl: String): File = delegate.getImageFile(imageUrl)

    @Throws(IOException::class)
    fun putImageToCache(
        imageUrl: String,
        response: Response,
    ) {
        response.body.use { body ->
            delegate.putImageToCache(imageUrl, body.source())
        }
    }

    private fun getKey(chapter: Chapter): String = "${chapter.manga_id}${chapter.url}"
}
