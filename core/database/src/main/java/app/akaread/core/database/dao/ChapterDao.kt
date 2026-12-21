package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import app.akaread.core.database.entity.ChapterEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY source_order ASC")
    fun observeByMangaId(mangaId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE _id = :id")
    suspend fun getById(id: Long): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE _id = :id")
    fun getByIdBlocking(id: Long): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY source_order ASC")
    suspend fun getByMangaId(mangaId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE manga_id = :mangaId ORDER BY source_order ASC")
    fun getByMangaIdBlocking(mangaId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE manga_id IN (:mangaIds) ORDER BY manga_id ASC, source_order ASC")
    suspend fun getByMangaIds(mangaIds: List<Long>): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE manga_id IN (:mangaIds) ORDER BY manga_id ASC, source_order ASC")
    fun getByMangaIdsBlocking(mangaIds: List<Long>): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE url = :url LIMIT 1")
    fun getByUrlBlocking(url: String): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE url = :url")
    fun getAllByUrlBlocking(url: String): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE url = :url AND manga_id = :mangaId LIMIT 1")
    suspend fun getByUrlAndMangaId(
        url: String,
        mangaId: Long,
    ): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE url = :url AND manga_id = :mangaId LIMIT 1")
    fun getByUrlAndMangaIdBlocking(
        url: String,
        mangaId: Long,
    ): ChapterEntity?

    @Upsert
    suspend fun upsert(chapter: ChapterEntity): Long

    @Upsert
    fun upsertBlocking(chapter: ChapterEntity): Long

    @Upsert
    suspend fun upsertAll(chapters: List<ChapterEntity>): List<Long>

    @Upsert
    fun upsertAllBlocking(chapters: List<ChapterEntity>): List<Long>

    @Update
    suspend fun update(chapter: ChapterEntity)

    @Query(
        "UPDATE chapters SET read = :read, bookmark = :bookmark, last_page_read = :lastPageRead WHERE url = :url AND manga_id = :mangaId",
    )
    fun updateBackupByUrlBlocking(
        url: String,
        mangaId: Long,
        read: Boolean,
        bookmark: Boolean,
        lastPageRead: Int,
    ): Int

    @Query("UPDATE chapters SET read = :read, bookmark = :bookmark, last_page_read = :lastPageRead WHERE _id = :id")
    fun updateKnownBackupByIdBlocking(
        id: Long,
        read: Boolean,
        bookmark: Boolean,
        lastPageRead: Int,
    ): Int

    @Query(
        "UPDATE chapters SET read = :read, last_page_read = :lastPageRead, pages_left = :pagesLeft WHERE _id = :id",
    )
    suspend fun updateReadProgress(
        id: Long,
        read: Boolean,
        lastPageRead: Int,
        pagesLeft: Int,
    )

    @Query(
        "UPDATE chapters SET read = :read, bookmark = :bookmark, last_page_read = :lastPageRead, pages_left = :pagesLeft, rich_metadata = :richMetadata WHERE _id = :id",
    )
    fun updateProgressByIdBlocking(
        id: Long,
        read: Boolean,
        bookmark: Boolean,
        lastPageRead: Int,
        pagesLeft: Int,
        richMetadata: String,
    ): Int

    @Query(
        "UPDATE chapters SET read = :read, bookmark = :bookmark, last_page_read = :lastPageRead, pages_left = :pagesLeft, chapter_number = :chapterNumber, memo = :memo, chapter_thumbnail_url = :thumbnailUrl, has_music = :hasMusic, content_access = :contentAccess, rich_metadata = :richMetadata WHERE _id = :id",
    )
    fun updateRestoredByIdBlocking(
        id: Long,
        read: Boolean,
        bookmark: Boolean,
        lastPageRead: Int,
        pagesLeft: Int,
        chapterNumber: Float,
        memo: JsonObject,
        thumbnailUrl: String?,
        hasMusic: Boolean,
        contentAccess: String,
        richMetadata: String,
    ): Int

    @Query("UPDATE chapters SET source_order = :sourceOrder WHERE url = :url AND manga_id = :mangaId")
    fun updateSourceOrderBlocking(
        url: String,
        mangaId: Long,
        sourceOrder: Int,
    ): Int

    @Query("UPDATE chapters SET bookmark = :bookmark WHERE _id = :id")
    suspend fun updateBookmark(
        id: Long,
        bookmark: Boolean,
    )

    @Query("DELETE FROM chapters WHERE _id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chapters WHERE _id = :id")
    fun deleteByIdBlocking(id: Long): Int

    @Query("DELETE FROM chapters WHERE _id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM chapters WHERE _id IN (:ids)")
    fun deleteByIdsBlocking(ids: List<Long>): Int

    @Query("DELETE FROM chapters WHERE manga_id = :mangaId")
    suspend fun deleteByMangaId(mangaId: Long)
}
