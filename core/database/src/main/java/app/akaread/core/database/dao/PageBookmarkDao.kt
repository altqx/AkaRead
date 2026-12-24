package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import app.akaread.core.database.entity.PageBookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PageBookmarkDao {
    @Query("SELECT * FROM page_bookmarks ORDER BY created_at DESC, id DESC")
    fun observeAll(): Flow<List<PageBookmarkEntity>>

    @Query("SELECT * FROM page_bookmarks WHERE series_id = :seriesId ORDER BY created_at DESC, id DESC")
    fun observeBySeriesId(seriesId: Long): Flow<List<PageBookmarkEntity>>

    @Query("SELECT * FROM page_bookmarks WHERE chapter_id = :chapterId ORDER BY page_index ASC, created_at DESC")
    fun observeByChapterId(chapterId: Long): Flow<List<PageBookmarkEntity>>

    @Query("SELECT * FROM page_bookmarks ORDER BY created_at DESC, id DESC")
    suspend fun getAll(): List<PageBookmarkEntity>

    @Query("SELECT * FROM page_bookmarks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PageBookmarkEntity?

    @Query("SELECT * FROM page_bookmarks WHERE series_id = :seriesId ORDER BY created_at DESC, id DESC")
    suspend fun getBySeriesId(seriesId: Long): List<PageBookmarkEntity>

    @Query("SELECT * FROM page_bookmarks WHERE chapter_id = :chapterId ORDER BY page_index ASC, created_at DESC")
    suspend fun getByChapterId(chapterId: Long): List<PageBookmarkEntity>

    @Query("SELECT * FROM page_bookmarks WHERE chapter_id = :chapterId AND page_index = :pageIndex ORDER BY created_at DESC")
    suspend fun getByChapterAndPage(
        chapterId: Long,
        pageIndex: Int,
    ): List<PageBookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: PageBookmarkEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(bookmarks: List<PageBookmarkEntity>): List<Long>

    @Update
    suspend fun update(bookmark: PageBookmarkEntity): Int

    @Query("DELETE FROM page_bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM page_bookmarks WHERE chapter_id = :chapterId AND page_index = :pageIndex")
    suspend fun deleteByChapterAndPage(
        chapterId: Long,
        pageIndex: Int,
    )

    @Query("DELETE FROM page_bookmarks WHERE chapter_id = :chapterId")
    suspend fun deleteByChapterId(chapterId: Long)

    @Query("DELETE FROM page_bookmarks WHERE series_id = :seriesId")
    suspend fun deleteBySeriesId(seriesId: Long)

    @Query("DELETE FROM page_bookmarks")
    suspend fun deleteAll()
}
