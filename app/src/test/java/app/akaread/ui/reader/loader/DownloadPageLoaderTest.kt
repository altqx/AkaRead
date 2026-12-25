package app.akaread.ui.reader.loader

import com.hippo.unifile.UniFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class DownloadPageLoaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private data class FakeEntry(
        val name: String,
        val isFile: Boolean,
        val mimeType: String? = null,
    )

    @Test
    fun scansThreeHundredPageChapterWithSingleListingAndZeroTypeOrStreamProbes() {
        val listCalls = AtomicInteger(0)
        val typeQueries = AtomicInteger(0)
        val streamOpens = AtomicInteger(0)

        val entries = mutableListOf<FakeEntry>()
        for (i in 300 downTo 1) {
            entries.add(FakeEntry("%03d.jpg".format(i), isFile = true))
        }
        entries.add(FakeEntry("ost.json", isFile = true))
        entries.add(FakeEntry("BGM.JSON", isFile = true))
        entries.add(FakeEntry("sfx.json", isFile = true))
        entries.add(FakeEntry("ComicInfo.xml", isFile = true))
        entries.add(FakeEntry(".nomedia", isFile = true))
        entries.add(FakeEntry("001.jpg.tmp", isFile = true))
        entries.add(FakeEntry("audio", isFile = false))

        val snapshot =
            scanDownloadChapterEntries(
                listEntries = {
                    listCalls.incrementAndGet()
                    entries
                },
                isFile = FakeEntry::isFile,
                nameOf = FakeEntry::name,
                typeOf = {
                    typeQueries.incrementAndGet()
                    it.mimeType
                },
                openStream = {
                    streamOpens.incrementAndGet()
                    ByteArrayInputStream(ByteArray(0))
                },
            )

        assertEquals(1, listCalls.get())
        assertEquals(0, typeQueries.get())
        assertEquals(0, streamOpens.get())
        assertEquals(300, snapshot.pageFiles.size)
        assertEquals("001.jpg", snapshot.pageFiles.first().name)
        assertEquals("300.jpg", snapshot.pageFiles.last().name)
        assertNotNull(snapshot.bgmFile)
        assertEquals("BGM.JSON", snapshot.bgmFile?.name)
        assertNotNull(snapshot.sfxFile)
        assertEquals("sfx.json", snapshot.sfxFile?.name)
    }

    @Test
    fun scansRealDirectoryWithUniFileFallingBackToOstSidecar() {
        val dir = tempFolder.newFolder("chapter_real")
        File(dir, "002.webp").writeBytes(byteArrayOf(1, 2))
        File(dir, "001.png").writeBytes(byteArrayOf(3, 4))
        File(dir, "ost.json").writeText("""{"1":"audio/theme.mp3"}""")
        File(dir, "ComicInfo.xml").writeText("<ComicInfo/>")
        File(dir, ".nomedia").writeText("")

        val snapshot = scanDownloadChapterDirectoryEntries(UniFile.fromFile(dir))

        assertEquals(listOf("001.png", "002.webp"), snapshot.pageFiles.map { it.name })
        assertEquals("ost.json", snapshot.bgmFile?.name)
        assertEquals(null, snapshot.sfxFile)
    }
}
