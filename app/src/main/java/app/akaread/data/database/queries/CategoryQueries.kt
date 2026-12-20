package app.akaread.data.database.queries

import app.akaread.data.database.DbDeleteResult
import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Manga
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toDbPutResult
import app.akaread.data.database.toRoomEntity

interface CategoryQueries : DbProvider {
    fun getCategories(): DbOperation<List<Category>> =
        DbOperation {
            roomDb.categoryDao().getAllBlocking().map { it.toAppModel() }
        }

    fun getCategoriesForManga(manga: Manga): DbOperation<List<Category>> =
        DbOperation {
            val mangaId = manga.id ?: return@DbOperation emptyList()
            roomDb.categoryDao().getCategoriesForMangaBlocking(mangaId).map { it.toAppModel() }
        }

    fun insertCategory(category: Category): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.categoryDao().upsertBlocking(category.toRoomEntity()).toDbPutResult()
        }

    fun insertCategories(categories: List<Category>): DbOperation<DbPutResults<Category>> =
        DbOperation {
            if (categories.isEmpty()) return@DbOperation DbPutResults(emptyMap())
            roomDb.inTransactionReturn {
                val dao = roomDb.categoryDao()
                val ids = dao.upsertAllBlocking(categories.map { it.toRoomEntity() })
                val results = LinkedHashMap<Category, DbPutResult>(categories.size)
                categories.forEachIndexed { index, category ->
                    results[category] = ids[index].toDbPutResult()
                }
                DbPutResults(results)
            }
        }

    fun deleteCategory(category: Category): DbOperation<DbDeleteResult> =
        DbOperation {
            val id = category.id ?: return@DbOperation DbDeleteResult(0)
            DbDeleteResult(roomDb.categoryDao().deleteByIdBlocking(id))
        }

    fun deleteCategories(categories: List<Category>): DbOperation<DbDeleteResult> =
        DbOperation {
            val ids = categories.mapNotNull { it.id }
            if (ids.isEmpty()) return@DbOperation DbDeleteResult(0)
            roomDb.inTransactionReturn {
                val dao = roomDb.categoryDao()
                val deleted = ids.chunked(SQLITE_BATCH_SIZE).sumOf { dao.deleteByIdsBlocking(it) }
                DbDeleteResult(deleted)
            }
        }
}
