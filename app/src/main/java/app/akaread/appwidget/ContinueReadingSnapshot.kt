package app.akaread.appwidget

import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaImpl
import app.akaread.ui.recents.UpNextEntry
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class ContinueReadingWidgetEntry(
    val seriesId: Long,
    val chapterId: Long,
    val seriesTitle: String,
    val chapterName: String,
    val sourceId: Long,
    val favorite: Boolean,
    val thumbnailUrl: String,
    val lastPageRead: Int,
    val pagesLeft: Int,
    val unreadCount: Int,
) {
    val currentPageNumber: Int
        get() = (lastPageRead.coerceAtLeast(0)) + 1

    val progressFraction: Float
        get() {
            val readPages = lastPageRead.coerceAtLeast(0)
            val remaining = pagesLeft.coerceAtLeast(0)
            val total = readPages + remaining
            return if (total <= 0) 0f else (readPages.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }

    fun toCoverManga(): Manga =
        MangaImpl().apply {
            id = seriesId
            source = sourceId
            favorite = this@ContinueReadingWidgetEntry.favorite
            thumbnail_url = thumbnailUrl
            url = thumbnailUrl
            title = seriesTitle
        }
}

object ContinueReadingSnapshotCodec {
    const val MAX_ITEMS = 4
    const val MAX_COVER_BITMAP_BYTES = 4L * 1024 * 1024

    private val json =
        Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

    private val listSerializer = ListSerializer(ContinueReadingWidgetEntry.serializer())

    fun fromUpNextEntries(
        entries: List<UpNextEntry>,
        maxItems: Int = MAX_ITEMS,
    ): List<ContinueReadingWidgetEntry> =
        entries
            .take(maxItems.coerceAtLeast(0))
            .mapNotNull { entry ->
                val manga = entry.coverModel as? Manga
                ContinueReadingWidgetEntry(
                    seriesId = entry.seriesId,
                    chapterId = entry.chapterId,
                    seriesTitle = entry.seriesTitle,
                    chapterName = entry.chapterName,
                    sourceId = manga?.source ?: 0L,
                    favorite = manga?.favorite ?: true,
                    thumbnailUrl = manga?.thumbnail_url.orEmpty(),
                    lastPageRead = entry.lastPageRead.coerceAtLeast(0),
                    pagesLeft = entry.pagesLeft.coerceAtLeast(0),
                    unreadCount = entry.unreadCount.coerceAtLeast(0),
                )
            }

    fun encode(entries: List<ContinueReadingWidgetEntry>): String =
        json.encodeToString(listSerializer, entries.take(MAX_ITEMS))

    fun decode(raw: String?): List<ContinueReadingWidgetEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(listSerializer, raw).take(MAX_ITEMS)
        }.getOrDefault(emptyList())
    }

    fun maxCoversForMemoryBudget(
        coverWidthPx: Int,
        coverHeightPx: Int,
        maxBytes: Long = MAX_COVER_BITMAP_BYTES,
    ): Int {
        if (coverWidthPx <= 0 || coverHeightPx <= 0 || maxBytes <= 0L) return 1
        val bytesPerCover = coverWidthPx.toLong() * coverHeightPx.toLong() * 4L
        if (bytesPerCover <= 0L) return 1
        return (maxBytes / bytesPerCover).toInt().coerceAtLeast(1)
    }
}
