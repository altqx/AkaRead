package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.Serializable

interface SManga : Serializable {
    var url: String

    var title: String

    var artist: String?

    var author: String?

    var description: String?

    var genre: String?

    /**
     * Genres or tags associated with the manga.
     *
     * @since extensions-lib 1.7
     */
    var genres: List<String>
        get() = parseGenres(genre)
        set(value) {
            genre = formatGenres(value)
        }

    /**
     * Alternative titles for the manga.
     *
     * @since extensions-lib 1.7
     */
    var altTitles: List<String>
        get() = emptyList()
        set(_) {}

    /**
     * Optional banner image URL for the manga.
     *
     * @since extensions-lib 1.7
     */
    var banner: String?
        get() = null
        set(_) {}

    /**
     * Optional BCP 47 language tag for this manga release.
     *
     * @since extensions-lib 1.7
     */
    var language: String?
        get() = null
        set(_) {}

    /**
     * Optional BCP 47 language tag for the original work.
     *
     * @since extensions-lib 1.7
     */
    var originalLanguage: String?
        get() = null
        set(_) {}

    /**
     * Optional content rating for the manga.
     *
     * @since extensions-lib 1.7
     */
    var contentRating: ContentRating?
        get() = null
        set(_) {}

    /**
     * Optional rating metadata for the manga.
     *
     * @since extensions-lib 1.7
     */
    var rating: Rating?
        get() = null
        set(_) {}

    /**
     * External links related to the manga.
     *
     * @since extensions-lib 1.7
     */
    var externalLinks: List<ExternalLink>
        get() = emptyList()
        set(_) {}

    /**
     * Additional labelled metadata displayed for the manga.
     *
     * @since extensions-lib 1.7
     */
    var extraInfo: List<ExtraInfo>
        get() = emptyList()
        set(_) {}

    /**
     * External tracker IDs mapped by tracker service.
     *
     * @since extensions-lib 1.7
     */
    var trackers: Map<Tracker, String>
        get() = emptyMap()
        set(_) {}

    /**
     * Optional manga engagement statistics.
     *
     * @since extensions-lib 1.7
     */
    var stats: Stats
        get() = Stats()
        set(_) {}

    /**
     * Optional preferred reading mode hint from the source.
     *
     * @since extensions-lib 1.7
     */
    var readingMode: ReadingMode?
        get() = null
        set(_) {}

    var status: Int

    var thumbnail_url: String?

    var update_strategy: UpdateStrategy
        get() = UpdateStrategy.ALWAYS_UPDATE
        set(_) {}

    var initialized: Boolean

    /**
     * Extra metadata associated with the manga.
     *
     * The JSON object is not visible to users and intended for internal or source-specific
     * purposes. Apps may define their own namespaced keys (e.g., "mihon.*") for sources to
     * populate. Persisted to the local database and backups.
     *
     * @since extensions-lib 1.6
     */
    var memo: JsonObject
        get() = JsonObject(emptyMap())
        set(_) {}

    val originalTitle: String
        get() = title
    val originalAuthor: String?
        get() = author
    val originalArtist: String?
        get() = artist
    val originalDescription: String?
        get() = description
    val originalGenre: String?
        get() = genre
    val originalStatus: Int
        get() = status

    val hasSameAuthorAndArtist: Boolean
        get() =
            author == artist ||
                artist.isNullOrBlank() ||
                author?.contains(artist ?: "", true) == true

