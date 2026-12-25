package app.akaread.util.manga

import android.graphics.BitmapFactory
import android.os.Process
import androidx.annotation.ColorInt
import androidx.palette.graphics.Palette
import app.akaread.data.database.models.Manga
import app.akaread.data.image.coil.getBestColor
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Object that holds info about a covers size ratio + dominant colors */
object MangaCoverMetadata {
    @Volatile
    private var coverRatioMap = ConcurrentHashMap<Long, Float>()
    @Volatile
    private var coverColorMap = ConcurrentHashMap<Long, Pair<Int, Int>>()
    @Volatile
    private var vibrantCoverColorMap = ConcurrentHashMap<Long, Int>()
    private val dirty = AtomicBoolean(false)
    private val preferences by fromAppGraph { it.preferencesHelper }
    private val coverCache by fromAppGraph { it.coverCache }

    /**
     * Decoding a cover and running a palette over it is CPU work. The old per-fetcher scope ran it
     * on Dispatchers.IO, which is normal thread priority - fine when nothing else is happening, but
     * it competes evenly with the UI thread for CPU while scrolling. A background-priority thread
     * gets the OS to give it less of a share under that contention, without needing to be idle.
     */
    private val metadataScope =
        CoroutineScope(
            SupervisorJob() +
                Executors
                    .newSingleThreadExecutor { runnable ->
                        Thread {
                            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                            runnable.run()
                        }.apply { name = "cover-metadata" }
                    }.asCoroutineDispatcher(),
        )

    fun load() {
        loadFrom(
            ratios = preferences.coverRatios().get(),
            colors = preferences.coverColors().get(),
        )
    }

    internal fun loadFrom(
        ratios: Set<String>,
        colors: Set<String>,
    ) {
        coverRatioMap = parseCoverRatios(ratios)
        val (dominant, vibrant) = parseCoverColors(colors)
        coverColorMap = dominant
        vibrantCoverColorMap = vibrant
        dirty.set(false)
    }

    fun setRatioAndColors(
        manga: Manga,
        ogFile: File? = null,
        force: Boolean = false,
    ) {
        if (manga.id == null) return
        if (!manga.favorite) {
            remove(manga)
        }
        if (manga.vibrantCoverColor != null && !manga.favorite) return
        if (!force && hasCompleteMetadata(manga)) {
            return
        }
        val file = ogFile ?: coverCache.getCustomCoverFile(manga).takeIf { it.exists() } ?: coverCache.getCoverFile(manga)
        if (file.exists()) {
            val options = BitmapFactory.Options()
            val hasVibrantColor = if (manga.favorite) manga.vibrantCoverColor != null else true
            if (manga.dominantCoverColors != null && hasVibrantColor && !force) {
                options.inJustDecodeBounds = true
            } else {
                options.inSampleSize = 4
            }
            val bitmap = BitmapFactory.decodeFile(file.path, options)
            if (bitmap != null) {
                try {
                    val palette = Palette.from(bitmap).generate()
                    if (manga.favorite) {
                        palette.dominantSwatch?.let { swatch ->
                            manga.dominantCoverColors = swatch.rgb to swatch.titleTextColor
                        }
                    }
                    palette.getBestColor()?.let { manga.vibrantCoverColor = it }
                } finally {
                    bitmap.recycle()
                }
            }
            if (manga.favorite && options.outWidth > 0 && options.outHeight > 0) {
                addCoverRatio(manga, options.outWidth / options.outHeight.toFloat())
            }
        }
    }

    /** Queues [setRatioAndColors] onto the background-priority thread above. */
    fun setRatioAndColorsAsync(
        manga: Manga,
        ogFile: File? = null,
        force: Boolean = false,
    ) {
        metadataScope.launch {
            runCatching {
                setRatioAndColors(manga, ogFile, force)
            }
        }
    }

    fun hasCompleteMetadata(manga: Manga): Boolean {
        val id = manga.id ?: return false
        return manga.favorite &&
            coverRatioMap.containsKey(id) &&
            coverColorMap.containsKey(id) &&
            vibrantCoverColorMap.containsKey(id)
    }

    fun remove(manga: Manga) {
        val id = manga.id ?: return
        val removedRatio = coverRatioMap.remove(id) != null
        val removedColor = coverColorMap.remove(id) != null
        val removedVibrant = vibrantCoverColorMap.remove(id) != null
        if (removedRatio || removedColor || removedVibrant) {
            dirty.set(true)
        }
    }

