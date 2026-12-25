package app.akaread.data.download

import app.akaread.core.database.repository.DownloadIndexRepository
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.source.LocalSource
import app.akaread.util.system.withIOContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class OfflineLibrarySort {
    TITLE,
    CHAPTER_COUNT,
    STORAGE_SIZE,
    LAST_READ,
}

data class OfflineSeriesItem(
    val mangaId: Long,
    val sourceId: Long,
    val title: String,
    val thumbnailUrl: String?,
    val downloadedChapterCount: Int,
    val totalBytes: Long,
    val lastReadAt: Long,
    val resumeChapterId: Long?,
    val resumeChapterName: String?,
    val isLocal: Boolean,
)

data class OfflineChapterCandidate(
    val chapterId: Long,
    val name: String,
    val read: Boolean,
    val lastPageRead: Int,
    val sourceOrder: Int,
    val chapterNumber: Float,
    val lastReadAt: Long,
)

object OfflineResumeSelector {
    fun selectResumeChapter(chapters: List<OfflineChapterCandidate>): OfflineChapterCandidate? {
        if (chapters.isEmpty()) return null

        val recentlyReadUnfinished =
            chapters
                .filter { !it.read && it.lastReadAt > 0L && it.lastPageRead > 0 }
                .maxByOrNull { it.lastReadAt }
        if (recentlyReadUnfinished != null) return recentlyReadUnfinished

        val partiallyRead =
            chapters
                .filter { !it.read && it.lastPageRead > 0 }
                .maxWithOrNull(compareBy<OfflineChapterCandidate>({ it.lastReadAt }, { -it.sourceOrder }))
        if (partiallyRead != null) return partiallyRead

        val firstUnread =
            chapters
                .filter { !it.read }
                .minWithOrNull(compareBy<OfflineChapterCandidate>({ it.sourceOrder }, { it.chapterNumber }))
        if (firstUnread != null) return firstUnread

        return chapters.minWithOrNull(compareBy<OfflineChapterCandidate>({ it.sourceOrder }, { it.chapterNumber }))
    }

    fun sortItems(
        items: List<OfflineSeriesItem>,
        sort: OfflineLibrarySort,
        query: String = "",
    ): List<OfflineSeriesItem> {
        val trimmed = query.trim()
        val filtered =
            if (trimmed.isEmpty()) {
                items
            } else {
                items.filter { it.title.contains(trimmed, ignoreCase = true) }
            }
        return when (sort) {
            OfflineLibrarySort.TITLE -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            OfflineLibrarySort.CHAPTER_COUNT ->
                filtered.sortedWith(
                    compareByDescending<OfflineSeriesItem> { it.downloadedChapterCount }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
                )
            OfflineLibrarySort.STORAGE_SIZE ->
                filtered.sortedWith(
                    compareByDescending<OfflineSeriesItem> { it.totalBytes }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
                )
            OfflineLibrarySort.LAST_READ ->
                filtered.sortedWith(
                    compareByDescending<OfflineSeriesItem> { it.lastReadAt }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
                )
        }
    }
}

class OfflineLibraryRepository(
    private val downloadIndexRepository: DownloadIndexRepository,
    private val db: DatabaseHelper,
    private val downloadManager: DownloadManager,
) {
    fun observeOfflineSeries(): Flow<List<OfflineSeriesItem>> =
        downloadIndexRepository.observeSeriesBreakdown().map {
            loadOfflineSeries()
        }

    suspend fun loadOfflineSeries(): List<OfflineSeriesItem> =
        withIOContext {
            val breakdownByMangaId =
                downloadIndexRepository
                    .getSeriesBreakdown()
                    .filter { it.mangaId != null }
                    .associateBy { it.mangaId!! }

            val allMangas = db.getMangas().executeAsBlocking()
            val historyByChapterId =
                db.getAllHistory().executeAsBlocking().associate { it.chapter_id to it.last_read }

            val results = mutableListOf<OfflineSeriesItem>()
            for (manga in allMangas) {
                val mangaId = manga.id ?: continue
                val isLocal = manga.source == LocalSource.ID
                val row = breakdownByMangaId[mangaId]
                if (!isLocal && row == null) continue

                val chapters = db.getChapters(manga).executeAsBlocking()
                val availableChapters =
                    if (isLocal) {
                        chapters
                    } else {
                        chapters.filter { downloadManager.isChapterDownloaded(it, manga, skipCache = false) }
                    }
                if (availableChapters.isEmpty() && (row == null || row.chapterCount == 0)) continue

                val candidates = availableChapters.toOfflineCandidates(historyByChapterId)
                val resume = OfflineResumeSelector.selectResumeChapter(candidates)
                val lastReadAt = candidates.maxOfOrNull { it.lastReadAt } ?: 0L

                results +=
                    OfflineSeriesItem(
                        mangaId = mangaId,
                        sourceId = manga.source,
                        title = manga.title,
                        thumbnailUrl = manga.thumbnail_url,
                        downloadedChapterCount = if (isLocal) availableChapters.size else (row?.chapterCount ?: availableChapters.size),
                        totalBytes = row?.totalBytes ?: 0L,
                        lastReadAt = lastReadAt,
                        resumeChapterId = resume?.chapterId,
                        resumeChapterName = resume?.name,
                        isLocal = isLocal,
                    )
            }
            results
        }

    private fun List<Chapter>.toOfflineCandidates(historyByChapterId: Map<Long, Long>): List<OfflineChapterCandidate> =
        mapNotNull { ch ->
            val id = ch.id ?: return@mapNotNull null
            OfflineChapterCandidate(
                chapterId = id,
                name = ch.name,
                read = ch.read,
                lastPageRead = ch.last_page_read,
                sourceOrder = ch.source_order,
                chapterNumber = ch.chapter_number,
                lastReadAt = historyByChapterId[id] ?: 0L,
            )
        }
}
