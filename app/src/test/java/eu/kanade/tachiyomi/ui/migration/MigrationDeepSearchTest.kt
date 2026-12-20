package eu.kanade.tachiyomi.ui.migration

import eu.kanade.tachiyomi.smartsearch.SmartSearchEngine
import eu.kanade.tachiyomi.ui.migration.manga.process.MigrationProcessAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MigrationDeepSearchTest {
    @Test
    fun `buildSearchQuery trims inputs and omits blank extra params`() {
        assertEquals("One Piece", SmartSearchEngine.buildSearchQuery("  One Piece  ", null))
        assertEquals("One Piece", SmartSearchEngine.buildSearchQuery("One Piece", "   "))
        assertEquals(
            "One Piece lang:en",
            SmartSearchEngine.buildSearchQuery("  One Piece ", "  lang:en  "),
        )
        assertEquals("lang:en", SmartSearchEngine.buildSearchQuery("   ", " lang:en "))
    }

    @Test
    fun `cleanDeepSearchTitle and fallback queries strip brackets subtitles punctuation and keep unicode`() {
        assertEquals(
            "one piece romance dawn",
            SmartSearchEngine.cleanDeepSearchTitle("One Piece: Romance Dawn (Color) [Official]"),
        )
        assertEquals(
            "one piece",
            SmartSearchEngine.stripSubtitle("One Piece: Romance Dawn (Color)"),
        )
        assertEquals(
            "title",
            SmartSearchEngine.cleanDeepSearchTitle("(Title"),
        )
        assertEquals(
            "боевой континент",
            SmartSearchEngine.cleanDeepSearchTitle("Боевой континент - глава 12"),
        )
        assertEquals(
            "進撃の巨人",
            SmartSearchEngine.cleanDeepSearchTitle("進撃の巨人 [JP]"),
        )
        assertEquals("", SmartSearchEngine.cleanDeepSearchTitle("   "))

        val fallbacks = SmartSearchEngine.buildDeepSearchFallbackQueries("One Piece: Romance Dawn (Color)")
        assertTrue(fallbacks.contains("one piece romance dawn"))
        assertTrue(fallbacks.contains("one piece"))
        assertTrue(fallbacks.none { it.equals("One Piece: Romance Dawn (Color)", ignoreCase = true) })
        assertEquals(fallbacks.distinct(), fallbacks)
        assertTrue(SmartSearchEngine.buildDeepSearchFallbackQueries("   ").isEmpty())
    }

    @Test
    fun `executeDeepSearch short circuits on exact hit and falls back on miss with error tolerance`() =
        runBlocking {
            val exactQueries = mutableListOf<String>()
            val exactHit =
                SmartSearchEngine.executeDeepSearch(
                    title = "Solo Leveling",
                    extraSearchParams = " lang:en ",
                    titleSelector = { it },
                ) { query ->
                    exactQueries.add(query)
                    listOf("Solo Leveling")
                }
            assertEquals("Solo Leveling", exactHit)
            assertEquals(listOf("Solo Leveling lang:en"), exactQueries)

            val fallbackQueries = mutableListOf<String>()
            val fallbackHit =
                SmartSearchEngine.executeDeepSearch(
                    title = "One Piece: Romance Dawn (Official)",
                    extraSearchParams = null,
                    titleSelector = { it },
                ) { query ->
                    fallbackQueries.add(query)
                    when (query) {
                        "One Piece: Romance Dawn (Official)" -> emptyList()
                        "one piece romance dawn" -> throw IllegalStateException("source timeout")
                        "one piece" -> listOf("Unrelated Series", "One Piece")
                        else -> emptyList()
                    }
                }
            assertEquals("One Piece", fallbackHit)
            assertEquals(
                listOf("One Piece: Romance Dawn (Official)", "one piece romance dawn", "one piece"),
                fallbackQueries,
            )

            val rejectedSingleFallback =
                SmartSearchEngine.executeDeepSearch(
                    title = "Crimson Dragon Chronicles [Uncensored]",
                    titleSelector = { it },
                ) { query ->
                    if (query == "Crimson Dragon Chronicles [Uncensored]") {
                        emptyList()
                    } else {
                        listOf("ZZZ")
                    }
                }
            assertNull(rejectedSingleFallback)

            var blankCalls = 0
            val blankHit =
                SmartSearchEngine.executeDeepSearch(
                    title = "   ",
                    titleSelector = { it },
                ) {
                    blankCalls++
                    listOf("Anything")
                }
            assertNull(blankHit)
            assertEquals(0, blankCalls)
        }

    @Test
    fun `executeDeepSearch propagates cancellation immediately`() {
        var cancelled = false
        var calls = 0
        try {
            runBlocking {
                SmartSearchEngine.executeDeepSearch<String>(
                    title = "Long Title With Multiple Words: Subtitle",
                    titleSelector = { it },
                ) {
                    calls++
                    throw CancellationException("stopped")
                }
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(1, calls)
    }

    @Test
    fun `shouldHideWithoutUpdates handles ahead equal behind and unknown chapter numbers`() {
        assertFalse(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = 10f, targetLatestChapter = 11f))
        assertTrue(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = 10f, targetLatestChapter = 10f))
        assertTrue(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = 10f, targetLatestChapter = 9f))
        assertFalse(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = null, targetLatestChapter = 1f))
        assertFalse(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = -1f, targetLatestChapter = 0f))
        assertTrue(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = null, targetLatestChapter = null))
        assertTrue(MigrationProcessAdapter.shouldHideWithoutUpdates(sourceLatestChapter = -1f, targetLatestChapter = -1f))
    }

    @Test
    fun `executeBatchMigration isolates per item errors and reports progress`() =
        runBlocking {
            val succeeded = mutableListOf<String>()
            val failedItems = mutableListOf<String>()
            val progressEvents = mutableListOf<MigrationProcessAdapter.BatchMigrationProgress>()

            val result =
                MigrationProcessAdapter.executeBatchMigration(
                    items = listOf("Alpha", "Beta", "Gamma"),
                    titleProvider = { it },
                    onProgress = { progressEvents.add(it) },
                    onError = { item, _ -> failedItems.add(item) },
                    migrateItem = { item ->
                        if (item == "Beta") {
                            throw IllegalStateException("db write failed")
                        }
                        succeeded.add(item)
                    },
                )

            assertEquals(listOf("Alpha", "Gamma"), succeeded)
            assertEquals(listOf("Beta"), failedItems)
            assertEquals(MigrationProcessAdapter.BatchMigrationResult(completed = 3, failed = 1), result)
            assertEquals(
                listOf(
                    MigrationProcessAdapter.BatchMigrationProgress(0, 3, "Alpha", 0),
                    MigrationProcessAdapter.BatchMigrationProgress(1, 3, "Alpha", 0),
                    MigrationProcessAdapter.BatchMigrationProgress(1, 3, "Beta", 0),
                    MigrationProcessAdapter.BatchMigrationProgress(2, 3, "Beta", 1),
                    MigrationProcessAdapter.BatchMigrationProgress(2, 3, "Gamma", 1),
                    MigrationProcessAdapter.BatchMigrationProgress(3, 3, "Gamma", 1),
                ),
                progressEvents,
            )
        }

    @Test
    fun `executeBatchMigration stops before subsequent items when cancelled`() {
        val processed = mutableListOf<String>()
        var cancelled = false
        try {
            runBlocking {
                MigrationProcessAdapter.executeBatchMigration(
                    items = listOf("Alpha", "Beta", "Gamma"),
                    titleProvider = { it },
                    migrateItem = { item ->
                        processed.add(item)
                        if (item == "Beta") {
                            currentCoroutineContext().cancel()
                        }
                    },
                )
            }
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(listOf("Alpha", "Beta"), processed)
    }
}
