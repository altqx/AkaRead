package app.akaread.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import app.akaread.core.database.dao.CategoryDao
import app.akaread.core.database.dao.ChapterDao
import app.akaread.core.database.dao.DownloadIndexDao
import app.akaread.core.database.dao.HistoryDao
import app.akaread.core.database.dao.MangaDao
import app.akaread.core.database.dao.PageBookmarkDao
import app.akaread.core.database.dao.ReadingSessionDao
import app.akaread.core.database.dao.StubSourceDao
import app.akaread.core.database.dao.TrackDao
import app.akaread.core.database.entity.CategoryEntity
import app.akaread.core.database.entity.ChapterEntity
import app.akaread.core.database.entity.DatabaseTypeConverters
import app.akaread.core.database.entity.DownloadIndexEntity
import app.akaread.core.database.entity.HistoryEntity
import app.akaread.core.database.entity.MangaCategoryEntity
import app.akaread.core.database.entity.MangaEntity
import app.akaread.core.database.entity.PageBookmarkEntity
import app.akaread.core.database.entity.ReadingSessionEntity
import app.akaread.core.database.entity.StubSourceEntity
import app.akaread.core.database.entity.TrackEntity

@Database(
    entities = [
        MangaEntity::class,
        ChapterEntity::class,
        TrackEntity::class,
        CategoryEntity::class,
        MangaCategoryEntity::class,
        HistoryEntity::class,
        StubSourceEntity::class,
        ReadingSessionEntity::class,
        PageBookmarkEntity::class,
        DownloadIndexEntity::class,
    ],
    version = AkaReadMigrations.DATABASE_VERSION,
    exportSchema = true,
)
@TypeConverters(DatabaseTypeConverters::class)
abstract class AkaReadDatabase : RoomDatabase() {
    abstract fun mangaDao(): MangaDao

    abstract fun chapterDao(): ChapterDao

    abstract fun trackDao(): TrackDao

    abstract fun categoryDao(): CategoryDao

    abstract fun historyDao(): HistoryDao

    abstract fun stubSourceDao(): StubSourceDao

    abstract fun readingSessionDao(): ReadingSessionDao

    abstract fun pageBookmarkDao(): PageBookmarkDao

    abstract fun downloadIndexDao(): DownloadIndexDao
}
