package app.akaread.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.akaread.core.database.entity.MangaEntity
import kotlinx.coroutines.flow.Flow

data class SourceIdMangaCountRow(
    @ColumnInfo(name = "source")
    val source: Long,
    @ColumnInfo(name = "manga_count")
    val mangaCount: Int,
)

@Dao
interface MangaDao {
    @Query("SELECT * FROM mangas WHERE _id = :id")
    fun observeById(id: Long): Flow<MangaEntity?>

    @Query("SELECT * FROM mangas WHERE favorite = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeFavorites(): Flow<List<MangaEntity>>

    @Query("SELECT * FROM mangas WHERE _id = :id")
    suspend fun getById(id: Long): MangaEntity?

    @Query("SELECT * FROM mangas WHERE _id = :id")
    fun getByIdBlocking(id: Long): MangaEntity?

    @Query("SELECT * FROM mangas WHERE _id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE url = :url AND source = :sourceId LIMIT 1")
    suspend fun getByUrlAndSource(
        url: String,
        sourceId: Long,
    ): MangaEntity?

    @Query("SELECT * FROM mangas WHERE url = :url AND source = :sourceId LIMIT 1")
    fun getByUrlAndSourceBlocking(
        url: String,
        sourceId: Long,
    ): MangaEntity?

    @Query("SELECT * FROM mangas WHERE favorite = 1 ORDER BY title COLLATE NOCASE ASC")
    suspend fun getFavorites(): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE favorite = 1 ORDER BY title")
    fun getFavoritesBlocking(): List<MangaEntity>

    @Query("SELECT * FROM mangas")
    suspend fun getAll(): List<MangaEntity>

    @Query("SELECT * FROM mangas")
    fun getAllBlocking(): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE source = :sourceId")
    suspend fun getBySource(sourceId: Long): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE source IN (:sourceIds)")
    fun getBySourcesBlocking(sourceIds: List<Long>): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE favorite = 1 AND title COLLATE NOCASE = :titleLower AND source != :excludeSourceId LIMIT 1")
    fun getDuplicateLibraryMangaBlocking(
        titleLower: String,
        excludeSourceId: Long,
    ): MangaEntity?

    @Query("SELECT * FROM mangas WHERE favorite = 1 AND LOWER(TRIM(title)) = :titleLowerTrimmed AND _id != :excludeId")
    fun getDuplicateLibraryMangasByTitleBlocking(
        titleLowerTrimmed: String,
        excludeId: Long,
    ): List<MangaEntity>

    @Query("SELECT * FROM mangas WHERE favorite = 1 AND title COLLATE NOCASE IN (:titlesLower)")
    fun getDuplicateLibraryMangasByTitlesBlocking(titlesLower: List<String>): List<MangaEntity>

    @Query(
        """
        SELECT mangas.* FROM mangas
        WHERE favorite = 0 AND EXISTS (
            SELECT 1 FROM chapters
            WHERE chapters.manga_id = mangas._id
              AND (chapters.read = 1 OR chapters.last_page_read != 0)
        )
        """,
    )
    fun getReadNotInLibraryBlocking(): List<MangaEntity>

    @Query(
        """
        SELECT mangas.*
        FROM mangas
        JOIN chapters ON mangas._id = chapters.manga_id
        JOIN history ON chapters._id = history.history_chapter_id
        WHERE mangas.favorite = 1
        GROUP BY mangas._id
        ORDER BY MAX(history.history_last_read) DESC
        """,
    )
    fun getLastReadMangaBlocking(): List<MangaEntity>

    @Query(
        """
        SELECT mangas.*
        FROM mangas
        JOIN chapters ON mangas._id = chapters.manga_id
        WHERE mangas.favorite = 1
        GROUP BY mangas._id
        ORDER BY MAX(chapters.date_fetch) DESC
        """,
    )
    fun getLastFetchedMangaBlocking(): List<MangaEntity>

    @Query(
        """
        SELECT mangas.*
        FROM mangas
        JOIN chapters ON mangas._id = chapters.manga_id
        GROUP BY mangas._id
        ORDER BY COUNT(*)
        """,
    )
    fun getTotalChapterMangaBlocking(): List<MangaEntity>

    @Query("SELECT source, COUNT(*) AS manga_count FROM mangas WHERE favorite = 0 GROUP BY source")
    fun getSourceIdsWithNonLibraryMangaBlocking(): List<SourceIdMangaCountRow>

    @Upsert
    suspend fun upsert(manga: MangaEntity): Long

    @Upsert
    fun upsertBlocking(manga: MangaEntity): Long

    @Upsert
    suspend fun upsertAll(mangas: List<MangaEntity>): List<Long>

    @Upsert
    fun upsertAllBlocking(mangas: List<MangaEntity>): List<Long>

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

    @Query("UPDATE mangas SET favorite = :favorite WHERE _id = :id")
    fun updateFavoriteBlocking(
        id: Long,
        favorite: Boolean,
    ): Int

    @Query("UPDATE mangas SET date_added = :dateAdded WHERE _id = :id")
    fun updateDateAddedBlocking(
        id: Long,
        dateAdded: Long,
    ): Int

    @Query("UPDATE mangas SET chapter_flags = :chapterFlags WHERE _id = :id")
    fun updateChapterFlagsBlocking(
        id: Long,
        chapterFlags: Int,
    ): Int

    @Query("UPDATE mangas SET viewer = :viewerFlags WHERE _id = :id")
    fun updateViewerFlagsBlocking(
        id: Long,
        viewerFlags: Int,
    ): Int

    @Query("UPDATE mangas SET viewer = 0")
    fun resetViewerFlagsBlocking(): Int

    @Query("UPDATE mangas SET last_update = :lastUpdate WHERE _id = :id")
    fun updateLastUpdatedBlocking(
        id: Long,
        lastUpdate: Long,
    ): Int

    @Query("UPDATE mangas SET fetch_interval = :fetchInterval, next_update = :nextUpdate WHERE _id = :id")
    fun updateFetchIntervalBlocking(
        id: Long,
        fetchInterval: Int,
        nextUpdate: Long,
    ): Int

    @Query("UPDATE mangas SET title = :title WHERE _id = :id")
    suspend fun updateTitle(
        id: Long,
        title: String,
    )

    @Query("UPDATE mangas SET title = :title WHERE _id = :id")
    fun updateTitleBlocking(
        id: Long,
        title: String,
    ): Int

    @Query(
        """
        UPDATE mangas
        SET title = :title, genre = :genre, author = :author, artist = :artist, description = :description, status = :status
        WHERE _id = :id
        """,
    )
    fun updateInfoBlocking(
        id: Long,
        title: String,
        genre: String?,
        author: String?,
        artist: String?,
        description: String?,
        status: Int,
    ): Int

    @Query("UPDATE mangas SET thumbnail_url = :thumbnailUrl WHERE _id = :id")
    fun updateThumbnailBlocking(
        id: Long,
        thumbnailUrl: String?,
    ): Int

    @Query("UPDATE mangas SET filtered_scanlators = :filteredScanlators WHERE _id = :id")
    fun updateFilteredScanlatorsBlocking(
        id: Long,
        filteredScanlators: String?,
    ): Int

    @Query("UPDATE mangas SET notes = :notes WHERE _id = :id")
    suspend fun updateNotes(
        id: Long,
        notes: String,
    )

    @Query("UPDATE mangas SET notes = :notes WHERE _id = :id")
    fun updateNotesBlocking(
        id: Long,
        notes: String,
    ): Int

    @Query("UPDATE mangas SET source_migrator_version = :version WHERE _id = :id")
    fun updateSourceMigratorVersionBlocking(
        id: Long,
        version: Int,
    ): Int

    @Query("UPDATE mangas SET source = :source, url = :url, source_migrator_version = :version WHERE _id = :id")
    fun updateSourceAndUrlBlocking(
        id: Long,
        source: Long,
        url: String,
        version: Int,
    ): Int

    @Query("DELETE FROM mangas WHERE _id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM mangas WHERE _id = :id")
    fun deleteByIdBlocking(id: Long): Int

    @Query("DELETE FROM mangas WHERE _id IN (:ids)")
    fun deleteByIdsBlocking(ids: List<Long>): Int

    @Query("DELETE FROM mangas WHERE favorite = 0")
    suspend fun deleteNotInLibrary()

    @Query("DELETE FROM mangas WHERE favorite = 0 AND source IN (:sourceIds)")
    fun deleteNotInLibraryBySourceIdsBlocking(sourceIds: List<Long>): Int

    @Query(
        """
        DELETE FROM mangas
        WHERE favorite = 0 AND source IN (:sourceIds) AND NOT EXISTS (
            SELECT 1 FROM chapters
            WHERE chapters.manga_id = mangas._id
              AND (chapters.read = 1 OR chapters.last_page_read != 0)
        )
        """,
    )
    fun deleteNotInLibraryAndNotReadBySourceIdsBlocking(sourceIds: List<Long>): Int

    @Query("DELETE FROM mangas")
    fun deleteAllBlocking(): Int
}
