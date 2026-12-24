package app.akaread.data.bookmark

import app.akaread.core.model.PageBookmark
import app.akaread.data.backup.models.BackupExtensionItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets

enum class BookmarkTag(
    val wireValue: String,
) {
    FAVORITE("favorite"),
    THEORY("theory"),
    QUESTION("question"),
    IMPORTANT("important"),
    QUOTE("quote"),
    CUSTOM("custom"),
    ;

    companion object {
        fun fromWireValue(raw: String?): BookmarkTag {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            if (normalized.isEmpty()) return FAVORITE
            return entries.firstOrNull { it.wireValue == normalized } ?: CUSTOM
        }
    }
}

data class PanelCropRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float
        get() = (x + width).coerceAtMost(1f)

    val bottom: Float
        get() = (y + height).coerceAtMost(1f)

    companion object {
        const val MIN_DIMENSION = 0.02f

        fun normalizedOrNull(
            x: Float?,
            y: Float?,
            width: Float?,
            height: Float?,
        ): PanelCropRect? {
            if (x == null || y == null || width == null || height == null) return null
            if (!x.isFinite() || !y.isFinite() || !width.isFinite() || !height.isFinite()) return null
            if (width <= 0f || height <= 0f) return null
            val clampedX = x.coerceIn(0f, 1f)
            val clampedY = y.coerceIn(0f, 1f)
            val rawW = if (x < 0f) x + width else width
            val rawH = if (y < 0f) y + height else height
            val clampedW = rawW.coerceAtMost(1f - clampedX)
            val clampedH = rawH.coerceAtMost(1f - clampedY)
            if (clampedW < MIN_DIMENSION || clampedH < MIN_DIMENSION) return null
            return PanelCropRect(
                x = clampedX,
                y = clampedY,
                width = clampedW,
                height = clampedH,
            )
        }

        fun fromCornersOrNull(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
        ): PanelCropRect? {
            if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return null
            val minX = minOf(left, right)
            val maxX = maxOf(left, right)
            val minY = minOf(top, bottom)
            val maxY = maxOf(top, bottom)
            return normalizedOrNull(
                x = minX,
                y = minY,
                width = maxX - minX,
                height = maxY - minY,
            )
        }
    }
}

data class PageBookmarkGalleryItem(
    val bookmark: PageBookmark,
    val seriesTitle: String = "",
    val chapterName: String = "",
) {
    val parsedTag: BookmarkTag
        get() = BookmarkTag.fromWireValue(bookmark.tag)

    val panelCrop: PanelCropRect?
        get() = PanelCropRect.normalizedOrNull(bookmark.cropX, bookmark.cropY, bookmark.cropW, bookmark.cropH)

    val hasPanelCrop: Boolean
        get() = panelCrop != null

    val isChapterNote: Boolean
        get() = ChapterNoteHelper.isChapterNote(bookmark)
}

object ChapterNoteHelper {
    const val CHAPTER_NOTE_PAGE_INDEX = -1

    fun isChapterNote(bookmark: PageBookmark): Boolean = bookmark.pageIndex == CHAPTER_NOTE_PAGE_INDEX

    fun buildChapterNote(
        seriesId: Long,
        chapterId: Long,
        noteMarkdown: String,
        tag: BookmarkTag = BookmarkTag.IMPORTANT,
        color: Int = 0,
        createdAt: Long,
        existingId: Long = 0L,
    ): PageBookmark =
        PageBookmark(
            id = existingId,
            seriesId = seriesId,
            chapterId = chapterId,
            pageIndex = CHAPTER_NOTE_PAGE_INDEX,
            scrollOffsetRatio = 0f,
            tag = tag.wireValue,
            noteMarkdown = noteMarkdown.trim(),
            color = color,
            createdAt = createdAt,
        )

    fun findChapterNote(
        bookmarks: List<PageBookmark>,
        chapterId: Long,
    ): PageBookmark? =
        bookmarks
            .filter { it.chapterId == chapterId && isChapterNote(it) }
            .maxByOrNull { it.createdAt }

    fun combineChapterMarkdownNotes(
        bookmarks: List<PageBookmark>,
        chapterId: Long,
    ): String {
        val chapterItems =
            bookmarks
                .filter { it.chapterId == chapterId && it.noteMarkdown.isNotBlank() }
                .sortedWith(compareBy<PageBookmark> { it.pageIndex }.thenBy { it.createdAt })
        return chapterItems.joinToString(separator = "\n\n") { item ->
            if (isChapterNote(item)) {
                item.noteMarkdown.trim()
            } else {
                "p.${item.pageIndex + 1}: ${item.noteMarkdown.trim()}"
            }
        }
    }
}

object BookmarkGalleryFilter {
    fun filterByTag(
        items: List<PageBookmarkGalleryItem>,
        tag: BookmarkTag?,
    ): List<PageBookmarkGalleryItem> {
        if (tag == null) return items
        return items.filter { it.parsedTag == tag }
    }

    fun filterBySeries(
        items: List<PageBookmarkGalleryItem>,
        seriesId: Long?,
    ): List<PageBookmarkGalleryItem> {
        if (seriesId == null) return items
        return items.filter { it.bookmark.seriesId == seriesId }
    }

