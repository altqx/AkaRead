package app.akaread.ui.recents

import androidx.compose.runtime.Immutable
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.LibraryManga
import app.akaread.ui.library.smart.CategoryPrivacyFlags
import eu.kanade.tachiyomi.source.model.SManga
import java.util.concurrent.TimeUnit

enum class UpNextReason(
    val priorityTier: Int,
) {
    MID_CHAPTER_RESUME(0),
    FRESH_DROP(1),
    ACTIVE_BINGE(2),
    HIATUS_RETURN(3),
}

data class UpNextCandidate(
    val series: LibraryManga,
    val categoryIds: Set<Int>,
    val chapters: List<Chapter>,
    val lastReadTimestampMs: Long,
    val inLibrary: Boolean = true,
)

@Immutable
data class UpNextEntry(
    val seriesId: Long,
    val seriesTitle: String,
    val coverModel: Any?,
    val chapterId: Long,
    val chapterName: String,
    val chapterNumber: Float,
    val lastPageRead: Int,
    val pagesLeft: Int,
    val unreadCount: Int,
    val reason: UpNextReason,
    val score: Long,
    val lastActivityMs: Long,
)

object UpNextQueueBuilder {
    const val DEFAULT_MAX_ITEMS = 15
    val FRESH_DROP_WINDOW_MS: Long = TimeUnit.DAYS.toMillis(14)
    val ACTIVE_BINGE_WINDOW_MS: Long = TimeUnit.DAYS.toMillis(7)
    val HIATUS_GAP_MS: Long = TimeUnit.DAYS.toMillis(60)
    val HIATUS_RETURN_WINDOW_MS: Long = TimeUnit.DAYS.toMillis(30)

    fun build(
        candidates: List<UpNextCandidate>,
        categories: Collection<Category>,
        nowMillis: Long = System.currentTimeMillis(),
        maxItems: Int = DEFAULT_MAX_ITEMS,
        extraExcludedCategoryIds: Set<Int> = emptySet(),
    ): List<UpNextEntry> {
        if (candidates.isEmpty() || maxItems <= 0) return emptyList()
        val excludedCategoryIds = CategoryPrivacyFlags.excludedCategoryIds(categories) + extraExcludedCategoryIds

        val scored = mutableListOf<UpNextEntry>()
        val seenSeriesIds = HashSet<Long>()

        for (candidate in candidates) {
            val series = candidate.series
            val seriesId = series.id ?: continue
            if (!candidate.inLibrary) continue
            if (candidate.categoryIds.any { it in excludedCategoryIds }) continue
            if (!seenSeriesIds.add(seriesId)) continue

            val entry = scoreCandidate(candidate, nowMillis) ?: continue
            scored.add(entry)
        }

        return scored
            .sortedWith(
                compareBy<UpNextEntry> { it.reason.priorityTier }
                    .thenByDescending { it.score }
                    .thenBy { it.seriesTitle.lowercase() },
            ).take(maxItems)
    }

    fun loadFromDatabase(
        db: DatabaseHelper,
        nowMillis: Long = System.currentTimeMillis(),
        maxItems: Int = DEFAULT_MAX_ITEMS,
        extraExcludedCategoryIds: Set<Int> = emptySet(),
    ): List<UpNextEntry> {
        val categories = db.getCategories().executeAsBlocking()
        val libraryRows = db.getLibraryMangas().executeAsBlocking()
        if (libraryRows.isEmpty()) return emptyList()

        val seriesById = LinkedHashMap<Long, LibraryManga>()
        val categoriesBySeriesId = LinkedHashMap<Long, MutableSet<Int>>()
        libraryRows.forEach { row ->
            val id = row.id ?: return@forEach
            seriesById.putIfAbsent(id, row)
            categoriesBySeriesId.getOrPut(id) { mutableSetOf() }.add(row.category)
        }

        val excludedIds = CategoryPrivacyFlags.excludedCategoryIds(categories) + extraExcludedCategoryIds
        val eligibleSeriesIds =
            seriesById.keys.filter { id ->
                val cats = categoriesBySeriesId[id].orEmpty()
                cats.none { it in excludedIds } && (seriesById[id]?.unread ?: 0) > 0
            }
        if (eligibleSeriesIds.isEmpty()) return emptyList()

        val chaptersBySeriesId =
            db
                .getChapters(eligibleSeriesIds)
                .executeAsBlocking()
                .groupBy { it.manga_id ?: -1L }

        val historyByChapterId =
            db
                .getAllHistory()
                .executeAsBlocking()
                .associateBy { it.chapter_id }

        val candidates =
            eligibleSeriesIds.mapNotNull { seriesId ->
                val series = seriesById[seriesId] ?: return@mapNotNull null
                val chapters = chaptersBySeriesId[seriesId].orEmpty()
                if (chapters.isEmpty()) return@mapNotNull null
                val lastReadMs =
                    chapters.maxOfOrNull { ch ->
                        ch.id?.let { historyByChapterId[it]?.last_read } ?: 0L
                    } ?: 0L
                UpNextCandidate(
                    series = series,
                    categoryIds = categoriesBySeriesId[seriesId].orEmpty(),
                    chapters = chapters,
                    lastReadTimestampMs = lastReadMs,
                    inLibrary = series.favorite,
                )
            }

        return build(
            candidates = candidates,
            categories = categories,
            nowMillis = nowMillis,
            maxItems = maxItems,
            extraExcludedCategoryIds = extraExcludedCategoryIds,
        )
    }

