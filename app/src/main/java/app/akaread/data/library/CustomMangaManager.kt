package app.akaread.data.library

import android.content.Context
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

class CustomMangaManager private constructor(
    private val editJsonProvider: () -> File,
    private val ioScope: CoroutineScope,
    preload: Boolean,
) {
    constructor(context: Context) : this(
        editJsonProvider = { File(context.getExternalFilesDir(null), "edits.json") },
        ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        preload = true,
    )

    internal constructor(
        editFile: File,
        ioScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        preload: Boolean = false,
    ) : this(
        editJsonProvider = { editFile },
        ioScope = ioScope,
        preload = preload,
    )

    private val editJson: File by lazy { editJsonProvider() }
    private val lock = Any()

    private val mutableMangaMap = mutableMapOf<Long, Manga>()

    @Volatile
    private var customMangaMap: Map<Long, Manga> = emptyMap()

    @Volatile
    private var loaded = false

    private var pendingSaveSnapshot: List<MangaJson>? = null
    private var saveJob: Job? = null

    init {
        if (preload) {
            ioScope.launch { ensureLoaded() }
        }
    }

    companion object {
        fun Manga.toJson(): MangaJson =
            MangaJson(
                id!!,
                title,
                author,
                artist,
                description,
                genre?.split(", ")?.toTypedArray(),
                status.takeUnless { it == -1 },
            )
    }

    fun getManga(manga: Manga): Manga? {
        ensureLoaded()
        return customMangaMap[manga.id]
    }

    fun saveMangaInfo(manga: MangaJson) {
        synchronized(lock) {
            ensureLoadedLocked()
            updateMangaInfoLocked(manga)
            customMangaMap = mutableMangaMap.toMap()
            enqueueSaveLocked()
        }
    }

    fun saveMangaInfo(mangas: List<MangaJson>) {
        if (mangas.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked()
            mangas.forEach(::updateMangaInfoLocked)
            customMangaMap = mutableMangaMap.toMap()
            enqueueSaveLocked()
        }
    }

    fun saveMangaInfos(mangas: List<MangaJson>) = saveMangaInfo(mangas)

    internal suspend fun awaitPendingSaves() {
        while (true) {
            val job = synchronized(lock) { saveJob } ?: return
            job.join()
        }
    }

    fun getCustomInfo(manga: Manga): MangaJson? {
        ensureLoaded()
        val custom = customMangaMap[manga.id] ?: return null
        return MangaJson(
            id = manga.id,
            title = custom.title.takeUnless { it.isBlank() },
            author = custom.author,
            artist = custom.artist,
            description = custom.description,
            genre = custom.genres.takeIf { it.isNotEmpty() }?.toTypedArray(),
            status = custom.status.takeUnless { it == -1 },
        )
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            ensureLoadedLocked()
        }
    }

    private fun ensureLoadedLocked() {
        if (loaded) return
        fetchCustomDataLocked()
        loaded = true
    }

    private fun fetchCustomDataLocked() {
        val file = editJson
        if (!file.exists() || !file.isFile) return

        val json =
            try {
                Json.decodeFromString<MangaList>(file.bufferedReader().use { it.readText() })
            } catch (_: Exception) {
                null
            } ?: return

        val mangasJson = json.mangas ?: return
        mutableMangaMap.clear()
        mangasJson.forEach { mangaObject ->
            val id = mangaObject.id ?: return@forEach
            mutableMangaMap[id] = mangaObject.toManga()
        }
        customMangaMap = mutableMangaMap.toMap()
    }

    private fun updateMangaInfoLocked(manga: MangaJson) {
        val mangaId = manga.id ?: return
        if (manga.title == null &&
            manga.author == null &&
            manga.artist == null &&
            manga.description == null &&
            manga.genre == null &&
            (manga.status ?: -1) == -1
        ) {
            mutableMangaMap.remove(mangaId)
        } else {
            mutableMangaMap[mangaId] = manga.toManga()
        }
    }

    private fun enqueueSaveLocked() {
        pendingSaveSnapshot = mutableMangaMap.values.map { it.toJson() }
        if (saveJob?.isActive == true) return
        saveJob =
            ioScope.launch {
                while (true) {
                    val snapshot =
                        synchronized(lock) {
                            val next = pendingSaveSnapshot
                            pendingSaveSnapshot = null
                            if (next == null) {
                                saveJob = null
                            }
                            next
                        } ?: break
                    writeCustomInfoAtomically(snapshot)
                }
            }
    }

    private fun writeCustomInfoAtomically(jsonElements: List<MangaJson>) {
        val file = editJson
        val tmpFile = File(file.parentFile, "${file.name}.tmp")
        if (jsonElements.isEmpty()) {
            tmpFile.delete()
            file.delete()
            return
        }
        val payload = Json.encodeToString(MangaList(jsonElements))
        file.parentFile?.mkdirs()
        try {
            tmpFile.writeText(payload)
            if (!tmpFile.renameTo(file)) {
                file.delete()
                if (!tmpFile.renameTo(file)) {
                    file.writeText(payload)
                    tmpFile.delete()
                }
            }
        } catch (e: Exception) {
            tmpFile.delete()
            Timber.e(e, "Failed to save custom manga edits")
        }
    }

    @Serializable
    data class MangaList(
        val mangas: List<MangaJson>? = null,
    )

    @Serializable
    data class MangaJson(
        var id: Long? = null,
        val title: String? = null,
        val author: String? = null,
        val artist: String? = null,
        val description: String? = null,
        val genre: Array<String>? = null,
        val status: Int? = null,
    ) {
        fun toManga() =
            MangaImpl().apply {
                id = this@MangaJson.id
                title = this@MangaJson.title ?: ""
                author = this@MangaJson.author
                artist = this@MangaJson.artist
                description = this@MangaJson.description
                genre = this@MangaJson.genre?.joinToString(", ")
                status = this@MangaJson.status ?: -1
            }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as MangaJson
            if (id != other.id) return false
            return true
        }

        override fun hashCode(): Int = id.hashCode()
    }
}
