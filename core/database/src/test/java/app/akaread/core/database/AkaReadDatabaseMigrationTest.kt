package app.akaread.core.database

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager

class AkaReadDatabaseMigrationTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun migratesFreshV24DatabaseWithAllSevenTablesIntact() {
        withConnection { conn ->
            createV24Schema(conn)
            insertSampleV24Data(conn)

            runInTransaction(conn) { db ->
                AkaReadMigrations.MIGRATION_24_25.migrate(db)
            }

            assertZeroForeignKeyViolations(conn)
            assertExactRoomColumnSchemas(conn)
            assertExactRoomIndexes(conn)

            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            assertRowCount(conn, "mangas", 1)
            assertRowCount(conn, "chapters", 1)
            assertRowCount(conn, "manga_sync", 1)
            assertRowCount(conn, "categories", 1)
            assertRowCount(conn, "mangas_categories", 1)
            assertRowCount(conn, "history", 1)
            assertRowCount(conn, "stub_sources", 1)

            conn.createStatement().executeQuery("SELECT * FROM mangas WHERE _id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals(101L, rs.getLong("source"))
                assertEquals("/manga/one", rs.getString("url"))
                assertEquals("Series One", rs.getString("title"))
                assertEquals("Author A", rs.getString("author"))
                assertEquals("Artist B", rs.getString("artist"))
                assertEquals("Action, Drama", rs.getString("genre"))
                assertEquals(1, rs.getInt("favorite"))
                assertEquals(1234L, rs.getLong("last_update"))
                assertEquals(1, rs.getInt("hideTitle"))
                assertEquals(5678L, rs.getLong("date_added"))
                assertEquals("Group X & Group Y", rs.getString("filtered_scanlators"))
                assertEquals("{\"k\":\"v\"}", rs.getString("memo"))
                assertEquals("my note", rs.getString("notes"))
                assertEquals(7, rs.getInt("fetch_interval"))
                assertEquals(9999L, rs.getLong("next_update"))
            }

            conn.createStatement().executeQuery("SELECT * FROM chapters WHERE _id = 10").use { rs ->
                assertTrue(rs.next())
                assertEquals(1L, rs.getLong("manga_id"))
                assertEquals("Chapter 1", rs.getString("name"))
                assertEquals(1, rs.getInt("read"))
                assertEquals(1, rs.getInt("bookmark"))
                assertEquals(12, rs.getInt("last_page_read"))
                assertEquals(3, rs.getInt("pages_left"))
                assertEquals(1.5f, rs.getFloat("chapter_number"), 0.0001f)
                assertEquals(2, rs.getInt("source_order"))
                assertEquals("{\"c\":1}", rs.getString("memo"))
                assertEquals("https://example.com/ch1.jpg", rs.getString("chapter_thumbnail_url"))
            }

            conn.createStatement().executeQuery("SELECT * FROM manga_sync WHERE _id = 20").use { rs ->
                assertTrue(rs.next())
                assertEquals(1L, rs.getLong("manga_id"))
                assertEquals(2, rs.getInt("sync_id"))
                assertEquals(42L, rs.getLong("remote_id"))
                assertEquals(99L, rs.getLong("library_id"))
                assertEquals("Tracked Title", rs.getString("title"))
                assertEquals(3.5f, rs.getFloat("last_chapter_read"), 0.0001f)
                assertEquals(8.5f, rs.getFloat("score"), 0.0001f)
                assertEquals("https://tracker.example/42", rs.getString("remote_url"))
                assertEquals(1, rs.getInt("private"))
            }

            conn.createStatement().executeQuery("SELECT * FROM categories WHERE _id = 5").use { rs ->
                assertTrue(rs.next())
                assertEquals("Favorites", rs.getString("name"))
                assertEquals(1, rs.getInt("sort"))
                assertEquals(2, rs.getInt("flags"))
                assertEquals("1/2/3", rs.getString("manga_order"))
            }

            conn.createStatement().executeQuery("SELECT * FROM history WHERE history_id = 30").use { rs ->
                assertTrue(rs.next())
                assertEquals(10L, rs.getLong("history_chapter_id"))
                assertEquals(11111L, rs.getLong("history_last_read"))
                assertEquals(22222L, rs.getLong("history_time_read"))
            }

            conn.createStatement().executeQuery("SELECT * FROM stub_sources WHERE id = 777").use { rs ->
                assertTrue(rs.next())
                assertEquals("en", rs.getString("lang"))
                assertEquals("Removed Source", rs.getString("name"))
            }
        }
    }

    @Test
    fun migratesUpgradedPreV24DatabaseWithNullableColumnsCoalesced() {
        withConnection { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    """
                    CREATE TABLE mangas(
                        _id INTEGER NOT NULL PRIMARY KEY,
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
                        last_update LONG,
                        initialized BOOLEAN NOT NULL,
                        viewer INTEGER NOT NULL,
                        hideTitle INTEGER DEFAULT 0,
                        chapter_flags INTEGER NOT NULL,
                        date_added LONG DEFAULT 0,
                        filtered_scanlators TEXT,
                        update_strategy INTEGER NOT NULL DEFAULT 0,
                        memo TEXT NOT NULL DEFAULT '{}',
                        notes TEXT NOT NULL DEFAULT '',
                        fetch_interval INTEGER NOT NULL DEFAULT 0,
                        next_update LONG NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE chapters(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        manga_id INTEGER NOT NULL,
                        url TEXT NOT NULL,
                        name TEXT NOT NULL,
                        scanlator TEXT,
                        read BOOLEAN NOT NULL,
                        bookmark BOOLEAN DEFAULT FALSE,
                        last_page_read INT NOT NULL,
                        pages_left INT DEFAULT 0,
                        chapter_number FLOAT NOT NULL,
                        source_order INTEGER DEFAULT 0,
                        date_fetch LONG NOT NULL,
                        date_upload LONG NOT NULL,
                        memo TEXT NOT NULL DEFAULT '{}',
                        chapter_thumbnail_url TEXT,
                        FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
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
                        remote_url TEXT DEFAULT '',
                        start_date LONG NOT NULL DEFAULT 0,
                        finish_date LONG NOT NULL DEFAULT 0,
                        private INTEGER NOT NULL DEFAULT 0,
                        UNIQUE (manga_id, sync_id) ON CONFLICT REPLACE,
                        FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE categories(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        sort INTEGER NOT NULL,
                        flags INTEGER NOT NULL,
                        manga_order TEXT
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE mangas_categories(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        manga_id INTEGER NOT NULL,
                        category_id INTEGER NOT NULL,
                        FOREIGN KEY(category_id) REFERENCES categories(_id) ON DELETE CASCADE,
                        FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE history(
                        history_id INTEGER NOT NULL PRIMARY KEY,
                        history_chapter_id INTEGER NOT NULL UNIQUE,
                        history_last_read LONG,
                        history_time_read LONG,
                        FOREIGN KEY(history_chapter_id) REFERENCES chapters(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE stub_sources(
                        id INTEGER NOT NULL PRIMARY KEY,
                        lang TEXT NOT NULL,
                        name TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO mangas(_id, source, url, title, status, favorite, last_update, initialized, viewer, hideTitle, chapter_flags, date_added)
                    VALUES (1, 10, '/m', 'Legacy', 0, 1, NULL, 1, -1, NULL, 0, NULL)
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(_id, manga_id, url, name, read, bookmark, last_page_read, pages_left, chapter_number, source_order, date_fetch, date_upload)
                    VALUES (10, 1, '/c', 'Ch 1', 0, NULL, 0, NULL, 1.0, NULL, 100, 100)
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO manga_sync(_id, manga_id, sync_id, remote_id, title, last_chapter_read, total_chapters, status, score, remote_url)
                    VALUES (20, 1, 1, 9, 'Legacy Track', 0.0, 0, 0, 0.0, NULL)
                    """.trimIndent(),
                )
                st.execute("INSERT INTO categories(_id, name, sort, flags, manga_order) VALUES (1, 'Default', 0, 0, NULL)")
                st.execute("INSERT INTO mangas_categories(_id, manga_id, category_id) VALUES (1, 1, 1)")
                st.execute("INSERT INTO history(history_id, history_chapter_id, history_last_read, history_time_read) VALUES (1, 10, NULL, NULL)")
            }

            runInTransaction(conn) { db ->
                AkaReadMigrations.MIGRATION_24_25.migrate(db)
            }

            assertZeroForeignKeyViolations(conn)
            assertExactRoomColumnSchemas(conn)
            assertExactRoomIndexes(conn)

            conn.createStatement().executeQuery("SELECT last_update, hideTitle, date_added FROM mangas WHERE _id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals(0L, rs.getLong("last_update"))
                assertEquals(0, rs.getInt("hideTitle"))
                assertEquals(0L, rs.getLong("date_added"))
            }
            conn.createStatement().executeQuery("SELECT bookmark, pages_left, source_order FROM chapters WHERE _id = 10").use { rs ->
                assertTrue(rs.next())
                assertEquals(0, rs.getInt("bookmark"))
                assertEquals(0, rs.getInt("pages_left"))
                assertEquals(0, rs.getInt("source_order"))
            }
            conn.createStatement().executeQuery("SELECT remote_url FROM manga_sync WHERE _id = 20").use { rs ->
                assertTrue(rs.next())
                assertEquals("", rs.getString("remote_url"))
            }
            conn.createStatement().executeQuery("SELECT manga_order FROM categories WHERE _id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals("", rs.getString("manga_order"))
            }
            conn.createStatement().executeQuery("SELECT history_last_read, history_time_read FROM history WHERE history_id = 1").use { rs ->
                assertTrue(rs.next())
                assertEquals(0L, rs.getLong("history_last_read"))
                assertEquals(0L, rs.getLong("history_time_read"))
            }
        }
    }

    @Test
    fun chainsPre24MigrationFromV1Into24To25() {
        withConnection { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    """
                    CREATE TABLE mangas(
                        _id INTEGER NOT NULL PRIMARY KEY,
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
                        last_update LONG,
                        initialized BOOLEAN NOT NULL,
                        viewer INTEGER NOT NULL,
                        chapter_flags INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE chapters(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        manga_id INTEGER NOT NULL,
                        url TEXT NOT NULL,
                        name TEXT NOT NULL,
                        read BOOLEAN NOT NULL,
                        last_page_read INT NOT NULL,
                        chapter_number FLOAT NOT NULL,
                        date_fetch LONG NOT NULL,
                        date_upload LONG NOT NULL,
                        FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE manga_sync(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        manga_id INTEGER NOT NULL,
                        sync_id INTEGER NOT NULL,
                        remote_id INTEGER NOT NULL,
                        title TEXT NOT NULL,
                        last_chapter_read REAL NOT NULL,
                        total_chapters INTEGER NOT NULL,
                        status INTEGER NOT NULL,
                        score FLOAT NOT NULL,
                        FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE categories(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        sort INTEGER NOT NULL,
                        flags INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE mangas_categories(
                        _id INTEGER NOT NULL PRIMARY KEY,
                        manga_id INTEGER NOT NULL,
                        category_id INTEGER NOT NULL,
                        FOREIGN KEY(category_id) REFERENCES categories(_id) ON DELETE CASCADE,
                        FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO mangas(_id, source, url, title, status, favorite, last_update, initialized, viewer, chapter_flags)
                    VALUES (1, 4, '/old', 'Old Manga', 0, 1, NULL, 1, 0, 0)
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(_id, manga_id, url, name, read, last_page_read, chapter_number, date_fetch, date_upload)
                    VALUES (10, 1, '/old-c', 'Ch 1', 0, 0, 1.0, 50, 50)
                    """.trimIndent(),
                )
                st.execute("INSERT INTO categories(_id, name, sort, flags) VALUES (2, 'Saved', 0, 0)")
                st.execute("INSERT INTO mangas_categories(_id, manga_id, category_id) VALUES (1, 1, 2)")
            }

            runInTransaction(conn) { db ->
                AkaReadMigrations.MIGRATIONS_PRE_24.first { it.startVersion == 1 }.migrate(db)
                AkaReadMigrations.MIGRATION_24_25.migrate(db)
            }

            assertZeroForeignKeyViolations(conn)
            assertExactRoomColumnSchemas(conn)
            assertExactRoomIndexes(conn)
            assertRowCount(conn, "mangas", 1)
            assertRowCount(conn, "chapters", 1)
            assertRowCount(conn, "categories", 1)
            assertRowCount(conn, "mangas_categories", 1)
            assertRowCount(conn, "history", 0)
            assertRowCount(conn, "stub_sources", 0)
        }
    }

    @Test
    fun migratesV24ThroughV25WithPartialIndexesToV26MatchingExportedSchema() {
        withConnection { conn ->
            createV24Schema(conn)
            insertSampleV24Data(conn)

            runInTransaction(conn) { db ->
                AkaReadMigrations.MIGRATION_24_25.migrate(db)
            }
            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_25_26.migrate(migrationDb)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 26)
            assertExactRoomIndexes(conn)

            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            conn.createStatement().executeQuery(
                "SELECT title, memo, notes, rich_metadata, source_migrator_version FROM mangas WHERE _id = 1",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals("Series One", rs.getString("title"))
                assertEquals("{\"k\":\"v\"}", rs.getString("memo"))
                assertEquals("my note", rs.getString("notes"))
                assertEquals("{}", rs.getString("rich_metadata"))
                assertEquals(0, rs.getInt("source_migrator_version"))
            }

            conn.createStatement().executeQuery(
                "SELECT name, memo, has_music, content_access FROM chapters WHERE _id = 10",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals("Chapter 1", rs.getString("name"))
                assertEquals("{\"c\":1}", rs.getString("memo"))
                assertEquals(0, rs.getInt("has_music"))
                assertEquals("open", rs.getString("content_access"))
            }
        }
    }

    @Test
    fun migratesExportedV25SchemaDirectlyToV26WithDefaults() {
        withConnection { conn ->
            createSchemaFromExportedJson(conn, version = 25)
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO mangas(
                        _id, source, url, title, status, favorite, last_update, initialized,
                        viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                        notes, fetch_interval, next_update
                    ) VALUES (
                        1, 55, '/m/v25', 'V25 Series', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(
                        _id, manga_id, url, name, read, bookmark, last_page_read, pages_left,
                        chapter_number, source_order, date_fetch, date_upload, memo
                    ) VALUES (
                        10, 1, '/c/v25', 'V25 Ch 1', 0, 0, 0, 0, 1.0, 0, 300, 400, '{}'
                    )
                    """.trimIndent(),
                )
            }

            AkaReadMigrations.createPartialPerformanceIndexes(conn.asSupportSQLiteDatabase())

            runInTransaction(conn) { db ->
                AkaReadMigrations.MIGRATION_25_26.migrate(db)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 26)
            assertExactRoomIndexes(conn)

            conn.createStatement().executeQuery(
                "SELECT rich_metadata, source_migrator_version FROM mangas WHERE _id = 1",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals("{}", rs.getString("rich_metadata"))
                assertEquals(0, rs.getInt("source_migrator_version"))
            }
            conn.createStatement().executeQuery(
                "SELECT has_music, content_access FROM chapters WHERE _id = 10",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals(0, rs.getInt("has_music"))
                assertEquals("open", rs.getString("content_access"))
            }
        }
    }

    @Test
    fun migratesV25ThroughV26ToV27PreservingRowsAndDefaultingChapterRichMetadata() {
        withConnection { conn ->
            createSchemaFromExportedJson(conn, version = 25)
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO mangas(
                        _id, source, url, title, status, favorite, last_update, initialized,
                        viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                        notes, fetch_interval, next_update
                    ) VALUES (
                        1, 55, '/m/v25', 'V25 Series', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{"m":1}', 'note', 0, 0
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(
                        _id, manga_id, url, name, scanlator, read, bookmark, last_page_read, pages_left,
                        chapter_number, source_order, date_fetch, date_upload, memo, chapter_thumbnail_url
                    ) VALUES (
                        10, 1, '/c/v25', 'V25 Ch 1', 'Group A', 1, 1, 5, 2, 1.5, 0, 300, 400, '{"c":2}', 'https://cdn.example/ch1.jpg'
                    )
                    """.trimIndent(),
                )
            }

            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_25_26.migrate(migrationDb)
            }
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            conn.createStatement().use { st ->
                st.execute("UPDATE chapters SET has_music = 1, content_access = 'locked' WHERE _id = 10")
            }

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_26_27.migrate(migrationDb)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 27)
            assertExactRoomIndexes(conn)

            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            conn.createStatement().executeQuery(
                "SELECT title, memo, notes, rich_metadata, source_migrator_version FROM mangas WHERE _id = 1",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals("V25 Series", rs.getString("title"))
                assertEquals("{\"m\":1}", rs.getString("memo"))
                assertEquals("note", rs.getString("notes"))
                assertEquals("{}", rs.getString("rich_metadata"))
                assertEquals(0, rs.getInt("source_migrator_version"))
            }

            conn.createStatement().executeQuery(
                "SELECT name, scanlator, memo, chapter_thumbnail_url, has_music, content_access, rich_metadata FROM chapters WHERE _id = 10",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals("V25 Ch 1", rs.getString("name"))
                assertEquals("Group A", rs.getString("scanlator"))
                assertEquals("{\"c\":2}", rs.getString("memo"))
                assertEquals("https://cdn.example/ch1.jpg", rs.getString("chapter_thumbnail_url"))
                assertEquals(1, rs.getInt("has_music"))
                assertEquals("locked", rs.getString("content_access"))
                assertEquals("{}", rs.getString("rich_metadata"))
            }
        }
    }

    @Test
    fun migratesExportedV26SchemaDirectlyToV27WithDefaultChapterRichMetadata() {
        withConnection { conn ->
            createSchemaFromExportedJson(conn, version = 26)
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO mangas(
                        _id, source, url, title, status, favorite, last_update, initialized,
                        viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                        notes, fetch_interval, next_update, rich_metadata, source_migrator_version
                    ) VALUES (
                        1, 55, '/m/v26', 'V26 Series', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0, '{"banner":"https://b"}', 2
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(
                        _id, manga_id, url, name, read, bookmark, last_page_read, pages_left,
                        chapter_number, source_order, date_fetch, date_upload, memo, has_music, content_access
                    ) VALUES (
                        10, 1, '/c/v26', 'V26 Ch 1', 0, 0, 0, 0, 2.0, 0, 300, 400, '{}', 1, 'unlocked'
                    )
                    """.trimIndent(),
                )
            }

            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_26_27.migrate(migrationDb)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 27)
            assertExactRoomIndexes(conn)

            conn.createStatement().executeQuery(
                "SELECT has_music, content_access, rich_metadata FROM chapters WHERE _id = 10",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals(1, rs.getInt("has_music"))
                assertEquals("unlocked", rs.getString("content_access"))
                assertEquals("{}", rs.getString("rich_metadata"))
            }
        }
    }

    @Test
    fun migratesExportedV27SchemaDirectlyToV28WithReadingSessionsAndCascade() {
        withConnection { conn ->
            createSchemaFromExportedJson(conn, version = 27)
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO mangas(
                        _id, source, url, title, status, favorite, last_update, initialized,
                        viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                        notes, fetch_interval, next_update, rich_metadata, source_migrator_version
                    ) VALUES
                        (1, 55, '/m/1', 'Series One', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0, '{}', 0),
                        (2, 55, '/m/2', 'Series Two', 2, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0, '{}', 0)
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(
                        _id, manga_id, url, name, read, bookmark, last_page_read, pages_left,
                        chapter_number, source_order, date_fetch, date_upload, memo, has_music,
                        content_access, rich_metadata
                    ) VALUES
                        (10, 1, '/c/10', 'Ch 1', 0, 0, 0, 0, 1.0, 0, 300, 400, '{}', 0, 'open', '{}'),
                        (20, 2, '/c/20', 'Ch 1', 1, 0, 12, 0, 1.0, 0, 300, 400, '{}', 0, 'open', '{}')
                    """.trimIndent(),
                )
            }

            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_27_28.migrate(migrationDb)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 28)
            assertExactRoomIndexes(conn)
            assertEquals(
                setOf(
                    "reading_sessions_series_id_index",
                    "reading_sessions_chapter_id_index",
                    "reading_sessions_started_at_index",
                ),
                readCreatedIndexNames(conn, "reading_sessions"),
            )

            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO reading_sessions(series_id, chapter_id, started_at, ended_at, duration_ms, pages_turned)
                    VALUES
                        (1, 10, 1000, 61000, 60000, 8),
                        (2, 20, 2000, 122000, 120000, 15)
                    """.trimIndent(),
                )
            }
            assertRowCount(conn, "reading_sessions", 2)

            conn.createStatement().use { st ->
                st.execute("DELETE FROM chapters WHERE _id = 10")
            }
            assertRowCount(conn, "reading_sessions", 1)

            conn.createStatement().use { st ->
                st.execute("DELETE FROM mangas WHERE _id = 2")
            }
            assertRowCount(conn, "reading_sessions", 0)
            assertZeroForeignKeyViolations(conn)
        }
    }

    @Test
    fun migratesExportedV28SchemaToV29WithPageBookmarksTableIndexesAndFkCascade() {
        withConnection { conn ->
            createSchemaFromExportedJson(conn, version = 28)
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO mangas(
                        _id, source, url, title, status, favorite, last_update, initialized,
                        viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                        notes, fetch_interval, next_update, rich_metadata, source_migrator_version
                    ) VALUES
                        (1, 55, '/m/v28-a', 'Series A', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0, '{}', 0),
                        (2, 55, '/m/v28-b', 'Series B', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0, '{}', 0)
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO chapters(
                        _id, manga_id, url, name, read, bookmark, last_page_read, pages_left,
                        chapter_number, source_order, date_fetch, date_upload, memo, has_music,
                        content_access, rich_metadata
                    ) VALUES
                        (10, 1, '/c/a-1', 'Ch 1', 0, 0, 0, 0, 1.0, 0, 300, 400, '{}', 0, 'open', '{}'),
                        (11, 1, '/c/a-2', 'Ch 2', 0, 0, 0, 0, 2.0, 1, 301, 401, '{}', 0, 'open', '{}'),
                        (20, 2, '/c/b-1', 'Ch 1', 0, 0, 0, 0, 1.0, 0, 302, 402, '{}', 0, 'open', '{}')
                    """.trimIndent(),
                )
            }

            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_28_29.migrate(migrationDb)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 29)
            assertEquals(
                setOf(
                    "page_bookmarks_series_id_index",
                    "page_bookmarks_chapter_id_index",
                    "page_bookmarks_created_at_index",
                ),
                readCreatedIndexNames(conn, "page_bookmarks"),
            )

            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO page_bookmarks(series_id, chapter_id, page_index, created_at)
                    VALUES (1, 10, 4, 1700000000000)
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO page_bookmarks(
                        series_id, chapter_id, page_index, scroll_offset_ratio,
                        crop_x, crop_y, crop_w, crop_h, tag, note_markdown, color, created_at
                    ) VALUES (
                        1, 11, 9, 0.42, 0.1, 0.2, 0.5, 0.3, 'theory', '**Clue** here', -65536, 1700000001000
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    INSERT INTO page_bookmarks(series_id, chapter_id, page_index, created_at)
                    VALUES (2, 20, 0, 1700000002000)
                    """.trimIndent(),
                )
            }

            conn.createStatement().executeQuery(
                "SELECT scroll_offset_ratio, crop_x, tag, note_markdown, color FROM page_bookmarks WHERE chapter_id = 10",
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals(0.0f, rs.getFloat("scroll_offset_ratio"), 0.0001f)
                assertEquals(null, rs.getObject("crop_x"))
                assertEquals("favorite", rs.getString("tag"))
                assertEquals("", rs.getString("note_markdown"))
                assertEquals(0, rs.getInt("color"))
            }

            conn.createStatement().use { st ->
                st.execute("DELETE FROM chapters WHERE _id = 10")
            }
            assertRowCount(conn, "page_bookmarks", 2)

            conn.createStatement().use { st ->
                st.execute("DELETE FROM mangas WHERE _id = 1")
            }
            assertRowCount(conn, "page_bookmarks", 1)
            assertZeroForeignKeyViolations(conn)
        }
    }

    @Test
    fun migratesExportedV29SchemaToV30WithDownloadIndexAndBreakdownQueries() {
        withConnection { conn ->
            createSchemaFromExportedJson(conn, version = 29)
            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO mangas(
                        _id, source, url, title, status, favorite, last_update, initialized,
                        viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                        notes, fetch_interval, next_update, rich_metadata, source_migrator_version
                    ) VALUES
                        (1, 55, '/m/dl-a', 'Series A', 1, 1, 100, 1, 0, 0, 0, 200, 0, '{}', '', 0, 0, '{}', 0)
                    """.trimIndent(),
                )
            }

            val db = conn.asSupportSQLiteDatabase()
            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            runInTransaction(conn) { migrationDb ->
                AkaReadMigrations.MIGRATION_29_30.migrate(migrationDb)
            }

            assertZeroForeignKeyViolations(conn)
            assertMatchesExportedRoomSchema(conn, version = 30)
            assertEquals(
                setOf(
                    "download_index_manga_id_index",
                    "download_index_source_id_index",
                ),
                readCreatedIndexNames(conn, "download_index"),
            )

            AkaReadMigrations.createPartialPerformanceIndexes(db)
            assertPartialIndexesExist(conn)

            conn.createStatement().use { st ->
                st.execute(
                    """
                    INSERT INTO download_index(
                        source_id, manga_id, source_dir, manga_dir, chapter_dir,
                        is_cbz, size_bytes, page_count, updated_at
                    ) VALUES
                        (55, 1, 'SourceX', 'Series A', 'ch_1', 1, 1048576, 20, 1700000000000),
                        (55, 1, 'SourceX', 'Series A', 'ch_2', 0, 2097152, 24, 1700000001000),
                        (55, NULL, 'SourceX', 'Orphaned Series', 'ch_1', 1, 524288, 10, 1700000002000)
                    """.trimIndent(),
                )
            }
            assertRowCount(conn, "download_index", 3)

            conn.createStatement().executeQuery(
                """
                SELECT d.manga_id, m.title, COUNT(*) AS chapter_count, SUM(d.size_bytes) AS total_bytes
                FROM download_index d
                LEFT JOIN mangas m ON m._id = d.manga_id
                GROUP BY d.source_id, d.manga_dir
                ORDER BY total_bytes DESC
                """.trimIndent(),
            ).use { rs ->
                assertTrue(rs.next())
                assertEquals(1L, rs.getLong("manga_id"))
                assertEquals("Series A", rs.getString("title"))
                assertEquals(2, rs.getInt("chapter_count"))
                assertEquals(3_145_728L, rs.getLong("total_bytes"))

                assertTrue(rs.next())
                assertEquals(null, rs.getObject("manga_id"))
                assertEquals(null, rs.getObject("title"))
                assertEquals(1, rs.getInt("chapter_count"))
                assertEquals(524_288L, rs.getLong("total_bytes"))
            }
        }
    }

    private fun withConnection(block: (Connection) -> Unit) {
        val dbFile = tempFolder.newFile("test-${System.nanoTime()}.db")
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().execute("PRAGMA foreign_keys = ON")
            block(conn)
        }
    }

    private fun runInTransaction(
        conn: Connection,
        block: (SupportSQLiteDatabase) -> Unit,
    ) {
        val db = conn.asSupportSQLiteDatabase()
        conn.autoCommit = false
        try {
            block(db)
            conn.commit()
        } catch (e: Exception) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = true
        }
    }

    private fun createV24Schema(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute(
                """
                CREATE TABLE mangas(
                    _id INTEGER NOT NULL PRIMARY KEY,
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
                    last_update LONG,
                    initialized BOOLEAN NOT NULL,
                    viewer INTEGER NOT NULL,
                    hideTitle INTEGER NOT NULL,
                    chapter_flags INTEGER NOT NULL,
                    date_added LONG,
                    filtered_scanlators TEXT,
                    update_strategy INTEGER NOT NULL DEFAULT 0,
                    memo TEXT NOT NULL DEFAULT '{}',
                    notes TEXT NOT NULL DEFAULT '',
                    fetch_interval INTEGER NOT NULL DEFAULT 0,
                    next_update LONG NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            st.execute(
                """
                CREATE TABLE chapters(
                    _id INTEGER NOT NULL PRIMARY KEY,
                    manga_id INTEGER NOT NULL,
                    url TEXT NOT NULL,
                    name TEXT NOT NULL,
                    scanlator TEXT,
                    read BOOLEAN NOT NULL,
                    bookmark BOOLEAN NOT NULL,
                    last_page_read INT NOT NULL,
                    pages_left INT NOT NULL,
                    chapter_number FLOAT NOT NULL,
                    source_order INTEGER NOT NULL,
                    date_fetch LONG NOT NULL,
                    date_upload LONG NOT NULL,
                    memo TEXT NOT NULL DEFAULT '{}',
                    chapter_thumbnail_url TEXT,
                    FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            st.execute(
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
            st.execute(
                """
                CREATE TABLE categories(
                    _id INTEGER NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    sort INTEGER NOT NULL,
                    flags INTEGER NOT NULL,
                    manga_order TEXT NOT NULL
                )
                """.trimIndent(),
            )
            st.execute(
                """
                CREATE TABLE mangas_categories(
                    _id INTEGER NOT NULL PRIMARY KEY,
                    manga_id INTEGER NOT NULL,
                    category_id INTEGER NOT NULL,
                    FOREIGN KEY(category_id) REFERENCES categories(_id) ON DELETE CASCADE,
                    FOREIGN KEY(manga_id) REFERENCES mangas(_id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            st.execute(
                """
                CREATE TABLE history(
                    history_id INTEGER NOT NULL PRIMARY KEY,
                    history_chapter_id INTEGER NOT NULL UNIQUE,
                    history_last_read LONG,
                    history_time_read LONG,
                    FOREIGN KEY(history_chapter_id) REFERENCES chapters(_id) ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            st.execute(
                """
                CREATE TABLE IF NOT EXISTS stub_sources(
                    id INTEGER NOT NULL PRIMARY KEY,
                    lang TEXT NOT NULL,
                    name TEXT NOT NULL
                )
                """.trimIndent(),
            )
            st.execute("CREATE INDEX mangas_url_index ON mangas(url)")
            st.execute("CREATE INDEX library_favorite_index ON mangas(favorite) WHERE favorite = 1")
            st.execute("CREATE INDEX mangas_source_index ON mangas(source)")
            st.execute("CREATE INDEX chapters_manga_id_index ON chapters(manga_id)")
            st.execute("CREATE INDEX chapters_unread_by_manga_index ON chapters(manga_id, read) WHERE read = 0")
            st.execute("CREATE INDEX chapters_url_index ON chapters(url)")
            st.execute("CREATE INDEX chapters_date_fetch_index ON chapters(date_fetch)")
            st.execute("CREATE INDEX chapters_read_by_scanlator_index ON chapters(manga_id, scanlator) WHERE read = 1")
            st.execute("CREATE INDEX chapters_bookmarked_by_manga_index ON chapters(manga_id) WHERE bookmark = 1")
            st.execute("CREATE INDEX mangas_categories_manga_id_index ON mangas_categories(manga_id)")
            st.execute("CREATE INDEX mangas_categories_category_id_index ON mangas_categories(category_id)")
            st.execute("CREATE INDEX history_history_last_read_index ON history(history_last_read)")
        }
    }

    private fun insertSampleV24Data(conn: Connection) {
        conn.createStatement().use { st ->
            st.execute(
                """
                INSERT INTO mangas VALUES(
                    1, 101, '/manga/one', 'Artist B', 'Author A', 'Desc', 'Action, Drama',
                    'Series One', 1, 'https://example.com/cover.jpg', 1, 1234, 1, 2, 1, 3,
                    5678, 'Group X & Group Y', 1, '{"k":"v"}', 'my note', 7, 9999
                )
                """.trimIndent(),
            )
            st.execute(
                """
                INSERT INTO chapters VALUES(
                    10, 1, '/ch/1', 'Chapter 1', 'Group X', 1, 1, 12, 3, 1.5, 2,
                    1000, 2000, '{"c":1}', 'https://example.com/ch1.jpg'
                )
                """.trimIndent(),
            )
            st.execute(
                """
                INSERT INTO manga_sync VALUES(
                    20, 1, 2, 42, 99, 'Tracked Title', 3.5, 100, 1, 8.5,
                    'https://tracker.example/42', 111, 222, 1
                )
                """.trimIndent(),
            )
            st.execute("INSERT INTO categories VALUES(5, 'Favorites', 1, 2, '1/2/3')")
            st.execute("INSERT INTO mangas_categories VALUES(15, 1, 5)")
            st.execute("INSERT INTO history VALUES(30, 10, 11111, 22222)")
            st.execute("INSERT INTO stub_sources VALUES(777, 'en', 'Removed Source')")
        }
    }

    private fun assertZeroForeignKeyViolations(conn: Connection) {
        val violations = mutableListOf<String>()
        conn.createStatement().executeQuery("PRAGMA foreign_key_check").use { rs ->
            while (rs.next()) {
                violations.add("${rs.getString(1)}:${rs.getLong(2)}->${rs.getString(3)}")
            }
        }
        assertTrue("Expected 0 foreign key violations, found: $violations", violations.isEmpty())
    }

    private fun assertRowCount(
        conn: Connection,
        table: String,
        expected: Int,
    ) {
        conn.createStatement().executeQuery("SELECT COUNT(*) FROM $table").use { rs ->
            assertTrue(rs.next())
            assertEquals("Row count mismatch for $table", expected, rs.getInt(1))
        }
    }

    private fun assertExactRoomColumnSchemas(conn: Connection) {
        val expected =
            mapOf(
                "mangas" to
                    listOf(
                        ColSpec("_id", "INTEGER", 1, null, 1),
                        ColSpec("source", "INTEGER", 1, null, 0),
                        ColSpec("url", "TEXT", 1, null, 0),
                        ColSpec("artist", "TEXT", 0, null, 0),
                        ColSpec("author", "TEXT", 0, null, 0),
                        ColSpec("description", "TEXT", 0, null, 0),
                        ColSpec("genre", "TEXT", 0, null, 0),
                        ColSpec("title", "TEXT", 1, null, 0),
                        ColSpec("status", "INTEGER", 1, null, 0),
                        ColSpec("thumbnail_url", "TEXT", 0, null, 0),
                        ColSpec("favorite", "INTEGER", 1, null, 0),
                        ColSpec("last_update", "INTEGER", 1, "0", 0),
                        ColSpec("initialized", "INTEGER", 1, null, 0),
                        ColSpec("viewer", "INTEGER", 1, null, 0),
                        ColSpec("hideTitle", "INTEGER", 1, "0", 0),
                        ColSpec("chapter_flags", "INTEGER", 1, null, 0),
                        ColSpec("date_added", "INTEGER", 1, "0", 0),
                        ColSpec("filtered_scanlators", "TEXT", 0, null, 0),
                        ColSpec("update_strategy", "INTEGER", 1, "0", 0),
                        ColSpec("memo", "TEXT", 1, "'{}'", 0),
                        ColSpec("notes", "TEXT", 1, "''", 0),
                        ColSpec("fetch_interval", "INTEGER", 1, "0", 0),
                        ColSpec("next_update", "INTEGER", 1, "0", 0),
                    ),
                "chapters" to
                    listOf(
                        ColSpec("_id", "INTEGER", 1, null, 1),
                        ColSpec("manga_id", "INTEGER", 1, null, 0),
                        ColSpec("url", "TEXT", 1, null, 0),
                        ColSpec("name", "TEXT", 1, null, 0),
                        ColSpec("scanlator", "TEXT", 0, null, 0),
                        ColSpec("read", "INTEGER", 1, null, 0),
                        ColSpec("bookmark", "INTEGER", 1, null, 0),
                        ColSpec("last_page_read", "INTEGER", 1, null, 0),
                        ColSpec("pages_left", "INTEGER", 1, null, 0),
                        ColSpec("chapter_number", "REAL", 1, null, 0),
                        ColSpec("source_order", "INTEGER", 1, null, 0),
                        ColSpec("date_fetch", "INTEGER", 1, null, 0),
                        ColSpec("date_upload", "INTEGER", 1, null, 0),
                        ColSpec("memo", "TEXT", 1, "'{}'", 0),
                        ColSpec("chapter_thumbnail_url", "TEXT", 0, null, 0),
                    ),
                "manga_sync" to
                    listOf(
                        ColSpec("_id", "INTEGER", 1, null, 1),
                        ColSpec("manga_id", "INTEGER", 1, null, 0),
                        ColSpec("sync_id", "INTEGER", 1, null, 0),
                        ColSpec("remote_id", "INTEGER", 1, null, 0),
                        ColSpec("library_id", "INTEGER", 0, null, 0),
                        ColSpec("title", "TEXT", 1, null, 0),
                        ColSpec("last_chapter_read", "REAL", 1, null, 0),
                        ColSpec("total_chapters", "INTEGER", 1, null, 0),
                        ColSpec("status", "INTEGER", 1, null, 0),
                        ColSpec("score", "REAL", 1, null, 0),
                        ColSpec("remote_url", "TEXT", 1, null, 0),
                        ColSpec("start_date", "INTEGER", 1, "0", 0),
                        ColSpec("finish_date", "INTEGER", 1, "0", 0),
                        ColSpec("private", "INTEGER", 1, "0", 0),
                    ),
                "categories" to
                    listOf(
                        ColSpec("_id", "INTEGER", 1, null, 1),
                        ColSpec("name", "TEXT", 1, null, 0),
                        ColSpec("sort", "INTEGER", 1, null, 0),
                        ColSpec("flags", "INTEGER", 1, null, 0),
                        ColSpec("manga_order", "TEXT", 1, null, 0),
                    ),
                "mangas_categories" to
                    listOf(
                        ColSpec("_id", "INTEGER", 1, null, 1),
                        ColSpec("manga_id", "INTEGER", 1, null, 0),
                        ColSpec("category_id", "INTEGER", 1, null, 0),
                    ),
                "history" to
                    listOf(
                        ColSpec("history_id", "INTEGER", 1, null, 1),
                        ColSpec("history_chapter_id", "INTEGER", 1, null, 0),
                        ColSpec("history_last_read", "INTEGER", 1, "0", 0),
                        ColSpec("history_time_read", "INTEGER", 1, "0", 0),
                    ),
                "stub_sources" to
                    listOf(
                        ColSpec("id", "INTEGER", 1, null, 1),
                        ColSpec("lang", "TEXT", 1, null, 0),
                        ColSpec("name", "TEXT", 1, null, 0),
                    ),
            )

        for ((table, expectedCols) in expected) {
            val actual = mutableListOf<ColSpec>()
            conn.createStatement().executeQuery("PRAGMA table_info($table)").use { rs ->
                while (rs.next()) {
                    actual.add(
                        ColSpec(
                            name = rs.getString("name"),
                            type = rs.getString("type"),
                            notNull = rs.getInt("notnull"),
                            defaultValue = rs.getString("dflt_value"),
                            pk = rs.getInt("pk"),
                        ),
                    )
                }
            }
            assertEquals("Column mismatch for $table", expectedCols, actual)
        }
    }

    private fun assertExactRoomIndexes(conn: Connection) {
        val expected =
            mapOf(
                "mangas" to setOf("mangas_url_index", "mangas_source_index"),
                "chapters" to setOf("chapters_manga_id_index", "chapters_url_index", "chapters_date_fetch_index"),
                "manga_sync" to setOf("index_manga_sync_manga_id_sync_id"),
                "categories" to emptySet(),
                "mangas_categories" to setOf("mangas_categories_manga_id_index", "mangas_categories_category_id_index"),
                "history" to setOf("index_history_history_chapter_id", "history_history_last_read_index"),
                "stub_sources" to emptySet(),
            )
        for ((table, expectedNames) in expected) {
            val actual = readCreatedIndexNames(conn, table)
            assertEquals("Room origin='c' index mismatch for $table", expectedNames, actual)
        }
    }

    private fun assertPartialIndexesExist(conn: Connection) {
        val mangaIndexes = readCreatedIndexNames(conn, "mangas")
        val chapterIndexes = readCreatedIndexNames(conn, "chapters")
        assertTrue("library_favorite_index" in mangaIndexes)
        assertTrue("mangas_favorite_date_added_desc_idx" in mangaIndexes)
        assertTrue("chapters_unread_by_manga_index" in chapterIndexes)
        assertTrue("chapters_read_by_scanlator_index" in chapterIndexes)
        assertTrue("chapters_bookmarked_by_manga_index" in chapterIndexes)
        assertTrue("chapters_in_progress_idx" in chapterIndexes)
        assertTrue("chapters_unread_date_upload_desc_idx" in chapterIndexes)
    }

    private fun schemaJsonFile(version: Int): File {
        val rel = "schemas/app.akaread.core.database.AkaReadDatabase/$version.json"
        return listOf(File(rel), File("core/database/$rel")).firstOrNull(File::exists)
            ?: error("Exported Room schema $version.json not found")
    }

    private fun createSchemaFromExportedJson(
        conn: Connection,
        version: Int,
    ) {
        val root = Json.parseToJsonElement(schemaJsonFile(version).readText()).jsonObject
        val entities = root.getValue("database").jsonObject.getValue("entities").jsonArray
        conn.createStatement().use { st ->
            for (entityElement in entities) {
                val entity = entityElement.jsonObject
                val tableName = entity.getValue("tableName").jsonPrimitive.content
                val createSql = entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                st.execute(createSql)
                entity["indices"]?.jsonArray?.forEach { idx ->
                    val idxSql = idx.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName)
                    st.execute(idxSql)
                }
            }
        }
    }

    private fun assertMatchesExportedRoomSchema(
        conn: Connection,
        version: Int,
    ) {
        val root = Json.parseToJsonElement(schemaJsonFile(version).readText()).jsonObject
        val dbObj = root.getValue("database").jsonObject
        assertEquals(version, dbObj.getValue("version").jsonPrimitive.content.toInt())
        val entities = dbObj.getValue("entities").jsonArray
        for (entityElement in entities) {
            val entity = entityElement.jsonObject
            val tableName = entity.getValue("tableName").jsonPrimitive.content
            val pkColumns = entity.getValue("primaryKey").jsonObject.getValue("columnNames").jsonArray.map { it.jsonPrimitive.content }
            val expectedCols =
                entity.getValue("fields").jsonArray.map { fieldElement ->
                    val field = fieldElement.jsonObject
                    val colName = field.getValue("columnName").jsonPrimitive.content
                    ColSpec(
                        name = colName,
                        type = field.getValue("affinity").jsonPrimitive.content,
                        notNull = if (field["notNull"]?.jsonPrimitive?.booleanOrNull == true) 1 else 0,
                        defaultValue = field["defaultValue"]?.jsonPrimitive?.content,
                        pk = if (colName in pkColumns) pkColumns.indexOf(colName) + 1 else 0,
                    )
                }

            val actual = mutableListOf<ColSpec>()
            conn.createStatement().executeQuery("PRAGMA table_info($tableName)").use { rs ->
                while (rs.next()) {
                    actual.add(
                        ColSpec(
                            name = rs.getString("name"),
                            type = rs.getString("type"),
                            notNull = rs.getInt("notnull"),
                            defaultValue = rs.getString("dflt_value"),
                            pk = rs.getInt("pk"),
                        ),
                    )
                }
            }
            assertEquals("Column mismatch against $version.json for $tableName", expectedCols, actual)

            val expectedIndexes =
                entity["indices"]
                    ?.jsonArray
                    ?.map { it.jsonObject.getValue("name").jsonPrimitive.content }
                    ?.toSet()
                    .orEmpty()
            assertEquals(
                "Index mismatch against $version.json for $tableName",
                expectedIndexes,
                readCreatedIndexNames(conn, tableName),
            )
        }
    }

    private fun readCreatedIndexNames(
        conn: Connection,
        table: String,
    ): Set<String> {
        val names = mutableSetOf<String>()
        conn.createStatement().executeQuery("PRAGMA index_list($table)").use { rs ->
            while (rs.next()) {
                if (rs.getString("origin") == "c") {
                    names.add(rs.getString("name"))
                }
            }
        }
        return names
    }

    private data class ColSpec(
        val name: String,
        val type: String,
        val notNull: Int,
        val defaultValue: String?,
        val pk: Int,
    )

    private fun Connection.asSupportSQLiteDatabase(): SupportSQLiteDatabase =
        Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args[0] as String
                    createStatement().use { it.execute(sql) }
                    null
                }
                "query" -> {
                    val sql = args[0] as String
                    createStatement().use { st ->
                        st.executeQuery(sql).use { rs ->
                            val meta = rs.metaData
                            val columns = (1..meta.columnCount).map { meta.getColumnLabel(it) }
                            val rows = mutableListOf<List<Any?>>()
                            while (rs.next()) {
                                rows.add((1..meta.columnCount).map { rs.getObject(it) })
                            }
                            createCursor(columns, rows)
                        }
                    }
                }
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "JdbcSupportSQLiteDatabase"
                else -> throw UnsupportedOperationException("Unsupported SupportSQLiteDatabase method: ${method.name}")
            }
        } as SupportSQLiteDatabase

    private fun createCursor(
        columns: List<String>,
        rows: List<List<Any?>>,
    ): Cursor {
        var position = -1
        var closed = false
        return Proxy.newProxyInstance(
            Cursor::class.java.classLoader,
            arrayOf(Cursor::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getColumnIndex" -> columns.indexOf(args[0] as String)
                "getColumnIndexOrThrow" -> {
                    val idx = columns.indexOf(args[0] as String)
                    if (idx < 0) throw IllegalArgumentException("Column not found: ${args[0]}")
                    idx
                }
                "moveToNext" -> {
                    position++
                    position < rows.size
                }
                "moveToFirst" -> {
                    position = if (rows.isEmpty()) -1 else 0
                    rows.isNotEmpty()
                }
                "getCount" -> rows.size
                "getPosition" -> position
                "getString" -> rows[position][args[0] as Int]?.toString()
                "getInt" -> (rows[position][args[0] as Int] as Number).toInt()
                "getLong" -> (rows[position][args[0] as Int] as Number).toLong()
                "getFloat" -> (rows[position][args[0] as Int] as Number).toFloat()
                "getDouble" -> (rows[position][args[0] as Int] as Number).toDouble()
                "isNull" -> rows[position][args[0] as Int] == null
                "close" -> {
                    closed = true
                    null
                }
                "isClosed" -> closed
                "equals" -> proxy === args?.firstOrNull()
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "JdbcCursor(pos=$position, count=${rows.size})"
                else -> throw UnsupportedOperationException("Unsupported Cursor method: ${method.name}")
            }
        } as Cursor
    }
}
