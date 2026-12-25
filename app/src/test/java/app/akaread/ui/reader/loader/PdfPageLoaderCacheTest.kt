package app.akaread.ui.reader.loader

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class PdfPageLoaderCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun evictsLeastRecentlyUsedPagesSingleFlightsConcurrentRendersAndCleansUpOnClear() =
        runBlocking {
            assertEquals(92, PdfRenderConfig().jpegQuality)
            assertEquals(1224 to 1584, PdfPageLoader.computeRenderDimensions(612, 792))

            val cacheDir = File(tempFolder.root, "pdf_render/loader_1")
            val cache = PdfRenderDiskCache(cacheDir = cacheDir, maxEntries = 3)
            val renderCounts = mutableMapOf<Int, AtomicInteger>()
            val firstRenderStarted = CompletableDeferred<Unit>()
            val releaseFirstRender = CompletableDeferred<Unit>()

            suspend fun fetch(pageIndex: Int): File =
                cache.getOrRender(pageIndex) { tmp ->
                    val count = synchronized(renderCounts) { renderCounts.getOrPut(pageIndex) { AtomicInteger(0) } }
                    val callNumber = count.incrementAndGet()
                    if (pageIndex == 0 && callNumber == 1) {
                        firstRenderStarted.complete(Unit)
                        releaseFirstRender.await()
                    }
                    tmp.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), pageIndex.toByte(), 0xD9.toByte()))
                }

            val concurrentJobs = (0 until 4).map { async(Dispatchers.Default) { fetch(0) } }
            firstRenderStarted.await()
            releaseFirstRender.complete(Unit)
            val concurrent = concurrentJobs.awaitAll()
            assertEquals(1, renderCounts[0]?.get())
            assertTrue(concurrent.all { it == concurrent.first() && it.isFile })

            val f1 = fetch(1)
            val f2 = fetch(2)
            val f0Hit = fetch(0)
            assertEquals(1, renderCounts[0]?.get())
            assertTrue(f0Hit.exists())

            val f3 = fetch(3)
            assertTrue(f3.exists())
            assertFalse("Least recently used page 1 should be evicted", f1.exists())
            assertTrue(f0Hit.exists())
            assertTrue(f2.exists())
            assertEquals(listOf(2, 0, 3), cache.cachedKeysSnapshot())

            val f1ReRendered = fetch(1)
            assertTrue(f1ReRendered.exists())
            assertEquals(2, renderCounts[1]?.get())

            cache.clear()
            assertFalse("Cache directory must be deleted on recycle/clear", cacheDir.exists())
        }
}
