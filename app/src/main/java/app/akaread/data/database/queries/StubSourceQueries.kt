package app.akaread.data.database.queries

import app.akaread.data.database.DbOperation
import app.akaread.data.database.DbProvider
import app.akaread.data.database.DbPutResult
import app.akaread.data.database.DbPutResults
import app.akaread.data.database.inTransactionReturn
import app.akaread.data.database.models.StubSource
import app.akaread.data.database.toAppModel
import app.akaread.data.database.toRoomEntity

interface StubSourceQueries : DbProvider {
    fun getStubSource(id: Long): DbOperation<StubSource?> =
        DbOperation {
            roomDb.stubSourceDao().getByIdBlocking(id)?.toAppModel()
        }

    fun getStubSources(): DbOperation<List<StubSource>> =
        DbOperation {
            roomDb.stubSourceDao().getAllBlocking().map { it.toAppModel() }
        }

    fun upsertStubSource(stubSource: StubSource): DbOperation<DbPutResult> =
        DbOperation {
            roomDb.stubSourceDao().upsertBlocking(stubSource.toRoomEntity())
            DbPutResult(numberOfRowsUpdated = 1)
        }

    fun upsertStubSources(stubSources: List<StubSource>): DbOperation<DbPutResults<StubSource>> =
        DbOperation {
            roomDb.inTransactionReturn {
                val dao = roomDb.stubSourceDao()
                val results = LinkedHashMap<StubSource, DbPutResult>(stubSources.size)
                stubSources.forEach { source ->
                    dao.upsertBlocking(source.toRoomEntity())
                    results[source] = DbPutResult(numberOfRowsUpdated = 1)
                }
                DbPutResults(results)
            }
        }
}
