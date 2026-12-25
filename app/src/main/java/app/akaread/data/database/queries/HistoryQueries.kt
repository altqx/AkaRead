package app.akaread.data.database.queries

import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteDatabase
import app.akaread.core.database.entity.HistoryEntity
import app.akaread.data.database.DbDeleteResult
import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.History
import app.akaread.data.database.models.MangaChapterHistory
import app.akaread.data.database.queryRaw
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toMangaChapterHistory
import app.akaread.ui.recents.RecentsPresenter
import app.akaread.util.lang.sqLite

interface HistoryQueries : DbProvider {
    fun getAllHistory(): DbOperation<List<History>> =
        DbOperation {
            roomDb.historyDao().getAllBlocking().map { it.toAppModel() }
        }

    fun getHistoryUngrouped(
        search: String = "",
        offset: Int,
        isResuming: Boolean,
    ): DbOperation<List<MangaChapterHistory>> =
        DbOperation {
            roomDb.queryRaw(getRecentHistoryUngrouped(search.sqLite, offset, isResuming)) {
                it.toMangaChapterHistory()
            }
        }

    fun getRecentMangaLimit(
        search: String = "",
        offset: Int,
        isResuming: Boolean,
    ): DbOperation<List<MangaChapterHistory>> =
        DbOperation {
            if (search.isBlank()) {
                queryRecentMangaLimitStreaming(roomDb.openHelper.readableDatabase, offset, isResuming)
            } else {
                roomDb.queryRaw(getRecentMangasLimitQuery(search.sqLite, offset, isResuming)) {
                    it.toMangaChapterHistory()
                }
            }
        }

    fun getHistoryPerPeriod(
        startDate: Long,
        endDate: Long,
    ): DbOperation<List<MangaChapterHistory>> =
        DbOperation {
            roomDb.queryRaw(getHistoryPerPeriodQuery(startDate, endDate)) {
                it.toMangaChapterHistory()
            }
        }

    fun getAllRecentsTypes(
        search: String = "",
        includeRead: Boolean,
        endless: Boolean,
        offset: Int,
        isResuming: Boolean,
        customLimit: Int = 0,
    ): DbOperation<List<MangaChapterHistory>> =
        DbOperation {
            roomDb.queryRaw(
                getAllRecentsType(
                    search.sqLite,
                    includeRead,
                    endless,
                    offset,
                    isResuming,
                    customLimit,
                ),
            ) {
                it.toMangaChapterHistory()
            }
        }

    fun getHistoryByMangaId(mangaId: Long): DbOperation<List<History>> =
        DbOperation {
            roomDb.historyDao().getByMangaIdBlocking(mangaId).map { it.toAppModel() }
        }

    fun getTotalReadDuration(): Long =
        roomDb.historyDao().getTotalReadDurationBlocking()?.coerceAtLeast(0L) ?: 0L

    fun getHistoryByChapterUrl(
        chapterUrl: String,
        mangaId: Long,
    ): DbOperation<History?> =
        DbOperation {
            roomDb.historyDao().getByChapterUrlBlocking(chapterUrl, mangaId)?.toAppModel()
        }

    fun upsertHistoryLastRead(history: History): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.inTransactionReturn {
                upsertHistoryInternal(history, accumulateTimeRead = false)
            }
        }

    fun upsertHistoryReadingProgress(history: History): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.inTransactionReturn {
                upsertHistoryInternal(history, accumulateTimeRead = true)
            }
        }

    fun upsertHistoryLastRead(historyList: List<History>): DbOperation<DbPutResults<History>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val results = LinkedHashMap<History, DbPutResult>(historyList.size)
                historyList.forEach { history ->
                    results[history] = upsertHistoryInternal(history, accumulateTimeRead = false)
                }
                DbPutResults(results)
            }
        }

    private fun upsertHistoryInternal(
        history: History,
        accumulateTimeRead: Boolean,
    ): DbPutResult {
        val dao = roomDb.historyDao()
        val existing = dao.getByChapterIdBlocking(history.chapter_id)
        return if (existing == null) {
            val timeRead = if (accumulateTimeRead) history.time_read.coerceAtLeast(0L) else history.time_read
            val insertedId =
                dao.insertBlocking(
                    HistoryEntity(
                        id = history.id ?: 0L,
                        chapterId = history.chapter_id,
                        lastRead = history.last_read,
                        timeRead = timeRead,
                    ),
                )
            DbPutResult(insertedId = insertedId)
        } else {
            val newTimeRead =
                if (accumulateTimeRead) {
                    existing.timeRead.coerceAtLeast(0L) + history.time_read.coerceAtLeast(0L)
                } else {
                    history.time_read
                }
            val updated = dao.updateByChapterIdBlocking(history.chapter_id, history.last_read, newTimeRead)
            DbPutResult(numberOfRowsUpdated = updated)
        }
    }

    fun deleteHistory(): DbOperation<DbDeleteResult> =
        DbOperation {
            DbDeleteResult(roomDb.historyDao().deleteAllBlocking())
        }

    fun deleteHistoryNoLastRead(): DbOperation<DbDeleteResult> =
        DbOperation {
            DbDeleteResult(roomDb.historyDao().deleteNoLastReadBlocking())
        }
}

internal fun queryRecentMangaLimitStreaming(
    db: SupportSQLiteDatabase,
    offset: Int,
    isResuming: Boolean,
): List<MangaChapterHistory> {
    val effectiveOffset = if (isResuming && offset > 0) 0 else offset.coerceAtLeast(0)
    val effectiveLimit = if (isResuming && offset > 0) offset else RecentsPresenter.ENDLESS_LIMIT
    if (effectiveLimit <= 0) return emptyList()
    val targetUnique = effectiveOffset + effectiveLimit
    val seenMangaIds = HashSet<Long>(targetUnique * 2)
    val results = ArrayList<MangaChapterHistory>(effectiveLimit)
    db.query(SimpleSQLiteQuery(getRecentMangasStreamingQuery())).use { cursor ->
        val mangaIdCol = cursor.getColumnIndex("mangaId")
        while (cursor.moveToNext()) {
            val mangaId = cursor.getLong(mangaIdCol)
            if (!seenMangaIds.add(mangaId)) continue
            if (seenMangaIds.size > effectiveOffset) {
                results.add(cursor.toMangaChapterHistory())
            }
            if (seenMangaIds.size >= targetUnique) break
        }
    }
    return results
}
