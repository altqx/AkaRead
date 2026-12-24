package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import app.akaread.core.database.entity.ReadingSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ReadingSessionDao {
    @Query("SELECT * FROM reading_sessions ORDER BY started_at DESC")
    fun observeAll(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions ORDER BY started_at DESC")
    suspend fun getAll(): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions ORDER BY started_at DESC")
    fun getAllBlocking(): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions WHERE series_id = :seriesId ORDER BY started_at DESC")
    suspend fun getBySeriesId(seriesId: Long): List<ReadingSessionEntity>

    @Query("SELECT * FROM reading_sessions WHERE chapter_id = :chapterId ORDER BY started_at DESC")
    suspend fun getByChapterId(chapterId: Long): List<ReadingSessionEntity>

    @Query(
        """
        SELECT * FROM reading_sessions
        WHERE started_at >= :startMs AND started_at < :endMs
        ORDER BY started_at ASC
        """,
    )
    suspend fun getInRange(
        startMs: Long,
        endMs: Long,
    ): List<ReadingSessionEntity>

    @Query("SELECT SUM(duration_ms) FROM reading_sessions")
    suspend fun getTotalDurationMs(): Long?

    @Query("SELECT SUM(pages_turned) FROM reading_sessions")
    suspend fun getTotalPagesTurned(): Long?

    @Insert
    suspend fun insert(session: ReadingSessionEntity): Long

    @Insert
    fun insertBlocking(session: ReadingSessionEntity): Long

    @Insert
    suspend fun insertAll(sessions: List<ReadingSessionEntity>): List<Long>

    @Query("DELETE FROM reading_sessions WHERE series_id = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Long)

    @Query("DELETE FROM reading_sessions")
    suspend fun deleteAll()
}
