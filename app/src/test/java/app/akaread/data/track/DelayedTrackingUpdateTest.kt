package app.akaread.data.track

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class DelayedTrackingUpdateTest {
    @Test
    fun preservesFailedAndConcurrentlyQueuedEntriesWhileRemovingSucceededAndInvalid() =
        runBlocking {
            val stored =
                mutableSetOf(
                    "1:10:4.0",
                    "2:10:7.0",
                    "3:10:2.0",
                    "4:10:1.0",
                    "corrupt",
                )
            val processed = mutableListOf<String>()

            val hasFailures =
                processDelayedTrackings(
                    readPending = { stored.toSet() },
                    writePending = { updated ->
                        stored.clear()
                        stored.addAll(updated)
                    },
                    processEntry = { entry ->
                        processed.add(entry.raw)
                        when (entry.mangaId) {
                            1L -> {
                                stored.add("9:10:3.0")
                                DelayedTrackingOutcome.SUCCESS
                            }
                            2L -> DelayedTrackingOutcome.RETRY
                            3L -> DelayedTrackingOutcome.INVALID
                            4L -> {
                                stored.remove("4:10:1.0")
                                stored.add("4:10:2.0")
                                DelayedTrackingOutcome.SUCCESS
                            }
                            else -> error("unexpected manga ${entry.mangaId}")
                        }
                    },
                )

            assertTrue(hasFailures)
            assertEquals(setOf("1:10:4.0", "2:10:7.0", "3:10:2.0", "4:10:1.0"), processed.toSet())
            assertEquals(setOf("2:10:7.0", "4:10:2.0", "9:10:3.0"), stored)
        }

    @Test
    fun rethrowsCancellationWhileFlushingAlreadyCompletedEntries() {
        val stored = mutableSetOf("1:10:1.0", "1:10:2.0", "2:10:5.0")
        var cancelled = false

        try {
            runBlocking {
                processDelayedTrackings(
                    readPending = { stored.toSet() },
                    writePending = { updated ->
                        stored.clear()
                        stored.addAll(updated)
                    },
                    processEntry = { entry ->
                        when (entry.raw) {
                            "1:10:1.0" -> DelayedTrackingOutcome.SUCCESS
                            "1:10:2.0" -> throw CancellationException("worker stopped")
                            else -> DelayedTrackingOutcome.SUCCESS
                        }
                    },
                )
            }
        } catch (_: CancellationException) {
            cancelled = true
        }

        assertTrue(cancelled)
        assertEquals(setOf("1:10:2.0", "2:10:5.0"), stored)
    }

    @Test
    fun returnsFalseWhenAllEntriesSucceedOrAreInvalid() =
        runBlocking {
            val stored = mutableSetOf("1:10:5.0", "bad:entry", "2:10:1.0")

            val hasFailures =
                processDelayedTrackings(
                    readPending = { stored.toSet() },
                    writePending = { updated ->
                        stored.clear()
                        stored.addAll(updated)
                    },
                    processEntry = { entry ->
                        if (entry.mangaId == 1L) DelayedTrackingOutcome.SUCCESS else DelayedTrackingOutcome.INVALID
                    },
                )

            assertFalse(hasFailures)
            assertTrue(stored.isEmpty())
        }

    @Test
    fun runsDistinctTrackersConcurrentlyBoundsPerTrackerConcurrencyAndTripsCircuitOnTransportFailure() =
        runBlocking {
            val stored = mutableSetOf<String>()
            for (mangaId in 1L..12L) {
                stored.add("$mangaId:1:10.0")
                stored.add("$mangaId:2:10.0")
            }

            val bothTrackersActive = CountDownLatch(2)
            val healthyInFlight = AtomicInteger(0)
            val healthyMaxInFlight = AtomicInteger(0)
            val healthyCalls = AtomicInteger(0)
            val deadCalls = AtomicInteger(0)

            val hasFailures =
                withContext(Dispatchers.IO) {
                    processDelayedTrackings(
                        readPending = { synchronized(stored) { stored.toSet() } },
                        writePending = { updated ->
                            synchronized(stored) {
                                stored.clear()
                                stored.addAll(updated)
                            }
                        },
                        perTrackerConcurrency = 3,
                        processEntry = { entry ->
                            if (entry.trackId == 1) {
                                bothTrackersActive.countDown()
                                assertTrue(bothTrackersActive.await(3, TimeUnit.SECONDS))
                                val current = healthyInFlight.incrementAndGet()
                                healthyMaxInFlight.accumulateAndGet(current, ::maxOf)
                                healthyCalls.incrementAndGet()
                                try {
                                    kotlinx.coroutines.delay(20)
                                    DelayedTrackingOutcome.SUCCESS
                                } finally {
                                    healthyInFlight.decrementAndGet()
                                }
                            } else {
                                bothTrackersActive.countDown()
                                assertTrue(bothTrackersActive.await(3, TimeUnit.SECONDS))
                                deadCalls.incrementAndGet()
                                DelayedTrackingOutcome.RETRY_TRANSPORT
                            }
                        },
                    )
                }

            assertTrue(hasFailures)
            assertEquals(12, healthyCalls.get())
            assertTrue("Expected bounded concurrency <= 3, saw ${healthyMaxInFlight.get()}", healthyMaxInFlight.get() in 2..3)
            assertTrue("Expected dead tracker circuit breaker to cap calls <= 3, saw ${deadCalls.get()}", deadCalls.get() <= 3)
            assertEquals((1L..12L).map { "$it:2:10.0" }.toSet(), stored)
        }
}
