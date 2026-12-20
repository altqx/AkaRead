package app.akaread.data.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.pushtorefresh.storio.sqlite.impl.DefaultStorIOSQLite
import app.akaread.data.database.mappers.CategoryTypeMapping
import app.akaread.data.database.mappers.ChapterTypeMapping
import app.akaread.data.database.mappers.HistoryTypeMapping
import app.akaread.data.database.mappers.MangaCategoryTypeMapping
import app.akaread.data.database.mappers.MangaTypeMapping
import app.akaread.data.database.mappers.StubSourceTypeMapping
import app.akaread.data.database.mappers.TrackTypeMapping
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.History
import app.akaread.data.database.models.Manga
import app.akaread.data.database.models.MangaCategory
import app.akaread.data.database.models.StubSource
import app.akaread.data.database.models.Track
import app.akaread.data.database.queries.CategoryQueries
import app.akaread.data.database.queries.ChapterQueries
import app.akaread.data.database.queries.HistoryQueries
import app.akaread.data.database.queries.MangaCategoryQueries
import app.akaread.data.database.queries.MangaQueries
import app.akaread.data.database.queries.StubSourceQueries
import app.akaread.data.database.queries.TrackQueries
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory

/**
 * This class provides operations to manage the database through its interfaces.
 */
open class DatabaseHelper(
    openHelper: SupportSQLiteOpenHelper,
) : MangaQueries,
    ChapterQueries,
    TrackQueries,
    CategoryQueries,
    MangaCategoryQueries,
    HistoryQueries,
    StubSourceQueries {
    constructor(context: Context) : this(
        RequerySQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration
                .builder(context)
                .name(DbOpenCallback.DATABASE_NAME)
                .callback(DbOpenCallback())
                .build(),
        ),
    )

    override val db =
        DefaultStorIOSQLite
            .builder()
            .sqliteOpenHelper(openHelper)
            .addTypeMapping(Manga::class.java, MangaTypeMapping())
            .addTypeMapping(Chapter::class.java, ChapterTypeMapping())
            .addTypeMapping(Track::class.java, TrackTypeMapping())
            .addTypeMapping(Category::class.java, CategoryTypeMapping())
            .addTypeMapping(MangaCategory::class.java, MangaCategoryTypeMapping())
            .addTypeMapping(History::class.java, HistoryTypeMapping())
            .addTypeMapping(StubSource::class.java, StubSourceTypeMapping())
            .build()

    inline fun inTransaction(block: () -> Unit) = db.inTransaction(block)

    inline fun <T> inTransactionReturn(block: () -> T): T = db.inTransactionReturn(block)

    fun lowLevel() = db.lowLevel()
}
