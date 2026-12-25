package app.akaread.ui.reader.loader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class HttpPageLoaderPartialIndexTest {
    @Test
    fun cachesAbsentTempDirWithZeroSubsequentProbesUntilDownloadStarts() {
        val probeCalls = AtomicInteger(0)
        val listCalls = AtomicInteger(0)
        val downloadActive = AtomicBoolean(false)
        val clock = AtomicLong(1_000L)
        var backingDir: String? = null

        val index =
            PartialTempPageIndex<String, String>(
                tempDirProvider = {
                    probeCalls.incrementAndGet()
                    backingDir
                },
                hasActiveDownload = { downloadActive.get() },
                listEntries = {
                    listCalls.incrementAndGet()
                    listOf("001.jpg" to "ref_0", "002.jpg" to "ref_1")
                },
                isFile = { true },
                clockMs = { clock.get() },
                scanTtlMs = 500L,
            )

        for (page in 0 until 150) {
            assertNull(index.findCompletedPage(page))
        }
        assertEquals(1, probeCalls.get())
        assertEquals(0, listCalls.get())

        downloadActive.set(true)
        backingDir = "chapter_tmp"
        assertNull(index.findCompletedPage(0))
        assertEquals(1, probeCalls.get())

        clock.addAndGet(500L)
        assertEquals("ref_0", index.findCompletedPage(0))
        assertEquals("ref_1", index.findCompletedPage(1))
        assertEquals(2, probeCalls.get())
        assertEquals(1, listCalls.get())
    }

    @Test
    fun scansCompletedPartialPagesOnceAcrossChapterAndSingleFlightsConcurrentWorkers() {
        val totalPages = 150
        val entries = (1..totalPages).map { i -> "%03d.jpg".format(i) to "ref_${i - 1}" }
        val probeCalls = AtomicInteger(0)
        val listCalls = AtomicInteger(0)
        val clock = AtomicLong(10_000L)
        val startGate = CountDownLatch(1)

        val index =
            PartialTempPageIndex<String, String>(
                tempDirProvider = {
                    probeCalls.incrementAndGet()
                    "chapter_tmp"
                },
                hasActiveDownload = { true },
                listEntries = {
                    listCalls.incrementAndGet()
                    entries
                },
                isFile = { true },
                clockMs = { clock.get() },
                scanTtlMs = 1_000L,
            )

        val pool = Executors.newFixedThreadPool(4)
        try {
            val futures =
                (0 until 4).map { worker ->
                    pool.submit {
                        startGate.await(5, TimeUnit.SECONDS)
                        for (page in worker until totalPages step 4) {
                            assertEquals("ref_$page", index.findCompletedPage(page))
                        }
                    }
                }
            startGate.countDown()
            futures.forEach { it.get(10, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        assertEquals(1, probeCalls.get())
        assertEquals(1, listCalls.get())

        assertNull(index.findCompletedPage(totalPages))
        assertEquals(1, listCalls.get())

        clock.addAndGet(1_000L)
        assertNull(index.findCompletedPage(totalPages))
        assertEquals(2, listCalls.get())
        assertNotNull(index.findCompletedPage(0))
    }
}
