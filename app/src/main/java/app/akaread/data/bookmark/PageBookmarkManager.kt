package app.akaread.data.bookmark

import app.akaread.core.common.Clock
import app.akaread.core.database.repository.PageBookmarkRepository
import app.akaread.core.model.PageBookmark
import kotlinx.coroutines.flow.Flow

class PageBookmarkManager(
    private val repository: PageBookmarkRepository,
    private val codec: PageBookmarkBackupCodec,
    private val clock: Clock,
) {
    fun observeForChapter(chapterId: Long): Flow<List<PageBookmark>> = repository.observeByChapterId(chapterId)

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

    suspend fun deleteBookmark(id: Long) {
        repository.deleteById(id)
    }
}
