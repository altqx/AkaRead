package app.akaread.data.database.models

import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.data.library.CustomMangaManager
import app.akaread.di.fromAppGraph
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.json.JsonObject

open class MangaImpl : Manga {
    override var id: Long? = null

    override var source: Long = -1

    override lateinit var url: String

    private val customMangaManager: CustomMangaManager by fromAppGraph { it.customMangaManager }

    override var title: String
        get() =
            if (favorite) {
                val customTitle = customMangaManager.getManga(this)?.title
                if (customTitle.isNullOrBlank()) ogTitle else customTitle
            } else {
                ogTitle
            }
        set(value) {
            ogTitle = value
        }

    override var author: String?
        get() = if (favorite) customMangaManager.getManga(this)?.author ?: ogAuthor else ogAuthor
        set(value) {
            ogAuthor = value
        }

    override var artist: String?
        get() = if (favorite) customMangaManager.getManga(this)?.artist ?: ogArtist else ogArtist
        set(value) {
            ogArtist = value
        }

    override var description: String?
        get() = if (favorite) customMangaManager.getManga(this)?.description ?: ogDesc else ogDesc
        set(value) {
            ogDesc = value
        }

    override var genre: String?
        get() = if (favorite) customMangaManager.getManga(this)?.genre ?: ogGenre else ogGenre
        set(value) {
            ogGenre = value
        }

    override var status: Int
        get() =
            if (favorite) {
                customMangaManager.getManga(this)?.status.takeIf { it != -1 }
                    ?: ogStatus
            } else {
                ogStatus
            }
        set(value) {
            ogStatus = value
        }

    override var thumbnail_url: String? = null

    override var favorite: Boolean = false

    override var last_update: Long = 0

    override var initialized: Boolean = false

    override var viewer_flags: Int = -1

    override var chapter_flags: Int = 0

    override var hide_title: Boolean = false

    override var date_added: Long = 0

    override var update_strategy: UpdateStrategy = UpdateStrategy.ALWAYS_UPDATE

    override var memo: JsonObject = JsonObject(emptyMap())

    override var filtered_scanlators: String? = null

    override var notes: String = ""

    override var fetch_interval: Int = 0

    override var next_update: Long = 0

    override var source_migrator_version: Int = 0

    override var altTitles: List<String> = emptyList()

    override var banner: String? = null

    override var language: String? = null

    override var originalLanguage: String? = null

    override var contentRating: SManga.ContentRating? = null

    override var rating: SManga.Rating? = null

    override var externalLinks: List<SManga.ExternalLink> = emptyList()

    override var extraInfo: List<SManga.ExtraInfo> = emptyList()

    override var trackers: Map<SManga.Tracker, String> = emptyMap()

    override var stats: SManga.Stats = SManga.Stats()

    override var readingMode: SManga.ReadingMode? = null

    lateinit var ogTitle: String
        private set
    var ogAuthor: String? = null
        private set
    var ogArtist: String? = null
        private set
    var ogDesc: String? = null
        private set
    var ogGenre: String? = null
        private set
    var ogStatus: Int = 0
        private set

    override val originalTitle: String
        get() = ogTitle

    override val originalAuthor: String?
        get() = ogAuthor

    override val originalArtist: String?
        get() = ogArtist

    override val originalDescription: String?
        get() = ogDesc

    override val originalGenre: String?
        get() = ogGenre

    override val originalStatus: Int
        get() = ogStatus

    override fun copyFrom(other: SManga) {
        copyFrom(other, updateTitle = true)
    }

    fun copyFrom(
        other: SManga,
        updateTitle: Boolean,
    ) {
        val otherTitle =
            when {
                other is MangaImpl && other::ogTitle.isInitialized -> other.ogTitle
                other is MangaImpl -> null
                else ->
                    try {
                        other.originalTitle
                    } catch (_: UninitializedPropertyAccessException) {
                        null
                    }
            }
        if (updateTitle && !otherTitle.isNullOrBlank() && otherTitle != ogTitle) {
            val oldTitle = ogTitle
            title = otherTitle
            val db: DownloadManager by fromAppGraph { it.downloadManager }
            val provider = DownloadProvider(db.context)
            provider.renameMangaFolder(oldTitle, ogTitle, source)
        }
        if (viewer_flags == -1 && other is Manga && other.viewer_flags != -1) {
            viewer_flags = other.viewer_flags
        }
        super.copyFrom(other)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false

        val manga = other as MangaImpl
        val hasUrl = ::url.isInitialized
        val otherHasUrl = manga::url.isInitialized
        // Placeholder items (e.g. dynamic library group headers) have no url; comparing them by
        // url would throw. Match hashCode(): url when both have one, otherwise the id.
        return when {
            hasUrl && otherHasUrl -> url == manga.url && source == manga.source
            !hasUrl && !otherHasUrl -> id != null && id == manga.id
            else -> false
        }
    }

    override fun hashCode(): Int =
        if (::url.isInitialized) {
            url.hashCode()
        } else {
            (id ?: 0L).hashCode()
        }
}
