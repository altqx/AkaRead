package app.akaread.data.cache

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.Json
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ChapterDiskCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun isImageInCacheTracksPutRemoveClearColdStartAndDoesNotAppendReadJournalEntries() {
        val dir = tempFolder.newFolder("chapter_cache_consistency")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val cache =
            ChapterDiskCache(
                cacheRootDir = dir,
                formatSize = { "$it B" },
                json = json,
                initialPreloadSize = 6,
                preloadSizeChanges = emptyFlow(),
                scope = scope,
            )

        val url1 = "https://example.com/ch1/001.jpg"
        val url2 = "https://example.com/ch1/002.jpg"
        assertFalse(cache.isImageInCache(url1))

        cache.putImageToCache(url1, Buffer().write(ByteArray(256) { 1 }))
        cache.putImageToCache(url2, Buffer().write(ByteArray(256) { 2 }))
        assertTrue(cache.isImageInCache(url1))
        assertTrue(cache.isImageInCache(url2))

        val journal = File(dir, "journal")
        val journalBeforeReads = journal.readText()
        repeat(50) {
            assertTrue(cache.isImageInCache(url1))
            assertFalse(cache.isImageInCache("https://example.com/ch1/missing_$it.jpg"))
        }
        assertFalse("READ " in journal.readText().removePrefix(journalBeforeReads))

        val coldCache =
            ChapterDiskCache(
                cacheRootDir = dir,
                formatSize = { "$it B" },
                json = json,
                initialPreloadSize = 6,
                preloadSizeChanges = emptyFlow(),
                scope = scope,
            )
        assertTrue(coldCache.isImageInCache(url1))
        assertTrue(coldCache.isImageInCache(url2))
        assertFalse(coldCache.isImageInCache("https://example.com/ch1/missing.jpg"))

        val file1Name = cache.getImageFile(url1).name
        assertTrue(cache.removeFileFromCache(file1Name))
        assertFalse(cache.isImageInCache(url1))
        assertTrue(cache.isImageInCache(url2))

        val deleted = cache.clear()
        assertTrue(deleted >= 1)
        assertFalse(cache.isImageInCache(url2))
    }

    @Test
    fun isImageInCacheDetectsLruEvictionUnderTightCacheBudget() {
        val dir = tempFolder.newFolder("chapter_cache_eviction")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val cache =
            ChapterDiskCache(
                cacheRootDir = dir,
                formatSize = { "$it B" },
                json = json,
                initialPreloadSize = 6,
                preloadSizeChanges = emptyFlow(),
                scope = scope,
                maxSizeBytesForPreload = { 5 * 1024L },
            )

        val payload = ByteArray(2048) { 7 }
        val urls = (0 until 6).map { "https://example.com/evict/$it.jpg" }
        for (url in urls) {
            cache.putImageToCache(url, Buffer().write(payload))
        }

        // Wait briefly for DiskLruCache's background trimToSize cleanup to finish removing evicted files.
        val firstFile = cache.getImageFile(urls.first())
        val deadline = System.nanoTime() + 2_000_000_000L
        while (firstFile.exists() && System.nanoTime() < deadline) {
            Thread.yield()
        }

        assertFalse("Oldest entry should be evicted from disk", firstFile.exists())
        assertFalse("isImageInCache must not return stale hit for evicted entry", cache.isImageInCache(urls.first()))
        assertTrue("Most recent entry must remain cached", cache.isImageInCache(urls.last()))
        assertEquals(payload.size.toLong(), cache.getImageFile(urls.last()).length())
    }
}
