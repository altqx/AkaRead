package app.akaread.data.download

import app.akaread.data.metadata.COMIC_INFO_FILE
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

class DownloadProviderAndCbzTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun chapterDirMatcherMatchesParityAndShortCircuitsActiveName() {
        val url = "/series/alpha/ch-42"
        val hash = chapterNameHash(url)

        val candidates =
            buildValidChapterDirNames(
                chapterName = "Ch. 42",
                chapterScanlator = "GroupA",
                chapterUrl = url,
                disallowNonAscii = false,
                enableHash = false,
            )

        val lookups = mutableListOf<String>()
        val matchedActive =
            findMatchingChapterDir(
                chapterName = "Ch. 42",
                chapterScanlator = "GroupA",
                chapterUrl = url,
                disallowNonAscii = false,
                enableHash = false,
                allowHashedFallback = true,
            ) { candidate ->
                lookups += candidate
                candidate.takeIf { it.equals("GroupA_Ch. 42", ignoreCase = true) }
            }
        assertEquals("GroupA_Ch. 42", matchedActive)
        assertEquals(listOf("GroupA_Ch. 42"), lookups)

        for (candidate in candidates) {
            val folderSet = setOf(candidate.lowercase())
            val cbzSet = setOf("${candidate.lowercase()}.cbz")
            assertTrue(
                "Expected folder match for $candidate",
                hasMatchingChapterDirName(folderSet, "Ch. 42", "GroupA", url, allowHashedFallback = true),
            )
            assertTrue(
                "Expected cbz match for $candidate",
                hasMatchingChapterDirName(cbzSet, "Ch. 42", "GroupA", url, allowHashedFallback = true),
            )
        }

        val hashedName = "groupa_ch. 42_$hash.cbz"
        assertTrue(hasChapterHashSuffix(hashedName))
        assertFalse(hasChapterHashSuffix("groupa_ch. 42.cbz"))
        assertFalse(hasChapterHashSuffix("groupa_ch. 42_zzzzzz.cbz"))

