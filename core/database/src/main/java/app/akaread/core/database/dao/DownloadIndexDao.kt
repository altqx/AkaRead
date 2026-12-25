package app.akaread.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.akaread.core.database.entity.DownloadIndexEntity
import kotlinx.coroutines.flow.Flow

data class SeriesStorageBreakdownRow(
    @ColumnInfo(name = "manga_id")
    val mangaId: Long?,
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    @ColumnInfo(name = "source_dir")
    val sourceDir: String,
    @ColumnInfo(name = "manga_dir")
    val mangaDir: String,
    @ColumnInfo(name = "title")
    val title: String?,
    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String?,
    @ColumnInfo(name = "favorite")
    val favorite: Boolean?,
    @ColumnInfo(name = "chapter_count")
    val chapterCount: Int,
    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long,
    @ColumnInfo(name = "total_pages")
    val totalPages: Int,
)

data class SourceStorageBreakdownRow(
    @ColumnInfo(name = "source_id")
    val sourceId: Long,
    @ColumnInfo(name = "source_dir")
    val sourceDir: String,
    @ColumnInfo(name = "series_count")
    val seriesCount: Int,
    @ColumnInfo(name = "chapter_count")
    val chapterCount: Int,
    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long,
)

@Dao
interface DownloadIndexDao {
    @Query("SELECT * FROM download_index")
    suspend fun getAll(): List<DownloadIndexEntity>

    @Query("SELECT * FROM download_index")
    fun getAllBlocking(): List<DownloadIndexEntity>

    @Query("SELECT * FROM download_index WHERE manga_id = :mangaId")
    suspend fun getByMangaId(mangaId: Long): List<DownloadIndexEntity>

    @Query("SELECT COUNT(*) FROM download_index")
    suspend fun countAll(): Int

    @Query("SELECT COALESCE(SUM(size_bytes), 0) FROM download_index")
    fun observeTotalBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM download_index")
    fun observeTotalChapterCount(): Flow<Int>

    @Query(
        """
        SELECT
            d.manga_id AS manga_id,
            d.source_id AS source_id,
            MIN(d.source_dir) AS source_dir,
            d.manga_dir AS manga_dir,
            m.title AS title,
            m.thumbnail_url AS thumbnail_url,
            m.favorite AS favorite,
            COUNT(*) AS chapter_count,
            COALESCE(SUM(d.size_bytes), 0) AS total_bytes,
            COALESCE(SUM(d.page_count), 0) AS total_pages
        FROM download_index d
        LEFT JOIN mangas m ON m._id = d.manga_id
        GROUP BY d.source_id, d.manga_dir
        ORDER BY total_bytes DESC, chapter_count DESC, d.manga_dir COLLATE NOCASE ASC
        """,
    )
    fun observeSeriesBreakdown(): Flow<List<SeriesStorageBreakdownRow>>

    @Query(
        """
        SELECT
            d.manga_id AS manga_id,
            d.source_id AS source_id,
            MIN(d.source_dir) AS source_dir,
            d.manga_dir AS manga_dir,
            m.title AS title,
            m.thumbnail_url AS thumbnail_url,
            m.favorite AS favorite,
            COUNT(*) AS chapter_count,
            COALESCE(SUM(d.size_bytes), 0) AS total_bytes,
            COALESCE(SUM(d.page_count), 0) AS total_pages
        FROM download_index d
        LEFT JOIN mangas m ON m._id = d.manga_id
        GROUP BY d.source_id, d.manga_dir
        ORDER BY total_bytes DESC, chapter_count DESC, d.manga_dir COLLATE NOCASE ASC
        """,
    )
    suspend fun getSeriesBreakdown(): List<SeriesStorageBreakdownRow>

    @Query(
        """
        SELECT
            source_id,
            MIN(source_dir) AS source_dir,
            COUNT(DISTINCT manga_dir) AS series_count,
            COUNT(*) AS chapter_count,
            COALESCE(SUM(size_bytes), 0) AS total_bytes
        FROM download_index
        GROUP BY source_id
        ORDER BY total_bytes DESC, chapter_count DESC
        """,
    )
    fun observeSourceBreakdown(): Flow<List<SourceStorageBreakdownRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DownloadIndexEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<DownloadIndexEntity>)

    @Query("DELETE FROM download_index WHERE manga_id = :mangaId AND chapter_dir IN (:chapterDirs)")
    suspend fun deleteByMangaIdAndChapterDirs(
        mangaId: Long,
        chapterDirs: List<String>,
    )

    @Query("DELETE FROM download_index WHERE source_id = :sourceId AND manga_dir = :mangaDir AND chapter_dir IN (:chapterDirs)")
    suspend fun deleteByDirAndChapterDirs(
        sourceId: Long,
        mangaDir: String,
        chapterDirs: List<String>,
    )

    @Query("DELETE FROM download_index WHERE manga_id = :mangaId")
    suspend fun deleteByMangaId(mangaId: Long)

    @Query("DELETE FROM download_index WHERE source_id = :sourceId AND manga_dir = :mangaDir")
    suspend fun deleteBySourceAndMangaDir(
        sourceId: Long,
        mangaDir: String,
    )

    @Query("UPDATE download_index SET manga_dir = :newMangaDir WHERE source_id = :sourceId AND manga_dir = :oldMangaDir")
    suspend fun renameMangaDir(
        sourceId: Long,
        oldMangaDir: String,
        newMangaDir: String,
    )

    @Query("DELETE FROM download_index")
    suspend fun deleteAll()

    @Transaction
    suspend fun replaceAll(entries: List<DownloadIndexEntity>) {
        deleteAll()
        if (entries.isNotEmpty()) {
            upsertAll(entries)
        }
    }
}
