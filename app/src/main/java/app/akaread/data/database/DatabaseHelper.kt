package app.akaread.data.database

import android.content.Context
import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.AkaReadDatabaseFactory
import app.akaread.data.database.queries.CategoryQueries
import app.akaread.data.database.queries.ChapterQueries
import app.akaread.data.database.queries.HistoryQueries
import app.akaread.data.database.queries.MangaCategoryQueries
import app.akaread.data.database.queries.MangaQueries
import app.akaread.data.database.queries.StubSourceQueries
import app.akaread.data.database.queries.TrackQueries

/**
 * This class provides operations to manage the database through its interfaces.
 */
open class DatabaseHelper(
    override val roomDb: AkaReadDatabase,
) : MangaQueries,
    ChapterQueries,
    TrackQueries,
    CategoryQueries,
    MangaCategoryQueries,
    HistoryQueries,
    StubSourceQueries {
    constructor(context: Context) : this(AkaReadDatabaseFactory.create(context))

    inline fun inTransaction(crossinline block: () -> Unit) = roomDb.inTransaction(block)

    inline fun <T> inTransactionReturn(crossinline block: () -> T): T = roomDb.inTransactionReturn(block)
}
