package app.akaread.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import app.akaread.core.database.entity.HistoryEntity
import kotlinx.coroutines.flow.Flow

data class MangaHistoryStatsRow(
    @ColumnInfo(name = "manga_id")
    val mangaId: Long,
    @ColumnInfo(name = "total_read_duration")
    val totalReadDuration: Long,
    @ColumnInfo(name = "first_read_at")
    val firstReadAt: Long?,
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY history_last_read DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE history_chapter_id = :chapterId LIMIT 1")
    suspend fun getByChapterId(chapterId: Long): HistoryEntity?

    @Query("SELECT * FROM history WHERE history_chapter_id = :chapterId LIMIT 1")
    fun getByChapterIdBlocking(chapterId: Long): HistoryEntity?

    @Query(
        """
        SELECT history.* FROM history
        INNER JOIN chapters ON history.history_chapter_id = chapters._id
        WHERE chapters.manga_id = :mangaId
        ORDER BY history.history_last_read DESC
        """,
    )
    suspend fun getByMangaId(mangaId: Long): List<HistoryEntity>

    @Query(
        """
        SELECT history.* FROM history
        INNER JOIN chapters ON history.history_chapter_id = chapters._id
        WHERE chapters.manga_id = :mangaId
        ORDER BY history.history_last_read DESC
        """,
    )
    fun getByMangaIdBlocking(mangaId: Long): List<HistoryEntity>

    @Query(
        """
        SELECT history.* FROM history
        INNER JOIN chapters ON history.history_chapter_id = chapters._id
        WHERE chapters.url = :chapterUrl AND chapters.manga_id = :mangaId
        LIMIT 1
        """,
    )
    fun getByChapterUrlBlocking(
        chapterUrl: String,
        mangaId: Long,
    ): HistoryEntity?

    @Query("SELECT SUM(history_time_read) FROM history")
    fun getTotalReadDurationBlocking(): Long?

    @Query(
        """
        SELECT
            chapters.manga_id AS manga_id,
            COALESCE(SUM(history.history_time_read), 0) AS total_read_duration,
            MIN(CASE WHEN history.history_last_read > 0 THEN history.history_last_read END) AS first_read_at
        FROM history
        INNER JOIN chapters ON history.history_chapter_id = chapters._id
        INNER JOIN mangas ON chapters.manga_id = mangas._id
        WHERE mangas.favorite = 1
        GROUP BY chapters.manga_id
        """,
    )
    fun getFavoriteMangaHistoryStatsBlocking(): List<MangaHistoryStatsRow>

    @Query(
        """
        SELECT history.* FROM history
        INNER JOIN chapters ON history.history_chapter_id = chapters._id
        WHERE chapters.manga_id IN (:mangaIds)
        ORDER BY history.history_last_read DESC
        """,
    )
    suspend fun getByMangaIds(mangaIds: List<Long>): List<HistoryEntity>

    @Query("SELECT * FROM history ORDER BY history_last_read DESC")
    suspend fun getAll(): List<HistoryEntity>

    @Query("SELECT * FROM history ORDER BY history_last_read DESC")
    fun getAllBlocking(): List<HistoryEntity>

    @Insert
    fun insertBlocking(history: HistoryEntity): Long

    @Query("UPDATE history SET history_last_read = :lastRead, history_time_read = :timeRead WHERE history_chapter_id = :chapterId")
    fun updateByChapterIdBlocking(
        chapterId: Long,
        lastRead: Long,
        timeRead: Long,
    ): Int

    @Query("SELECT history_id FROM history WHERE history_chapter_id = :chapterId LIMIT 1")
    suspend fun getIdByChapterId(chapterId: Long): Long?

    @Insert
    suspend fun insertRaw(history: HistoryEntity): Long

    @Update
    suspend fun updateRaw(history: HistoryEntity): Int

    // Room @Upsert falls back to UPDATE WHERE history_id = 0 when a unique history_chapter_id conflict hits with id == 0.
    @Transaction
    suspend fun upsert(history: HistoryEntity): Long {
        val existingId = getIdByChapterId(history.chapterId)
        return when {
            existingId != null -> {
                updateRaw(history.copy(id = existingId))
                -1L
            }
            history.id != 0L && updateRaw(history) > 0 -> -1L
            else -> insertRaw(history)
        }
    }

    @Transaction
    suspend fun upsertAll(histories: List<HistoryEntity>): List<Long> =
        histories.map { history ->
            val existingId = getIdByChapterId(history.chapterId)
            when {
                existingId != null -> {
                    updateRaw(history.copy(id = existingId))
                    -1L
                }
                history.id != 0L && updateRaw(history) > 0 -> -1L
                else -> insertRaw(history)
            }
        }

    @Query("DELETE FROM history WHERE history_chapter_id = :chapterId")
    suspend fun deleteByChapterId(chapterId: Long)

    @Query(
        """
        DELETE FROM history WHERE history_chapter_id IN (
            SELECT _id FROM chapters WHERE manga_id = :mangaId
        )
        """,
    )
    suspend fun deleteByMangaId(mangaId: Long)

    @Query("DELETE FROM history")
    suspend fun deleteAll()

    @Query("DELETE FROM history")
    fun deleteAllBlocking(): Int

    @Query("DELETE FROM history WHERE history_last_read = 0")
    fun deleteNoLastReadBlocking(): Int
}
