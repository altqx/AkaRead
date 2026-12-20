package app.akaread.data.track

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
