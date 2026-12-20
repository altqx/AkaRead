package app.akaread.core.database.repository

import androidx.room.withTransaction
import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.entity.MangaCategoryEntity
import app.akaread.core.model.Category
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CategoryRepository
    @Inject
    constructor(
        private val database: AkaReadDatabase,
    ) {
        private val dao = database.categoryDao()

        fun observeAll(): Flow<List<Category>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

        fun observeCategoriesForSeries(seriesId: Long): Flow<List<Category>> =
            dao.observeCategoriesForManga(seriesId).map { list -> list.map { it.toDomain() } }

        suspend fun getAll(): List<Category> = dao.getAll().map { it.toDomain() }

        suspend fun getById(id: Int): Category? = dao.getById(id)?.toDomain()

        suspend fun getCategoriesForSeries(seriesId: Long): List<Category> =
            dao.getCategoriesForManga(seriesId).map { it.toDomain() }

        suspend fun getCategoryIdsBySeriesIds(seriesIds: List<Long>): Map<Long, List<Int>> =
            if (seriesIds.isEmpty()) {
                emptyMap()
            } else {
                seriesIds
                    .chunked(SQLITE_BATCH_SIZE)
                    .flatMap { chunk -> dao.getMangaCategoriesByMangaIds(chunk) }
                    .groupBy(keySelector = { it.mangaId }, valueTransform = { it.categoryId })
            }

        suspend fun setCategoriesForSeries(
            seriesId: Long,
            categoryIds: List<Int>,
        ) {
            database.withTransaction {
                dao.deleteMangaCategoriesForManga(seriesId)
                if (categoryIds.isNotEmpty()) {
                    dao.insertMangaCategories(
                        categoryIds.distinct().map { categoryId ->
                            MangaCategoryEntity(mangaId = seriesId, categoryId = categoryId)
                        },
                    )
                }
            }
        }

        suspend fun upsert(category: Category): Long = dao.upsert(category.toEntity())

        suspend fun upsertAll(categories: List<Category>): List<Long> = dao.upsertAll(categories.map { it.toEntity() })

        suspend fun deleteById(id: Int) = dao.deleteById(id)
    }
