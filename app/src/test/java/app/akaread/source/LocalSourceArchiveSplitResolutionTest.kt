package app.akaread.source

import eu.kanade.tachiyomi.source.model.SChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalSourceArchiveSplitResolutionTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolvesArchiveAndFolderConfinedInsideLocalSourceBaseDir() {
        val baseDir = tempFolder.newFolder("local")
        val seriesDir = File(baseDir, "Frieren").apply { mkdirs() }
        val volumeFile = File(seriesDir, "Vol 01.cbz").apply { writeBytes(byteArrayOf(0x50, 0x4B)) }

        val direct = LocalSource.resolveArchiveAndFolder(listOf(baseDir), "Frieren/Vol 01.cbz")
        assertNotNull(direct)
        assertEquals(volumeFile.canonicalFile, direct!!.first.canonicalFile)
        assertNull(direct.second)

        val split = LocalSource.resolveArchiveAndFolder(listOf(baseDir), "Frieren/Vol 01.cbz/Volume 01/Ch 002")
        assertNotNull(split)
        assertEquals(volumeFile.canonicalFile, split!!.first.canonicalFile)
        assertEquals("Volume 01/Ch 002", split.second)

        assertNull(LocalSource.resolveArchiveAndFolder(listOf(baseDir), "Frieren/Vol 01.cbz/../../etc/passwd"))
        assertNull(LocalSource.resolveArchiveAndFolder(listOf(baseDir), "../escape/Vol 01.cbz/Ch 001"))
        assertNull(LocalSource.resolveArchiveAndFolder(listOf(baseDir), "Frieren/Vol 01.cbz/Ch\u000001"))
    }

    @Test
    fun sortsSplitTankobonChaptersByArchiveThenFolderWithoutInterleaving() {
        fun chapter(
            url: String,
            name: String,
            number: Float,
        ) = SChapter.create().apply {
            this.url = url
            this.name = name
            this.chapter_number = number
        }

        val unsorted =
            listOf(
                chapter("Series/Vol 01.cbz/Ch 01", "Ch 01", 1f),
                chapter("Series/Vol 02.cbz/Ch 01", "Ch 01", 1f),
                chapter("Series/Vol 01.cbz/Ch 02", "Ch 02", 2f),
                chapter("Series/Vol 02.cbz/Bonus", "Bonus", -1f),
            )

        val sorted = LocalSource.sortLocalChapters(unsorted)
        assertEquals(
            listOf(
                "Series/Vol 02.cbz/Ch 01",
                "Series/Vol 02.cbz/Bonus",
                "Series/Vol 01.cbz/Ch 02",
                "Series/Vol 01.cbz/Ch 01",
            ),
            sorted.map { it.url },
        )
    }
}
