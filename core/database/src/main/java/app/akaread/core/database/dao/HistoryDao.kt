package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.akaread.core.database.entity.HistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY history_last_read DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE history_chapter_id = :chapterId LIMIT 1")
    suspend fun getByChapterId(chapterId: Long): HistoryEntity?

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
        WHERE chapters.manga_id IN (:mangaIds)
        ORDER BY history.history_last_read DESC
        """,
    )
    suspend fun getByMangaIds(mangaIds: List<Long>): List<HistoryEntity>

    @Query("SELECT * FROM history ORDER BY history_last_read DESC")
    suspend fun getAll(): List<HistoryEntity>

    @Upsert
    suspend fun upsert(history: HistoryEntity): Long

    @Upsert
    suspend fun upsertAll(histories: List<HistoryEntity>): List<Long>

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
}
