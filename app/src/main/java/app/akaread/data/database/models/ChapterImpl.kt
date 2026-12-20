package app.akaread.data.database.models

import eu.kanade.tachiyomi.source.model.SChapter
import kotlinx.serialization.json.JsonObject

class ChapterImpl : Chapter {
    override var id: Long? = null

    override var manga_id: Long? = null

    override lateinit var url: String

    override lateinit var name: String

    override var scanlator: String? = null

    override var read: Boolean = false

    override var bookmark: Boolean = false

    override var last_page_read: Int = 0

    override var pages_left: Int = 0

    override var date_fetch: Long = 0

    override var date_upload: Long = 0

    override var chapter_number: Float = 0f

    override var source_order: Int = 0

    override var thumbnail_url: String? = null

    override var hasMusic: Boolean = false

    override var contentAccess: SChapter.ContentAccess = SChapter.ContentAccess.Open

    override var memo: JsonObject = JsonObject(emptyMap())

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other == null || javaClass != other.javaClass) return false

        val chapter = other as Chapter
        return url == chapter.url
    }

    override fun hashCode(): Int = url.hashCode()
}
