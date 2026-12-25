package app.akaread.ui.migration.manga.process

import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.History
import app.akaread.data.database.models.HistoryImpl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class MigrationOptimizationTest {
    private fun chapter(
        id: Long,
        number: Float,
        read: Boolean = false,
        bookmark: Boolean = false,
        dateFetch: Long = 0L,
    ): Chapter =
        ChapterImpl().apply {
            this.id = id
            this.manga_id = 1L
            this.url = "/ch/$id"
            this.name = "Ch $number"
            this.chapter_number = number
            this.read = read
            this.bookmark = bookmark
            this.date_fetch = dateFetch
        }

    private fun history(
        chapterId: Long,
        lastRead: Long,
        timeRead: Long,
    ): History =
        HistoryImpl().apply {
            this.chapter_id = chapterId
            this.last_read = lastRead
            this.time_read = timeRead
        }

    @Test
    fun matchMigratedChaptersPreservesFirstMatchDuplicatesBookmarksHistoryAndNegativeZero() {
        val prevChapters =
            listOf(
                chapter(id = 1L, number = -0.0f, read = true, bookmark = true, dateFetch = 100L),
                chapter(id = 2L, number = 1f, read = true, bookmark = true, dateFetch = 200L),
                chapter(id = 3L, number = 1f, read = false, bookmark = false, dateFetch = 300L),
                chapter(id = 4L, number = 3f, read = true, bookmark = false, dateFetch = 400L),
                chapter(id = 5L, number = -1f, read = true, bookmark = true, dateFetch = 500L),
            )
        val prevHistory =
            listOf(
                history(chapterId = 1L, lastRead = 1000L, timeRead = 11L),
                history(chapterId = 2L, lastRead = 2000L, timeRead = 22L),
                history(chapterId = 2L, lastRead = 9999L, timeRead = 99L),
                history(chapterId = 3L, lastRead = 3000L, timeRead = 33L),
                history(chapterId = 4L, lastRead = 4000L, timeRead = 44L),
            )

        val targetChapters =
            listOf(
                chapter(id = 101L, number = 0.0f),
                chapter(id = 102L, number = 1f),
                chapter(id = 103L, number = 2f),
                chapter(id = 104L, number = 4f),
                chapter(id = 105L, number = -1f),
            )

        val migratedHistory =
            MigrationProcessAdapter.matchMigratedChapters(
                prevMangaChapters = prevChapters,
                targetChapters = targetChapters,
                prevHistoryList = prevHistory,
            )

        assertTrue(targetChapters[0].read)
        assertTrue(targetChapters[0].bookmark)
        assertEquals(100L, targetChapters[0].date_fetch)

        assertTrue(targetChapters[1].read)
        assertTrue(targetChapters[1].bookmark)
        assertEquals(200L, targetChapters[1].date_fetch)

        assertTrue(targetChapters[2].read)
        assertFalse(targetChapters[2].bookmark)

        assertFalse(targetChapters[3].read)

        assertFalse(targetChapters[4].read)
        assertFalse(targetChapters[4].bookmark)

        assertEquals(2, migratedHistory.size)
        assertEquals(101L, migratedHistory[0].chapter_id)
        assertEquals(1000L, migratedHistory[0].last_read)
        assertEquals(11L, migratedHistory[0].time_read)
        assertEquals(102L, migratedHistory[1].chapter_id)
        assertEquals(2000L, migratedHistory[1].last_read)
        assertEquals(22L, migratedHistory[1].time_read)
    }

    @Test
    fun circuitBreakerTripsAfterConsecutiveTimeoutsAndResetsOnSuccess() {
        val breaker = MigrationSourceCircuitBreaker(maxConsecutiveTimeouts = 2)
        assertFalse(breaker.isOpen(10L))

        assertEquals(1, breaker.recordTimeout(10L))
        assertFalse(breaker.isOpen(10L))

        breaker.recordSuccess(10L)
        assertEquals(0, breaker.consecutiveTimeoutCount(10L))
        assertFalse(breaker.isOpen(10L))

        assertEquals(1, breaker.recordTimeout(10L))
        assertEquals(2, breaker.recordTimeout(10L))
        assertTrue(breaker.isOpen(10L))
        assertFalse(breaker.isOpen(20L))
    }

    @Test
    fun runCoordinatorSkipsDeadSourceAfterTwoTimeoutsAndCapsPerSourceConcurrency() =
        runTest {
            val coordinator =
                MigrationRunCoordinator(
                    maxConcurrentMangas = 3,
                    maxConcurrentPerSource = 2,
                    sourceTimeoutMs = 12_000L,
                    maxConsecutiveTimeouts = 2,
                )
            val deadSourceId = 1L
            val healthySourceId = 2L
            val deadSourceAttempts = AtomicInteger(0)
            val activePerSource = ConcurrentHashMap<Long, AtomicInteger>()
            val maxObservedPerSource = ConcurrentHashMap<Long, AtomicInteger>()
            val activeMangas = AtomicInteger(0)
            val maxObservedMangas = AtomicInteger(0)

            val results =
                coroutineScope {
                    (1..30).map { mangaId ->
                        async {
                            coordinator.mangaSemaphore.withPermit {
                                val curMangas = activeMangas.incrementAndGet()
                                maxObservedMangas.accumulateAndGet(curMangas, ::maxOf)
                                try {
                                    var found: Int? = null
                                    for (sourceId in listOf(deadSourceId, healthySourceId)) {
                                        val hit =
                                            coordinator.withSourcePermitAndTimeout(sourceId) {
                                                val active = activePerSource.computeIfAbsent(sourceId) { AtomicInteger(0) }.incrementAndGet()
                                                maxObservedPerSource.computeIfAbsent(sourceId) { AtomicInteger(0) }.accumulateAndGet(active, ::maxOf)
                                                try {
                                                    if (sourceId == deadSourceId) {
                                                        deadSourceAttempts.incrementAndGet()
                                                        delay(60_000L)
                                                        null
                                                    } else {
                                                        delay(300L)
                                                        mangaId
                                                    }
                                                } finally {
                                                    activePerSource[sourceId]!!.decrementAndGet()
                                                }
                                            }
                                        if (hit != null) {
                                            found = hit
                                            break
                                        }
                                    }
                                    found
                                } finally {
                                    activeMangas.decrementAndGet()
                                }
                            }
                        }
                    }.awaitAll()
                }

            assertEquals((1..30).toList(), results)
            assertTrue(coordinator.circuitBreaker.isOpen(deadSourceId))
            assertFalse(coordinator.circuitBreaker.isOpen(healthySourceId))
            assertEquals(2, deadSourceAttempts.get())
            assertTrue(maxObservedMangas.get() <= 3)
            assertTrue((maxObservedPerSource[deadSourceId]?.get() ?: 0) <= 2)
            assertTrue((maxObservedPerSource[healthySourceId]?.get() ?: 0) <= 2)
            assertTrue("30-manga migration should finish in <20s virtual time (was $currentTime ms)", currentTime < 20_000L)
        }

    @Test
    fun runCoordinatorPropagatesParentCancellation() =
        runTest {
            val coordinator = MigrationRunCoordinator(sourceTimeoutMs = 12_000L)
            var cancelled = false
            val job =
                launch {
                    try {
                        coordinator.withSourcePermitAndTimeout(99L) {
                            delay(60_000L)
                        }
                    } catch (_: CancellationException) {
                        cancelled = true
                    }
                }
            advanceTimeBy(500L)
            job.cancel()
            job.join()

            assertTrue(cancelled)
            assertEquals(0, coordinator.circuitBreaker.consecutiveTimeoutCount(99L))
        }

    @Test
    fun rowStateBatcherCoalesces500RowsIntoBatchedEmissionsAndDropsStaleOrRemovedIds() =
        runTest {
            var rows = emptyMap<Long, String>()
            var flushCount = 0
            val batcher =
                MigrationRowStateBatcher<String>(
                    scope = this,
                    windowMs = 60L,
                    maxBatchSize = 32,
                    onFlush = { batch ->
                        flushCount++
                        rows = rows + batch
                    },
                )

            batcher.onLoadsScheduled(500)
            for (i in 1L..500L) {
                batcher.onRowLoaded(id = i, row = "row-$i", stillCurrent = true)
            }
            runCurrent()

            assertEquals(500, rows.size)
            assertTrue("Expected <= 20 batched flushes for 500 rows, got $flushCount", flushCount <= 20)

            var activeRows = emptyMap<Long, String>()
            val timedBatcher =
                MigrationRowStateBatcher<String>(
                    scope = this,
                    windowMs = 60L,
                    maxBatchSize = 32,
                    onFlush = { batch -> activeRows = activeRows + batch },
                )
            timedBatcher.onLoadsScheduled(3)
            timedBatcher.onRowLoaded(id = 1L, row = "keep", stillCurrent = true)
            timedBatcher.onRowLoaded(id = 2L, row = "remove-me", stillCurrent = true)
            timedBatcher.retainActiveIds(setOf(1L, 3L))
            advanceTimeBy(60L)
            runCurrent()
            assertEquals(mapOf(1L to "keep"), activeRows)

            timedBatcher.onRowLoaded(id = 3L, row = "stale", stillCurrent = false)
            assertEquals(mapOf(1L to "keep"), activeRows)
        }
}
