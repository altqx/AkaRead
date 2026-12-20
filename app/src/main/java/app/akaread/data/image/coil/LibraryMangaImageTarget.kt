package app.akaread.data.image.coil

import android.content.Context
import android.widget.ImageView
import androidx.palette.graphics.Palette
import coil3.Image
import coil3.ImageLoader
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.target.ImageViewTarget
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.models.Manga
import app.akaread.util.storage.DiskUtil
import app.akaread.util.system.launchIO
import app.akaread.di.fromAppGraph

open class LibraryMangaImageTarget(
    override val view: ImageView,
    val manga: Manga,
) : ImageViewTarget(view) {
    override fun onError(error: Image?) {
        super.onError(error)
        checkForCorruptedCover(view.context, manga)
    }
}

/**
 * A load failing for a favorite manga usually means its cached cover file is corrupted, so remove
 * it and let the next load re-fetch it. Shared by every target that loads a manga's cover, not
 * just [LibraryMangaImageTarget].
 */
fun checkForCorruptedCover(
    context: Context,
    manga: Manga,
) {
    if (!manga.favorite) return
    val coverCache: CoverCache by fromAppGraph { it.coverCache }
    launchIO {
        coverCache.deleteCorruptCover(manga)
    }
}

@JvmSynthetic
inline fun ImageView.loadManga(
    manga: Manga,
    imageLoader: ImageLoader = context.imageLoader,
    builder: ImageRequest.Builder.() -> Unit = {},
): Disposable {
    val request =
        ImageRequest
            .Builder(context)
            .data(manga)
            .target(LibraryMangaImageTarget(this, manga))
            .apply(builder)
            .memoryCacheKey(manga.key())
            .build()
    return imageLoader.enqueue(request)
}

/** Drops this manga's cover from the shared memory cache entry every loader reads from. */
fun ImageLoader.removeCoverFromMemory(manga: Manga) {
    val cache = memoryCache ?: return
    val thumbnailUrl = manga.thumbnail_url?.takeIf { it.isNotBlank() }
    val keysToRemove =
        buildSet {
            add(manga.key())
            if (thumbnailUrl != null) {
                add(DiskUtil.hashKeyForDisk(thumbnailUrl))
                add(thumbnailUrl)
            }
        }
    cache.keys
        .filter { it.key in keysToRemove }
        .forEach { cache.remove(it) }
}

fun Palette.getBestColor(defaultColor: Int) = getBestColor() ?: defaultColor

fun Palette.getBestColor(): Int? {
    val vibPopulation = vibrantSwatch?.population ?: -1
    val domLum = dominantSwatch?.hsl?.get(2) ?: -1f
    val mutedPopulation = mutedSwatch?.population ?: -1
    val mutedSaturationLimit = if (mutedPopulation > vibPopulation * 3f) 0.1f else 0.25f
    return when {
        (dominantSwatch?.hsl?.get(1) ?: 0f) >= .25f &&
            domLum <= .8f &&
            domLum > .2f -> dominantSwatch?.rgb
        vibPopulation >= mutedPopulation * 0.75f -> vibrantSwatch?.rgb
        mutedPopulation > vibPopulation * 1.5f &&
            (mutedSwatch?.hsl?.get(1) ?: 0f) > mutedSaturationLimit -> mutedSwatch?.rgb
        else ->
            arrayListOf(vibrantSwatch, lightVibrantSwatch, darkVibrantSwatch)
                .maxByOrNull {
                    if (it === vibrantSwatch) (it?.population ?: -1) * 3 else it?.population ?: -1
                }?.rgb
    }
}
