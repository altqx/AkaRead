package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject
import java.io.Serializable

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
     * Extra metadata associated with the chapter.
     *
     * The JSON object is not visible to users and intended for internal or source-specific
     * purposes. Apps may define their own namespaced keys (e.g., "mihon.*") for sources to
     * populate. Persisted to the local database and backups.
     *
     * @since extensions-lib 1.6
     */
    var memo: JsonObject

    fun copyFrom(other: SChapter) {
        name = other.name
        url = other.url
        date_upload = other.date_upload
        chapter_number = other.chapter_number
        scanlator = other.scanlator
        thumbnail_url = other.thumbnail_url
        memo = other.memo
    }

    companion object {
        fun create(): SChapter = SChapterImpl()
    }
}
