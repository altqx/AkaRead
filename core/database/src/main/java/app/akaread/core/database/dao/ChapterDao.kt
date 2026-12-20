package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.akaread.core.database.entity.ChapterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY source_order ASC")
    fun observeByMangaId(mangaId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE _id = :id")
    suspend fun getById(id: Long): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY source_order ASC")
    suspend fun getByMangaId(mangaId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE manga_id IN (:mangaIds) ORDER BY manga_id ASC, source_order ASC")
    suspend fun getByMangaIds(mangaIds: List<Long>): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE url = :url AND manga_id = :mangaId LIMIT 1")
    suspend fun getByUrlAndMangaId(
        url: String,
        mangaId: Long,
    ): ChapterEntity?

    @Upsert
    suspend fun upsert(chapter: ChapterEntity): Long

    @Upsert
    suspend fun upsertAll(chapters: List<ChapterEntity>): List<Long>

    @Update
    suspend fun update(chapter: ChapterEntity)

    @Query(
        "UPDATE chapters SET read = :read, last_page_read = :lastPageRead, pages_left = :pagesLeft WHERE _id = :id",
    )
    suspend fun updateReadProgress(
        id: Long,
        read: Boolean,
        lastPageRead: Int,
        pagesLeft: Int,
    )

    @Query("UPDATE chapters SET bookmark = :bookmark WHERE _id = :id")
    suspend fun updateBookmark(
        id: Long,
        bookmark: Boolean,
    )

    @Query("DELETE FROM chapters WHERE _id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chapters WHERE _id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM chapters WHERE manga_id = :mangaId")
    suspend fun deleteByMangaId(mangaId: Long)
}
