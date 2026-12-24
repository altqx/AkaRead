package app.akaread.data.bookmark

import app.akaread.core.common.Clock
import app.akaread.core.database.repository.PageBookmarkRepository
import app.akaread.core.model.PageBookmark
import app.akaread.data.backup.models.BackupExtensionItem
import kotlinx.coroutines.flow.Flow

class PageBookmarkManager(
    private val repository: PageBookmarkRepository,
    private val codec: PageBookmarkBackupCodec,
    private val clock: Clock,
) {
    fun observeAll(): Flow<List<PageBookmark>> = repository.observeAll()

    fun observeForSeries(seriesId: Long): Flow<List<PageBookmark>> = repository.observeBySeriesId(seriesId)

    fun observeForChapter(chapterId: Long): Flow<List<PageBookmark>> = repository.observeByChapterId(chapterId)

    suspend fun getAll(): List<PageBookmark> = repository.getAll()

    suspend fun getForChapter(chapterId: Long): List<PageBookmark> = repository.getByChapterId(chapterId)

    suspend fun getForChapterAndPage(
        chapterId: Long,
        pageIndex: Int,
    ): List<PageBookmark> = repository.getByChapterAndPage(chapterId, pageIndex)

    suspend fun saveBookmark(
        seriesId: Long,
        chapterId: Long,
        pageIndex: Int,
        scrollOffsetRatio: Float = 0f,
        panelCrop: PanelCropRect? = null,
        tag: BookmarkTag = BookmarkTag.FAVORITE,
        noteMarkdown: String = "",
        color: Int = 0,
        existingId: Long = 0L,
    ): Long {
        val clampedScroll = scrollOffsetRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
        val normalizedCrop =
            panelCrop?.let {
                PanelCropRect.normalizedOrNull(it.x, it.y, it.width, it.height)
            }
        val entity =
            PageBookmark(
                id = existingId,
                seriesId = seriesId,
                chapterId = chapterId,
                pageIndex = pageIndex,
                scrollOffsetRatio = clampedScroll,
                cropX = normalizedCrop?.x,
                cropY = normalizedCrop?.y,
                cropW = normalizedCrop?.width,
                cropH = normalizedCrop?.height,
                tag = tag.wireValue,
                noteMarkdown = noteMarkdown.trim(),
                color = color,
                createdAt = clock.nowMillis(),
            )
        return repository.upsert(entity)
    }

    suspend fun saveChapterNote(
        seriesId: Long,
        chapterId: Long,
        noteMarkdown: String,
        tag: BookmarkTag = BookmarkTag.IMPORTANT,
        color: Int = 0,
    ): Long {
        val existing =
            repository
                .getByChapterAndPage(chapterId, ChapterNoteHelper.CHAPTER_NOTE_PAGE_INDEX)
                .firstOrNull()
        val trimmed = noteMarkdown.trim()
        if (trimmed.isEmpty()) {
            existing?.let { repository.deleteById(it.id) }
            return 0L
        }
        val note =
            ChapterNoteHelper.buildChapterNote(
                seriesId = seriesId,
                chapterId = chapterId,
                noteMarkdown = trimmed,
                tag = tag,
                color = color,
                createdAt = clock.nowMillis(),
                existingId = existing?.id ?: 0L,
            )
        return repository.upsert(note)
    }

    suspend fun toggleQuickBookmark(
        seriesId: Long,
        chapterId: Long,
        pageIndex: Int,
        scrollOffsetRatio: Float = 0f,
        defaultTag: BookmarkTag = BookmarkTag.FAVORITE,
    ): Boolean {
        val existing = repository.getByChapterAndPage(chapterId, pageIndex)
        return if (existing.isNotEmpty()) {
            repository.deleteByChapterAndPage(chapterId, pageIndex)
            false
        } else {
            saveBookmark(
                seriesId = seriesId,
                chapterId = chapterId,
                pageIndex = pageIndex,
                scrollOffsetRatio = scrollOffsetRatio,
                tag = defaultTag,
            )
            true
        }
    }

    suspend fun deleteBookmark(id: Long) {
        repository.deleteById(id)
    }

    suspend fun exportBackupItems(
        resolveSeries: suspend (Long) -> Pair<Long, String>?,
        resolveChapterUrl: suspend (Long) -> String?,
    ): List<BackupExtensionItem> {
        val all = repository.getAll()
        val records =
            all.mapNotNull { bookmark ->
                val (sourceId, seriesUrl) = resolveSeries(bookmark.seriesId) ?: return@mapNotNull null
                val chapterUrl = resolveChapterUrl(bookmark.chapterId) ?: return@mapNotNull null
                PageBookmarkBackupRecord(
                    sourceId = sourceId,
                    seriesUrl = seriesUrl,
                    chapterUrl = chapterUrl,
                    pageIndex = bookmark.pageIndex,
                    scrollOffsetRatio = bookmark.scrollOffsetRatio,
                    cropX = bookmark.cropX,
                    cropY = bookmark.cropY,
                    cropW = bookmark.cropW,
                    cropH = bookmark.cropH,
                    tag = bookmark.tag,
                    noteMarkdown = bookmark.noteMarkdown,
                    color = bookmark.color,
                    createdAt = bookmark.createdAt,
                )
            }
        return codec.encodeAll(records)
    }

    fun decodeBackupItems(items: List<BackupExtensionItem>): List<PageBookmarkBackupRecord> = codec.decodeAll(items)
}
