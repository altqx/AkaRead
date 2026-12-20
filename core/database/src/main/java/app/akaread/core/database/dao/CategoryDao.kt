package app.akaread.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import app.akaread.core.database.entity.CategoryEntity
import app.akaread.core.database.entity.MangaCategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sort ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sort ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories ORDER BY sort ASC")
    fun getAllBlocking(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE _id = :id")
    suspend fun getById(id: Int): CategoryEntity?

    @Upsert
    suspend fun upsert(category: CategoryEntity): Long

    @Upsert
    fun upsertBlocking(category: CategoryEntity): Long

    @Upsert
    suspend fun upsertAll(categories: List<CategoryEntity>): List<Long>

    @Upsert
    fun upsertAllBlocking(categories: List<CategoryEntity>): List<Long>

    @Query("DELETE FROM categories WHERE _id = :id")
    suspend fun deleteById(id: Int)

    @Query("DELETE FROM categories WHERE _id = :id")
    fun deleteByIdBlocking(id: Int): Int

    @Query("DELETE FROM categories WHERE _id IN (:ids)")
    fun deleteByIdsBlocking(ids: List<Int>): Int

    @Query(
        """
        SELECT categories.* FROM categories
        INNER JOIN mangas_categories ON categories._id = mangas_categories.category_id
        WHERE mangas_categories.manga_id = :mangaId
        ORDER BY categories.sort ASC
        """,
    )
    fun observeCategoriesForManga(mangaId: Long): Flow<List<CategoryEntity>>

    @Query(
        """
        SELECT categories.* FROM categories
        INNER JOIN mangas_categories ON categories._id = mangas_categories.category_id
        WHERE mangas_categories.manga_id = :mangaId
        ORDER BY categories.sort ASC
        """,
    )
    suspend fun getCategoriesForManga(mangaId: Long): List<CategoryEntity>

    @Query(
        """
        SELECT categories.* FROM categories
        INNER JOIN mangas_categories ON categories._id = mangas_categories.category_id
        WHERE mangas_categories.manga_id = :mangaId
        ORDER BY categories.sort ASC
        """,
    )
    fun getCategoriesForMangaBlocking(mangaId: Long): List<CategoryEntity>

    @Query("SELECT * FROM mangas_categories WHERE manga_id IN (:mangaIds)")
    suspend fun getMangaCategoriesByMangaIds(mangaIds: List<Long>): List<MangaCategoryEntity>

    @Query("SELECT * FROM mangas_categories")
    suspend fun getAllMangaCategories(): List<MangaCategoryEntity>

    @Query("SELECT * FROM mangas_categories")
    fun getAllMangaCategoriesBlocking(): List<MangaCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMangaCategories(entries: List<MangaCategoryEntity>)

    @Upsert
    fun upsertMangaCategoryBlocking(entry: MangaCategoryEntity): Long

    @Upsert
    fun upsertMangaCategoriesBlocking(entries: List<MangaCategoryEntity>): List<Long>

    @Query("DELETE FROM mangas_categories WHERE manga_id = :mangaId")
    suspend fun deleteMangaCategoriesForManga(mangaId: Long)

    @Query("DELETE FROM mangas_categories WHERE manga_id IN (:mangaIds)")
    fun deleteMangaCategoriesForMangasBlocking(mangaIds: List<Long>): Int

    @Query("DELETE FROM mangas_categories WHERE category_id = :categoryId")
    suspend fun deleteMangaCategoriesForCategory(categoryId: Int)
}
