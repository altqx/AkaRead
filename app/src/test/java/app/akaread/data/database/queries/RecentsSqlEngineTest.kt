package app.akaread.data.database.queries

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import app.akaread.core.database.AkaReadMigrations
import app.akaread.data.database.toMangaChapter
import app.akaread.data.database.toMangaChapterHistory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.DriverManager
import java.util.Random

class RecentsSqlEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun getRecentsQueryMatchesLegacyAndUsesDateFetchIndexWithoutTempSort() {
        withSeededDb { conn ->
            val db = conn.asSupportSQLiteDatabase()
            val blankSql = getRecentsQuery(search = "", offset = 0, isResuming = false)
            val blankPlan = explainQueryPlan(conn, blankSql)
            assertTrue("Expected index scan on chapters_date_fetch_desc_manga_id_index, got: $blankPlan", blankPlan.any { "chapters_date_fetch_desc_manga_id_index" in it })
            assertFalse("Blank updates query must not use temp B-tree for ORDER BY: $blankPlan", blankPlan.any { "TEMP B-TREE" in it })

            val cases =
                listOf(
                    Triple("", 0, false),
                    Triple("", 50, false),
                    Triple("", 35, true),
                    Triple("alpha", 0, false),
                    Triple("series 001", 0, false),
                )
            for ((search, offset, isResuming) in cases) {
                val actual = queryMangaChapters(db, getRecentsQuery(search, offset, isResuming))
                val expected = queryMangaChapters(db, legacyRecentsQuery(search, offset, isResuming))
                assertEquals(
                    "Mismatch for search='$search', offset=$offset, isResuming=$isResuming",
                    expected.map { Triple(it.manga.id, it.chapter.id, it.chapter.date_fetch) },
                    actual.map { Triple(it.manga.id, it.chapter.id, it.chapter.date_fetch) },
                )
                assertEquals(
                    expected.map { it.manga.url to it.chapter.url },
                    actual.map { it.manga.url to it.chapter.url },
                )
            }

            val searchSql = getRecentsQuery(search = "alpha", offset = 0, isResuming = false)
            val searchPlan = explainQueryPlan(conn, searchSql)
            assertTrue("Non-blank search should still drive from mangas: $searchPlan", searchPlan.first().contains("mangas"))
        }
    }

    @Test
    fun historyBySeriesStreamingMatchesLegacyAcrossPaginationBingeAndSearch() {
        withSeededDb(bingeSeriesId = 1L, bingeCount = 100) { conn ->
            val db = conn.asSupportSQLiteDatabase()
            val streamPlan = explainQueryPlan(conn, getRecentMangasStreamingQuery())
            assertTrue(
                "Expected history last_read index scan, got: $streamPlan",
                streamPlan.any { "history_history_last_read_index" in it || "history_last_read_desc_chapter_id_index" in it },
            )
            assertFalse("Streaming history query must not use temp B-tree: $streamPlan", streamPlan.any { "TEMP B-TREE" in it })

            val paginationCases =
                listOf(
                    0 to false,
                    20 to false,
                    50 to false,
                    35 to true,
                    0 to true,
                    500 to false,
                )
            for ((offset, isResuming) in paginationCases) {
                val actual = queryRecentMangaLimitStreaming(db, offset, isResuming)
                val expected = queryMangaChapterHistories(db, getRecentMangasLimitQuery("", offset, isResuming))
                assertEquals(
                    "Parity mismatch for offset=$offset, isResuming=$isResuming",
                    expected.map { listOf(it.manga.id, it.chapter.id, it.history.id, it.history.last_read, it.history.time_read) },
                    actual.map { listOf(it.manga.id, it.chapter.id, it.history.id, it.history.last_read, it.history.time_read) },
                )
                assertEquals(
                    expected.map { listOf(it.manga.url, it.chapter.url, it.manga.originalTitle, it.chapter.name) },
                    actual.map { listOf(it.manga.url, it.chapter.url, it.manga.originalTitle, it.chapter.name) },
                )
            }

            val firstPage = queryRecentMangaLimitStreaming(db, offset = 0, isResuming = false)
            assertEquals(50, firstPage.size)
            assertEquals(1L, firstPage.first().manga.id)
            assertEquals(50, firstPage.map { it.manga.id }.toSet().size)
            assertTrue(firstPage.all { it.history.last_read > 0L })

            val searchResults = queryMangaChapterHistories(db, getRecentMangasLimitQuery("alpha", 0, false))
            assertTrue(searchResults.isNotEmpty())
            assertTrue(searchResults.all { "alpha" in it.manga.originalTitle.lowercase() })
        }
    }

    @Test
    fun getAllRecentsTypeUsesUnionAllWithPushedDownLimitsAndMatchesLegacy() {
        withSeededDb(bingeSeriesId = 1L, bingeCount = 100) { conn ->
            val db = conn.asSupportSQLiteDatabase()
            val blankSql =
                getAllRecentsType(
                    search = "",
                    includeRead = false,
                    endless = false,
                    offset = 0,
                    isResuming = false,
                    customLimit = 0,
                )
            val plan = explainQueryPlan(conn, blankSql)
            assertTrue("Expected UNION ALL in query plan: $plan", plan.any { "UNION ALL" in it })
            assertFalse("Expected no UNION dedup merge: $plan", plan.any { "MERGE (UNION)" in it })
            assertTrue(
                "Expected mangas_favorite_date_added_desc_idx in Branch 3: $plan",
                plan.any { "mangas_favorite_date_added_desc_idx" in it },
            )

            data class AllCase(
                val search: String,
                val includeRead: Boolean,
                val endless: Boolean,
                val offset: Int,
                val isResuming: Boolean,
                val customLimit: Int,
            )

            val cases =
                listOf(
                    AllCase("", false, false, 0, false, 0),
                    AllCase("", true, false, 0, false, 0),
                    AllCase("", false, true, 0, false, 0),
                    AllCase("", false, true, 25, false, 0),
                    AllCase("", true, true, 50, false, 0),
                    AllCase("", false, true, 40, true, 0),
                    AllCase("", false, true, 10, false, 30),
                    AllCase("alpha", true, true, 0, false, 0),
                )

            for (c in cases) {
                val actual =
                    queryMangaChapterHistories(
                        db,
                        getAllRecentsType(c.search, c.includeRead, c.endless, c.offset, c.isResuming, c.customLimit),
                    )
                val expected =
                    queryMangaChapterHistories(
                        db,
                        legacyAllRecentsType(c.search, c.includeRead, c.endless, c.offset, c.isResuming, c.customLimit),
                    )
                assertEquals(
                    "Parity mismatch for $c",
                    expected.map { listOf(it.manga.id, it.chapter.id, it.history.id, it.history.last_read) },
                    actual.map { listOf(it.manga.id, it.chapter.id, it.history.id, it.history.last_read) },
                )
            }
        }
    }

    private fun withSeededDb(
        numSeries: Int = 180,
        chaptersPerSeries: Int = 12,
        bingeSeriesId: Long? = null,
        bingeCount: Int = 0,
        block: (Connection) -> Unit,
    ) {
        val dbFile = tempFolder.newFile("recents-${System.nanoTime()}.db")
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().execute("PRAGMA foreign_keys = ON")
            createV30Schema(conn)
            AkaReadMigrations.createPartialPerformanceIndexes(conn.asSupportSQLiteDatabase())
            seedData(conn, numSeries, chaptersPerSeries, bingeSeriesId, bingeCount)
            block(conn)
        }
    }

    private fun seedData(
        conn: Connection,
        numSeries: Int,
        chaptersPerSeries: Int,
        bingeSeriesId: Long?,
        bingeCount: Int,
    ) {
        val rng = Random(7)
        val now = 1_750_000_000_000L
        val hour = 3_600_000L
        val day = 24L * hour

        conn.autoCommit = false
        val mangaStmt =
            conn.prepareStatement(
                """
                INSERT INTO mangas(
                    _id, source, url, title, status, favorite, last_update, initialized,
                    viewer, hideTitle, chapter_flags, date_added, update_strategy, memo,
                    notes, fetch_interval, next_update, rich_metadata, source_migrator_version
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """.trimIndent(),
            )
        val chStmt =
            conn.prepareStatement(
                """
                INSERT INTO chapters(
                    _id, manga_id, url, name, scanlator, read, bookmark, last_page_read,
                    pages_left, chapter_number, source_order, date_fetch, date_upload,
                    memo, has_music, content_access, rich_metadata
                ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """.trimIndent(),
            )
        val histStmt =
            conn.prepareStatement(
                "INSERT OR REPLACE INTO history(history_chapter_id, history_last_read, history_time_read) VALUES (?,?,?)",
            )

        var nextChapterId = 1L
        val seriesFirstChapterId = HashMap<Long, Long>()

        for (m in 1L..numSeries.toLong()) {
            val favorite = if (m % 7L != 0L) 1 else 0
            val title = if (m % 15L == 0L) "Alpha Chronicles $m" else "Series ${"%04d".format(m)}"
            val dateAdded = now - (m * 4L + rng.nextInt(3)) * hour - 500L * m
            mangaStmt.setLong(1, m)
            mangaStmt.setLong(2, 100L + (m % 5L))
            mangaStmt.setString(3, "/m/$m")
            mangaStmt.setString(4, title)
            mangaStmt.setInt(5, 1)
            mangaStmt.setInt(6, favorite)
            mangaStmt.setLong(7, dateAdded)
            mangaStmt.setInt(8, 1)
            mangaStmt.setInt(9, 0)
            mangaStmt.setInt(10, 0)
            mangaStmt.setInt(11, 0)
            mangaStmt.setLong(12, dateAdded)
            mangaStmt.setInt(13, 0)
            mangaStmt.setString(14, "{}")
            mangaStmt.setString(15, "")
            mangaStmt.setInt(16, 0)
            mangaStmt.setLong(17, 0L)
            mangaStmt.setString(18, "{}")
            mangaStmt.setInt(19, 0)
            mangaStmt.addBatch()

            seriesFirstChapterId[m] = nextChapterId
            val count = if (m == bingeSeriesId) maxOf(chaptersPerSeries, bingeCount + 5) else chaptersPerSeries
            val unreadTail = if (m % 9L == 0L) 0 else 1 + (m % 4L).toInt()
            for (idx in 0 until count) {
                val cid = nextChapterId++
                val isRead = idx < count - unreadTail
                val dateUpload = now - (count - idx) * day - m * 1000L - idx
                val dateFetch =
                    if (idx >= count - 3 && m % 3L != 0L) {
                        dateAdded + (idx + 1) * hour + cid
                    } else {
                        dateAdded - (count - idx) * hour - cid
                    }
                chStmt.setLong(1, cid)
                chStmt.setLong(2, m)
                chStmt.setString(3, "/m/$m/c/$idx")
                chStmt.setString(4, "Chapter ${idx + 1}")
                chStmt.setString(5, "Scan")
                chStmt.setInt(6, if (isRead) 1 else 0)
                chStmt.setInt(7, 0)
                chStmt.setInt(8, 0)
                chStmt.setInt(9, 0)
                chStmt.setFloat(10, (idx + 1).toFloat())
                chStmt.setInt(11, idx)
                chStmt.setLong(12, dateFetch)
                chStmt.setLong(13, dateUpload)
                chStmt.setString(14, "{}")
                chStmt.setInt(15, 0)
                chStmt.setString(16, "open")
                chStmt.setString(17, "{}")
                chStmt.addBatch()

                if (isRead && idx % 2 == 0) {
                    val lastRead =
                        if (m % 25L == 0L && idx == 0) {
                            0L
                        } else {
                            now - (m * 3L + (count - idx) * 2L) * hour - cid * 7L
                        }
                    histStmt.setLong(1, cid)
                    histStmt.setLong(2, lastRead)
                    histStmt.setLong(3, 60_000L + cid)
                    histStmt.addBatch()
                }
            }
        }

        if (bingeSeriesId != null && bingeCount > 0) {
            val baseChId = seriesFirstChapterId.getValue(bingeSeriesId)
            for (i in 0 until bingeCount) {
                histStmt.setLong(1, baseChId + i)
                histStmt.setLong(2, now - (bingeCount - i) * 10_000L)
                histStmt.setLong(3, 90_000L)
                histStmt.addBatch()
            }
        }

        mangaStmt.executeBatch()
        chStmt.executeBatch()
        histStmt.executeBatch()
        conn.commit()
        conn.autoCommit = true
    }

    private fun queryMangaChapters(
        db: SupportSQLiteDatabase,
        sql: String,
    ) = buildList {
        db.query(sql).use { cursor ->
            while (cursor.moveToNext()) {
                add(cursor.toMangaChapter())
            }
        }
    }

    private fun queryMangaChapterHistories(
        db: SupportSQLiteDatabase,
        sql: String,
    ) = buildList {
        db.query(sql).use { cursor ->
            while (cursor.moveToNext()) {
                add(cursor.toMangaChapterHistory())
            }
        }
    }

    private fun explainQueryPlan(
        conn: Connection,
        sql: String,
    ): List<String> =
        buildList {
            conn.createStatement().executeQuery("EXPLAIN QUERY PLAN $sql").use { rs ->
                while (rs.next()) {
                    add(rs.getString(4))
                }
            }
        }

    private fun legacyRecentsQuery(
        search: String,
        offset: Int,
        isResuming: Boolean,
    ): String {
        val searchClause = if (search.isBlank()) "" else "AND lower(title) LIKE '%$search%'"
        return """
        SELECT
            mangas._id AS mangaId,
            mangas.url AS mangaUrl,
            mangas.memo AS mangaMemo,
            mangas.rich_metadata AS mangaRichMetadata,
            chapters._id AS chapterId,
            chapters.url AS chapterUrl,
            chapters.memo AS chapterMemo,
            chapters.rich_metadata AS chapterRichMetadata,
            mangas.*,
            chapters.*
        FROM mangas
        JOIN chapters
        ON mangas._id = chapters.manga_id
        WHERE favorite = 1
        AND date_fetch > date_added
        $searchClause
        ORDER BY date_fetch DESC
        ${limitAndOffset(true, isResuming, offset)}
        """.trimIndent()
    }

    private fun legacyAllRecentsType(
        search: String,
        includeRead: Boolean,
        endless: Boolean,
        offset: Int,
        isResuming: Boolean,
        customLimit: Int,
    ): String {
        val searchClause = if (search.isBlank()) "" else "AND lower(mangas.title) LIKE '%$search%'"
        val unreadClause =
            if (includeRead) {
                ""
            } else {
                "AND EXISTS (SELECT 1 FROM chapters uc WHERE uc.manga_id = mangas._id AND uc.read = 0)"
            }
        return """
        SELECT * FROM
        (SELECT
            mangas._id AS mangaId,
            mangas.url AS mangaUrl,
            mangas.memo AS mangaMemo,
            mangas.rich_metadata AS mangaRichMetadata,
            chapters._id AS chapterId,
            chapters.url AS chapterUrl,
            chapters.memo AS chapterMemo,
            chapters.rich_metadata AS chapterRichMetadata,
            mangas.*,
            chapters.*,
            history.*
        FROM mangas
        JOIN chapters ON mangas._id = chapters.manga_id
        JOIN history ON chapters._id = history.history_chapter_id
        JOIN (
            SELECT chapters.manga_id, chapters._id as history_chapter_id, MAX(history.history_last_read) as history_last_read
            FROM chapters JOIN history ON chapters._id = history.history_chapter_id
            GROUP BY chapters.manga_id
        ) AS max_last_read
        ON chapters.manga_id = max_last_read.manga_id
        AND max_last_read.history_chapter_id = history.history_chapter_id
        AND max_last_read.history_last_read > 0
        $unreadClause
        $searchClause)
        UNION
        SELECT * FROM
        (SELECT
            mangas._id AS mangaId,
            mangas.url AS mangaUrl,
            mangas.memo AS mangaMemo,
            mangas.rich_metadata AS mangaRichMetadata,
            chapters._id AS chapterId,
            chapters.url AS chapterUrl,
            chapters.memo AS chapterMemo,
            chapters.rich_metadata AS chapterRichMetadata,
            mangas.*,
            chapters.*,
            Null as history_id,
            Null as history_chapter_id,
            chapters.date_fetch as history_last_read,
            Null as history_time_read
        FROM mangas
        JOIN chapters ON mangas._id = chapters.manga_id
        JOIN (
            SELECT chapters.manga_id, chapters._id as history_chapter_id, MAX(chapters.date_upload)
            FROM chapters JOIN mangas ON mangas._id = chapters.manga_id
            WHERE chapters.read = 0 AND mangas.favorite = 1
            GROUP BY chapters.manga_id
        ) AS newest_chapter
        ON chapters.manga_id = newest_chapter.manga_id
        WHERE favorite = 1
        AND newest_chapter.history_chapter_id = chapters._id
        AND date_fetch > date_added
        $searchClause)
        UNION
        SELECT * FROM
        (SELECT
            mangas._id AS mangaId,
            mangas.url AS mangaUrl,
            mangas.memo AS mangaMemo,
            mangas.rich_metadata AS mangaRichMetadata,
            Null as chapterId,
            Null as chapterUrl,
            Null as chapterMemo,
            Null as chapterRichMetadata,
            mangas.*,
            Null as _id,
            Null as manga_id,
            Null as url,
            Null as name,
            Null as scanlator,
            Null as read,
            Null as bookmark,
            Null as last_page_read,
            Null as pages_left,
            Null as chapter_number,
            Null as source_order,
            Null as date_fetch,
            Null as date_upload,
            Null as memo,
            Null as chapter_thumbnail_url,
            0 as has_music,
            'open' as content_access,
            '{}' as rich_metadata,
            Null as history_id,
            Null as history_chapter_id,
            mangas.date_added as history_last_read,
            Null as history_time_read
        FROM mangas
        WHERE favorite = 1
        $searchClause)
        ORDER BY history_last_read DESC
        ${limitAndOffset(endless, isResuming, offset, customLimit)}
        """.trimIndent()
    }

    companion object {
        internal fun createV30Schema(conn: Connection) {
            val rel = "schemas/app.akaread.core.database.AkaReadDatabase/30.json"
            val file =
                listOf(File("../core/database/$rel"), File("core/database/$rel"), File(rel))
                    .firstOrNull(File::exists)
                    ?: error("Exported Room schema 30.json not found from ${File(".").absolutePath}")
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            val entities = root.getValue("database").jsonObject.getValue("entities").jsonArray
            conn.createStatement().use { st ->
                for (entityElement in entities) {
                    val entity = entityElement.jsonObject
                    val tableName = entity.getValue("tableName").jsonPrimitive.content
                    st.execute(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName))
                    entity["indices"]?.jsonArray?.forEach { idx ->
                        st.execute(idx.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", tableName))
                    }
                }
            }
        }

        internal fun Connection.asSupportSQLiteDatabase(): SupportSQLiteDatabase =
            Proxy.newProxyInstance(
                SupportSQLiteDatabase::class.java.classLoader,
                arrayOf(SupportSQLiteDatabase::class.java),
            ) { proxy, method, args ->
                when (method.name) {
                    "execSQL" -> {
                        createStatement().use { it.execute(args[0] as String) }
                        null
                    }
                    "query" -> {
                        val first = args[0]
                        val ps =
                            when (first) {
                                is String -> prepareStatement(first)
                                is SupportSQLiteQuery -> {
                                    prepareStatement(first.sql).also { stmt ->
                                        first.bindTo(
                                            object : androidx.sqlite.db.SupportSQLiteProgram {
                                                override fun bindNull(index: Int) = stmt.setObject(index, null)

                                                override fun bindLong(
                                                    index: Int,
                                                    value: Long,
                                                ) = stmt.setLong(index, value)

                                                override fun bindDouble(
                                                    index: Int,
                                                    value: Double,
                                                ) = stmt.setDouble(index, value)

                                                override fun bindString(
                                                    index: Int,
                                                    value: String,
                                                ) = stmt.setString(index, value)

                                                override fun bindBlob(
                                                    index: Int,
                                                    value: ByteArray,
                                                ) = stmt.setBytes(index, value)

                                                override fun clearBindings() = stmt.clearParameters()

                                                override fun close() = Unit
                                            },
                                        )
                                    }
                                }
                                else -> error("Unsupported query arg: $first")
                            }
                        val rs = ps.executeQuery()
                        createStreamingCursor(ps, rs)
                    }
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "JdbcSupportSQLiteDatabase"
                    else -> throw UnsupportedOperationException("Unsupported SupportSQLiteDatabase method: ${method.name}")
                }
            } as SupportSQLiteDatabase

        private fun createStreamingCursor(
            ps: java.sql.PreparedStatement,
            rs: java.sql.ResultSet,
        ): Cursor {
            val meta = rs.metaData
            val columns = (1..meta.columnCount).map { meta.getColumnLabel(it) }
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
                    "moveToNext" -> rs.next()
                    "moveToFirst" -> rs.next()
                    "getString" -> rs.getString((args[0] as Int) + 1)
                    "getInt" -> rs.getInt((args[0] as Int) + 1)
                    "getLong" -> rs.getLong((args[0] as Int) + 1)
                    "getFloat" -> rs.getFloat((args[0] as Int) + 1)
                    "getDouble" -> rs.getDouble((args[0] as Int) + 1)
                    "isNull" -> rs.getObject((args[0] as Int) + 1) == null
                    "close" -> {
                        closed = true
                        rs.close()
                        ps.close()
                        null
                    }
                    "isClosed" -> closed
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "JdbcStreamingCursor"
                    else -> throw UnsupportedOperationException("Unsupported Cursor method: ${method.name}")
                }
            } as Cursor
        }
    }
}
