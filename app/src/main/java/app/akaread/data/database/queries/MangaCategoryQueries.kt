package app.akaread.data.database.queries

import app.akaread.data.database.DbDeleteResult
import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.SQLITE_BATCH_SIZE
import app.akaread.data.database.inTransaction
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toDbPutResult
import app.akaread.data.database.toRoomEntity

interface MangaCategoryQueries : DbProvider {
    fun getAllMangaCategories(): DbOperation<List<MangaCategory>> =
        DbOperation {
            roomDb.categoryDao().getAllMangaCategoriesBlocking().map { it.toAppModel() }
        }

    fun insertMangaCategory(mangaCategory: MangaCategory): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.categoryDao().upsertMangaCategoryBlocking(mangaCategory.toRoomEntity()).toDbPutResult()
        }

    fun insertMangasCategories(mangasCategories: List<MangaCategory>): DbOperation<DbPutResults<MangaCategory>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.categoryDao()
                val results = LinkedHashMap<MangaCategory, DbPutResult>(mangasCategories.size)
                mangasCategories.forEach { entry ->
                    results[entry] = dao.upsertMangaCategoryBlocking(entry.toRoomEntity()).toDbPutResult()
                }
                DbPutResults(results)
            }
        }

    fun deleteOldMangasCategories(mangas: List<Manga>): DbOperation<DbDeleteResult> =
        DbOperation {
            val ids = mangas.mapNotNull { it.id }
            if (ids.isEmpty()) return@DbOperation DbDeleteResult(0)
            roomDb.inTransactionReturn {
                val dao = roomDb.categoryDao()
                val deleted = ids.chunked(SQLITE_BATCH_SIZE).sumOf { dao.deleteMangaCategoriesForMangasBlocking(it) }
                DbDeleteResult(deleted)
            }
        }

    fun setMangaCategories(
        mangasCategories: List<MangaCategory>,
        mangas: List<Manga>,
    ) {
        roomDb.inTransaction {
            deleteOldMangasCategories(mangas).executeAsBlocking()
            insertMangasCategories(mangasCategories).executeAsBlocking()
        }
    }
}