    fun addCoverRatio(
        manga: Manga,
        ratio: Float,
    ) {
        val id = manga.id ?: return
        if (coverRatioMap.put(id, ratio) != ratio) {
            dirty.set(true)
        }
    }

    fun addCoverColor(
        manga: Manga,
        @ColorInt color: Int,
        @ColorInt textColor: Int,
    ) {
        val id = manga.id ?: return
        val next = color to textColor
        if (coverColorMap.put(id, next) != next) {
            dirty.set(true)
        }
    }

    fun getColors(manga: Manga): Pair<Int, Int>? = manga.id?.let { coverColorMap[it] }

    fun getRatio(manga: Manga): Float? = manga.id?.let { coverRatioMap[it] }

    fun getVibrantColor(manga: Manga): Int? = manga.id?.let { vibrantCoverColorMap[it] }

    fun setVibrantColor(
        manga: Manga,
        @ColorInt color: Int?,
    ) {
        val id = manga.id ?: return
        val changed =
            if (color == null) {
                vibrantCoverColorMap.remove(id) != null
            } else {
                vibrantCoverColorMap.put(id, color) != color
            }
        if (changed) {
            dirty.set(true)
        }
    }

    fun savePrefs() {
        if (!dirty.compareAndSet(true, false)) return
        metadataScope.launch {
            runCatching {
                val (ratios, colors) = snapshotPrefs()
                preferences.coverRatios().set(ratios)
                preferences.coverColors().set(colors)
            }.onFailure {
                dirty.set(true)
            }
        }
    }

    internal fun savePrefsIfDirty(persist: (ratios: Set<String>, colors: Set<String>) -> Unit): Boolean {
        if (!dirty.compareAndSet(true, false)) return false
        try {
            val (ratios, colors) = snapshotPrefs()
            persist(ratios, colors)
            return true
        } catch (t: Throwable) {
            dirty.set(true)
            throw t
        }
    }

    internal fun isDirtyForTest(): Boolean = dirty.get()

    internal fun snapshotPrefs(): Pair<Set<String>, Set<String>> {
        val ratios = serializeCoverRatios(coverRatioMap.toMap())
        val colors = serializeCoverColors(coverColorMap.toMap(), vibrantCoverColorMap.toMap())
        return ratios to colors
    }

    internal fun clearForTest() {
        coverRatioMap = ConcurrentHashMap()
        coverColorMap = ConcurrentHashMap()
        vibrantCoverColorMap = ConcurrentHashMap()
        dirty.set(false)
    }

    internal fun parseCoverRatios(ratios: Set<String>): ConcurrentHashMap<Long, Float> {
        val map = ConcurrentHashMap<Long, Float>(ratios.size)
        for (entry in ratios) {
            val splits = entry.split("|")
            val id = splits.firstOrNull()?.toLongOrNull()
            val ratio = splits.lastOrNull()?.toFloatOrNull()
            if (id != null && ratio != null) {
                map[id] = ratio
            }
        }
        return map
    }

    internal fun parseCoverColors(
        colors: Set<String>,
    ): Pair<ConcurrentHashMap<Long, Pair<Int, Int>>, ConcurrentHashMap<Long, Int>> {
        val dominant = ConcurrentHashMap<Long, Pair<Int, Int>>(colors.size)
        val vibrant = ConcurrentHashMap<Long, Int>(colors.size)
        for (entry in colors) {
            val splits = entry.split("|")
            val id = splits.firstOrNull()?.toLongOrNull() ?: continue
            val color = splits.getOrNull(1)?.toIntOrNull()
            val textColor = splits.getOrNull(2)?.toIntOrNull()
            if (color != null) {
                dominant[id] = color to (textColor ?: 0)
            }
            val vibrantColor = splits.getOrNull(3)?.toIntOrNull()
            if (vibrantColor != null) {
                vibrant[id] = vibrantColor
            }
        }
        return dominant to vibrant
    }

    internal fun serializeCoverRatios(ratios: Map<Long, Float>): Set<String> =
        ratios.entries.mapTo(LinkedHashSet(ratios.size)) { "${it.key}|${it.value}" }

    internal fun serializeCoverColors(
        colors: Map<Long, Pair<Int, Int>>,
        vibrantColors: Map<Long, Int>,
    ): Set<String> {
        val result = LinkedHashSet<String>(colors.size)
        for ((id, dominant) in colors) {
            val vibrant = vibrantColors[id]
            result.add(
                if (vibrant != null) {
                    "$id|${dominant.first}|${dominant.second}|$vibrant"
                } else {
                    "$id|${dominant.first}|${dominant.second}"
                },
            )
        }
        return result
    }
}
