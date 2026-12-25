package app.akaread.data.download

import android.content.Context
import androidx.core.content.edit
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.toAppModel
import app.akaread.data.download.model.Download
import app.akaread.di.fromAppGraph
import app.akaread.source.SourceManager
import app.akaread.util.chapter.isAccessible
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicInteger

/**
 * This class is used to persist active downloads across application restarts.
 *
 * @param context the application context.
 */
class DownloadStore(
    context: Context,
    private val sourceManager: SourceManager,
) {
    /**
     * Preference file where active downloads are stored.
     */
    private val preferences = context.getSharedPreferences("active_downloads", Context.MODE_PRIVATE)

    private val json: Json by fromAppGraph { it.json }
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    /**
     * Counter used to keep the queue order.
     */
    private val counter = AtomicInteger(0)

    /**
     * Adds a list of downloads to the store.
     *
     * @param downloads the list of downloads to add.
     */
    fun addAll(downloads: List<Download>) {
        preferences.edit {
            downloads.forEach { download ->
                val key = getKey(download) ?: return@forEach
                val serialized = serialize(download) ?: return@forEach
                putString(key, serialized)
            }
        }
    }

    /**
     * Removes a download from the store.
     *
     * @param download the download to remove.
     */
    fun remove(download: Download) {
        val key = getKey(download) ?: return
        preferences.edit {
            remove(key)
        }
    }

    /**
     * Removes all the downloads from the store.
     */
    fun clear() {
        preferences.edit {
            clear()
        }
    }

    /**
     * Returns the preference's key for the given download.
     *
     * @param download the download.
     */
    private fun getKey(download: Download): String? = download.chapter.id?.toString()

    /**
     * Returns the list of downloads to restore. It should be called in a background thread.
     */
    fun restore(): List<Download> {
        val plan =
            planDownloadStoreRestore(
                rawEntries = preferences.all,
                deserialize = ::deserialize,
                getMangas = { mangaIds ->
                    runBlocking {
                        mangaIds
                            .chunked(SQLITE_BATCH_SIZE)
                            .flatMap { chunk -> db.roomDb.mangaDao().getByIds(chunk) }
                    }.mapNotNull { entity ->
                        val manga = entity.toAppModel()
                        manga.id?.let { it to manga }
                    }.toMap()
                },
                getChapters = { mangaIds, chapterIds ->
                    if (chapterIds.size <= SMALL_RESTORE_POINT_LOOKUP_LIMIT) {
                        chapterIds.mapNotNull { id ->
                            db.getChapter(id).executeAsBlocking()?.let { id to it }
                        }.toMap()
                    } else {
                        val wantedIds = chapterIds.toHashSet()
                        db
                            .getChapters(mangaIds)
                            .executeAsBlocking()
                            .mapNotNull { chapter ->
                                val id = chapter.id
                                if (id != null && id in wantedIds) id to chapter else null
                            }.toMap()
                    }
                },
                getSource = { manga -> sourceManager.get(manga.source) as? HttpSource },
                createDownload = { source, manga, chapter -> Download(source, manga, chapter) },
                isChapterAccessible = { chapter -> chapter.isAccessible() },
            )

        if (plan.keysToRemove.isNotEmpty()) {
            preferences.edit {
                plan.keysToRemove.forEach { remove(it) }
            }
        }
        counter.accumulateAndGet(plan.nextCounter, ::maxOf)
        return plan.restored
    }

    /**
     * Converts a download to a string.
     *
     * @param download the download to serialize.
     */
    private fun serialize(download: Download): String? {
        val mangaId = download.manga.id ?: return null
        val chapterId = download.chapter.id ?: return null
        val obj = DownloadObject(mangaId, chapterId, counter.getAndIncrement())
        return json.encodeToString(obj)
    }

    /**
     * Restore a download from a string.
     *
     * @param string the download as string.
     */
    private fun deserialize(string: String): DownloadObject? =
        try {
            json.decodeFromString<DownloadObject>(string)
        } catch (e: Exception) {
            null
        }

    /**
     * Class used for download serialization
     *
     * @param mangaId the id of the manga.
     * @param chapterId the id of the chapter.
     * @param order the order of the download in the queue.
     */
    @Serializable
    data class DownloadObject(
        val mangaId: Long,
        val chapterId: Long,
        val order: Int,
    )
}

