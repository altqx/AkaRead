package app.akaread.ui.source.globalsearch

import app.akaread.presentation.browse.GlobalSearchMangaUi
import app.akaread.presentation.browse.GlobalSearchSourceUi
import app.akaread.presentation.browse.buildUniqueGlobalSearchMangaKeys
import app.akaread.presentation.browse.buildUniqueGlobalSearchSourceKeys
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GlobalSearchOptimizationTest {
    @Test
    fun sourceKeysStayStableAcrossResortsAndDisambiguateDuplicates() {
        val initial =
            listOf(
                GlobalSearchSourceUi(sourceId = 10L, sourceName = "Alpha"),
                GlobalSearchSourceUi(sourceId = 20L, sourceName = "Beta"),
                GlobalSearchSourceUi(sourceId = 30L, sourceName = "Gamma"),
            )
        val initialKeys = buildUniqueGlobalSearchSourceKeys(initial)
        assertEquals(listOf<Any>(10L, 20L, 30L), initialKeys)

        val resorted = listOf(initial[2], initial[0], initial[1])
        val resortedKeys = buildUniqueGlobalSearchSourceKeys(resorted)
        assertEquals(listOf<Any>(30L, 10L, 20L), resortedKeys)
        assertEquals(initialKeys.toSet(), resortedKeys.toSet())

        val withDuplicates =
            listOf(
                GlobalSearchSourceUi(sourceId = 10L, sourceName = "Alpha"),
                GlobalSearchSourceUi(sourceId = 10L, sourceName = "Alpha Dup"),
                GlobalSearchSourceUi(sourceId = 20L, sourceName = "Beta"),
                GlobalSearchSourceUi(sourceId = 10L, sourceName = "Alpha Dup 2"),
            )
        val duplicateKeys = buildUniqueGlobalSearchSourceKeys(withDuplicates)
        assertEquals(withDuplicates.size, duplicateKeys.toSet().size)
        assertEquals(listOf<Any>(10L, "10#2", 20L, "10#3"), duplicateKeys)
        assertEquals(emptyList<Any>(), buildUniqueGlobalSearchSourceKeys(emptyList()))
    }

    @Test
    fun mangaKeysAvoidIndexCouplingForValidIdsAndDisambiguateDuplicates() {
        val items =
            listOf(
                GlobalSearchMangaUi(id = 101L, sourceId = 5L, title = "One"),
                GlobalSearchMangaUi(id = 102L, sourceId = 5L, title = "Two"),
                GlobalSearchMangaUi(id = 101L, sourceId = 5L, title = "One Dup"),
                GlobalSearchMangaUi(id = null, sourceId = 5L, title = "Unsaved"),
                GlobalSearchMangaUi(id = -1L, sourceId = 5L, title = "Unsaved"),
            )

        val keys = buildUniqueGlobalSearchMangaKeys(items)
        assertEquals(items.size, keys.toSet().size)
        assertEquals(
            listOf<Any>("5-101", "5-102", "5-101#2", "5-Unsaved", "5-Unsaved#2"),
            keys,
        )

        val reordered = listOf(items[1], items[0])
        assertEquals(listOf<Any>("5-102", "5-101"), buildUniqueGlobalSearchMangaKeys(reordered))
    }

    @Test
    fun publishCoalescerFlushesFirstResultCoalescesMiddleAndFlushesFinalImmediately() =
        runTest {
            val flushTimes = mutableListOf<Long>()
            val coalescer =
                GlobalSearchPublishCoalescer(
                    scope = this,
                    windowMs = 90L,
                    onFlush = { flushTimes.add(currentTime) },
                )

            coalescer.requestEmit(hasResults = false, allComplete = false)
            assertEquals(listOf(0L), flushTimes)

            advanceTimeBy(10L)
            coalescer.requestEmit(hasResults = true, allComplete = false)
            assertEquals(listOf(0L, 10L), flushTimes)

            repeat(20) { i ->
                advanceTimeBy(2L)
                coalescer.requestEmit(hasResults = true, allComplete = false)
                if (i == 0) runCurrent()
            }
            assertEquals(listOf(0L, 10L), flushTimes)

            advanceTimeBy(60L)
            runCurrent()
            assertEquals(listOf(0L, 10L, 102L), flushTimes)

            advanceTimeBy(20L)
            coalescer.requestEmit(hasResults = true, allComplete = false)
            advanceTimeBy(30L)
            coalescer.requestEmit(hasResults = false, allComplete = true)
            assertEquals(listOf(0L, 10L, 102L, 160L), flushTimes)

            advanceTimeBy(200L)
            runCurrent()
            assertEquals(listOf(0L, 10L, 102L, 160L), flushTimes)

            coalescer.requestEmit(hasResults = true, allComplete = false)
            coalescer.reset()
            advanceTimeBy(200L)
            runCurrent()
            assertEquals(listOf(0L, 10L, 102L, 160L), flushTimes)
        }

    @Test
    fun timeoutIsolationBoundsStalledSourcesWhileHealthySourcesFinishFast() =
        runTest {
            val semaphore = Semaphore(GlobalSearchPresenter.DEFAULT_SEARCH_CONCURRENCY)
            val stalledIds = setOf(1, 2, 3, 4, 5)
            val errors = mutableMapOf<Int, Throwable>()
            var healthyFinishedAt = 0L
            var healthyCompleted = 0
            val totalSources = 40
            val totalHealthy = totalSources - stalledIds.size

            coroutineScope {
                (1..totalSources).map { id ->
                    async {
                        semaphore.withPermit {
                            try {
                                withSourceSearchTimeout(GlobalSearchPresenter.DEFAULT_SOURCE_SEARCH_TIMEOUT_MS) {
                                    if (id in stalledIds) {
                                        delay(60_000L)
                                    } else {
                                        delay(150L)
                                    }
                                }
                                healthyCompleted++
                                if (healthyCompleted == totalHealthy) {
                                    healthyFinishedAt = currentTime
                                }
                            } catch (e: IOException) {
                                errors[id] = e
                            }
                        }
                    }
                }.awaitAll()
            }

            assertEquals(stalledIds, errors.keys)
            assertTrue(errors.values.all { it.message?.contains("12s") == true })
            assertTrue("Healthy sources should complete long before 12s timeout (was $healthyFinishedAt ms)", healthyFinishedAt < 3_000L)
            assertEquals(12_000L, currentTime)
        }

    @Test
    fun withSourceSearchTimeoutPropagatesParentCancellation() =
        runTest {
            var caughtCancellation = false
            var caughtIo = false
            val job =
                launch {
                    try {
                        withSourceSearchTimeout(12_000L) {
                            delay(60_000L)
                        }
                    } catch (_: CancellationException) {
                        caughtCancellation = true
                    } catch (_: IOException) {
                        caughtIo = true
                    }
                }
            advanceTimeBy(500L)
            job.cancel()
            job.join()

            assertTrue(caughtCancellation)
            assertTrue(!caughtIo)
        }
}
