package eu.kanade.tachiyomi.data.database.queries

import com.pushtorefresh.storio.sqlite.queries.Query
import eu.kanade.tachiyomi.data.database.DbProvider
import eu.kanade.tachiyomi.data.database.models.StubSource
import eu.kanade.tachiyomi.data.database.tables.StubSourceTable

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
