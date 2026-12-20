package eu.kanade.tachiyomi.data.database.resolvers

import androidx.core.content.contentValuesOf
import com.pushtorefresh.storio.sqlite.StorIOSQLite
import com.pushtorefresh.storio.sqlite.operations.put.PutResult
import com.pushtorefresh.storio.sqlite.queries.Query
import com.pushtorefresh.storio.sqlite.queries.UpdateQuery
import eu.kanade.tachiyomi.data.database.mappers.HistoryPutResolver
import eu.kanade.tachiyomi.data.database.models.History
import eu.kanade.tachiyomi.data.database.tables.HistoryTable

class HistoryUpsertResolver(
    private val accumulateTimeRead: Boolean = false,
) : HistoryPutResolver() {
    /**
     * Updates last_read time of chapter
     */
    override fun performPut(
        db: StorIOSQLite,
        history: History,
    ): PutResult {
        val updateQuery = mapToUpdateQuery(history)

        val cursor =
            db.lowLevel().query(
                Query
                    .builder()
                    .table(updateQuery.table())
                    .where(updateQuery.where())
                    .whereArgs(updateQuery.whereArgs())
                    .build(),
            )

        return cursor.use { putCursor ->
            if (putCursor.count == 0) {
                val insertQuery = mapToInsertQuery(history)
                val timeRead = if (accumulateTimeRead) history.time_read.coerceAtLeast(0L) else history.time_read
                val insertedId =
                    db.lowLevel().insert(
                        insertQuery,
                        contentValuesOf(
                            HistoryTable.COL_ID to history.id,
                            HistoryTable.COL_CHAPTER_ID to history.chapter_id,
                            HistoryTable.COL_LAST_READ to history.last_read,
                            HistoryTable.COL_TIME_READ to timeRead,
                        ),
                    )
                PutResult.newInsertResult(insertedId, insertQuery.table())
            } else {
                val newTimeRead =
                    if (accumulateTimeRead && putCursor.moveToFirst()) {
                        val timeReadIndex = putCursor.getColumnIndex(HistoryTable.COL_TIME_READ)
                        val existingTimeRead =
                            if (timeReadIndex >= 0 && !putCursor.isNull(timeReadIndex)) {
                                putCursor.getLong(timeReadIndex).coerceAtLeast(0L)
                            } else {
                                0L
                            }
                        existingTimeRead + history.time_read.coerceAtLeast(0L)
                    } else {
                        history.time_read
                    }
                val numberOfRowsUpdated = db.lowLevel().update(updateQuery, mapToUpdateContentValues(history, newTimeRead))
                PutResult.newUpdateResult(numberOfRowsUpdated, updateQuery.table())
            }
        }
    }

    override fun mapToUpdateQuery(obj: History) =
        UpdateQuery
            .builder()
            .table(HistoryTable.TABLE)
            .where("${HistoryTable.COL_CHAPTER_ID} = ?")
            .whereArgs(obj.chapter_id)
            .build()

    private fun mapToUpdateContentValues(
        history: History,
        timeRead: Long,
    ) = contentValuesOf(
        HistoryTable.COL_LAST_READ to history.last_read,
        HistoryTable.COL_TIME_READ to timeRead,
    )
}
