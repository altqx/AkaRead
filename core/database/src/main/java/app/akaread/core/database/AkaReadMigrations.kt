package app.akaread.core.database

import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object AkaReadMigrations {
    const val DATABASE_NAME = "akaread.db"
    const val LEGACY_DATABASE_NAME = "tachiyomi.db"
    const val DATABASE_VERSION = 30

    private const val MANGA_UPDATES_SYNC_ID = 7

    val MIGRATION_24_25: Migration =
        object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("PRAGMA defer_foreign_keys = ON")

                renameOldTables(db)
                createNewTables(db)
                copyAllData(db)
                dropOldTables(db)
                createRoomIndexes(db)
            }
        }

    val MIGRATION_25_26: Migration =
        object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                dropPartialPerformanceIndexes(db)
                db.execSQL("ALTER TABLE mangas ADD COLUMN rich_metadata TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE mangas ADD COLUMN source_migrator_version INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chapters ADD COLUMN has_music INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chapters ADD COLUMN content_access TEXT NOT NULL DEFAULT 'open'")
            }
        }

    val MIGRATION_26_27: Migration =
        object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                dropPartialPerformanceIndexes(db)
                db.execSQL("ALTER TABLE chapters ADD COLUMN rich_metadata TEXT NOT NULL DEFAULT '{}'")
            }
        }

    val MIGRATION_27_28: Migration =
        object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                dropPartialPerformanceIndexes(db)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS reading_sessions(
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        series_id INTEGER NOT NULL,
                        chapter_id INTEGER NOT NULL,
                        started_at INTEGER NOT NULL,
                        ended_at INTEGER NOT NULL,
                        duration_ms INTEGER NOT NULL,
                        pages_turned INTEGER NOT NULL,
                        FOREIGN KEY(series_id) REFERENCES mangas(_id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(chapter_id) REFERENCES chapters(_id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS reading_sessions_series_id_index ON reading_sessions(series_id)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS reading_sessions_chapter_id_index ON reading_sessions(chapter_id)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS reading_sessions_started_at_index ON reading_sessions(started_at)",
                )
            }
        }

    val MIGRATION_28_29: Migration =
        object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                dropPartialPerformanceIndexes(db)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS page_bookmarks(
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        series_id INTEGER NOT NULL,
                        chapter_id INTEGER NOT NULL,
                        page_index INTEGER NOT NULL,
                        scroll_offset_ratio REAL NOT NULL DEFAULT 0.0,
                        crop_x REAL,
                        crop_y REAL,
                        crop_w REAL,
                        crop_h REAL,
                        tag TEXT NOT NULL DEFAULT 'favorite',
                        note_markdown TEXT NOT NULL DEFAULT '',
                        color INTEGER NOT NULL DEFAULT 0,
                        created_at INTEGER NOT NULL,
                        FOREIGN KEY(series_id) REFERENCES mangas(_id) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(chapter_id) REFERENCES chapters(_id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS page_bookmarks_series_id_index ON page_bookmarks(series_id)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS page_bookmarks_chapter_id_index ON page_bookmarks(chapter_id)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS page_bookmarks_created_at_index ON page_bookmarks(created_at)",
                )
            }
        }

    val MIGRATION_29_30: Migration =
        object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                dropPartialPerformanceIndexes(db)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS download_index(
                        source_id INTEGER NOT NULL,
                        manga_id INTEGER,
                        source_dir TEXT NOT NULL,
                        manga_dir TEXT NOT NULL,
                        chapter_dir TEXT NOT NULL,
                        is_cbz INTEGER NOT NULL DEFAULT 0,
                        size_bytes INTEGER NOT NULL DEFAULT 0,
                        page_count INTEGER NOT NULL DEFAULT 0,
                        updated_at INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(source_id, manga_dir, chapter_dir)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS download_index_manga_id_index ON download_index(manga_id)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS download_index_source_id_index ON download_index(source_id)",
                )
            }
        }

    val MIGRATIONS_PRE_24: Array<Migration> =
        (1 until 24)
            .map { fromVersion ->
                object : Migration(fromVersion, 24) {
                    override fun migrate(db: SupportSQLiteDatabase) {
                        upgradePre24(db, fromVersion)
                    }
                }
            }.toTypedArray()

    val ALL: Array<Migration> =
        MIGRATIONS_PRE_24 +
            MIGRATION_24_25 +
            MIGRATION_25_26 +
            MIGRATION_26_27 +
            MIGRATION_27_28 +
            MIGRATION_28_29 +
            MIGRATION_29_30

    /**
     * Creates partial performance indexes outside Room's schema validation step.
     * Room's `TableInfo.equals` rejects extra `origin = 'c'` indexes during `onValidateSchema`,
     * so future migrations from v25+ must drop these indexes before validation and let `onOpen`
     * recreate them.
     */
    fun createPartialPerformanceIndexes(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS library_favorite_index ON mangas(favorite) WHERE favorite = 1",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_unread_by_manga_index ON chapters(manga_id, read) WHERE read = 0",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_read_by_scanlator_index ON chapters(manga_id, scanlator) WHERE read = 1",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_bookmarked_by_manga_index ON chapters(manga_id) WHERE bookmark = 1",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_manga_id_source_order_index ON chapters(manga_id, source_order)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_manga_read_bookmark_upload_index ON chapters(manga_id, read, bookmark, date_upload)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_date_fetch_desc_manga_id_index ON chapters(date_fetch DESC, manga_id)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_manga_id_url_index ON chapters(manga_id, url)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS mangas_favorite_title_nocase_index ON mangas(favorite, title COLLATE NOCASE)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS mangas_source_url_index ON mangas(source, url)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS manga_sync_manga_id_sync_id_score_index ON manga_sync(manga_id, sync_id, score)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS history_last_read_desc_chapter_id_index ON history(history_last_read DESC, history_chapter_id)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_in_progress_idx ON chapters(last_page_read, manga_id) WHERE read = 0 AND last_page_read > 0",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS chapters_unread_date_upload_desc_idx ON chapters(date_upload DESC, manga_id) WHERE read = 0",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS mangas_favorite_date_added_desc_idx ON mangas(favorite, date_added DESC) WHERE favorite = 1",
        )
    }

    fun dropPartialPerformanceIndexes(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS library_favorite_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_unread_by_manga_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_read_by_scanlator_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_bookmarked_by_manga_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_manga_id_source_order_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_manga_read_bookmark_upload_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_date_fetch_desc_manga_id_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_manga_id_url_index")
        db.execSQL("DROP INDEX IF EXISTS mangas_favorite_title_nocase_index")
        db.execSQL("DROP INDEX IF EXISTS mangas_source_url_index")
        db.execSQL("DROP INDEX IF EXISTS manga_sync_manga_id_sync_id_score_index")
        db.execSQL("DROP INDEX IF EXISTS history_last_read_desc_chapter_id_index")
        db.execSQL("DROP INDEX IF EXISTS chapters_in_progress_idx")
        db.execSQL("DROP INDEX IF EXISTS chapters_unread_date_upload_desc_idx")
        db.execSQL("DROP INDEX IF EXISTS mangas_favorite_date_added_desc_idx")
    }

    private fun renameOldTables(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE history RENAME TO history_old")
        db.execSQL("ALTER TABLE mangas_categories RENAME TO mangas_categories_old")
        db.execSQL("ALTER TABLE manga_sync RENAME TO manga_sync_old")
        db.execSQL("ALTER TABLE chapters RENAME TO chapters_old")
        db.execSQL("ALTER TABLE mangas RENAME TO mangas_old")
        db.execSQL("ALTER TABLE categories RENAME TO categories_old")
        db.execSQL("ALTER TABLE stub_sources RENAME TO stub_sources_old")
    }

    private fun createNewTables(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE mangas(
                _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                source INTEGER NOT NULL,
                url TEXT NOT NULL,
                artist TEXT,
                author TEXT,
                description TEXT,
                genre TEXT,
                title TEXT NOT NULL,
                status INTEGER NOT NULL,
                thumbnail_url TEXT,
                favorite INTEGER NOT NULL,
                last_update INTEGER NOT NULL DEFAULT 0,
                initialized INTEGER NOT NULL,
                viewer INTEGER NOT NULL,
                hideTitle INTEGER NOT NULL DEFAULT 0,
                chapter_flags INTEGER NOT NULL,
                date_added INTEGER NOT NULL DEFAULT 0,
                filtered_scanlators TEXT,
                update_strategy INTEGER NOT NULL DEFAULT 0,
                memo TEXT NOT NULL DEFAULT '{}',
                notes TEXT NOT NULL DEFAULT '',
                fetch_interval INTEGER NOT NULL DEFAULT 0,
                next_update INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE categories(
                _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                name TEXT NOT NULL,
                sort INTEGER NOT NULL,
                flags INTEGER NOT NULL,
                manga_order TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE stub_sources(
                id INTEGER PRIMARY KEY NOT NULL,
                lang TEXT NOT NULL,
                name TEXT NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE chapters(
                _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                manga_id INTEGER NOT NULL,
                url TEXT NOT NULL,
                name TEXT NOT NULL,
                scanlator TEXT,
                read INTEGER NOT NULL,
                bookmark INTEGER NOT NULL,
                last_page_read INTEGER NOT NULL,
                pages_left INTEGER NOT NULL,
                chapter_number REAL NOT NULL,
                source_order INTEGER NOT NULL,
                date_fetch INTEGER NOT NULL,
                date_upload INTEGER NOT NULL,
                memo TEXT NOT NULL DEFAULT '{}',
                chapter_thumbnail_url TEXT,
                FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE manga_sync(
                _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                manga_id INTEGER NOT NULL,
                sync_id INTEGER NOT NULL,
                remote_id INTEGER NOT NULL,
                library_id INTEGER,
                title TEXT NOT NULL,
                last_chapter_read REAL NOT NULL,
                total_chapters INTEGER NOT NULL,
                status INTEGER NOT NULL,
                score REAL NOT NULL,
                remote_url TEXT NOT NULL,
                start_date INTEGER NOT NULL DEFAULT 0,
                finish_date INTEGER NOT NULL DEFAULT 0,
                private INTEGER NOT NULL DEFAULT 0,
                UNIQUE(manga_id, sync_id) ON CONFLICT REPLACE,
                FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE mangas_categories(
                _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                manga_id INTEGER NOT NULL,
                category_id INTEGER NOT NULL,
                FOREIGN KEY(category_id) REFERENCES categories(_id) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            CREATE TABLE history(
                history_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                history_chapter_id INTEGER NOT NULL UNIQUE,
                history_last_read INTEGER NOT NULL DEFAULT 0,
                history_time_read INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(history_chapter_id) REFERENCES chapters(_id) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent(),
        )
    }

    private fun copyAllData(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT INTO mangas(
                _id, source, url, artist, author, description, genre, title, status,
                thumbnail_url, favorite, last_update, initialized, viewer, hideTitle,
                chapter_flags, date_added, filtered_scanlators, update_strategy,
                memo, notes, fetch_interval, next_update
            )
            SELECT
                _id, source, url, artist, author, description, genre, title, status,
                thumbnail_url, favorite, COALESCE(last_update, 0), initialized, viewer,
                COALESCE(hideTitle, 0), chapter_flags, COALESCE(date_added, 0),
                filtered_scanlators, COALESCE(update_strategy, 0), COALESCE(memo, '{}'),
                COALESCE(notes, ''), COALESCE(fetch_interval, 0), COALESCE(next_update, 0)
            FROM mangas_old
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO categories(_id, name, sort, flags, manga_order)
            SELECT _id, name, sort, flags, COALESCE(manga_order, '')
            FROM categories_old
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO stub_sources(id, lang, name)
            SELECT id, lang, name
            FROM stub_sources_old
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO chapters(
                _id, manga_id, url, name, scanlator, read, bookmark,
                last_page_read, pages_left, chapter_number, source_order,
                date_fetch, date_upload, memo, chapter_thumbnail_url
            )
            SELECT
                _id, manga_id, url, name, scanlator, read, COALESCE(bookmark, 0),
                last_page_read, COALESCE(pages_left, 0), chapter_number,
                COALESCE(source_order, 0), date_fetch, date_upload,
                COALESCE(memo, '{}'), chapter_thumbnail_url
            FROM chapters_old
            WHERE manga_id IN (SELECT _id FROM mangas)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO manga_sync(
                _id, manga_id, sync_id, remote_id, library_id, title,
                last_chapter_read, total_chapters, status, score, remote_url,
                start_date, finish_date, private
            )
            SELECT
                _id, manga_id, sync_id, remote_id, library_id, title,
                last_chapter_read, total_chapters, status, score,
                COALESCE(remote_url, ''), COALESCE(start_date, 0),
                COALESCE(finish_date, 0), COALESCE(private, 0)
            FROM manga_sync_old
            WHERE manga_id IN (SELECT _id FROM mangas)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO mangas_categories(_id, manga_id, category_id)
            SELECT _id, manga_id, category_id
            FROM mangas_categories_old
            WHERE manga_id IN (SELECT _id FROM mangas)
              AND category_id IN (SELECT _id FROM categories)
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT OR REPLACE INTO history(
                history_id, history_chapter_id, history_last_read, history_time_read
            )
            SELECT
                history_id, history_chapter_id,
                COALESCE(history_last_read, 0), COALESCE(history_time_read, 0)
            FROM history_old
            WHERE history_chapter_id IN (SELECT _id FROM chapters)
            """.trimIndent(),
        )
    }

    private fun dropOldTables(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE history_old")
        db.execSQL("DROP TABLE mangas_categories_old")
        db.execSQL("DROP TABLE manga_sync_old")
        db.execSQL("DROP TABLE chapters_old")
        db.execSQL("DROP TABLE mangas_old")
        db.execSQL("DROP TABLE categories_old")
        db.execSQL("DROP TABLE stub_sources_old")
    }

    private fun createRoomIndexes(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS mangas_url_index ON mangas(url)")
        db.execSQL("CREATE INDEX IF NOT EXISTS mangas_source_index ON mangas(source)")
        db.execSQL("CREATE INDEX IF NOT EXISTS chapters_manga_id_index ON chapters(manga_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS chapters_url_index ON chapters(url)")
        db.execSQL("CREATE INDEX IF NOT EXISTS chapters_date_fetch_index ON chapters(date_fetch)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_manga_sync_manga_id_sync_id ON manga_sync(manga_id, sync_id)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS mangas_categories_manga_id_index ON mangas_categories(manga_id)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS mangas_categories_category_id_index ON mangas_categories(category_id)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS index_history_history_chapter_id ON history(history_chapter_id)",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS history_history_last_read_index ON history(history_last_read)",
        )
    }

    private fun upgradePre24(
        db: SupportSQLiteDatabase,
        oldVersion: Int,
    ) {
        if (oldVersion < 2) {
            if (!hasColumn(db, "chapters", "source_order")) {
                db.execSQL("ALTER TABLE chapters ADD COLUMN source_order INTEGER DEFAULT 0")
            }
            db.execSQL(
                "UPDATE mangas SET thumbnail_url = REPLACE(thumbnail_url, '93.174.95.110', 'kissmanga.com') WHERE source = 4",
            )
        }
        if (oldVersion < 3) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS history(
                    history_id INTEGER NOT NULL PRIMARY KEY,
                    history_chapter_id INTEGER NOT NULL UNIQUE,
                    history_last_read LONG,
                    history_time_read LONG,
                    FOREIGN KEY(history_chapter_id) REFERENCES chapters(_id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_history_chapter_id_index ON history(history_chapter_id)",
            )
        }
        if (oldVersion < 4 && !hasColumn(db, "chapters", "bookmark")) {
            db.execSQL("ALTER TABLE chapters ADD COLUMN bookmark BOOLEAN DEFAULT FALSE")
        }
        if (oldVersion < 5 && !hasColumn(db, "chapters", "scanlator")) {
            db.execSQL("ALTER TABLE chapters ADD COLUMN scanlator TEXT DEFAULT NULL")
        }
        if (oldVersion < 6 && !hasColumn(db, "manga_sync", "remote_url")) {
            db.execSQL("ALTER TABLE manga_sync ADD COLUMN remote_url TEXT DEFAULT ''")
        }
        if (oldVersion < 7 && !hasColumn(db, "manga_sync", "library_id")) {
            db.execSQL("ALTER TABLE manga_sync ADD COLUMN library_id INTEGER NULL")
        }
        if (oldVersion < 8) {
            db.execSQL("DROP INDEX IF EXISTS mangas_favorite_index")
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS library_favorite_index ON mangas(favorite) WHERE favorite = 1",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS chapters_unread_by_manga_index ON chapters(manga_id, read) WHERE read = 0",
            )
        }
        if (oldVersion < 9 && !hasColumn(db, "mangas", "hideTitle")) {
            db.execSQL("ALTER TABLE mangas ADD COLUMN hideTitle INTEGER DEFAULT 0")
        }
        if (oldVersion < 10 && !hasColumn(db, "categories", "manga_order")) {
            db.execSQL("ALTER TABLE categories ADD COLUMN manga_order TEXT")
        }
        if (oldVersion < 11 && !hasColumn(db, "chapters", "pages_left")) {
            db.execSQL("ALTER TABLE chapters ADD COLUMN pages_left INTEGER DEFAULT 0")
        }
        if (oldVersion < 12 && !hasColumn(db, "mangas", "date_added")) {
            db.execSQL("ALTER TABLE mangas ADD COLUMN date_added LONG DEFAULT 0")
        }
        if (oldVersion < 13) {
            if (!hasColumn(db, "manga_sync", "start_date")) {
                db.execSQL("ALTER TABLE manga_sync ADD COLUMN start_date LONG NOT NULL DEFAULT 0")
            }
            if (!hasColumn(db, "manga_sync", "finish_date")) {
                db.execSQL("ALTER TABLE manga_sync ADD COLUMN finish_date LONG NOT NULL DEFAULT 0")
            }
        }
        if (oldVersion < 14 && !hasColumn(db, "mangas", "filtered_scanlators")) {
            db.execSQL("ALTER TABLE mangas ADD COLUMN filtered_scanlators TEXT")
        }
        if (oldVersion < 15) {
            db.execSQL("ALTER TABLE manga_sync RENAME TO manga_sync_tmp")
            db.execSQL(
                """
                CREATE TABLE manga_sync(
                    _id INTEGER NOT NULL PRIMARY KEY,
                    manga_id INTEGER NOT NULL,
                    sync_id INTEGER NOT NULL,
                    remote_id INTEGER NOT NULL,
                    library_id INTEGER,
                    title TEXT NOT NULL,
                    last_chapter_read REAL NOT NULL,
                    total_chapters INTEGER NOT NULL,
                    status INTEGER NOT NULL,
                    score FLOAT NOT NULL,
                    remote_url TEXT NOT NULL,
                    start_date LONG NOT NULL,
                    finish_date LONG NOT NULL,
                    private INTEGER NOT NULL DEFAULT 0,
                    UNIQUE (manga_id, sync_id) ON CONFLICT REPLACE,
                    FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO manga_sync(_id, manga_id, sync_id, remote_id, library_id, title, last_chapter_read, total_chapters, status, score, remote_url, start_date, finish_date)
                SELECT _id, manga_id, sync_id, remote_id, library_id, title, last_chapter_read, total_chapters, status, score, COALESCE(remote_url, ''), COALESCE(start_date, 0), COALESCE(finish_date, 0)
                FROM manga_sync_tmp
                """.trimIndent(),
            )
            db.execSQL("DROP TABLE manga_sync_tmp")
        }
        if (oldVersion < 16 && !hasColumn(db, "mangas", "update_strategy")) {
            db.execSQL("ALTER TABLE mangas ADD COLUMN update_strategy INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 17) {
            db.execSQL(
                "UPDATE manga_sync SET score = max(score, 0) WHERE sync_id = $MANGA_UPDATES_SYNC_ID",
            )
        }
        if (oldVersion < 18) {
            if (!hasColumn(db, "mangas", "memo")) {
                db.execSQL("ALTER TABLE mangas ADD COLUMN memo TEXT NOT NULL DEFAULT '{}'")
            }
            if (!hasColumn(db, "chapters", "memo")) {
                db.execSQL("ALTER TABLE chapters ADD COLUMN memo TEXT NOT NULL DEFAULT '{}'")
            }
        }
        if (oldVersion < 19 && !hasColumn(db, "manga_sync", "private")) {
            db.execSQL("ALTER TABLE manga_sync ADD COLUMN private INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 20) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS mangas_categories_manga_id_index ON mangas_categories(manga_id)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS mangas_categories_category_id_index ON mangas_categories(category_id)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS history_history_last_read_index ON history(history_last_read)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS chapters_date_fetch_index ON chapters(date_fetch)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS chapters_read_by_scanlator_index ON chapters(manga_id, scanlator) WHERE read = 1",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS chapters_bookmarked_by_manga_index ON chapters(manga_id) WHERE bookmark = 1",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS chapters_url_index ON chapters(url)")
            db.execSQL("CREATE INDEX IF NOT EXISTS mangas_source_index ON mangas(source)")
            db.execSQL("DROP INDEX IF EXISTS history_history_chapter_id_index")
        }
        if (oldVersion < 21 && !hasColumn(db, "chapters", "chapter_thumbnail_url")) {
            db.execSQL("ALTER TABLE chapters ADD COLUMN chapter_thumbnail_url TEXT DEFAULT NULL")
        }
        if (oldVersion < 22 && !hasColumn(db, "mangas", "notes")) {
            db.execSQL("ALTER TABLE mangas ADD COLUMN notes TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 23) {
            if (!hasColumn(db, "mangas", "fetch_interval")) {
                db.execSQL("ALTER TABLE mangas ADD COLUMN fetch_interval INTEGER NOT NULL DEFAULT 0")
            }
            if (!hasColumn(db, "mangas", "next_update")) {
                db.execSQL("ALTER TABLE mangas ADD COLUMN next_update LONG NOT NULL DEFAULT 0")
            }
        }
        if (oldVersion < 24) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS stub_sources(
                    id INTEGER NOT NULL PRIMARY KEY,
                    lang TEXT NOT NULL,
                    name TEXT NOT NULL
                )
                """.trimIndent(),
            )
        }
    }

    private fun hasColumn(
        db: SupportSQLiteDatabase,
        table: String,
        column: String,
    ): Boolean =
        db.query("PRAGMA table_info($table)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            generateSequence { if (cursor.moveToNext()) cursor.getString(nameIndex) else null }
                .any { it == column }
        }
}

class AkaReadDatabaseCallback : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) {
        super.onOpen(db)
        setPragma(db, "foreign_keys = ON")
        setPragma(db, "journal_mode = WAL")
        setPragma(db, "synchronous = NORMAL")
        setPragma(db, "temp_store = MEMORY")
        setPragma(db, "cache_size = -16000")
        setPragma(db, "mmap_size = 67108864")
        setPragma(db, "busy_timeout = 5000")
        AkaReadMigrations.createPartialPerformanceIndexes(db)
    }

    private fun setPragma(
        db: SupportSQLiteDatabase,
        pragma: String,
    ) {
        db.query("PRAGMA $pragma").use { cursor ->
            cursor.moveToFirst()
        }
    }
}
