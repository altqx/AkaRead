package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.akaread.core.database.entity.MangaEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaDao {
    @Query("SELECT * FROM mangas WHERE _id = :id")
    fun observeById(id: Long): Flow<MangaEntity?>

    @Query("SELECT * FROM mangas WHERE favorite = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<MangaEntity>>

    @Query("SELECT * FROM mangas WHERE _id = :id")
    suspend fun getById(id: Long): MangaEntity?

    @Query("SELECT * FROM mangas WHERE _id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE url = :url AND source = :sourceId LIMIT 1")
    suspend fun getByUrlAndSource(
        url: String,
        sourceId: Long,
    ): MangaEntity?

    @Query("SELECT * FROM mangas WHERE favorite = 1 ORDER BY title COLLATE NOCASE ASC")
    suspend fun getFavorites(): List<MangaEntity>

    @Query("SELECT * FROM mangas")
    suspend fun getAll(): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE source = :sourceId")
    suspend fun getBySource(sourceId: Long): List<MangaEntity>

    @Upsert
    suspend fun upsert(manga: MangaEntity): Long

    @Upsert
    suspend fun upsertAll(mangas: List<MangaEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(manga: MangaEntity): Long

    @Update
    suspend fun update(manga: MangaEntity)

    @Query("UPDATE mangas SET favorite = :favorite, date_added = :dateAdded WHERE _id = :id")
    suspend fun updateFavorite(
        id: Long,
        favorite: Boolean,
        dateAdded: Long,
    )

    @Query("UPDATE mangas SET title = :title WHERE _id = :id")
    suspend fun updateTitle(
        id: Long,
        title: String,
    )

    @Query("UPDATE mangas SET notes = :notes WHERE _id = :id")
    suspend fun updateNotes(
        id: Long,
        notes: String,
    )

    @Query("DELETE FROM mangas WHERE _id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM mangas WHERE favorite = 0")
    suspend fun deleteNotInLibrary()
}
