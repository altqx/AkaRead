package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import app.akaread.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM manga_sync WHERE manga_id = :mangaId ORDER BY sync_id ASC")
    fun observeByMangaId(mangaId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM manga_sync WHERE _id = :id")
    suspend fun getById(id: Long): TrackEntity?

    @Query("SELECT * FROM manga_sync WHERE manga_id = :mangaId ORDER BY sync_id ASC")
    suspend fun getByMangaId(mangaId: Long): List<TrackEntity>

    @Query("SELECT * FROM manga_sync WHERE manga_id = :mangaId ORDER BY sync_id ASC")
    fun getByMangaIdBlocking(mangaId: Long): List<TrackEntity>

    @Query("SELECT * FROM manga_sync WHERE manga_id IN (:mangaIds) ORDER BY manga_id ASC, sync_id ASC")
    suspend fun getByMangaIds(mangaIds: List<Long>): List<TrackEntity>

    @Query("SELECT * FROM manga_sync ORDER BY manga_id ASC, sync_id ASC")
    suspend fun getAll(): List<TrackEntity>

    @Query("SELECT * FROM manga_sync ORDER BY manga_id ASC, sync_id ASC")
    fun getAllBlocking(): List<TrackEntity>

    @Upsert
    suspend fun upsert(track: TrackEntity): Long

    @Upsert
    fun upsertBlocking(track: TrackEntity): Long

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>): List<Long>

    @Upsert
    fun upsertAllBlocking(tracks: List<TrackEntity>): List<Long>

    @Query("DELETE FROM manga_sync WHERE manga_id = :mangaId AND sync_id = :syncId")
    suspend fun deleteByMangaIdAndSyncId(
        mangaId: Long,
        syncId: Int,
    )

    @Query("DELETE FROM manga_sync WHERE manga_id = :mangaId AND sync_id = :syncId")
    fun deleteByMangaIdAndSyncIdBlocking(
        mangaId: Long,
        syncId: Int,
    ): Int

    @Query("DELETE FROM manga_sync WHERE _id = :id")
    suspend fun deleteById(id: Long)
}