internal const val SMALL_RESTORE_POINT_LOOKUP_LIMIT = 4

internal data class DownloadStoreRestorePlan<D>(
    val restored: List<D>,
    val keysToRemove: List<String>,
    val nextCounter: Int,
)

internal fun <M, C, S, D> planDownloadStoreRestore(
    rawEntries: Map<String, Any?>,
    deserialize: (String) -> DownloadStore.DownloadObject?,
    getManga: (Long) -> M?,
    getChapter: (Long) -> C?,
    getSource: (M) -> S?,
    createDownload: (S, M, C) -> D,
    isChapterAccessible: (C) -> Boolean = { true },
): DownloadStoreRestorePlan<D> =
    planDownloadStoreRestore(
        rawEntries = rawEntries,
        deserialize = deserialize,
        getMangas = { ids -> ids.mapNotNull { id -> getManga(id)?.let { id to it } }.toMap() },
        getChapters = { _, chapterIds -> chapterIds.mapNotNull { id -> getChapter(id)?.let { id to it } }.toMap() },
        getSource = getSource,
        createDownload = createDownload,
        isChapterAccessible = isChapterAccessible,
    )

internal fun <M, C, S, D> planDownloadStoreRestore(
    rawEntries: Map<String, Any?>,
    deserialize: (String) -> DownloadStore.DownloadObject?,
    getMangas: (List<Long>) -> Map<Long, M>,
    getChapters: (mangaIds: List<Long>, chapterIds: List<Long>) -> Map<Long, C>,
    getSource: (M) -> S?,
    createDownload: (S, M, C) -> D,
    isChapterAccessible: (C) -> Boolean = { true },
): DownloadStoreRestorePlan<D> {
    if (rawEntries.isEmpty()) {
        return DownloadStoreRestorePlan(emptyList(), emptyList(), 0)
    }

    val keysToRemove = mutableListOf<String>()
    val validEntries = mutableListOf<Pair<String, DownloadStore.DownloadObject>>()
    for ((key, value) in rawEntries) {
        val raw = value as? String
        val obj = raw?.let(deserialize)
        if (obj == null) {
            keysToRemove.add(key)
        } else {
            validEntries.add(key to obj)
        }
    }
    if (validEntries.isEmpty()) {
        return DownloadStoreRestorePlan(emptyList(), keysToRemove, 0)
    }
    validEntries.sortBy { it.second.order }

    val distinctMangaIds = validEntries.map { it.second.mangaId }.distinct()
    val mangasById = getMangas(distinctMangaIds)

    val survivingMangaIds = LinkedHashSet<Long>()
    val survivingChapterIds = LinkedHashSet<Long>()
    for ((_, obj) in validEntries) {
        if (obj.mangaId in mangasById) {
            survivingMangaIds.add(obj.mangaId)
            survivingChapterIds.add(obj.chapterId)
        }
    }
    val chaptersById =
        if (survivingChapterIds.isEmpty()) {
            emptyMap()
        } else {
            getChapters(survivingMangaIds.toList(), survivingChapterIds.toList())
        }

    val restored = mutableListOf<D>()
    var nextCounter = 0
    for ((key, obj) in validEntries) {
        val manga = mangasById[obj.mangaId]
        if (manga == null) {
            keysToRemove.add(key)
            continue
        }
        val chapter = chaptersById[obj.chapterId]
        if (chapter == null || !isChapterAccessible(chapter)) {
            keysToRemove.add(key)
            continue
        }
        val source = getSource(manga)
        if (source == null) {
            nextCounter = maxOf(nextCounter, obj.order + 1)
            continue
        }
        restored.add(createDownload(source, manga, chapter))
        nextCounter = maxOf(nextCounter, obj.order + 1)
    }

    return DownloadStoreRestorePlan(
        restored = restored,
        keysToRemove = keysToRemove,
        nextCounter = nextCounter,
    )
}
