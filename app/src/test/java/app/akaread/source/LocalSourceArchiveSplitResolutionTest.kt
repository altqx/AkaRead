package app.akaread.source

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
}