    fun searchNotes(
        items: List<PageBookmarkGalleryItem>,
        query: String,
    ): List<PageBookmarkGalleryItem> {
        val tokens =
            query
                .trim()
                .lowercase()
                .split(Regex("\\s+"))
                .filter(String::isNotBlank)
        if (tokens.isEmpty()) return items
        return items.filter { item ->
            val haystack =
                buildString {
                    append(item.bookmark.noteMarkdown)
                    append(' ')
                    append(item.bookmark.tag)
                    append(' ')
                    append(item.seriesTitle)
                    append(' ')
                    append(item.chapterName)
                }.lowercase()
            tokens.all { token -> haystack.contains(token) }
        }
    }

    fun query(
        items: List<PageBookmarkGalleryItem>,
        tag: BookmarkTag? = null,
        seriesId: Long? = null,
        query: String = "",
        panelsOnly: Boolean = false,
    ): List<PageBookmarkGalleryItem> {
        var result = filterByTag(items, tag)
        result = filterBySeries(result, seriesId)
        if (panelsOnly) {
            result = result.filter { it.hasPanelCrop }
        }
        result = searchNotes(result, query)
        return result.sortedWith(
            compareByDescending<PageBookmarkGalleryItem> { it.bookmark.createdAt }
                .thenByDescending { it.bookmark.id },
        )
    }
}

@Serializable
data class PageBookmarkBackupRecord(
    val sourceId: Long,
    val seriesUrl: String,
    val chapterUrl: String,
    val pageIndex: Int,
    val scrollOffsetRatio: Float = 0f,
    val cropX: Float? = null,
    val cropY: Float? = null,
    val cropW: Float? = null,
    val cropH: Float? = null,
    val tag: String = BookmarkTag.FAVORITE.wireValue,
    val noteMarkdown: String = "",
    val color: Int = 0,
    val createdAt: Long = 0L,
)

@Serializable
private data class LegacySyncPageBookmarkPayload(
    val sourceId: Long,
    val mangaUrl: String,
    val chapterUrl: String,
    val pageIndex: Int,
    val label: String = "",
    val updatedAtMs: Long = 0L,
)

class PageBookmarkBackupCodec(
    private val json: Json = DefaultJson,
) {
    fun encode(record: PageBookmarkBackupRecord): BackupExtensionItem {
        val sanitizedCrop =
            PanelCropRect.normalizedOrNull(
                x = record.cropX,
                y = record.cropY,
                width = record.cropW,
                height = record.cropH,
            )
        val normalized =
            record.copy(
                scrollOffsetRatio = record.scrollOffsetRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f,
                cropX = sanitizedCrop?.x,
                cropY = sanitizedCrop?.y,
                cropW = sanitizedCrop?.width,
                cropH = sanitizedCrop?.height,
                tag = record.tag.trim().ifEmpty { BookmarkTag.FAVORITE.wireValue },
            )
        val cropSuffix =
            if (sanitizedCrop != null) {
                ":crop:${sanitizedCrop.x}:${sanitizedCrop.y}:${sanitizedCrop.width}:${sanitizedCrop.height}"
            } else {
                ""
            }
        return BackupExtensionItem(
            namespace = BackupExtensionItem.NAMESPACE_PAGE_BOOKMARK,
            key = "${normalized.sourceId}:${normalized.seriesUrl}:${normalized.chapterUrl}:${normalized.pageIndex}$cropSuffix",
            updatedAtMs = normalized.createdAt,
            payload =
                json
                    .encodeToString(PageBookmarkBackupRecord.serializer(), normalized)
                    .toByteArray(StandardCharsets.UTF_8),
        )
    }

    fun encodeAll(records: List<PageBookmarkBackupRecord>): List<BackupExtensionItem> = records.map(::encode)

    fun decodeAll(items: List<BackupExtensionItem>): List<PageBookmarkBackupRecord> =
        items
            .asSequence()
            .filter { it.namespace == BackupExtensionItem.NAMESPACE_PAGE_BOOKMARK }
            .mapNotNull { item -> decodeSingle(item) }
            .toList()

    private fun decodeSingle(item: BackupExtensionItem): PageBookmarkBackupRecord? {
        val raw = item.payload.toString(StandardCharsets.UTF_8)
        if (raw.isBlank()) return null
        val parsed =
            runCatching {
                json.decodeFromString(PageBookmarkBackupRecord.serializer(), raw)
            }.getOrNull()
        if (parsed != null) {
            val crop = PanelCropRect.normalizedOrNull(parsed.cropX, parsed.cropY, parsed.cropW, parsed.cropH)
            return parsed.copy(
                scrollOffsetRatio = parsed.scrollOffsetRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f,
                cropX = crop?.x,
                cropY = crop?.y,
                cropW = crop?.width,
                cropH = crop?.height,
                tag = parsed.tag.trim().ifEmpty { BookmarkTag.FAVORITE.wireValue },
                createdAt = if (parsed.createdAt > 0L) parsed.createdAt else item.updatedAtMs,
            )
        }
        val legacy =
            runCatching {
                json.decodeFromString(LegacySyncPageBookmarkPayload.serializer(), raw)
            }.getOrNull() ?: return null
        return PageBookmarkBackupRecord(
            sourceId = legacy.sourceId,
            seriesUrl = legacy.mangaUrl,
            chapterUrl = legacy.chapterUrl,
            pageIndex = legacy.pageIndex,
            noteMarkdown = legacy.label,
            createdAt = if (legacy.updatedAtMs > 0L) legacy.updatedAtMs else item.updatedAtMs,
        )
    }

    companion object {
        private val DefaultJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
    }
}
