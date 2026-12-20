package eu.kanade.tachiyomi.source.model

import kotlinx.serialization.json.JsonObject

class SChapterImpl : SChapter {
    override lateinit var url: String

    override lateinit var name: String

    override var date_upload: Long = 0

    private var _chapterNumber: Float = -1f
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
            _number = value
            _chapterNumber = value?.toFloatOrNull() ?: -1f
        }

    override var scanlators: List<String> = emptyList()

    override var scanlator: String?
        get() = formatScanlators(scanlators)
        set(value) {
            scanlators = parseScanlators(value)
        }

    override var thumbnail: SChapter.Thumbnail? = null

    override var thumbnail_url: String?
        get() = thumbnail?.url
        set(value) {
            thumbnail = value?.let { SChapter.Thumbnail(it) }
        }

    override var volume: String? = null

    override var language: String? = null

    override var contentAccess: SChapter.ContentAccess = SChapter.ContentAccess.Open

    override var note: String? = null

    override var stats: SChapter.Stats = SChapter.Stats()

    override var hasMusic: Boolean = false

    override var memo: JsonObject = JsonObject(emptyMap())
}
