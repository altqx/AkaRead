package app.akaread.ui.recents

import androidx.sqlite.db.SupportSQLiteDatabase
import app.akaread.core.database.AkaReadMigrations
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.CategoryImpl
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.LibraryManga
import app.akaread.data.database.queries.RecentsSqlEngineTest.Companion.asSupportSQLiteDatabase
import app.akaread.data.database.queries.RecentsSqlEngineTest.Companion.createV30Schema
import app.akaread.data.database.queries.libraryQuery
import app.akaread.data.database.toLibraryManga
import app.akaread.ui.library.smart.CategoryPrivacyFlags
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.TimeUnit

class UpNextQueueEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val nowMs = 1_750_000_000_000L
    private val dayMs = TimeUnit.DAYS.toMillis(1)

    @Test
    fun progressiveSqliteLoaderMatchesLegacyFullScanAcrossAllTiersAndEdgeCases() {
        withDb { conn ->
            seedComprehensiveDataset(conn)
            val db = conn.asSupportSQLiteDatabase()

            val tier0Plan =
                explainQueryPlan(
                    conn,
                    """
                    SELECT c.manga_id
                    FROM chapters c
                    CROSS JOIN mangas m ON m._id = c.manga_id
                    WHERE c.read = 0 AND c.last_page_read > 0 AND m.favorite = 1
                    """.trimIndent(),
                )
            assertTrue("Expected chapters_in_progress_idx in Tier 0 plan: $tier0Plan", tier0Plan.any { "chapters_in_progress_idx" in it })

            val uploadPlan =
                explainQueryPlan(
                    conn,
                    """
                    SELECT c.manga_id, c.date_upload
                    FROM chapters c
                    CROSS JOIN mangas m ON m._id = c.manga_id
                    WHERE c.read = 0 AND c.date_upload >= ${nowMs - 14 * dayMs} AND c.date_upload <= $nowMs
                    """.trimIndent(),
                )
            assertTrue("Expected chapters_unread_date_upload_desc_idx in upload plan: $uploadPlan", uploadPlan.any { "chapters_unread_date_upload_desc_idx" in it })

            val configs =
                listOf(
                    15 to emptySet(),
                    5 to emptySet(),
                    2 to emptySet(),
                    30 to emptySet(),
                    15 to setOf(0),
                    15 to setOf(1),
                    0 to emptySet(),
                )
            for ((maxItems, extraExcluded) in configs) {
                val actual =
                    UpNextQueueBuilder.loadFromSqlite(
                        sqliteDb = db,
                        nowMillis = nowMs,
                        maxItems = maxItems,
                        extraExcludedCategoryIds = extraExcluded,
                    )
                val expected =
                    loadLegacyFromSqlite(
                        sqliteDb = db,
                        nowMillis = nowMs,
                        maxItems = maxItems,
                        extraExcludedCategoryIds = extraExcluded,
                    )
                assertEquals(
                    "Parity mismatch for maxItems=$maxItems, extraExcluded=$extraExcluded",
                    expected.map(::entrySignature),
                    actual.map(::entrySignature),
                )
            }

            val result =
                UpNextQueueBuilder.loadFromSqlite(
                    sqliteDb = db,
                    nowMillis = nowMs,
                    maxItems = 15,
                    extraExcludedCategoryIds = setOf(2),
                )
            assertFalse(result.any { it.seriesId in setOf(20L, 21L, 22L, 23L, 24L) })
            assertTrue(result.any { it.seriesId == 10L && it.reason == UpNextReason.FRESH_DROP })
            assertTrue(result.any { it.seriesId == 11L && it.reason == UpNextReason.FRESH_DROP })
            assertEquals(1, result.count { it.seriesId == 12L && it.reason == UpNextReason.ACTIVE_BINGE })
            assertTrue(result.any { it.seriesId == 13L && it.reason == UpNextReason.HIATUS_RETURN })
            assertTrue(result.any { it.seriesId == 14L && it.reason == UpNextReason.HIATUS_RETURN })
            val idxAlpha = result.indexOfFirst { it.seriesId == 2L }
            val idxBeta = result.indexOfFirst { it.seriesId == 3L }
            assertTrue("Expected tie-break order Alpha before beta: $result", idxAlpha in 0 until idxBeta)
        }
    }

    @Test
    fun sparseTier0FallsThroughAndFullTier0StopsEarly() {
        withDb { conn ->
            val db = conn.asSupportSQLiteDatabase()
            for (i in 1L..20L) {
                insertManga(conn, id = i, title = "Resume ${"%02d".format(i)}", status = SManga.ONGOING, favorite = true)
                insertChapter(conn, id = i * 10, mangaId = i, number = 1f, read = false, lastPageRead = 5, dateUpload = nowMs - i * 1000L, dateFetch = nowMs - i * 1000L)
            }
            for (i in 21L..25L) {
                insertManga(conn, id = i, title = "Fresh $i", status = SManga.ONGOING, favorite = true)
                insertChapter(conn, id = i * 10, mangaId = i, number = 1f, read = true, dateUpload = nowMs - 20 * dayMs, dateFetch = nowMs - 20 * dayMs)
                insertChapter(conn, id = i * 10 + 1, mangaId = i, number = 2f, read = false, dateUpload = nowMs - dayMs, dateFetch = nowMs - dayMs)
            }

            val actual = UpNextQueueBuilder.loadFromSqlite(db, nowMillis = nowMs, maxItems = 15)
            val expected = loadLegacyFromSqlite(db, nowMillis = nowMs, maxItems = 15)
            assertEquals(15, actual.size)
            assertTrue(actual.all { it.reason == UpNextReason.MID_CHAPTER_RESUME })
            assertEquals(expected.map(::entrySignature), actual.map(::entrySignature))

            val expandedActual = UpNextQueueBuilder.loadFromSqlite(db, nowMillis = nowMs, maxItems = 25)
            val expandedExpected = loadLegacyFromSqlite(db, nowMillis = nowMs, maxItems = 25)
            assertEquals(25, expandedActual.size)
            assertEquals(5, expandedActual.count { it.reason == UpNextReason.FRESH_DROP })
            assertEquals(expandedExpected.map(::entrySignature), expandedActual.map(::entrySignature))
        }
    }

    @Test
    fun upNextCacheSkipsUiOnlyRebuildsAndReloadsAfterInvalidationOrInFlightRace() {
        val cache = UpNextCache()
        val sample =
            listOf(
                UpNextEntry(
                    seriesId = 1L,
                    seriesTitle = "Series",
                    coverModel = null,
                    chapterId = 10L,
                    chapterName = "Ch 1",
                    chapterNumber = 1f,
                    lastPageRead = 4,
                    pagesLeft = 10,
                    unreadCount = 2,
                    reason = UpNextReason.MID_CHAPTER_RESUME,
                    score = nowMs,
                    lastActivityMs = nowMs,
                ),
            )

        assertTrue(cache.shouldReload(isUpdatesTab = false, isSearching = false))
        assertFalse(cache.shouldReload(isUpdatesTab = true, isSearching = false))
        assertFalse(cache.shouldReload(isUpdatesTab = false, isSearching = true))

        val gen1 = cache.currentGeneration()
        cache.recordLoaded(sample, gen1)

        assertFalse(cache.shouldReload(isUpdatesTab = false, isSearching = false))
        assertEquals(sample, cache.cachedEntries(isUpdatesTab = false, isSearching = false))
        assertTrue(cache.cachedEntries(isUpdatesTab = true, isSearching = false).isEmpty())
        assertTrue(cache.cachedEntries(isUpdatesTab = false, isSearching = true).isEmpty())

        cache.invalidate()
        val gen2 = cache.currentGeneration()
        assertTrue(cache.shouldReload(isUpdatesTab = false, isSearching = false))
        cache.invalidate()
        cache.recordLoaded(sample, gen2)
        assertTrue(cache.shouldReload(isUpdatesTab = false, isSearching = false))

        val gen3 = cache.currentGeneration()
        cache.recordLoaded(emptyList(), gen3)
        assertFalse(cache.shouldReload(isUpdatesTab = false, isSearching = false))
        assertTrue(cache.cachedEntries(isUpdatesTab = false, isSearching = false).isEmpty())
    }

    private fun seedComprehensiveDataset(conn: Connection) {
        val lockedFlags = CategoryPrivacyFlags.withBiometricLocked(0, true)
        conn.createStatement().use { st ->
            st.execute("INSERT INTO categories(_id, name, sort, flags, manga_order) VALUES (1, 'Reading', 0, 0, '')")
            st.execute("INSERT INTO categories(_id, name, sort, flags, manga_order) VALUES (2, 'Hidden', 1, 0, '')")
            st.execute("INSERT INTO categories(_id, name, sort, flags, manga_order) VALUES (3, 'Locked', 2, $lockedFlags, '')")
        }

        insertManga(conn, id = 1, title = "Top Resume", status = SManga.ONGOING, favorite = true)
        insertMangaCategory(conn, 1, 1)
        insertChapter(conn, id = 101, mangaId = 1, number = 5f, read = false, lastPageRead = 7, pagesLeft = 10, dateUpload = nowMs - 2 * dayMs, dateFetch = nowMs - 2 * dayMs)
        insertChapter(conn, id = 102, mangaId = 1, number = 6f, read = false, lastPageRead = 2, pagesLeft = 18, dateUpload = nowMs - dayMs, dateFetch = nowMs - dayMs)
        insertHistory(conn, chapterId = 101, lastRead = nowMs - 5_000L)

        insertManga(conn, id = 2, title = "Alpha Resume", status = SManga.ONGOING, favorite = true)
        insertChapter(conn, id = 201, mangaId = 2, number = 1f, read = false, lastPageRead = 3, dateUpload = nowMs - 5 * dayMs, dateFetch = 0L)
        insertManga(conn, id = 3, title = "beta resume", status = SManga.ONGOING, favorite = true)
        insertChapter(conn, id = 301, mangaId = 3, number = 1f, read = false, lastPageRead = 3, dateUpload = nowMs - 5 * dayMs, dateFetch = 0L)

        insertManga(conn, id = 10, title = "Fresh Fetch", status = SManga.ONGOING, favorite = true)
        insertMangaCategory(conn, 10, 1)
        insertChapter(conn, id = 1001, mangaId = 10, number = 1f, read = true, dateUpload = nowMs - 20 * dayMs, dateFetch = nowMs - 20 * dayMs)
        insertChapter(conn, id = 1002, mangaId = 10, number = 2f, read = false, dateUpload = nowMs - 30 * dayMs, dateFetch = nowMs - 2 * dayMs)

        insertManga(conn, id = 11, title = "Fresh Upload Fallback", status = SManga.ONGOING, favorite = true)
        insertChapter(conn, id = 1101, mangaId = 11, number = 1f, read = true, dateUpload = nowMs - 20 * dayMs, dateFetch = 0L)
        insertChapter(conn, id = 1102, mangaId = 11, number = 2f, read = false, dateUpload = nowMs - 3 * dayMs, dateFetch = 0L)

        insertManga(conn, id = 12, title = "Binge Series", status = SManga.ONGOING, favorite = true)
        insertMangaCategory(conn, 12, 1)
        for (i in 1..100) {
            val cid = 12000L + i
            insertChapter(conn, id = cid, mangaId = 12, number = i.toFloat(), read = true, dateUpload = nowMs - (120 - i) * dayMs, dateFetch = nowMs - (120 - i) * dayMs)
            insertHistory(conn, chapterId = cid, lastRead = nowMs - (200 - i) * 60_000L)
        }
        insertChapter(conn, id = 12101, mangaId = 12, number = 101f, read = false, dateUpload = nowMs - 20 * dayMs, dateFetch = nowMs - 20 * dayMs)
        insertChapter(conn, id = 12102, mangaId = 12, number = 102f, read = false, dateUpload = nowMs - 19 * dayMs, dateFetch = nowMs - 19 * dayMs)

        insertManga(conn, id = 13, title = "Hiatus Status", status = SManga.ON_HIATUS, favorite = true)
        insertChapter(conn, id = 1301, mangaId = 13, number = 10f, read = true, dateUpload = nowMs - 40 * dayMs, dateFetch = nowMs - 40 * dayMs)
        insertChapter(conn, id = 1302, mangaId = 13, number = 11f, read = false, dateUpload = nowMs - 10 * dayMs, dateFetch = nowMs - 10 * dayMs)
        insertChapter(conn, id = 1303, mangaId = 13, number = 12f, read = false, dateUpload = nowMs - 9 * dayMs, dateFetch = nowMs - 9 * dayMs)

        insertManga(conn, id = 14, title = "Hiatus Gap Upload", status = SManga.ONGOING, favorite = true)
        insertChapter(conn, id = 1401, mangaId = 14, number = 10f, read = true, dateUpload = nowMs - 90 * dayMs, dateFetch = 0L)
        insertChapter(conn, id = 1402, mangaId = 14, number = 11f, read = false, dateUpload = nowMs - 18 * dayMs, dateFetch = 0L)
        insertChapter(conn, id = 1403, mangaId = 14, number = 12f, read = false, dateUpload = nowMs - 17 * dayMs, dateFetch = 0L)

        insertManga(conn, id = 20, title = "Hidden Resume", status = SManga.ONGOING, favorite = true)
        insertMangaCategory(conn, 20, 2)
        insertChapter(conn, id = 2001, mangaId = 20, number = 1f, read = false, lastPageRead = 9, dateUpload = nowMs - 1000L, dateFetch = nowMs - 1000L)

        insertManga(conn, id = 21, title = "Locked MultiCat", status = SManga.ONGOING, favorite = true)
        insertMangaCategory(conn, 21, 1)
        insertMangaCategory(conn, 21, 3)
        insertChapter(conn, id = 2101, mangaId = 21, number = 1f, read = false, lastPageRead = 9, dateUpload = nowMs - 1000L, dateFetch = nowMs - 1000L)

        insertManga(conn, id = 22, title = "Filtered Scanlator", status = SManga.ONGOING, favorite = true, filteredScanlators = "BadGroup")
        insertChapter(conn, id = 2201, mangaId = 22, number = 1f, read = false, lastPageRead = 4, scanlator = "BadGroup", dateUpload = nowMs - 1000L, dateFetch = nowMs - 1000L)

        insertManga(conn, id = 23, title = "Non Library", status = SManga.ONGOING, favorite = false)
        insertChapter(conn, id = 2301, mangaId = 23, number = 1f, read = false, lastPageRead = 9, dateUpload = nowMs - 1000L, dateFetch = nowMs - 1000L)

        insertManga(conn, id = 24, title = "Future Clock", status = SManga.ONGOING, favorite = true)
        insertChapter(conn, id = 2401, mangaId = 24, number = 1f, read = true, dateUpload = nowMs - 20 * dayMs, dateFetch = nowMs - 20 * dayMs)
        insertChapter(conn, id = 2402, mangaId = 24, number = 2f, read = false, dateUpload = nowMs + 5 * dayMs, dateFetch = nowMs + 5 * dayMs)
        insertHistory(conn, chapterId = 2401, lastRead = nowMs + 2 * dayMs)
    }

    private fun loadLegacyFromSqlite(
        sqliteDb: SupportSQLiteDatabase,
        nowMillis: Long,
        maxItems: Int,
        extraExcludedCategoryIds: Set<Int> = emptySet(),
    ): List<UpNextEntry> {
        val categories =
            buildList<Category> {
                sqliteDb.query("SELECT _id, name, sort, flags FROM categories ORDER BY sort ASC").use { c ->
                    while (c.moveToNext()) {
                        add(
                            CategoryImpl().apply {
                                id = c.getInt(0)
                                name = c.getString(1)
                                order = c.getInt(2)
                                flags = c.getInt(3)
                            },
                        )
                    }
                }
            }
        val libraryRows =
            buildList<LibraryManga> {
                sqliteDb.query(libraryQuery).use { c ->
                    while (c.moveToNext()) {
                        add(c.toLibraryManga())
                    }
                }
            }
        if (libraryRows.isEmpty()) return emptyList()

        val seriesById = LinkedHashMap<Long, LibraryManga>()
        val categoriesBySeriesId = LinkedHashMap<Long, MutableSet<Int>>()
        libraryRows.forEach { row ->
            val id = row.id ?: return@forEach
            seriesById.putIfAbsent(id, row)
            categoriesBySeriesId.getOrPut(id) { mutableSetOf() }.add(row.category)
        }

        val excludedIds = CategoryPrivacyFlags.excludedCategoryIds(categories) + extraExcludedCategoryIds
        val eligibleSeriesIds =
            seriesById.keys.filter { id ->
                val cats = categoriesBySeriesId[id].orEmpty()
                cats.none { it in excludedIds } && (seriesById[id]?.unread ?: 0) > 0
            }
        if (eligibleSeriesIds.isEmpty()) return emptyList()

        val chaptersBySeriesId = HashMap<Long, MutableList<Chapter>>()
        sqliteDb
            .query(
                "SELECT _id, manga_id, url, name, scanlator, read, bookmark, last_page_read, pages_left, chapter_number, source_order, date_fetch, date_upload FROM chapters",
            ).use { c ->
                while (c.moveToNext()) {
                    val mid = c.getLong(1)
                    chaptersBySeriesId.getOrPut(mid) { mutableListOf() }.add(
                        ChapterImpl().apply {
                            id = c.getLong(0)
                            manga_id = mid
                            url = c.getString(2)
                            name = c.getString(3)
                            scanlator = c.getString(4)
                            read = c.getInt(5) == 1
                            bookmark = c.getInt(6) == 1
                            last_page_read = c.getInt(7)
                            pages_left = c.getInt(8)
                            chapter_number = c.getFloat(9)
                            source_order = c.getInt(10)
                            date_fetch = c.getLong(11)
                            date_upload = c.getLong(12)
                        },
                    )
                }
            }

        val historyByChapterId = HashMap<Long, Long>()
        sqliteDb.query("SELECT history_chapter_id, history_last_read FROM history").use { c ->
            while (c.moveToNext()) {
                historyByChapterId[c.getLong(0)] = c.getLong(1)
            }
        }

        val candidates =
            eligibleSeriesIds.mapNotNull { seriesId ->
                val series = seriesById[seriesId] ?: return@mapNotNull null
                val chapters = chaptersBySeriesId[seriesId].orEmpty()
                if (chapters.isEmpty()) return@mapNotNull null
                val lastReadMs = chapters.maxOfOrNull { ch -> ch.id?.let { historyByChapterId[it] } ?: 0L } ?: 0L
                UpNextCandidate(
                    series = series,
                    categoryIds = categoriesBySeriesId[seriesId].orEmpty(),
                    chapters = chapters,
                    lastReadTimestampMs = lastReadMs,
                    inLibrary = series.favorite,
                )
            }

        return UpNextQueueBuilder.build(
            candidates = candidates,
            categories = categories,
            nowMillis = nowMillis,
            maxItems = maxItems,
            extraExcludedCategoryIds = extraExcludedCategoryIds,
        )
    }

    private fun entrySignature(e: UpNextEntry): List<Any?> =
        listOf(
            e.seriesId,
            e.seriesTitle,
            e.chapterId,
            e.chapterName,
            e.chapterNumber,
            e.lastPageRead,
            e.pagesLeft,
            e.unreadCount,
            e.reason,
            e.score,
            e.lastActivityMs,
        )

    private fun withDb(block: (Connection) -> Unit) {
        val dbFile = tempFolder.newFile("upnext-${System.nanoTime()}.db")
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().execute("PRAGMA foreign_keys = ON")
            createV30Schema(conn)
            AkaReadMigrations.createPartialPerformanceIndexes(conn.asSupportSQLiteDatabase())
            block(conn)
        }
    }

    private fun insertManga(
        conn: Connection,
        id: Long,
        title: String,
        status: Int,
        favorite: Boolean,
        filteredScanlators: String? = null,
    ) {
        conn
            .prepareStatement(
                """
                INSERT INTO mangas(
                    _id, source, url, title, status, favorite, last_update, initialized,
                    viewer, hideTitle, chapter_flags, date_added, filtered_scanlators,
                    update_strategy, memo, notes, fetch_interval, next_update, rich_metadata,
                    source_migrator_version
                ) VALUES (?,1,?,?,?,?,0,1,0,0,0,0,?,0,'{}','',0,0,'{}',0)
                """.trimIndent(),
            ).use { ps ->
                ps.setLong(1, id)
                ps.setString(2, "/m/$id")
                ps.setString(3, title)
                ps.setInt(4, status)
                ps.setInt(5, if (favorite) 1 else 0)
                ps.setString(6, filteredScanlators)
                ps.executeUpdate()
            }
    }

    private fun insertMangaCategory(
        conn: Connection,
        mangaId: Long,
        categoryId: Int,
    ) {
        conn.prepareStatement("INSERT INTO mangas_categories(manga_id, category_id) VALUES (?,?)").use { ps ->
            ps.setLong(1, mangaId)
            ps.setInt(2, categoryId)
            ps.executeUpdate()
        }
    }

    private fun insertChapter(
        conn: Connection,
        id: Long,
        mangaId: Long,
        number: Float,
        read: Boolean,
        lastPageRead: Int = 0,
        pagesLeft: Int = 0,
        scanlator: String? = "Scan",
        dateUpload: Long = 0L,
        dateFetch: Long = 0L,
        sourceOrder: Int = 0,
    ) {
        conn
            .prepareStatement(
                """
                INSERT INTO chapters(
                    _id, manga_id, url, name, scanlator, read, bookmark, last_page_read,
                    pages_left, chapter_number, source_order, date_fetch, date_upload,
                    memo, has_music, content_access, rich_metadata
                ) VALUES (?,?,?,?,?,?,0,?,?,?,?,?,?,'{}',0,'open','{}')
                """.trimIndent(),
            ).use { ps ->
                ps.setLong(1, id)
                ps.setLong(2, mangaId)
                ps.setString(3, "/m/$mangaId/c/$id")
                ps.setString(4, "Chapter ${number.toInt()}")
                ps.setString(5, scanlator)
                ps.setInt(6, if (read) 1 else 0)
                ps.setInt(7, lastPageRead)
                ps.setInt(8, pagesLeft)
                ps.setFloat(9, number)
                ps.setInt(10, sourceOrder)
                ps.setLong(11, dateFetch)
                ps.setLong(12, dateUpload)
                ps.executeUpdate()
            }
    }

    private fun insertHistory(
        conn: Connection,
        chapterId: Long,
        lastRead: Long,
    ) {
        conn.prepareStatement("INSERT OR REPLACE INTO history(history_chapter_id, history_last_read, history_time_read) VALUES (?,?,60000)").use { ps ->
            ps.setLong(1, chapterId)
            ps.setLong(2, lastRead)
            ps.executeUpdate()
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
}
