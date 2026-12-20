package eu.kanade.tachiyomi.data.database.mappers

import android.content.ContentValues
import android.database.Cursor
import com.pushtorefresh.storio.sqlite.SQLiteTypeMapping
import com.pushtorefresh.storio.sqlite.operations.delete.DefaultDeleteResolver
import com.pushtorefresh.storio.sqlite.operations.get.DefaultGetResolver
import com.pushtorefresh.storio.sqlite.operations.put.DefaultPutResolver
import com.pushtorefresh.storio.sqlite.queries.DeleteQuery
import com.pushtorefresh.storio.sqlite.queries.InsertQuery
import com.pushtorefresh.storio.sqlite.queries.UpdateQuery
import eu.kanade.tachiyomi.data.database.models.StubSource
import eu.kanade.tachiyomi.data.database.tables.StubSourceTable.COL_ID
import eu.kanade.tachiyomi.data.database.tables.StubSourceTable.COL_LANG
import eu.kanade.tachiyomi.data.database.tables.StubSourceTable.COL_NAME
import eu.kanade.tachiyomi.data.database.tables.StubSourceTable.TABLE

class StubSourceTypeMapping :
    SQLiteTypeMapping<StubSource>(
        StubSourcePutResolver(),
        StubSourceGetResolver(),
        StubSourceDeleteResolver(),
    )

class StubSourcePutResolver : DefaultPutResolver<StubSource>() {
    override fun mapToInsertQuery(obj: StubSource) =
        InsertQuery
            .builder()
            .table(TABLE)
            .build()

    override fun mapToUpdateQuery(obj: StubSource) =
        UpdateQuery
            .builder()
            .table(TABLE)
            .where("$COL_ID = ?")
            .whereArgs(obj.id)
            .build()

    override fun mapToContentValues(obj: StubSource) =
        ContentValues(3).apply {
            put(COL_ID, obj.id)
            put(COL_LANG, obj.lang)
            put(COL_NAME, obj.name)
        }
}

class StubSourceGetResolver : DefaultGetResolver<StubSource>() {
    override fun mapFromCursor(cursor: Cursor): StubSource =
        StubSource(
            id = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID)),
            lang = cursor.getString(cursor.getColumnIndexOrThrow(COL_LANG)),
            name = cursor.getString(cursor.getColumnIndexOrThrow(COL_NAME)),
        )
}

class StubSourceDeleteResolver : DefaultDeleteResolver<StubSource>() {
    override fun mapToDeleteQuery(obj: StubSource) =
        DeleteQuery
            .builder()
            .table(TABLE)
            .where("$COL_ID = ?")
            .whereArgs(obj.id)
            .build()
}