    private fun scoreCandidate(
        candidate: UpNextCandidate,
        nowMillis: Long,
    ): UpNextEntry? {
        val series = candidate.series
        val seriesId = series.id ?: return null
        val chapters = candidate.chapters
        val unreadChapters = chapters.filter { !it.read }
        if (unreadChapters.isEmpty()) return null

        val inProgress =
            unreadChapters
                .filter { it.last_page_read > 0 }
                .sortedWith(readingOrderComparator())
        if (inProgress.isNotEmpty()) {
            val chapter = inProgress.first()
            val activityMs = maxOf(candidate.lastReadTimestampMs, chapterTimestamp(chapter))
            return buildEntry(
                series = series,
                seriesId = seriesId,
                chapter = chapter,
                unreadCount = unreadChapters.size,
                reason = UpNextReason.MID_CHAPTER_RESUME,
                score = activityMs,
                lastActivityMs = activityMs,
            )
        }

        val hasReadHistory = chapters.any { it.read } || series.read > 0 || candidate.lastReadTimestampMs > 0L
        if (!hasReadHistory) return null

        val nextUnread = unreadChapters.minWithOrNull(readingOrderComparator()) ?: return null
        val newestUnreadTs = unreadChapters.maxOf { chapterTimestamp(it) }

        if (series.status == SManga.ONGOING &&
            unreadChapters.size == 1 &&
            isWithinWindow(newestUnreadTs, nowMillis, FRESH_DROP_WINDOW_MS)
        ) {
            return buildEntry(
                series = series,
                seriesId = seriesId,
                chapter = nextUnread,
                unreadCount = unreadChapters.size,
                reason = UpNextReason.FRESH_DROP,
                score = newestUnreadTs,
                lastActivityMs = newestUnreadTs,
            )
        }

        if (candidate.lastReadTimestampMs > 0L &&
            isWithinWindow(candidate.lastReadTimestampMs, nowMillis, ACTIVE_BINGE_WINDOW_MS)
        ) {
            return buildEntry(
                series = series,
                seriesId = seriesId,
                chapter = nextUnread,
                unreadCount = unreadChapters.size,
                reason = UpNextReason.ACTIVE_BINGE,
                score = candidate.lastReadTimestampMs,
                lastActivityMs = candidate.lastReadTimestampMs,
            )
        }

        if (isHiatusReturn(series, chapters, unreadChapters, newestUnreadTs, candidate.lastReadTimestampMs, nowMillis)) {
            return buildEntry(
                series = series,
                seriesId = seriesId,
                chapter = nextUnread,
                unreadCount = unreadChapters.size,
                reason = UpNextReason.HIATUS_RETURN,
                score = newestUnreadTs,
                lastActivityMs = newestUnreadTs,
            )
        }

        return null
    }

    private fun isHiatusReturn(
        series: LibraryManga,
        allChapters: List<Chapter>,
        unreadChapters: List<Chapter>,
        newestUnreadTs: Long,
        lastReadTimestampMs: Long,
        nowMillis: Long,
    ): Boolean {
        if (!isWithinWindow(newestUnreadTs, nowMillis, HIATUS_RETURN_WINDOW_MS)) return false
        if (series.status == SManga.ON_HIATUS) return true

        val unreadIds = unreadChapters.mapNotNull { it.id }.toSet()
        val previousChapterTs =
            allChapters
                .filter { ch -> ch.read || (ch.id != null && ch.id !in unreadIds) }
                .maxOfOrNull { chapterTimestamp(it) }
                ?.takeIf { it > 0L }
                ?: lastReadTimestampMs.takeIf { it > 0L }
                ?: return false

        return newestUnreadTs - previousChapterTs >= HIATUS_GAP_MS
    }

    private fun buildEntry(
        series: LibraryManga,
        seriesId: Long,
        chapter: Chapter,
        unreadCount: Int,
        reason: UpNextReason,
        score: Long,
        lastActivityMs: Long,
    ): UpNextEntry? {
        val chapterId = chapter.id ?: return null
        return UpNextEntry(
            seriesId = seriesId,
            seriesTitle = series.title,
            coverModel = series,
            chapterId = chapterId,
            chapterName = chapter.name,
            chapterNumber = chapter.chapter_number,
            lastPageRead = chapter.last_page_read,
            pagesLeft = chapter.pages_left,
            unreadCount = unreadCount,
            reason = reason,
            score = score,
            lastActivityMs = lastActivityMs,
        )
    }

    private fun chapterTimestamp(chapter: Chapter): Long = maxOf(chapter.date_upload, chapter.date_fetch)

    private fun isWithinWindow(
        timestampMs: Long,
        nowMillis: Long,
        windowMs: Long,
    ): Boolean = timestampMs > 0L && (nowMillis - timestampMs) in 0L..windowMs

    private fun readingOrderComparator(): Comparator<Chapter> =
        Comparator { a, b ->
            when {
                a.isRecognizedNumber && b.isRecognizedNumber -> a.chapter_number.compareTo(b.chapter_number)
                a.isRecognizedNumber -> -1
                b.isRecognizedNumber -> 1
                else -> b.source_order.compareTo(a.source_order)
            }
        }
}
