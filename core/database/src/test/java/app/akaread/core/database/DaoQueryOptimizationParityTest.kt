package app.akaread.core.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.sql.Connection
import java.sql.DriverManager

class DaoQueryOptimizationParityTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun favoriteMangaHistoryStatsQueryMatchesPerMangaAggregation() {
        withPopulatedDb { conn ->
            val batched = LinkedHashMap<Long, Pair<Long, Long?>>()
            conn
                .createStatement()
                .executeQuery(
                    """
                    SELECT
                        chapters.manga_id AS manga_id,
                        COALESCE(SUM(history.history_time_read), 0) AS total_read_duration,
                        MIN(CASE WHEN history.history_last_read > 0 THEN history.history_last_read END) AS first_read_at
                    FROM history
                    INNER JOIN chapters ON history.history_chapter_id = chapters._id
                    INNER JOIN mangas ON chapters.manga_id = mangas._id
                    WHERE mangas.favorite = 1
                    GROUP BY chapters.manga_id
                    """.trimIndent(),
                ).use { rs ->
                    while (rs.next()) {
                        val firstRead = (rs.getObject("first_read_at") as? Number)?.toLong()
                        batched[rs.getLong("manga_id")] = rs.getLong("total_read_duration") to firstRead
                    }
                }

            assertEquals(setOf(1L, 2L), batched.keys)
            assertEquals(450L to 1_650_000_000_000L, batched[1L])
            assertEquals(90L to null, batched[2L])
            assertNull(batched[3L])
            assertNull(batched[4L])
        }
    }

    @Test
    fun mangaDaoExistsAndNotExistsQueriesMatchLegacyInSubqueries() {
        withPopulatedDb { conn ->
            val existsIds =
                queryLongIds(
                    conn,
                    """
                    SELECT mangas._id FROM mangas
                    WHERE favorite = 0 AND EXISTS (
                        SELECT 1 FROM chapters
                        WHERE chapters.manga_id = mangas._id
                          AND (chapters.read = 1 OR chapters.last_page_read != 0)
                    )
                    ORDER BY mangas._id
                    """.trimIndent(),
                )
            val legacyInIds =
                queryLongIds(
                    conn,
                    """
                    SELECT mangas._id FROM mangas
                    WHERE favorite = 0 AND _id IN (
                        SELECT manga_id FROM chapters WHERE read = 1 OR last_page_read != 0
                    )
                    ORDER BY mangas._id
                    """.trimIndent(),
                )
            assertEquals(listOf(4L, 5L), existsIds)
            assertEquals(legacyInIds, existsIds)

            val deleted =
                conn.createStatement().executeUpdate(
                    """
                    DELETE FROM mangas
                    WHERE favorite = 0 AND source IN (10, 20) AND NOT EXISTS (
                        SELECT 1 FROM chapters
                        WHERE chapters.manga_id = mangas._id
                          AND (chapters.read = 1 OR chapters.last_page_read != 0)
                    )
                    """.trimIndent(),
                )
            assertEquals(2, deleted)
            val remainingIds = queryLongIds(conn, "SELECT _id FROM mangas ORDER BY _id")
            assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 8L), remainingIds)
        }
    }

    @Test
    fun mangaDaoCollateNocaseDuplicateQueriesMatchLegacyLowerAndUseIndex() {
        withPopulatedDb { conn ->
            val planLines = ArrayList<String>()
            conn
                .createStatement()
                .executeQuery(
                    "EXPLAIN QUERY PLAN SELECT * FROM mangas WHERE favorite = 1 AND title COLLATE NOCASE = 'one piece' AND source != 99 LIMIT 1",
                ).use { rs ->
                    while (rs.next()) planLines.add(rs.getString(4))
                }
            assertTrue(
                "Expected mangas_favorite_title_nocase_index in query plan: $planLines",
                planLines.any { it.contains("mangas_favorite_title_nocase_index") },
            )

            val singleNew =
                queryLongIds(
                    conn,
                    "SELECT _id FROM mangas WHERE favorite = 1 AND title COLLATE NOCASE = 'one piece' AND source != 10 LIMIT 1",
                )
            val singleOld =
                queryLongIds(
                    conn,
                    "SELECT _id FROM mangas WHERE favorite = 1 AND LOWER(title) = 'one piece' AND source != 10 LIMIT 1",
                )
            assertEquals(listOf(2L), singleNew)
            assertEquals(singleOld, singleNew)

            val batchNew =
                queryLongIds(
                    conn,
                    "SELECT _id FROM mangas WHERE favorite = 1 AND title COLLATE NOCASE IN ('one piece', 'berserk', 'nonfav title') ORDER BY _id",
                )
            val batchOld =
                queryLongIds(
                    conn,
                    "SELECT _id FROM mangas WHERE favorite = 1 AND LOWER(title) IN ('one piece', 'berserk', 'nonfav title') ORDER BY _id",
                )
            assertEquals(listOf(1L, 2L, 3L), batchNew)
            assertEquals(batchOld, batchNew)
        }
    }

    private fun queryLongIds(
        conn: Connection,
        sql: String,
    ): List<Long> {
        val result = ArrayList<Long>()
        conn.createStatement().executeQuery(sql).use { rs ->
            while (rs.next()) result.add(rs.getLong(1))
        }
        return result
    }

    private fun withPopulatedDb(block: (Connection) -> Unit) {
        val dbFile = tempFolder.newFile("dao_parity.db")
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}").use { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    """
                    CREATE TABLE mangas(
                        _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        source INTEGER NOT NULL,
                        url TEXT NOT NULL,
                        title TEXT NOT NULL,
                        favorite INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE chapters(
                        _id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        manga_id INTEGER NOT NULL,
                        url TEXT NOT NULL,
                        read INTEGER NOT NULL DEFAULT 0,
                        last_page_read INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                st.execute(
                    """
                    CREATE TABLE history(
                        history_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        history_chapter_id INTEGER NOT NULL UNIQUE,
                        history_last_read INTEGER NOT NULL DEFAULT 0,
                        history_time_read INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                st.execute("CREATE INDEX mangas_source_index ON mangas(source)")
                st.execute("CREATE INDEX mangas_favorite_title_nocase_index ON mangas(favorite, title COLLATE NOCASE)")
                st.execute("CREATE INDEX chapters_manga_id_index ON chapters(manga_id)")
                st.execute("CREATE UNIQUE INDEX index_history_history_chapter_id ON history(history_chapter_id)")

                st.execute("INSERT INTO mangas VALUES(1, 10, '/m/1', 'One Piece', 1)")
                st.execute("INSERT INTO mangas VALUES(2, 20, '/m/2', 'ONE PIECE', 1)")
                st.execute("INSERT INTO mangas VALUES(3, 10, '/m/3', 'Berserk', 1)")
                st.execute("INSERT INTO mangas VALUES(4, 10, '/m/4', 'NonFav Title', 0)")
                st.execute("INSERT INTO mangas VALUES(5, 20, '/m/5', 'Partial Progress', 0)")
                st.execute("INSERT INTO mangas VALUES(6, 10, '/m/6', 'Unread One', 0)")
                st.execute("INSERT INTO mangas VALUES(7, 20, '/m/7', 'No Chapters', 0)")
                st.execute("INSERT INTO mangas VALUES(8, 30, '/m/8', 'Other Source', 0)")

                st.execute("INSERT INTO chapters VALUES(11, 1, '/c/11', 1, 20)")
                st.execute("INSERT INTO chapters VALUES(12, 1, '/c/12', 1, 15)")
                st.execute("INSERT INTO chapters VALUES(13, 1, '/c/13', 0, 0)")
                st.execute("INSERT INTO chapters VALUES(21, 2, '/c/21', 1, 10)")
                st.execute("INSERT INTO chapters VALUES(41, 4, '/c/41', 1, 25)")
                st.execute("INSERT INTO chapters VALUES(51, 5, '/c/51', 0, 7)")
                st.execute("INSERT INTO chapters VALUES(61, 6, '/c/61', 0, 0)")
                st.execute("INSERT INTO chapters VALUES(81, 8, '/c/81', 0, 0)")

                st.execute("INSERT INTO history VALUES(101, 11, 1700000000000, 100)")
                st.execute("INSERT INTO history VALUES(102, 12, 1650000000000, 200)")
                st.execute("INSERT INTO history VALUES(103, 13, 0, 150)")
                st.execute("INSERT INTO history VALUES(104, 21, 0, 90)")
                st.execute("INSERT INTO history VALUES(105, 41, 1600000000000, 500)")
            }
            block(conn)
        }
    }
}
