package app.akaread.data.database.queries

import androidx.room.InvalidationTracker
import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.dao.CategoryDao
import app.akaread.core.database.dao.ChapterDao
import app.akaread.core.database.dao.DownloadIndexDao
import app.akaread.core.database.dao.HistoryDao
import app.akaread.core.database.dao.MangaDao
import app.akaread.core.database.dao.PageBookmarkDao
import app.akaread.core.database.dao.ReadingSessionDao
import app.akaread.core.database.dao.StubSourceDao
import app.akaread.core.database.dao.TrackDao
import app.akaread.core.database.entity.MangaEntity
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Manga
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Statement
import java.util.concurrent.Callable

class NetworkToLocalMangasSqliteTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun batchedNetworkToLocalMangasMatchesSingleItemParityInSingleTransaction() {
        val dbFile = tempFolder.newFile("mangas_parity.db")
        openSqliteConnection(dbFile).use { conn ->
            val roomDb = JdbcAkaReadDatabase(conn)
            val db = DatabaseHelper(roomDb)

            insertSeedManga(conn, source = 7L, url = "/existing-nonfav", title = "Old Title", thumb = "https://old.jpg", favorite = false)
            insertSeedManga(conn, source = 7L, url = "/existing-fav", title = "Favorite Title", thumb = "https://fav-old.jpg", favorite = true)
            insertSeedManga(conn, source = 7L, url = "/existing-blank", title = "", thumb = "https://blank.jpg", favorite = true)
            insertSeedManga(conn, source = 7L, url = "/existing-same-thumb", title = "Same Thumb", thumb = "https://same.jpg", favorite = false)

            roomDb.resetCounters()

            val batch =
                listOf(
                    sManga("/new-1", "New One", "https://new1.jpg"),
                    sManga("/existing-nonfav", "Fresh Display Title", "https://fresh.jpg"),
                    sManga("/existing-fav", "Should Not Overwrite Fav", "https://fav-new.jpg"),
                    sManga("/existing-blank", "Backfilled Title", "https://blank-new.jpg"),
                    sManga("/existing-same-thumb", "Updated Display Only", ""),
                    sManga("/new-1", "New One Dup", "https://new1-v2.jpg"),
                )

            val result = db.networkToLocalMangas(batch, sourceId = 7L, updateBlankTitle = true).executeAsBlocking()

            assertEquals(1, roomDb.explicitTransactions)
            assertEquals(0, roomDb.autoCommitWrites)
            assertEquals(batch.size, result.size)

            assertNotNull(result[0].id)
            assertEquals(result[0].id, result[5].id)
            assertEquals(1, countRowsByUrl(conn, 7L, "/new-1"))
            assertEquals("https://new1-v2.jpg", selectThumb(conn, result[0].id!!))

            assertEquals("Fresh Display Title", result[1].originalTitle)
            assertEquals("https://fresh.jpg", result[1].thumbnail_url)
            assertEquals("Old Title", selectTitle(conn, result[1].id!!))
            assertEquals("https://fresh.jpg", selectThumb(conn, result[1].id!!))

            assertTrue(result[2].favorite)
            assertEquals("Favorite Title", result[2].originalTitle)
            assertEquals("https://fav-old.jpg", result[2].thumbnail_url)
            assertEquals("Favorite Title", selectTitle(conn, result[2].id!!))
            assertEquals("https://fav-old.jpg", selectThumb(conn, result[2].id!!))

            assertEquals("Backfilled Title", result[3].originalTitle)
            assertEquals("Backfilled Title", selectTitle(conn, result[3].id!!))

            assertEquals("https://same.jpg", result[4].thumbnail_url)
            assertEquals("https://same.jpg", selectThumb(conn, result[4].id!!))

            insertSeedManga(conn, source = 7L, url = "/fav-blank-gs", title = "", thumb = null, favorite = true)
            roomDb.resetCounters()
            val gsResult =
                db.networkToLocalMangas(
                    listOf(sManga("/fav-blank-gs", "Ignored By GS", "https://ignored.jpg")),
                    sourceId = 7L,
                    updateBlankTitle = false,
                ).executeAsBlocking()
            assertEquals(1, roomDb.explicitTransactions)
            assertEquals("", gsResult.first().originalTitle)
            assertEquals("", selectTitle(conn, gsResult.first().id!!))

            roomDb.resetCounters()
            assertTrue(db.networkToLocalMangas(emptyList(), sourceId = 7L).executeAsBlocking().isEmpty())
            assertEquals(0, roomDb.explicitTransactions)
            assertEquals(0, roomDb.autoCommitWrites)
        }
    }

    @Test
    fun browseAndGlobalSearchBatchesUseOneTransactionPerSourcePage() {
        val dbFile = tempFolder.newFile("mangas_batch_tx.db")
        openSqliteConnection(dbFile).use { conn ->
            val roomDb = JdbcAkaReadDatabase(conn)
            val db = DatabaseHelper(roomDb)

            val browsePage = (1..30).map { i -> sManga("/browse/$i", "Browse $i", "https://img/$i.jpg") }
            val browseMangas = db.networkToLocalMangas(browsePage, sourceId = 1L, updateBlankTitle = true).executeAsBlocking()
            assertEquals(30, browseMangas.size)
            assertTrue(browseMangas.all { it.id != null && it.id!! > 0L })
            assertEquals(1, roomDb.explicitTransactions)
            assertEquals(0, roomDb.autoCommitWrites)

            roomDb.resetCounters()
            for (sourceId in 1L..80L) {
                val page = (1..10).map { i -> sManga("/gs/$sourceId/$i", "GS $sourceId-$i", "https://img/$sourceId/$i.jpg") }
                val res = db.networkToLocalMangas(page, sourceId = sourceId).executeAsBlocking()
                assertEquals(10, res.size)
                assertFalse(res.any { it.id == null })
            }
            assertEquals(80, roomDb.explicitTransactions)
            assertEquals(0, roomDb.autoCommitWrites)
        }
    }

    private fun sManga(
        url: String,
        title: String,
        thumb: String?,
    ): SManga =
        SManga.create().apply {
            this.url = url
            this.title = title
            this.thumbnail_url = thumb
        }

    private fun openSqliteConnection(dbFile: File): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        conn.createStatement().use { st ->
            st.execute("PRAGMA journal_mode=WAL")
            st.execute("PRAGMA synchronous=NORMAL")
            st.execute(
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
                    initialized INTEGER NOT NULL DEFAULT 0,
                    viewer INTEGER NOT NULL DEFAULT -1,
                    hideTitle INTEGER NOT NULL DEFAULT 0,
                    chapter_flags INTEGER NOT NULL DEFAULT 0,
                    date_added INTEGER NOT NULL DEFAULT 0,
                    filtered_scanlators TEXT,
                    update_strategy INTEGER NOT NULL DEFAULT 0,
                    memo TEXT NOT NULL DEFAULT '{}',
                    notes TEXT NOT NULL DEFAULT '',
                    fetch_interval INTEGER NOT NULL DEFAULT 0,
                    next_update INTEGER NOT NULL DEFAULT 0,
                    rich_metadata TEXT NOT NULL DEFAULT '{}',
                    source_migrator_version INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            st.execute("CREATE INDEX mangas_url_index ON mangas(url)")
            st.execute("CREATE INDEX mangas_source_index ON mangas(source)")
        }
        return conn
    }

    private fun insertSeedManga(
        conn: Connection,
        source: Long,
        url: String,
        title: String,
        thumb: String?,
        favorite: Boolean,
    ): Long {
        conn
            .prepareStatement(
                "INSERT INTO mangas(source, url, title, status, thumbnail_url, favorite) VALUES (?, ?, ?, 0, ?, ?)",
                Statement.RETURN_GENERATED_KEYS,
            ).use { ps ->
                ps.setLong(1, source)
                ps.setString(2, url)
                ps.setString(3, title)
                ps.setString(4, thumb)
                ps.setInt(5, if (favorite) 1 else 0)
                ps.executeUpdate()
                ps.generatedKeys.use { rs ->
                    rs.next()
                    return rs.getLong(1)
                }
            }
    }

    private fun countRowsByUrl(
        conn: Connection,
        source: Long,
        url: String,
    ): Int =
        conn.prepareStatement("SELECT COUNT(*) FROM mangas WHERE source = ? AND url = ?").use { ps ->
            ps.setLong(1, source)
            ps.setString(2, url)
            ps.executeQuery().use { rs ->
                rs.next()
                rs.getInt(1)
            }
        }

    private fun selectTitle(
        conn: Connection,
        id: Long,
    ): String =
        conn.prepareStatement("SELECT title FROM mangas WHERE _id = ?").use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs ->
                rs.next()
                rs.getString(1)
            }
        }

    private fun selectThumb(
        conn: Connection,
        id: Long,
    ): String? =
        conn.prepareStatement("SELECT thumbnail_url FROM mangas WHERE _id = ?").use { ps ->
            ps.setLong(1, id)
            ps.executeQuery().use { rs ->
                rs.next()
                rs.getString(1)
            }
        }

    internal class JdbcAkaReadDatabase(
        private val conn: Connection,
    ) : AkaReadDatabase() {
        var explicitTransactions = 0
            private set
        var autoCommitWrites = 0
            private set
        private var txDepth = 0

        fun resetCounters() {
            explicitTransactions = 0
            autoCommitWrites = 0
        }

        private val mangaDaoProxy: MangaDao =
            Proxy.newProxyInstance(
                MangaDao::class.java.classLoader,
                arrayOf(MangaDao::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "getByUrlAndSourceBlocking" -> {
                        val url = args[0] as String
                        val sourceId = args[1] as Long
                        getByUrlAndSource(url, sourceId)
                    }
                    "upsertBlocking" -> {
                        val entity = args[0] as MangaEntity
                        if (txDepth == 0) autoCommitWrites++
                        upsertEntity(entity)
                    }
                    "upsertAllBlocking" -> {
                        @Suppress("UNCHECKED_CAST")
                        val entities = args[0] as List<MangaEntity>
                        if (txDepth == 0) autoCommitWrites++
                        entities.map { upsertEntity(it) }
                    }
                    "updateThumbnailBlocking" -> {
                        val id = args[0] as Long
                        val thumb = args[1] as String?
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET thumbnail_url = ? WHERE _id = ?").use { ps ->
                            ps.setString(1, thumb)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    "updateFavoriteBlocking" -> {
                        val id = args[0] as Long
                        val fav = args[1] as Boolean
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET favorite = ? WHERE _id = ?").use { ps ->
                            ps.setInt(1, if (fav) 1 else 0)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    "updateDateAddedBlocking" -> {
                        val id = args[0] as Long
                        val added = args[1] as Long
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET date_added = ? WHERE _id = ?").use { ps ->
                            ps.setLong(1, added)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    "updateTitleBlocking" -> {
                        val id = args[0] as Long
                        val title = args[1] as String
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET title = ? WHERE _id = ?").use { ps ->
                            ps.setString(1, title)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    "updateChapterFlagsBlocking" -> {
                        val id = args[0] as Long
                        val flags = args[1] as Int
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET chapter_flags = ? WHERE _id = ?").use { ps ->
                            ps.setInt(1, flags)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    "updateViewerFlagsBlocking" -> {
                        val id = args[0] as Long
                        val flags = args[1] as Int
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET viewer = ? WHERE _id = ?").use { ps ->
                            ps.setInt(1, flags)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    "updateNotesBlocking" -> {
                        val id = args[0] as Long
                        val notes = args[1] as String
                        if (txDepth == 0) autoCommitWrites++
                        conn.prepareStatement("UPDATE mangas SET notes = ? WHERE _id = ?").use { ps ->
                            ps.setString(1, notes)
                            ps.setLong(2, id)
                            ps.executeUpdate()
                        }
                    }
                    else -> throw UnsupportedOperationException("Unsupported MangaDao method: ${method.name}")
                }
            } as MangaDao

        private fun getByUrlAndSource(
            url: String,
            sourceId: Long,
        ): MangaEntity? =
            conn.prepareStatement("SELECT * FROM mangas WHERE url = ? AND source = ? LIMIT 1").use { ps ->
                ps.setString(1, url)
                ps.setLong(2, sourceId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    MangaEntity(
                        id = rs.getLong("_id"),
                        source = rs.getLong("source"),
                        url = rs.getString("url"),
                        artist = rs.getString("artist"),
                        author = rs.getString("author"),
                        description = rs.getString("description"),
                        genre = rs.getString("genre"),
                        title = rs.getString("title"),
                        status = rs.getInt("status"),
                        thumbnailUrl = rs.getString("thumbnail_url"),
                        favorite = rs.getInt("favorite") == 1,
                        lastUpdate = rs.getLong("last_update"),
                        initialized = rs.getInt("initialized") == 1,
                        viewer = rs.getInt("viewer"),
                        hideTitle = rs.getInt("hideTitle") == 1,
                        chapterFlags = rs.getInt("chapter_flags"),
                        dateAdded = rs.getLong("date_added"),
                        filteredScanlators = rs.getString("filtered_scanlators"),
                        updateStrategy = rs.getInt("update_strategy"),
                        memo = Json.decodeFromString(JsonObject.serializer(), rs.getString("memo")),
                        notes = rs.getString("notes"),
                        fetchInterval = rs.getInt("fetch_interval"),
                        nextUpdate = rs.getLong("next_update"),
                        richMetadata = rs.getString("rich_metadata"),
                        sourceMigratorVersion = rs.getInt("source_migrator_version"),
                    )
                }
            }

        private fun upsertEntity(entity: MangaEntity): Long =
            if (entity.id == 0L) {
                conn
                    .prepareStatement(
                        """
                        INSERT INTO mangas(
                            source, url, artist, author, description, genre, title, status,
                            thumbnail_url, favorite, last_update, initialized, viewer, hideTitle,
                            chapter_flags, date_added, filtered_scanlators, update_strategy,
                            memo, notes, fetch_interval, next_update, rich_metadata, source_migrator_version
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        Statement.RETURN_GENERATED_KEYS,
                    ).use { ps ->
                        ps.setLong(1, entity.source)
                        ps.setString(2, entity.url)
                        ps.setString(3, entity.artist)
                        ps.setString(4, entity.author)
                        ps.setString(5, entity.description)
                        ps.setString(6, entity.genre)
                        ps.setString(7, entity.title)
                        ps.setInt(8, entity.status)
                        ps.setString(9, entity.thumbnailUrl)
                        ps.setInt(10, if (entity.favorite) 1 else 0)
                        ps.setLong(11, entity.lastUpdate)
                        ps.setInt(12, if (entity.initialized) 1 else 0)
                        ps.setInt(13, entity.viewer)
                        ps.setInt(14, if (entity.hideTitle) 1 else 0)
                        ps.setInt(15, entity.chapterFlags)
                        ps.setLong(16, entity.dateAdded)
                        ps.setString(17, entity.filteredScanlators)
                        ps.setInt(18, entity.updateStrategy)
                        ps.setString(19, entity.memo.toString())
                        ps.setString(20, entity.notes)
                        ps.setInt(21, entity.fetchInterval)
                        ps.setLong(22, entity.nextUpdate)
                        ps.setString(23, entity.richMetadata)
                        ps.setInt(24, entity.sourceMigratorVersion)
                        ps.executeUpdate()
                        ps.generatedKeys.use { rs ->
                            rs.next()
                            rs.getLong(1)
                        }
                    }
            } else {
                conn
                    .prepareStatement(
                        "UPDATE mangas SET title = ?, thumbnail_url = ?, favorite = ?, chapter_flags = ?, viewer = ?, date_added = ?, notes = ? WHERE _id = ?",
                    ).use { ps ->
                        ps.setString(1, entity.title)
                        ps.setString(2, entity.thumbnailUrl)
                        ps.setInt(3, if (entity.favorite) 1 else 0)
                        ps.setInt(4, entity.chapterFlags)
                        ps.setInt(5, entity.viewer)
                        ps.setLong(6, entity.dateAdded)
                        ps.setString(7, entity.notes)
                        ps.setLong(8, entity.id)
                        ps.executeUpdate()
                    }
                -1L
            }

        override fun runInTransaction(body: Runnable) {
            runInTransaction(Callable { body.run() })
        }

        override fun <V> runInTransaction(body: Callable<V>): V {
            val outer = txDepth == 0
            if (outer) {
                explicitTransactions++
                conn.autoCommit = false
            }
            txDepth++
            return try {
                val value = body.call()
                if (outer) {
                    conn.commit()
                    conn.autoCommit = true
                }
                value
            } catch (t: Throwable) {
                if (outer) {
                    try {
                        conn.rollback()
                    } catch (_: Throwable) {
                    }
                    try {
                        conn.autoCommit = true
                    } catch (_: Throwable) {
                    }
                }
                throw t
            } finally {
                txDepth--
            }
        }

        override fun createInvalidationTracker(): InvalidationTracker =
            InvalidationTracker(this, emptyMap(), emptyMap(), "mangas")

        override fun clearAllTables() = Unit

        override fun mangaDao(): MangaDao = mangaDaoProxy

        override fun chapterDao(): ChapterDao = throw UnsupportedOperationException()

        override fun trackDao(): TrackDao = throw UnsupportedOperationException()

        override fun categoryDao(): CategoryDao = throw UnsupportedOperationException()

        override fun historyDao(): HistoryDao = throw UnsupportedOperationException()

        override fun stubSourceDao(): StubSourceDao = throw UnsupportedOperationException()

        override fun readingSessionDao(): ReadingSessionDao = throw UnsupportedOperationException()

        override fun pageBookmarkDao(): PageBookmarkDao = throw UnsupportedOperationException()

        override fun downloadIndexDao(): DownloadIndexDao = throw UnsupportedOperationException()
    }
}
