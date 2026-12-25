package app.akaread.data.library

import app.akaread.core.common.Clock
import app.akaread.data.preference.InMemoryPreferenceStore
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class UpdateErrorTriageStoreTest {
    @Test
    fun noOpResolveSkipAndClearSkipPersistenceWhileRealMutationsPersist() {
        val delegate = InMemoryPreferenceStore()
        val persistCount = AtomicInteger(0)
        val countingStore =
            object : PreferenceStore by delegate {
                override fun <T> getObject(
                    key: String,
                    defaultValue: T,
                    serializer: (T) -> String,
                    deserializer: (String) -> T,
                ): Preference<T> =
                    delegate.getObject(
                        key = key,
                        defaultValue = defaultValue,
                        serializer = { value ->
                            persistCount.incrementAndGet()
                            serializer(value)
                        },
                        deserializer = deserializer,
                    )
            }

        var now = 1_000L
        val triage = UpdateErrorTriageStore(preferenceStore = countingStore, clock = Clock { now += 100L; now })

        triage.clear()
        triage.markResolved(999L)
        triage.markSkipped(999L)
        assertEquals(0, persistCount.get())

        triage.recordFailure(mangaId = 1L, mangaTitle = "Alpha", sourceId = 10L, sourceName = "Src", message = "HTTP 503")
        triage.recordFailure(mangaId = 2L, mangaTitle = "Beta", sourceId = 10L, sourceName = "Src", message = "HTTP 429")
        assertEquals(2, persistCount.get())

        for (id in 100L..199L) {
            triage.markResolved(id)
        }
        assertEquals(2, persistCount.get())

        triage.markSkipped(2L)
        assertEquals(3, persistCount.get())
        triage.markSkipped(2L)
        assertEquals(3, persistCount.get())

        triage.markResolved(1L)
        assertEquals(4, persistCount.get())
        assertEquals(listOf(2L), triage.errors.value.map { it.mangaId })

        triage.markResolved(1L)
        assertEquals(4, persistCount.get())

        val reloaded = UpdateErrorTriageStore(preferenceStore = countingStore)
        assertEquals(listOf(2L), reloaded.errors.value.map { it.mangaId })
        assertTrue(reloaded.errors.value.single().skipped)

        triage.clear()
        assertEquals(5, persistCount.get())
        triage.clear()
        assertEquals(5, persistCount.get())
        assertTrue(triage.errors.value.isEmpty())
    }

    @Test
    fun concurrentNoOpAndRealMarkResolvedStayConsistent() {
        val store = InMemoryPreferenceStore()
        var now = 1_000L
        val triage = UpdateErrorTriageStore(preferenceStore = store, clock = Clock { now += 1L; now })
        for (id in 1L..20L) {
            triage.recordFailure(mangaId = id, mangaTitle = "Series $id", sourceId = 1L, sourceName = "Src", message = "timeout")
        }

        val executor = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(1)
        try {
            val futures =
                (1..8).map { worker ->
                    executor.submit {
                        latch.await(5, TimeUnit.SECONDS)
                        for (id in 100L..500L) {
                            triage.markResolved(id + worker * 1_000L)
                        }
                        if (worker <= 4) {
                            for (id in (worker * 2 - 1).toLong()..(worker * 2).toLong()) {
                                triage.markResolved(id)
                            }
                        }
                    }
                }
            latch.countDown()
            futures.forEach { it.get(10, TimeUnit.SECONDS) }

            assertEquals((9L..20L).toSet(), triage.errors.value.map { it.mangaId }.toSet())
        } finally {
            executor.shutdownNow()
        }
    }
}
