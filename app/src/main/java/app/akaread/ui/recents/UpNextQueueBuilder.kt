package app.akaread.ui.recents

import androidx.compose.runtime.Immutable
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.decodeChapterRichMetadata
import app.akaread.data.database.decodeContentAccess
import app.akaread.data.database.decodeMangaRichMetadata
import app.akaread.data.database.memoAdapter
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.CategoryImpl
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.tables.CategoryTable
import app.akaread.data.database.tables.ChapterTable
import app.akaread.data.database.tables.HistoryTable
import app.akaread.data.database.tables.MangaCategoryTable
import app.akaread.data.database.tables.MangaTable
import app.akaread.data.database.updateStrategyAdapter
import app.akaread.ui.library.smart.CategoryPrivacyFlags
import app.akaread.util.chapter.ChapterUtil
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
            .sortedWith(entryComparator)
            .take(maxItems)
    }

    fun loadFromDatabase(
        db: DatabaseHelper,
        nowMillis: Long = System.currentTimeMillis(),
        maxItems: Int = DEFAULT_MAX_ITEMS,
        extraExcludedCategoryIds: Set<Int> = emptySet(),
    ): List<UpNextEntry> =
        loadFromSqlite(
            sqliteDb = db.roomDb.openHelper.readableDatabase,
            nowMillis = nowMillis,
            maxItems = maxItems,
            extraExcludedCategoryIds = extraExcludedCategoryIds,
        )

    internal fun loadFromSqlite(
        sqliteDb: SupportSQLiteDatabase,
        nowMillis: Long = System.currentTimeMillis(),
        maxItems: Int = DEFAULT_MAX_ITEMS,
        extraExcludedCategoryIds: Set<Int> = emptySet(),
    ): List<UpNextEntry> {
        if (maxItems <= 0) return emptyList()

        val categories = queryCategories(sqliteDb)
        val excludedCategoryIds = CategoryPrivacyFlags.excludedCategoryIds(categories) + extraExcludedCategoryIds
        val excludedSeriesIds = queryExcludedSeriesIds(sqliteDb, excludedCategoryIds)
        val evaluatedSeriesIds = HashSet<Long>()
        val entriesByTier = Array(UpNextReason.entries.size) { mutableListOf<UpNextEntry>() }

        fun evaluateBatch(candidateIds: List<Long>) {
            val freshIds =
                candidateIds.filter { id ->
                    id !in excludedSeriesIds && evaluatedSeriesIds.add(id)
                }
            if (freshIds.isEmpty()) return

            val seriesById = queryFavoriteSeriesByIds(sqliteDb, freshIds)
            if (seriesById.isEmpty()) return

            val categoriesBySeriesId = queryCategoriesBySeriesIds(sqliteDb, seriesById.keys)
            val eligibleIds =
                seriesById.keys.filter { seriesId ->
                    val cats = categoriesBySeriesId[seriesId] ?: setOf(0)
                    cats.none { it in excludedCategoryIds }
                }
            if (eligibleIds.isEmpty()) return

            val chaptersBySeriesId = queryChaptersBySeriesIds(sqliteDb, eligibleIds)
            val lastReadBySeriesId = queryMaxLastReadBySeriesIds(sqliteDb, eligibleIds)

            for (seriesId in eligibleIds) {
                val series = seriesById[seriesId] ?: continue
                val chapters = chaptersBySeriesId[seriesId].orEmpty()
                if (chapters.isEmpty()) continue
                val excludedScanlators = ChapterUtil.getExcludedScanlators(series.filtered_scanlators)
                val visibleChapters =
                    if (excludedScanlators.isEmpty()) {
                        chapters
                    } else {
                        chapters.filterNot { ChapterUtil.isChapterExcluded(it.scanlator, excludedScanlators) }
                    }
                val unreadCount = visibleChapters.count { !it.read }
                if (unreadCount <= 0) continue
                series.unread = unreadCount
                series.read = visibleChapters.count { it.read }
                val candidate =
                    UpNextCandidate(
                        series = series,
                        categoryIds = categoriesBySeriesId[seriesId] ?: setOf(0),
                        chapters = visibleChapters,
                        lastReadTimestampMs = lastReadBySeriesId[seriesId] ?: 0L,
                        inLibrary = series.favorite,
                    )
                val entry = scoreCandidate(candidate, nowMillis, chaptersAlreadyFiltered = true) ?: continue
                entriesByTier[entry.reason.priorityTier].add(entry)
            }
        }

        val tier0Ids = queryTier0CandidateIds(sqliteDb, excludedSeriesIds)
        if (tier0Ids.isNotEmpty()) {
            evaluateBatch(tier0Ids)
        }
        if (entriesByTier[0].size >= maxItems) {
            return finalizeEntries(entriesByTier, maxItems)
        }

        val remainingForTier1 = maxItems - entriesByTier[0].size
        val tier1Candidates = queryTier1Candidates(sqliteDb, nowMillis, excludedSeriesIds, evaluatedSeriesIds)
        evaluateRankedCandidates(
            rankedCandidates = tier1Candidates,
            targetBucket = entriesByTier[1],
            needed = remainingForTier1,
            evaluateBatch = ::evaluateBatch,
        )
        if (entriesByTier[0].size + entriesByTier[1].size >= maxItems) {
            return finalizeEntries(entriesByTier, maxItems)
        }

        val remainingForTier2 = maxItems - entriesByTier[0].size - entriesByTier[1].size
        streamTier2Candidates(
            sqliteDb = sqliteDb,
            nowMillis = nowMillis,
            excludedSeriesIds = excludedSeriesIds,
            evaluatedSeriesIds = evaluatedSeriesIds,
            tier2Bucket = entriesByTier[2],
            needed = remainingForTier2,
            evaluateBatch = ::evaluateBatch,
        )
        if (entriesByTier[0].size + entriesByTier[1].size + entriesByTier[2].size >= maxItems) {
            return finalizeEntries(entriesByTier, maxItems)
        }

        val remainingForTier3 = maxItems - entriesByTier[0].size - entriesByTier[1].size - entriesByTier[2].size
        val tier3Candidates = queryTier3Candidates(sqliteDb, nowMillis, excludedSeriesIds, evaluatedSeriesIds)
        evaluateRankedCandidates(
            rankedCandidates = tier3Candidates,
            targetBucket = entriesByTier[3],
            needed = remainingForTier3,
            evaluateBatch = ::evaluateBatch,
        )

        return finalizeEntries(entriesByTier, maxItems)
    }

    private fun evaluateRankedCandidates(
        rankedCandidates: List<Pair<Long, Long>>,
        targetBucket: MutableList<UpNextEntry>,
        needed: Int,
        evaluateBatch: (List<Long>) -> Unit,
    ) {
        if (rankedCandidates.isEmpty() || needed <= 0) return
        val batchSize = maxOf(needed * 2, 32)
        var index = 0
        while (index < rankedCandidates.size) {
            if (targetBucket.size >= needed) {
                val cutoffScore = nthLargestScore(targetBucket, needed)
                if (rankedCandidates[index].second < cutoffScore) break
            }
            val end = minOf(index + batchSize, rankedCandidates.size)
            val batchIds = ArrayList<Long>(end - index)
            for (i in index until end) {
                batchIds.add(rankedCandidates[i].first)
            }
            evaluateBatch(batchIds)
            index = end
        }
    }

    private fun nthLargestScore(
        entries: List<UpNextEntry>,
        n: Int,
    ): Long = entries.map { it.score }.sortedDescending()[n - 1]

    private fun finalizeEntries(
        entriesByTier: Array<MutableList<UpNextEntry>>,
        maxItems: Int,
    ): List<UpNextEntry> {
        val combined = ArrayList<UpNextEntry>(entriesByTier.sumOf { it.size })
        entriesByTier.forEach { combined.addAll(it) }
        return combined.sortedWith(entryComparator).take(maxItems)
    }

    private fun queryCategories(sqliteDb: SupportSQLiteDatabase): List<Category> {
        val categories = ArrayList<Category>()
        val sql =
            """
            SELECT ${CategoryTable.COL_ID}, ${CategoryTable.COL_NAME}, ${CategoryTable.COL_ORDER}, ${CategoryTable.COL_FLAGS}
            FROM ${CategoryTable.TABLE}
            ORDER BY ${CategoryTable.COL_ORDER} ASC
            """.trimIndent()
        sqliteDb.query(SimpleSQLiteQuery(sql)).use { cursor ->
            while (cursor.moveToNext()) {
                categories.add(
                    CategoryImpl().apply {
                        id = cursor.getInt(0)
                        name = cursor.getString(1)
                        order = cursor.getInt(2)
                        flags = cursor.getInt(3)
                    },
                )
            }
        }
        return categories
    }

    private fun queryExcludedSeriesIds(
        sqliteDb: SupportSQLiteDatabase,
        excludedCategoryIds: Set<Int>,
    ): Set<Long> {
        val nonZero = excludedCategoryIds.filter { it != 0 }
        if (nonZero.isEmpty()) return emptySet()
        val excluded = HashSet<Long>()
        nonZero.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql =
                """
                SELECT ${MangaCategoryTable.COL_MANGA_ID}
                FROM ${MangaCategoryTable.TABLE}
                WHERE ${MangaCategoryTable.COL_CATEGORY_ID} IN ($placeholders)
                """.trimIndent()
            sqliteDb.query(SimpleSQLiteQuery(sql, chunk.toTypedArray())).use { cursor ->
                while (cursor.moveToNext()) {
                    excluded.add(cursor.getLong(0))
                }
            }
        }
        return excluded
    }

    // No DISTINCT in SQL so SQLite uses covering index chapters_in_progress_idx instead of scanning all unread chapters.
    private fun queryTier0CandidateIds(
        sqliteDb: SupportSQLiteDatabase,
        excludedSeriesIds: Set<Long>,
    ): List<Long> {
        val ids = LinkedHashSet<Long>()
        val sql =
            """
            SELECT c.${ChapterTable.COL_MANGA_ID}
            FROM ${ChapterTable.TABLE} c
            CROSS JOIN ${MangaTable.TABLE} m ON m.${MangaTable.COL_ID} = c.${ChapterTable.COL_MANGA_ID}
            WHERE c.${ChapterTable.COL_READ} = 0
              AND c.${ChapterTable.COL_LAST_PAGE_READ} > 0
              AND m.${MangaTable.COL_FAVORITE} = 1
            """.trimIndent()
        sqliteDb.query(SimpleSQLiteQuery(sql)).use { cursor ->
            while (cursor.moveToNext()) {
                val mangaId = cursor.getLong(0)
                if (mangaId !in excludedSeriesIds) {
                    ids.add(mangaId)
                }
            }
        }
        return ids.toList()
    }

    private fun queryTier1Candidates(
        sqliteDb: SupportSQLiteDatabase,
        nowMillis: Long,
        excludedSeriesIds: Set<Long>,
        evaluatedSeriesIds: Set<Long>,
    ): List<Pair<Long, Long>> {
        if (nowMillis <= 0L) return emptyList()
        val cutoff = maxOf(1L, nowMillis - FRESH_DROP_WINDOW_MS)
        val bestTsByManga = HashMap<Long, Long>()

        val fetchSql =
            """
            SELECT c.${ChapterTable.COL_MANGA_ID}, MAX(c.${ChapterTable.COL_DATE_UPLOAD}, c.${ChapterTable.COL_DATE_FETCH}) AS ts
            FROM ${ChapterTable.TABLE} c
            CROSS JOIN ${MangaTable.TABLE} m ON m.${MangaTable.COL_ID} = c.${ChapterTable.COL_MANGA_ID}
            WHERE c.${ChapterTable.COL_DATE_FETCH} >= ? AND c.${ChapterTable.COL_DATE_FETCH} <= ?
              AND c.${ChapterTable.COL_READ} = 0
              AND c.${ChapterTable.COL_LAST_PAGE_READ} <= 0
              AND c.${ChapterTable.COL_DATE_UPLOAD} <= ?
              AND m.${MangaTable.COL_FAVORITE} = 1
              AND m.${MangaTable.COL_STATUS} = ${SManga.ONGOING}
              AND NOT EXISTS (
                  SELECT 1 FROM ${ChapterTable.TABLE} c2
                  WHERE c2.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                    AND c2.${ChapterTable.COL_READ} = 0
                    AND c2.${ChapterTable.COL_ID} != c.${ChapterTable.COL_ID}
              )
              AND (
                  EXISTS (SELECT 1 FROM ${ChapterTable.TABLE} cr WHERE cr.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID} AND cr.${ChapterTable.COL_READ} = 1)
                  OR EXISTS (
                      SELECT 1 FROM ${ChapterTable.TABLE} ch
                      JOIN ${HistoryTable.TABLE} h ON h.${HistoryTable.COL_CHAPTER_ID} = ch.${ChapterTable.COL_ID}
                      WHERE ch.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                        AND h.${HistoryTable.COL_LAST_READ} > 0
                  )
              )
            """.trimIndent()
        collectMaxTimestamps(
            sqliteDb = sqliteDb,
            sql = fetchSql,
            args = arrayOf(cutoff, nowMillis, nowMillis),
            excludedSeriesIds = excludedSeriesIds,
            evaluatedSeriesIds = evaluatedSeriesIds,
            out = bestTsByManga,
        )

        val uploadSql =
            """
            SELECT c.${ChapterTable.COL_MANGA_ID}, c.${ChapterTable.COL_DATE_UPLOAD} AS ts
            FROM ${ChapterTable.TABLE} c
            CROSS JOIN ${MangaTable.TABLE} m ON m.${MangaTable.COL_ID} = c.${ChapterTable.COL_MANGA_ID}
            WHERE c.${ChapterTable.COL_READ} = 0
              AND c.${ChapterTable.COL_DATE_UPLOAD} >= ? AND c.${ChapterTable.COL_DATE_UPLOAD} <= ?
              AND c.${ChapterTable.COL_DATE_FETCH} < ?
              AND c.${ChapterTable.COL_LAST_PAGE_READ} <= 0
              AND m.${MangaTable.COL_FAVORITE} = 1
              AND m.${MangaTable.COL_STATUS} = ${SManga.ONGOING}
              AND NOT EXISTS (
                  SELECT 1 FROM ${ChapterTable.TABLE} c2
                  WHERE c2.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                    AND c2.${ChapterTable.COL_READ} = 0
                    AND c2.${ChapterTable.COL_ID} != c.${ChapterTable.COL_ID}
              )
              AND (
                  EXISTS (SELECT 1 FROM ${ChapterTable.TABLE} cr WHERE cr.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID} AND cr.${ChapterTable.COL_READ} = 1)
                  OR EXISTS (
                      SELECT 1 FROM ${ChapterTable.TABLE} ch
                      JOIN ${HistoryTable.TABLE} h ON h.${HistoryTable.COL_CHAPTER_ID} = ch.${ChapterTable.COL_ID}
                      WHERE ch.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                        AND h.${HistoryTable.COL_LAST_READ} > 0
                  )
              )
            """.trimIndent()
        collectMaxTimestamps(
            sqliteDb = sqliteDb,
            sql = uploadSql,
            args = arrayOf(cutoff, nowMillis, cutoff),
            excludedSeriesIds = excludedSeriesIds,
            evaluatedSeriesIds = evaluatedSeriesIds,
            out = bestTsByManga,
        )

        return bestTsByManga.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    private fun streamTier2Candidates(
        sqliteDb: SupportSQLiteDatabase,
        nowMillis: Long,
        excludedSeriesIds: Set<Long>,
        evaluatedSeriesIds: Set<Long>,
        tier2Bucket: MutableList<UpNextEntry>,
        needed: Int,
        evaluateBatch: (List<Long>) -> Unit,
    ) {
        if (nowMillis <= 0L || needed <= 0) return
        val cutoff = maxOf(1L, nowMillis - ACTIVE_BINGE_WINDOW_MS)
        val sql =
            """
            SELECT c.${ChapterTable.COL_MANGA_ID}, h.${HistoryTable.COL_LAST_READ}
            FROM ${HistoryTable.TABLE} h
            CROSS JOIN ${ChapterTable.TABLE} c ON c.${ChapterTable.COL_ID} = h.${HistoryTable.COL_CHAPTER_ID}
            CROSS JOIN ${MangaTable.TABLE} m ON m.${MangaTable.COL_ID} = c.${ChapterTable.COL_MANGA_ID}
            WHERE h.${HistoryTable.COL_LAST_READ} >= ? AND h.${HistoryTable.COL_LAST_READ} <= ?
              AND m.${MangaTable.COL_FAVORITE} = 1
              AND EXISTS (
                  SELECT 1 FROM ${ChapterTable.TABLE} uc
                  WHERE uc.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                    AND uc.${ChapterTable.COL_READ} = 0
              )
            ORDER BY h.${HistoryTable.COL_LAST_READ} DESC
            """.trimIndent()

        val batchSize = maxOf(needed * 2, 24)
        val streamSeen = HashSet<Long>(batchSize * 2)
        val batch = ArrayList<Long>(batchSize)
        var cutoffScore = Long.MIN_VALUE

        sqliteDb.query(SimpleSQLiteQuery(sql, arrayOf(cutoff, nowMillis))).use { cursor ->
            while (cursor.moveToNext()) {
                val mangaId = cursor.getLong(0)
                val lastRead = cursor.getLong(1)
                if (cutoffScore != Long.MIN_VALUE && lastRead < cutoffScore) break
                if (mangaId in excludedSeriesIds || mangaId in evaluatedSeriesIds || !streamSeen.add(mangaId)) {
                    continue
                }
                batch.add(mangaId)
                if (batch.size >= batchSize) {
                    evaluateBatch(batch)
                    batch.clear()
                    if (tier2Bucket.size >= needed) {
                        cutoffScore = nthLargestScore(tier2Bucket, needed)
                    }
                }
            }
        }
        if (batch.isNotEmpty()) {
            evaluateBatch(batch)
        }
    }

    private fun queryTier3Candidates(
        sqliteDb: SupportSQLiteDatabase,
        nowMillis: Long,
        excludedSeriesIds: Set<Long>,
        evaluatedSeriesIds: Set<Long>,
    ): List<Pair<Long, Long>> {
        if (nowMillis <= 0L) return emptyList()
        val returnCutoff = maxOf(1L, nowMillis - HIATUS_RETURN_WINDOW_MS)
        val prevMaxTs = nowMillis - HIATUS_GAP_MS
        val bestTsByManga = HashMap<Long, Long>()

        val fetchSql =
            """
            SELECT c.${ChapterTable.COL_MANGA_ID}, MAX(c.${ChapterTable.COL_DATE_UPLOAD}, c.${ChapterTable.COL_DATE_FETCH}) AS ts
            FROM ${ChapterTable.TABLE} c
            CROSS JOIN ${MangaTable.TABLE} m ON m.${MangaTable.COL_ID} = c.${ChapterTable.COL_MANGA_ID}
            WHERE c.${ChapterTable.COL_DATE_FETCH} >= ? AND c.${ChapterTable.COL_DATE_FETCH} <= ?
              AND c.${ChapterTable.COL_READ} = 0
              AND c.${ChapterTable.COL_DATE_UPLOAD} <= ?
              AND m.${MangaTable.COL_FAVORITE} = 1
              AND (
                  EXISTS (SELECT 1 FROM ${ChapterTable.TABLE} cr WHERE cr.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID} AND cr.${ChapterTable.COL_READ} = 1)
                  OR EXISTS (
                      SELECT 1 FROM ${ChapterTable.TABLE} ch
                      JOIN ${HistoryTable.TABLE} h ON h.${HistoryTable.COL_CHAPTER_ID} = ch.${ChapterTable.COL_ID}
                      WHERE ch.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                        AND h.${HistoryTable.COL_LAST_READ} > 0
                  )
              )
              AND (
                  m.${MangaTable.COL_STATUS} = ${SManga.ON_HIATUS}
                  OR NOT EXISTS (
                      SELECT 1 FROM ${ChapterTable.TABLE} cr2
                      WHERE cr2.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                        AND cr2.${ChapterTable.COL_READ} = 1
                        AND (cr2.${ChapterTable.COL_DATE_UPLOAD} > ? OR cr2.${ChapterTable.COL_DATE_FETCH} > ?)
                  )
              )
            """.trimIndent()
        collectMaxTimestamps(
            sqliteDb = sqliteDb,
            sql = fetchSql,
            args = arrayOf(returnCutoff, nowMillis, nowMillis, prevMaxTs, prevMaxTs),
            excludedSeriesIds = excludedSeriesIds,
            evaluatedSeriesIds = evaluatedSeriesIds,
            out = bestTsByManga,
        )

        val uploadSql =
            """
            SELECT c.${ChapterTable.COL_MANGA_ID}, c.${ChapterTable.COL_DATE_UPLOAD} AS ts
            FROM ${ChapterTable.TABLE} c
            CROSS JOIN ${MangaTable.TABLE} m ON m.${MangaTable.COL_ID} = c.${ChapterTable.COL_MANGA_ID}
            WHERE c.${ChapterTable.COL_READ} = 0
              AND c.${ChapterTable.COL_DATE_UPLOAD} >= ? AND c.${ChapterTable.COL_DATE_UPLOAD} <= ?
              AND c.${ChapterTable.COL_DATE_FETCH} < ?
              AND m.${MangaTable.COL_FAVORITE} = 1
              AND (
                  EXISTS (SELECT 1 FROM ${ChapterTable.TABLE} cr WHERE cr.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID} AND cr.${ChapterTable.COL_READ} = 1)
                  OR EXISTS (
                      SELECT 1 FROM ${ChapterTable.TABLE} ch
                      JOIN ${HistoryTable.TABLE} h ON h.${HistoryTable.COL_CHAPTER_ID} = ch.${ChapterTable.COL_ID}
                      WHERE ch.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                        AND h.${HistoryTable.COL_LAST_READ} > 0
                  )
              )
              AND (
                  m.${MangaTable.COL_STATUS} = ${SManga.ON_HIATUS}
                  OR NOT EXISTS (
                      SELECT 1 FROM ${ChapterTable.TABLE} cr2
                      WHERE cr2.${ChapterTable.COL_MANGA_ID} = m.${MangaTable.COL_ID}
                        AND cr2.${ChapterTable.COL_READ} = 1
                        AND (cr2.${ChapterTable.COL_DATE_UPLOAD} > ? OR cr2.${ChapterTable.COL_DATE_FETCH} > ?)
                  )
              )
            """.trimIndent()
        collectMaxTimestamps(
            sqliteDb = sqliteDb,
            sql = uploadSql,
            args = arrayOf(returnCutoff, nowMillis, returnCutoff, prevMaxTs, prevMaxTs),
            excludedSeriesIds = excludedSeriesIds,
            evaluatedSeriesIds = evaluatedSeriesIds,
            out = bestTsByManga,
        )

        return bestTsByManga.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    private fun collectMaxTimestamps(
        sqliteDb: SupportSQLiteDatabase,
        sql: String,
        args: Array<out Any?>,
        excludedSeriesIds: Set<Long>,
        evaluatedSeriesIds: Set<Long>,
        out: MutableMap<Long, Long>,
    ) {
        sqliteDb.query(SimpleSQLiteQuery(sql, args)).use { cursor ->
            while (cursor.moveToNext()) {
                val mangaId = cursor.getLong(0)
                if (mangaId in excludedSeriesIds || mangaId in evaluatedSeriesIds) continue
                val ts = cursor.getLong(1)
                val existing = out[mangaId]
                if (existing == null || ts > existing) {
                    out[mangaId] = ts
                }
            }
        }
    }

    private fun queryFavoriteSeriesByIds(
        sqliteDb: SupportSQLiteDatabase,
        seriesIds: List<Long>,
    ): Map<Long, LibraryManga> {
        val result = LinkedHashMap<Long, LibraryManga>(seriesIds.size)
        seriesIds.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql =
                """
                SELECT
                    ${MangaTable.COL_ID},
                    ${MangaTable.COL_SOURCE},
                    ${MangaTable.COL_URL},
                    ${MangaTable.COL_ARTIST},
                    ${MangaTable.COL_AUTHOR},
                    ${MangaTable.COL_DESCRIPTION},
                    ${MangaTable.COL_GENRE},
                    ${MangaTable.COL_TITLE},
                    ${MangaTable.COL_STATUS},
                    ${MangaTable.COL_THUMBNAIL_URL},
                    ${MangaTable.COL_FAVORITE},
                    ${MangaTable.COL_LAST_UPDATE},
                    ${MangaTable.COL_INITIALIZED},
                    ${MangaTable.COL_VIEWER},
                    ${MangaTable.COL_CHAPTER_FLAGS},
                    ${MangaTable.COL_HIDE_TITLE},
                    ${MangaTable.COL_DATE_ADDED},
                    ${MangaTable.COL_FILTERED_SCANLATORS},
                    ${MangaTable.COL_UPDATE_STRATEGY},
                    ${MangaTable.COL_MEMO},
                    ${MangaTable.COL_NOTES},
                    ${MangaTable.COL_FETCH_INTERVAL},
                    ${MangaTable.COL_NEXT_UPDATE},
                    ${MangaTable.COL_RICH_METADATA},
                    ${MangaTable.COL_SOURCE_MIGRATOR_VERSION}
                FROM ${MangaTable.TABLE}
                WHERE ${MangaTable.COL_ID} IN ($placeholders)
                  AND ${MangaTable.COL_FAVORITE} = 1
                """.trimIndent()
            sqliteDb.query(SimpleSQLiteQuery(sql, chunk.toTypedArray())).use { cursor ->
                while (cursor.moveToNext()) {
                    val manga =
                        LibraryManga().apply {
                            id = cursor.getLong(0)
                            source = cursor.getLong(1)
                            url = cursor.getString(2)
                            artist = cursor.getString(3)
                            author = cursor.getString(4)
                            description = cursor.getString(5)
                            genre = cursor.getString(6)
                            title = cursor.getString(7)
                            status = cursor.getInt(8)
                            thumbnail_url = cursor.getString(9)
                            favorite = cursor.getInt(10) == 1
                            last_update = cursor.getLong(11)
                            initialized = cursor.getInt(12) == 1
                            viewer_flags = cursor.getInt(13)
                            chapter_flags = cursor.getInt(14)
                            hide_title = cursor.getInt(15) == 1
                            date_added = cursor.getLong(16)
                            filtered_scanlators = cursor.getString(17)
                            update_strategy = updateStrategyAdapter.decode(cursor.getInt(18))
                            memo = memoAdapter.decode(cursor.getString(19).orEmpty())
                            notes = cursor.getString(20).orEmpty()
                            fetch_interval = cursor.getInt(21)
                            next_update = cursor.getLong(22)
                            decodeMangaRichMetadata(cursor.getString(23), this)
                            source_migrator_version = cursor.getInt(24)
                        }
                    val id = manga.id ?: continue
                    result[id] = manga
                }
            }
        }
        return result
    }

    private fun queryCategoriesBySeriesIds(
        sqliteDb: SupportSQLiteDatabase,
        seriesIds: Collection<Long>,
    ): Map<Long, Set<Int>> {
        val map = HashMap<Long, MutableSet<Int>>(seriesIds.size)
        seriesIds.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql =
                """
                SELECT ${MangaCategoryTable.COL_MANGA_ID}, ${MangaCategoryTable.COL_CATEGORY_ID}
                FROM ${MangaCategoryTable.TABLE}
                WHERE ${MangaCategoryTable.COL_MANGA_ID} IN ($placeholders)
                """.trimIndent()
            sqliteDb.query(SimpleSQLiteQuery(sql, chunk.toTypedArray())).use { cursor ->
                while (cursor.moveToNext()) {
                    map.getOrPut(cursor.getLong(0)) { mutableSetOf() }.add(cursor.getInt(1))
                }
            }
        }
        return map
    }

    private fun queryChaptersBySeriesIds(
        sqliteDb: SupportSQLiteDatabase,
        seriesIds: List<Long>,
    ): Map<Long, List<Chapter>> {
        val map = HashMap<Long, MutableList<Chapter>>(seriesIds.size)
        seriesIds.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql =
                """
                SELECT
                    ${ChapterTable.COL_ID},
                    ${ChapterTable.COL_MANGA_ID},
                    ${ChapterTable.COL_URL},
                    ${ChapterTable.COL_NAME},
                    ${ChapterTable.COL_SCANLATOR},
                    ${ChapterTable.COL_READ},
                    ${ChapterTable.COL_BOOKMARK},
                    ${ChapterTable.COL_LAST_PAGE_READ},
                    ${ChapterTable.COL_PAGES_LEFT},
                    ${ChapterTable.COL_CHAPTER_NUMBER},
                    ${ChapterTable.COL_SOURCE_ORDER},
                    ${ChapterTable.COL_DATE_FETCH},
                    ${ChapterTable.COL_DATE_UPLOAD},
                    ${ChapterTable.COL_MEMO},
                    ${ChapterTable.COL_THUMBNAIL_URL},
                    ${ChapterTable.COL_HAS_MUSIC},
                    ${ChapterTable.COL_CONTENT_ACCESS},
                    ${ChapterTable.COL_RICH_METADATA}
                FROM ${ChapterTable.TABLE}
                WHERE ${ChapterTable.COL_MANGA_ID} IN ($placeholders)
                """.trimIndent()
            sqliteDb.query(SimpleSQLiteQuery(sql, chunk.toTypedArray())).use { cursor ->
                while (cursor.moveToNext()) {
                    val mangaId = cursor.getLong(1)
                    val chapter =
                        ChapterImpl().apply {
                            id = cursor.getLong(0)
                            manga_id = mangaId
                            url = cursor.getString(2)
                            name = cursor.getString(3)
                            scanlator = cursor.getString(4)
                            read = cursor.getInt(5) == 1
                            bookmark = cursor.getInt(6) == 1
                            last_page_read = cursor.getInt(7)
                            pages_left = cursor.getInt(8)
                            chapter_number = cursor.getFloat(9)
                            source_order = cursor.getInt(10)
                            date_fetch = cursor.getLong(11)
                            date_upload = cursor.getLong(12)
                            memo = memoAdapter.decode(cursor.getString(13).orEmpty())
                            thumbnail_url = cursor.getString(14)
                            hasMusic = cursor.getInt(15) == 1
                            contentAccess = decodeContentAccess(cursor.getString(16))
                            decodeChapterRichMetadata(cursor.getString(17), this)
                        }
                    map.getOrPut(mangaId) { ArrayList() }.add(chapter)
                }
            }
        }
        return map
    }

    private fun queryMaxLastReadBySeriesIds(
        sqliteDb: SupportSQLiteDatabase,
        seriesIds: List<Long>,
    ): Map<Long, Long> {
        val map = HashMap<Long, Long>(seriesIds.size)
        seriesIds.chunked(SQLITE_BATCH_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql =
                """
                SELECT c.${ChapterTable.COL_MANGA_ID}, MAX(h.${HistoryTable.COL_LAST_READ})
                FROM ${ChapterTable.TABLE} c
                JOIN ${HistoryTable.TABLE} h ON h.${HistoryTable.COL_CHAPTER_ID} = c.${ChapterTable.COL_ID}
                WHERE c.${ChapterTable.COL_MANGA_ID} IN ($placeholders)
                GROUP BY c.${ChapterTable.COL_MANGA_ID}
                """.trimIndent()
            sqliteDb.query(SimpleSQLiteQuery(sql, chunk.toTypedArray())).use { cursor ->
                while (cursor.moveToNext()) {
                    map[cursor.getLong(0)] = cursor.getLong(1)
                }
            }
        }
        return map
    }

    private fun scoreCandidate(
        candidate: UpNextCandidate,
        nowMillis: Long,
        chaptersAlreadyFiltered: Boolean = false,
    ): UpNextEntry? {
        val series = candidate.series
        val seriesId = series.id ?: return null
        val chapters =
            if (chaptersAlreadyFiltered) {
                candidate.chapters
            } else {
                val excludedScanlators = ChapterUtil.getExcludedScanlators(series.filtered_scanlators)
                if (excludedScanlators.isEmpty()) {
                    candidate.chapters
                } else {
                    candidate.chapters.filterNot { ChapterUtil.isChapterExcluded(it.scanlator, excludedScanlators) }
                }
            }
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
        val status = resolveSeriesStatus(series)

        if (status == SManga.ONGOING &&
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

        if (isHiatusReturn(status, chapters, unreadChapters, newestUnreadTs, candidate.lastReadTimestampMs, nowMillis)) {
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
        status: Int,
        allChapters: List<Chapter>,
        unreadChapters: List<Chapter>,
        newestUnreadTs: Long,
        lastReadTimestampMs: Long,
        nowMillis: Long,
    ): Boolean {
        if (!isWithinWindow(newestUnreadTs, nowMillis, HIATUS_RETURN_WINDOW_MS)) return false
        if (status == SManga.ON_HIATUS) return true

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
            seriesTitle = resolveSeriesTitle(series),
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

    private fun resolveSeriesTitle(series: LibraryManga): String =
        runCatching { series.title }.getOrElse { series.originalTitle }

    private fun resolveSeriesStatus(series: LibraryManga): Int =
        runCatching { series.status }.getOrElse { series.originalStatus }

    private fun chapterTimestamp(chapter: Chapter): Long = maxOf(chapter.date_upload, chapter.date_fetch)

    private fun isWithinWindow(
        timestampMs: Long,
        nowMillis: Long,
        windowMs: Long,
    ): Boolean = timestampMs > 0L && (nowMillis - timestampMs) in 0L..windowMs

    private val entryComparator: Comparator<UpNextEntry> =
        compareBy<UpNextEntry> { it.reason.priorityTier }
            .thenByDescending { it.score }
            .thenBy { it.seriesTitle.lowercase() }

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