        assertTrue(
            hasMatchingChapterDirName(
                existingLowerNames = setOf(hashedName),
                chapterName = "Ch. 42",
                chapterScanlator = "GroupA",
                chapterUrl = url,
                allowHashedFallback = true,
            ),
        )
        assertFalse(
            hasMatchingChapterDirName(
                existingLowerNames = setOf("groupa_ch. 99.cbz"),
                chapterName = "Ch. 42",
                chapterScanlator = "GroupA",
                chapterUrl = url,
                allowHashedFallback = false,
            ),
        )
    }

    @Test
    fun tmpDirFileIndexMatchesLegacyScanAndTracksLifecycleUpdates() {
        val initialFiles =
            listOf(
                "001.jpg",
                "001.tmp",
                "002__001.jpg",
                "002__002.jpg",
                "003.tmp",
                "004__002.jpg",
                "ComicInfo.xml",
            )
        val index = TmpDirFileIndex.fromFiles(initialFiles) { it }

        assertEquals("001.jpg", index.findImageFile("001"))
        assertEquals("001.tmp", index.findTempFile("001"))
        assertEquals("002__001.jpg", index.findImageFile("002"))
        assertNull(index.findTempFile("002"))
        assertNull(index.findImageFile("003"))
        assertEquals("003.tmp", index.findTempFile("003"))
        assertNull(index.findImageFile("004"))

        index.removeTempFile("001")
        assertNull(index.findTempFile("001"))

        index.putTempFile("005", "005.tmp")
        assertEquals("005.tmp", index.findTempFile("005"))
        index.onTempRenamedToImage("005", "005.webp", "005.webp")
        assertNull(index.findTempFile("005"))
        assertEquals("005.webp", index.findImageFile("005"))
    }

    @Test
    fun inMemoryCbzBuilderMaintainsByteParityAcrossSizeHintsSpillsAndErrors() {
        val spillDir = tempFolder.newFolder("cbz-parity-spill")
        val page1 = ByteArray(256) { (it * 7).toByte() }
        val page2 = ByteArray(512) { (it * 13).toByte() }
        val page3 = ByteArray(300) { (it * 19).toByte() }
        val comicInfo = "<ComicInfo><Title>Parity</Title></ComicInfo>"

        val mutableCallerBytes = page1.copyOf()
        val refFile = File(tempFolder.root, "ref.cbz")
        val hintFile = File(tempFolder.root, "hint.cbz")

        InMemoryCbzBuilder(spillDir = spillDir, budget = SharedCbzMemoryBudget(64 * 1024)).use { builder ->
            builder.addEntry("001.jpg", mutableCallerBytes)
            mutableCallerBytes.fill(0)
            builder.addEntry("002.jpg", ByteArrayInputStream(page2))
            builder.addEntry("003.jpg", ByteArrayInputStream(page3))
            builder.addComicInfo(comicInfo)
            builder.writeToFile(refFile)
        }

        val hintBudget = SharedCbzMemoryBudget(64 * 1024)
        val hintResult =
            InMemoryCbzBuilder(spillDir = spillDir, budget = hintBudget).use { builder ->
                builder.addEntry("001.jpg", ByteArrayInputStream(page1), sizeHint = page1.size.toLong())
                builder.addEntry("002.jpg", ByteArrayInputStream(page2), sizeHint = (page2.size + 64).toLong())
                builder.addEntry("003.jpg", ByteArrayInputStream(page3), sizeHint = (page3.size - 100).toLong())
                builder.addComicInfo(comicInfo)
                builder.writeToFile(hintFile)
            }

        assertFalse(hintResult.spilledToDisk)
        assertEquals(0L, hintBudget.usedBytes)
        assertZipEntriesIdentical(refFile, hintFile)

        ZipFile(refFile).use { zip ->
            assertArrayEquals(page1, zip.getInputStream(zip.getEntry("001.jpg")).readBytes())
            assertArrayEquals(page2, zip.getInputStream(zip.getEntry("002.jpg")).readBytes())
            assertArrayEquals(page3, zip.getInputStream(zip.getEntry("003.jpg")).readBytes())
            assertEquals(comicInfo, zip.getInputStream(zip.getEntry(COMIC_INFO_FILE)).readBytes().toString(Charsets.UTF_8))
        }

        val tinyBudget = SharedCbzMemoryBudget(maxBytes = 400L)
        val spilledFile = File(tempFolder.root, "spilled.cbz")
        val spillResult =
            InMemoryCbzBuilder(spillDir = spillDir, budget = tinyBudget).use { builder ->
                builder.addEntry("001.jpg", ByteArrayInputStream(page1), sizeHint = page1.size.toLong())
                builder.addEntry("002.jpg", ByteArrayInputStream(page2), sizeHint = page2.size.toLong())
                builder.addEntry("003.jpg", ByteArrayInputStream(page3))
                builder.addComicInfo(comicInfo)
                builder.writeToFile(spilledFile)
            }
        assertTrue(spillResult.spilledToDisk)
        assertEquals(0L, tinyBudget.usedBytes)
        assertZipEntriesIdentical(refFile, spilledFile)

        val errorBudget = SharedCbzMemoryBudget(maxBytes = 4096L)
        val failingStream =
            object : InputStream() {
                override fun read(): Int = throw IOException("simulated failure")
            }
        var failed = false
        try {
            InMemoryCbzBuilder(spillDir = spillDir, budget = errorBudget).use { builder ->
                builder.addEntry("broken.jpg", failingStream, sizeHint = 1024L)
            }
        } catch (_: IOException) {
            failed = true
        }
        assertTrue(failed)
        assertEquals(0L, errorBudget.usedBytes)
    }

    private fun assertZipEntriesIdentical(
        expected: File,
        actual: File,
    ) {
        ZipFile(expected).use { z1 ->
            ZipFile(actual).use { z2 ->
                val entries1 = z1.entries().toList()
                val entries2 = z2.entries().toList()
                assertEquals(entries1.map { it.name }, entries2.map { it.name })
                for (e1 in entries1) {
                    val e2 = z2.getEntry(e1.name)
                    assertNotNull(e2)
                    assertEquals(e1.crc, e2.crc)
                    assertEquals(e1.size, e2.size)
                    assertArrayEquals(z1.getInputStream(e1).readBytes(), z2.getInputStream(e2).readBytes())
                }
            }
        }
    }
}
