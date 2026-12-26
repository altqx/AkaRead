package app.akaread.data.database.models

import app.akaread.util.chapter.ChapterUtil
import eu.kanade.tachiyomi.source.model.SChapter
import kotlinx.serialization.json.JsonObject

class ChapterImpl : Chapter {
    override var id: Long? = null

    override var manga_id: Long? = null

    override lateinit var url: String

    override lateinit var name: String

    override var scanlator: String? = null

    override var scanlators: List<String>
        get() = ChapterUtil.getScanlators(scanlator)
        set(value) {
            scanlator =
                value
                    .map(String::trim)
                    .filter(String::isNotEmpty)
                    .distinct()
                    .takeIf(List<String>::isNotEmpty)
                    ?.joinToString(ChapterUtil.scanlatorSeparator)
        }

    override var read: Boolean = false

    override var bookmark: Boolean = false

    override var last_page_read: Int = 0

    override var last_page_scroll_fraction: Float = 0f

    override var pages_left: Int = 0

    override var date_fetch: Long = 0

    override var date_upload: Long = 0

    private var _chapterNumber: Float = 0f
    private var _number: String? = null

    override var chapter_number: Float
        get() = _chapterNumber
        set(value) {
            _chapterNumber = value
            _number = value.takeIf { it >= 0f }?.let(::formatChapterNumber)
        }

    override var number: String?
        get() = _number
        set(value) {
            _number = value?.takeUnless(::isUnknownNumbering)
            _chapterNumber = _number?.toFloatOrNull() ?: -1f
        }

    override var source_order: Int = 0

    private var _thumbnailUrl: String? = null
    private var _thumbnailAspectRatio: Double = 1.0

    override var thumbnail_url: String?
        get() = _thumbnailUrl
        set(value) {
            if (_thumbnailUrl != value) {
                _thumbnailUrl = value
                _thumbnailAspectRatio = 1.0
            }
        }

    override var thumbnail: SChapter.Thumbnail?
        get() = _thumbnailUrl?.let { SChapter.Thumbnail(url = it, aspectRatio = _thumbnailAspectRatio) }
        set(value) {
            _thumbnailUrl = value?.url
            _thumbnailAspectRatio = value?.aspectRatio ?: 1.0
        }

    override var volume: String? = null
        set(value) {
            field = value?.takeUnless(::isUnknownNumbering)
        }

    override var language: String? = null

    override var note: String? = null

    override var stats: SChapter.Stats = SChapter.Stats()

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

// tachiyomix 1.7 extensions send "nan" when the app should infer the number or volume from the name.
private fun isUnknownNumbering(label: String): Boolean = label.trim().equals("nan", ignoreCase = true)

private fun formatChapterNumber(value: Float): String =
    if (value == value.toLong().toFloat()) {
        value.toLong().toString()
    } else {
        value.toString()
    }
