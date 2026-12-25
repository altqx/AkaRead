package app.akaread.data.cache

import app.akaread.util.storage.DiskUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoverCacheTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newStorage(): Triple<CoverCacheStorage, File, File> {
        val coversDir = tempFolder.newFolder("covers")
        val customDir = File(coversDir, "custom").apply { mkdirs() }
        val onlineDir = tempFolder.newFolder("online_covers")
        return Triple(CoverCacheStorage(coversDir, customDir, onlineDir), coversDir, onlineDir)
    }

    @Test
    fun resolvesCoverLayoutForLibraryOnlineAndCustomCovers() {
        val (storage, coversDir, onlineDir) = newStorage()
        val url = "https://example.com/cover.jpg"
        val expectedHash = DiskUtil.hashKeyForDisk(url)

        val favoriteFile = storage.getCoverFile(url, favorite = true)
        val onlineFile = storage.getCoverFile(url, favorite = false)
        val customFile = storage.getCustomCoverFile("42")

        assertEquals(File(coversDir, expectedHash), favoriteFile)
        assertEquals(File(onlineDir, expectedHash), onlineFile)
        assertEquals(File(File(coversDir, "custom"), DiskUtil.hashKeyForDisk("42")), customFile)
    }

    @Test
    fun evictsOnlyCorruptManagedCoverFiles() {
        val (storage, _, _) = newStorage()
        val libraryCorrupt = storage.getCoverFile("https://example.com/bad-lib.jpg", favorite = true).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val libraryValid = storage.getCoverFile("https://example.com/good-lib.jpg", favorite = true).apply { writeBytes(byteArrayOf(4, 5, 6)) }
        val onlineCorrupt = storage.getCoverFile("https://example.com/bad-online.jpg", favorite = false).apply { writeBytes(byteArrayOf(7, 8, 9)) }
        val customFile = storage.getCustomCoverFile("99").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val externalFile = tempFolder.newFile("outside.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val missingFile = storage.getCoverFile("https://example.com/missing.jpg", favorite = true)
        val validSet = setOf(libraryValid)

        assertTrue(storage.evictIfCorrupt(libraryCorrupt) { it in validSet })
        assertFalse(libraryCorrupt.exists())

        assertFalse(storage.evictIfCorrupt(libraryValid) { it in validSet })
        assertTrue(libraryValid.exists())

        assertTrue(storage.evictIfCorrupt(onlineCorrupt) { it in validSet })
        assertFalse(onlineCorrupt.exists())

        assertFalse(storage.evictIfCorrupt(customFile) { false })
        assertTrue(customFile.exists())

        assertFalse(storage.deleteCachedCoverFile(customFile))
        assertTrue(customFile.exists())

        assertFalse(storage.evictIfCorrupt(externalFile) { false })
        assertTrue(externalFile.exists())

        assertFalse(storage.deleteCachedCoverFile(externalFile))
        assertTrue(externalFile.exists())

        assertFalse(storage.evictIfCorrupt(missingFile) { false })
    }

    @Test
    fun calculatesSizesAndDeletesStaleOrOldestCovers() {
        val (storage, coversDir, onlineDir) = newStorage()
        val keptUrl = "https://example.com/kept.jpg"
        val kept = storage.getCoverFile(keptUrl, favorite = true).apply { writeBytes(ByteArray(100)) }
        val stale = storage.getCoverFile("https://example.com/stale.jpg", favorite = true).apply { writeBytes(ByteArray(250)) }
        val custom = storage.getCustomCoverFile("7").apply { writeBytes(ByteArray(40)) }

        val oldest = storage.getCoverFile("https://example.com/o1.jpg", favorite = false).apply {
            writeBytes(ByteArray(150))
            setLastModified(1_000L)
        }
        val middle = storage.getCoverFile("https://example.com/o2.jpg", favorite = false).apply {
            writeBytes(ByteArray(120))
            setLastModified(2_000L)
        }
        val newest = storage.getCoverFile("https://example.com/o3.jpg", favorite = false).apply {
            writeBytes(ByteArray(130))
            setLastModified(3_000L)
        }

        assertEquals(390L, storage.coverCacheSizeBytes())
        assertEquals(400L, storage.onlineCoverCacheSizeBytes())

        val deletedOld = storage.deleteOldCovers(setOf(DiskUtil.hashKeyForDisk(keptUrl)))
        assertEquals(250L, deletedOld)
        assertTrue(kept.exists())
        assertFalse(stale.exists())
        assertTrue(custom.exists())
        assertTrue(coversDir.exists())

        val trimmed = storage.trimOnlineCovers(maxSizeBytes = 250L)
        assertEquals(150L, trimmed)
        assertFalse(oldest.exists())
        assertTrue(middle.exists())
        assertTrue(newest.exists())
        assertEquals(250L, storage.onlineCoverCacheSizeBytes())

        val deletedAll = storage.deleteAllOnlineCovers()
        assertEquals(250L, deletedAll)
        assertEquals(0L, storage.onlineCoverCacheSizeBytes())
        assertTrue(onlineDir.exists())
    }

    @Test
    fun trimsOnlineCoversInStrictLastModifiedOrderWithoutDeletingNewest() {
        val (storage, _, onlineDir) = newStorage()
        File(onlineDir, "nested_dir").mkdirs()

        val files =
            (0 until 30).map { i ->
                storage.getCoverFile("https://example.com/item_$i.jpg", favorite = false).apply {
                    writeBytes(ByteArray(100))
                    setLastModified(10_000L + ((29 - i) * 1_000L))
                }
            }

        assertEquals(0L, storage.trimOnlineCovers(maxSizeBytes = 3_000L))
        assertTrue(files.all { it.exists() })

        val trimmed = storage.trimOnlineCovers(maxSizeBytes = 1_000L)
        assertEquals(2_000L, trimmed)
        for (i in 10 until 30) {
            assertFalse("Expected oldest cover $i to be evicted", files[i].exists())
        }
        for (i in 0 until 10) {
            assertTrue("Expected newest cover $i to remain", files[i].exists())
        }
        assertEquals(1_000L, storage.onlineCoverCacheSizeBytes())
    }
}
