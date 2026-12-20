package app.akaread.data.database.queries

import com.pushtorefresh.storio.sqlite.queries.Query
import app.akaread.data.database.DbProvider
import app.akaread.data.database.models.StubSource
import app.akaread.data.database.tables.StubSourceTable

interface StubSourceQueries : DbProvider {
    fun getStubSource(id: Long) =
        db
            .get()
            .`object`(StubSource::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(StubSourceTable.TABLE)
                    .where("${StubSourceTable.COL_ID} = ?")
                    .whereArgs(id)
                    .build(),
            ).prepare()

    fun getStubSources() =
        db
            .get()
            .listOfObjects(StubSource::class.java)
            .withQuery(
                Query
                    .builder()
                    .table(StubSourceTable.TABLE)
                    .build(),
            ).prepare()

    fun upsertStubSource(stubSource: StubSource) = db.put().`object`(stubSource).prepare()

    fun upsertStubSources(stubSources: List<StubSource>) = db.put().objects(stubSources).prepare()
}