    fun copyFrom(other: SManga) {
        if (other.author != null) {
            author = other.originalAuthor
        }

        if (other.artist != null) {
            artist = other.originalArtist
        }

        if (other.description != null) {
            description = other.originalDescription
        }

        if (other.originalGenre != other.genre) {
            if (other.genre != null) {
                genre = other.originalGenre
            }
        } else if (other.genres.isNotEmpty()) {
            genres = other.genres
        } else if (other.genre != null) {
            genre = other.originalGenre
        }

        if (other.thumbnail_url != null) {
            thumbnail_url = other.thumbnail_url
        }

        if (other.altTitles.isNotEmpty()) {
            altTitles = other.altTitles
        }

        if (other.banner != null) {
            banner = other.banner
        }

        if (other.language != null) {
            language = other.language
        }

        if (other.originalLanguage != null) {
            originalLanguage = other.originalLanguage
        }

        if (other.contentRating != null) {
            contentRating = other.contentRating
        }

        if (other.rating != null) {
            rating = other.rating
        }

        if (other.externalLinks.isNotEmpty()) {
            externalLinks = other.externalLinks
        }

        if (other.extraInfo.isNotEmpty()) {
            extraInfo = other.extraInfo
        }

        if (other.trackers.isNotEmpty()) {
            trackers = other.trackers
        }

        stats = other.stats

        if (other.readingMode != null) {
            readingMode = other.readingMode
        }

        status = other.originalStatus

        update_strategy = other.update_strategy

        memo = other.memo

        if (!initialized) {
            initialized = other.initialized
        }
    }

    fun copy() =
        create().also {
            it.url = url
            it.title = title
            it.artist = artist
            it.author = author
            it.description = description
            it.genres = genres
            it.altTitles = altTitles
            it.banner = banner
            it.language = language
            it.originalLanguage = originalLanguage
            it.contentRating = contentRating
            it.rating = rating
            it.externalLinks = externalLinks
            it.extraInfo = extraInfo
            it.trackers = trackers
            it.stats = stats
            it.readingMode = readingMode
            it.status = status
            it.thumbnail_url = thumbnail_url
            it.update_strategy = update_strategy
            it.initialized = initialized
            it.memo = memo
        }

    /**
     * Rating of a manga on the source.
     *
     * @property score Percentile score, between 0 and 100.
     * @property votes Number of ratings behind [score], `null` if unknown.
     * @since extensions-lib 1.7
     */
    data class Rating(
        val score: Int,
        val votes: Int? = null,
    ) : Serializable

    /**
     * External link related to a manga.
     *
     * @since extensions-lib 1.7
     */
    data class ExternalLink(
        val label: String,
        val url: String,
        val language: String? = null,
    ) : Serializable

    /**
     * Additional labelled metadata for a manga.
     *
     * @since extensions-lib 1.7
     */
    data class ExtraInfo(
        val label: String,
        val value: String,
    ) : Serializable

    /**
     * Engagement statistics for a manga.
     *
     * @since extensions-lib 1.7
     */
    data class Stats(
        val views: Long? = null,
        val likes: Long? = null,
        val followers: Long? = null,
    ) : Serializable

    /**
     * External tracker services supported by [trackers].
     *
     * @since extensions-lib 1.7
     */
    enum class Tracker {
        AniList,
        Bangumi,
        Comick,
        Hikka,
        Kitsu,
        MangaBaka,
        MangaUpdates,
        MyAnimeList,
        Shikimori,
        AnimePlanet,
        NovelUpdates,
    }

    /**
     * Age-based content rating for a manga.
     *
     * @since extensions-lib 1.7
     */
    enum class ContentRating {
        Everyone,
        Teen,
        Mature,
        Adults,
    }

    /**
     * Preferred reading mode hint for a manga.
     *
     * @since extensions-lib 1.7
     */
    enum class ReadingMode {
        RightToLeft,
        LeftToRight,
        LongStrip,
    }

    companion object {
        const val UNKNOWN = 0
        const val ONGOING = 1
        const val COMPLETED = 2
        const val LICENSED = 3
        const val PUBLISHING_FINISHED = 4
        const val CANCELLED = 5
        const val ON_HIATUS = 6
        const val DROPPED = 7
        const val UPCOMING = 8

        fun create(): SManga = SMangaImpl()
    }
}

internal fun parseGenres(raw: String?): List<String> =
    raw
        ?.split(",")
        ?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        .orEmpty()

internal fun formatGenres(values: List<String>): String? =
    values
        .map(String::trim)
        .filter(String::isNotEmpty)
        .takeIf(List<String>::isNotEmpty)
        ?.joinToString(", ")
