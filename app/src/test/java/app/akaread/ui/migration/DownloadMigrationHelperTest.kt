package app.akaread.ui.migration

import com.hippo.unifile.JvmFileUniFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.math.abs

class DownloadMigrationHelperTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun planMigrationMatchesLinearReferenceAcrossEpsilonDuplicateAndEdgeNumbers() {
        val oldChapters =
            listOf(
                ChapterMatchCandidate(id = 1L, chapterNumber = 1.0f, name = "Ch 1", read = true, lastPageRead = 10),
                ChapterMatchCandidate(id = 2L, chapterNumber = 1.00005f, name = "Ch 1 dup"),
                ChapterMatchCandidate(id = 3L, chapterNumber = 1.0002f, name = "Ch 1 outside epsilon"),
                ChapterMatchCandidate(id = 4L, chapterNumber = 2.99996f, name = "Ch 3 boundary"),
                ChapterMatchCandidate(id = 5L, chapterNumber = -1f, name = "Unrecognized"),
                ChapterMatchCandidate(id = 6L, chapterNumber = Float.NaN, name = "NaN"),
                ChapterMatchCandidate(id = 7L, chapterNumber = 2e12f, name = "Overflow Huge"),
            )
        val newChapters =
            listOf(
                ChapterMatchCandidate(id = 101L, chapterNumber = 1.00002f, name = "New 1a"),
                ChapterMatchCandidate(id = 102L, chapterNumber = 1.00004f, name = "New 1b"),
                ChapterMatchCandidate(id = 103L, chapterNumber = 3.0f, name = "New 3"),
                ChapterMatchCandidate(id = 104L, chapterNumber = 2e12f, name = "New Huge"),
                ChapterMatchCandidate(id = 105L, chapterNumber = -1f, name = "New Unrecognized"),
            )

        val actual = DownloadMigrationHelper.planMigration(oldChapters, newChapters)

        val claimed = HashSet<Long>()
        val expectedPairs = ArrayList<Pair<Long, Long>>()
        for (old in oldChapters) {
            if (old.chapterNumber < 0f || !old.chapterNumber.isFinite()) continue
            val match =
                newChapters.firstOrNull { c ->
                    c.id !in claimed && c.chapterNumber >= 0f && abs(c.chapterNumber - old.chapterNumber) < 0.0001f
                }
            if (match != null) {
                claimed.add(match.id)
                expectedPairs.add(old.id to match.id)
            }
        }

        assertEquals(expectedPairs, actual.matches.map { it.oldChapter.id to it.newChapter.id })
        assertEquals(listOf(3L, 5L, 6L), actual.unmatchedOld.map { it.id })
        assertEquals(expectedPairs.size, actual.historyMappings.size)
    }

    @Test
    fun migrateUniFileDownloadsUsesAtomicRawMoveWithSingleDirectoryListingAndFallsBackCleanly() {
        val oldDir = tempFolder.newFolder("old_raw")
        val newDir = tempFolder.newFolder("new_raw")
        val cbzBytes = byteArrayOf(10, 20, 30, 40)
        val pageBytes = byteArrayOf(50, 60, 70)
        File(oldDir, "ch_1.CBZ").writeBytes(cbzBytes)
        File(oldDir, "Ch_2").apply { mkdirs() }.let { dir -> File(dir, "001.jpg").writeBytes(pageBytes) }
        File(newDir, "NewCh1.cbz").writeBytes(byteArrayOf(1))

        val plan =
            DownloadMigrationHelper.planMigration(
                oldChapters =
                    listOf(
                        ChapterMatchCandidate(id = 1L, chapterNumber = 1f, name = "Ch_1"),
                        ChapterMatchCandidate(id = 2L, chapterNumber = 2f, name = "Ch_2"),
                    ),
                newChapters =
                    listOf(
                        ChapterMatchCandidate(id = 11L, chapterNumber = 1f, name = "NewCh1"),
                        ChapterMatchCandidate(id = 12L, chapterNumber = 2f, name = "NewCh2"),
                    ),
            )

        val oldUni = JvmFileUniFile(oldDir, exposeFilePath = true)
        val newUni = JvmFileUniFile(newDir, exposeFilePath = true)
        val rawResult =
            DownloadMigrationHelper.migrateUniFileDownloadsInPlace(
                oldSeriesDir = oldUni,
                newSeriesDir = newUni,
                plan = plan,
                oldArtifactNames = { c -> listOf("missing_1", "missing_2", c.name) },
                newArtifactName = { c -> c.name },
                contentResolver = null,
            )

        assertEquals(2, rawResult.movedCount)
        assertEquals(0, rawResult.failedCount)
        assertEquals(0, oldUni.findFileCalls)
        assertEquals(1, oldUni.listFilesCalls)
        assertFalse(File(oldDir, "ch_1.CBZ").exists())
        assertFalse(File(oldDir, "Ch_2").exists())
        assertArrayEquals(cbzBytes, File(newDir, "NewCh1.cbz").readBytes())
        assertArrayEquals(pageBytes, File(newDir, "NewCh2/001.jpg").readBytes())

        val oldFallback = tempFolder.newFolder("old_fallback")
        val newFallback = tempFolder.newFolder("new_fallback")
        File(oldFallback, "Ch_1.cbz").writeBytes(cbzBytes)
        File(oldFallback, "Ch_2").apply { mkdirs() }.let { dir -> File(dir, "001.jpg").writeBytes(pageBytes) }

        val oldFallbackUni = JvmFileUniFile(oldFallback, exposeFilePath = false)
        val newFallbackUni = JvmFileUniFile(newFallback, exposeFilePath = false)
        val fallbackResult =
            DownloadMigrationHelper.migrateUniFileDownloadsInPlace(
                oldSeriesDir = oldFallbackUni,
                newSeriesDir = newFallbackUni,
                plan = plan,
                oldArtifactNames = { c -> listOf("miss", c.name) },
                newArtifactName = { c -> c.name },
                contentResolver = null,
            )

        assertEquals(2, fallbackResult.movedCount)
        assertEquals(0, fallbackResult.failedCount)
        assertEquals(0, oldFallbackUni.findFileCalls)
        assertEquals(1, oldFallbackUni.listFilesCalls)
        assertFalse(File(oldFallback, "Ch_1.cbz").exists())
        assertFalse(File(oldFallback, "Ch_2").exists())
        assertArrayEquals(cbzBytes, File(newFallback, "NewCh1.cbz").readBytes())
        assertArrayEquals(pageBytes, File(newFallback, "NewCh2/001.jpg").readBytes())
    }
}
