package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import app.akaread.core.database.entity.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM manga_sync WHERE manga_id = :mangaId ORDER BY sync_id ASC")
    fun observeByMangaId(mangaId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM manga_sync WHERE _id = :id")
    suspend fun getById(id: Long): TrackEntity?

    @Query("SELECT _id FROM manga_sync WHERE manga_id = :mangaId AND sync_id = :syncId LIMIT 1")
    suspend fun getIdByMangaIdAndSyncId(
        mangaId: Long,
        syncId: Int,
    ): Long?

    @Query("SELECT _id FROM manga_sync WHERE manga_id = :mangaId AND sync_id = :syncId LIMIT 1")
    fun getIdByMangaIdAndSyncIdBlocking(
        mangaId: Long,
        syncId: Int,
    ): Long?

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

    @Insert
    suspend fun insertRaw(track: TrackEntity): Long

    @Insert
    fun insertRawBlocking(track: TrackEntity): Long

    @Update
    suspend fun updateRaw(track: TrackEntity): Int

    @Update
    fun updateRawBlocking(track: TrackEntity): Int

    // Room @Upsert falls back to UPDATE WHERE _id = 0 when a unique (manga_id, sync_id) conflict hits with id == 0.
    @Transaction
    suspend fun upsert(track: TrackEntity): Long {
        val existingId = getIdByMangaIdAndSyncId(track.mangaId, track.syncId)
        return when {
            existingId != null -> {
                updateRaw(track.copy(id = existingId))
                -1L
            }
            track.id != 0L && updateRaw(track) > 0 -> -1L
            else -> insertRaw(track)
        }
    }

    @Transaction
    fun upsertBlocking(track: TrackEntity): Long {
        val existingId = getIdByMangaIdAndSyncIdBlocking(track.mangaId, track.syncId)
        return when {
            existingId != null -> {
                updateRawBlocking(track.copy(id = existingId))
                -1L
            }
            track.id != 0L && updateRawBlocking(track) > 0 -> -1L
            else -> insertRawBlocking(track)
        }
    }

    @Transaction
    suspend fun upsertAll(tracks: List<TrackEntity>): List<Long> =
        tracks.map { track ->
            val existingId = getIdByMangaIdAndSyncId(track.mangaId, track.syncId)
            when {
                existingId != null -> {
                    updateRaw(track.copy(id = existingId))
                    -1L
                }
                track.id != 0L && updateRaw(track) > 0 -> -1L
                else -> insertRaw(track)
            }
        }

    @Transaction
    fun upsertAllBlocking(tracks: List<TrackEntity>): List<Long> =
        tracks.map { track ->
            val existingId = getIdByMangaIdAndSyncIdBlocking(track.mangaId, track.syncId)
            when {
                existingId != null -> {
                    updateRawBlocking(track.copy(id = existingId))
                    -1L
                }
                track.id != 0L && updateRawBlocking(track) > 0 -> -1L
                else -> insertRawBlocking(track)
            }
        }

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
