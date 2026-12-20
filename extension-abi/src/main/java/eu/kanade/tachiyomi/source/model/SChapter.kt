package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.Serializable
import kotlin.time.Instant

interface SChapter : Serializable {
    var url: String

    var name: String

    var date_upload: Long

    var chapter_number: Float

    var scanlator: String?

    /**
     * Optional thumbnail URL for the chapter, or `null` if the source has none.
     */
    var thumbnail_url: String?
        get() = null
        set(_) {}

    /**
     * Optional thumbnail metadata for the chapter, or `null` if the source has none.
     *
     * @since extensions-lib 1.7
     */
    var thumbnail: Thumbnail?
        get() = thumbnail_url?.let(::Thumbnail)
        set(value) {
            thumbnail_url = value?.url
        }

    /**
     * Optional volume label for the chapter.
     *
     * @since extensions-lib 1.7
     */
    var volume: String?
        get() = null
        set(_) {}

    /**
     * Optional string chapter number (supports non-numeric labels).
     *
     * @since extensions-lib 1.7
     */
    var number: String?
        get() = chapter_number.takeIf { it >= 0f }?.let(::formatChapterNumber)
        set(value) {
            chapter_number = value?.toFloatOrNull() ?: -1f
        }

    /**
     * Scanlation groups associated with this chapter.
     *
     * @since extensions-lib 1.7
     */
    var scanlators: List<String>
        get() = parseScanlators(scanlator)
        set(value) {
            scanlator = formatScanlators(value)
        }

    /**
     * Optional BCP 47 language tag for the chapter.
     *
     * @since extensions-lib 1.7
     */
    var language: String?
        get() = null
        set(_) {}

    /**
     * Access state of the chapter content.
     *
     * @since extensions-lib 1.7
     */
    var contentAccess: ContentAccess
        get() = ContentAccess.Open
        set(_) {}

    /**
     * Optional author or scanlator note attached to the chapter.
     *
     * @since extensions-lib 1.7
     */
    var note: String?
        get() = null
        set(_) {}

    /**
     * Optional chapter engagement statistics.
     *
     * @since extensions-lib 1.7
     */
    var stats: Stats
        get() = Stats()
        set(_) {}

    /**
     * Whether the chapter includes background music.
     *
     * @since extensions-lib 1.7
     */
    var hasMusic: Boolean
        get() = false
        set(_) {}

    /**
     * Extra metadata associated with the chapter.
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

    fun copyFrom(other: SChapter) {
        name = other.name
        url = other.url
        date_upload = other.date_upload
        chapter_number = other.chapter_number
        if (other.number != null) {
            number = other.number
        }
        if (other.scanlators.isNotEmpty()) {
            scanlators = other.scanlators
        } else {
            scanlator = other.scanlator
        }
        if (other.thumbnail != null) {
            thumbnail = other.thumbnail
        } else {
            thumbnail_url = other.thumbnail_url
        }
        volume = other.volume
        language = other.language
        contentAccess = other.contentAccess
        note = other.note
        stats = other.stats
        hasMusic = other.hasMusic
        memo = other.memo
    }

    /**
     * Thumbnail metadata for a chapter.
     *
     * @since extensions-lib 1.7
     */
    data class Thumbnail(
        val url: String,
        val aspectRatio: Double = 1.0,
    ) : Serializable

    /**
     * Engagement statistics for a chapter.
     *
     * @since extensions-lib 1.7
     */
    data class Stats(
        val views: Long? = null,
        val likes: Long? = null,
    ) : Serializable

    /**
     * Access state of a chapter.
     *
     * @since extensions-lib 1.7
     */
    sealed interface ContentAccess : Serializable {
        data object Open : ContentAccess

        data object Unlocked : ContentAccess

        data object Locked : ContentAccess

        data class Scheduled(
            val unlockAt: Instant,
        ) : ContentAccess
    }

    companion object {
        fun create(): SChapter = SChapterImpl()
    }
}

internal fun formatChapterNumber(value: Float): String =
    if (value == value.toLong().toFloat()) {
        value.toLong().toString()
    } else {
        value.toString()
    }

internal fun parseScanlators(raw: String?): List<String> =
    raw
        ?.split(",")
        ?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        .orEmpty()

internal fun formatScanlators(values: List<String>): String? =
    values
        .map(String::trim)
        .filter(String::isNotEmpty)
        .takeIf(List<String>::isNotEmpty)
        ?.joinToString(", ")
