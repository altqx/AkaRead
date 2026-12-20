package eu.kanade.tachiyomi.data.database.tables

object StubSourceTable {
    const val TABLE = "stub_sources"

    const val COL_ID = "id"

    const val COL_LANG = "lang"

    const val COL_NAME = "name"

    val createTableQuery: String
        get() =
            """CREATE TABLE IF NOT EXISTS $TABLE(
            $COL_ID INTEGER NOT NULL PRIMARY KEY,
            $COL_LANG TEXT NOT NULL,
            $COL_NAME TEXT NOT NULL
            )"""
}
