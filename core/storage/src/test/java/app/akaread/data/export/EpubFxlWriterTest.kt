package app.akaread.data.export

import app.akaread.util.storage.EpubFile
import app.akaread.util.storage.EpubPageProgression
import app.akaread.util.storage.EpubRenditionLayout
import app.akaread.util.storage.EpubRenditionSpread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class EpubFxlWriterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writesValidEpub33FixedLayoutAndRoundTripsThroughEpubFile() {
        val outputFile = File(tempFolder.root, "manga_export.epub")
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val metadata =
            EpubExportMetadata(
                title = "Frieren & Friends <Vol. 1>",
                author = "Kanehito \"Author\" Yamada",
                description = "Journey's End",
                language = "ja",
                identifier = "urn:uuid:11111111-2222-3333-4444-555555555555",
                rightToLeft = true,
                spreadMode = "landscape",
                preset = EreaderExportPreset.KINDLE_SCRIBE,
                modifiedInstant = Instant.parse("2026-12-25T00:00:00Z"),
            )
        val chapters =
            listOf(
                EpubChapterInput(
                    title = "Chapter 1: Departure",
                    pageCount = 2,
                    openPage = { idx ->
                        if (idx == 0) {
                            ExportedPageImage(fakeJpeg, "jpg", 1860, 2480)
                        } else {
                            ExportedPageImage(fakeJpeg, "jpg", 2480, 1860)
                        }
                    },
                ),
                EpubChapterInput(
                    title = "Chapter 2: Next",
                    pageCount = 1,
                    openPage = { ExportedPageImage(fakeJpeg, "png", 1860, 2480) },
                ),
            )

        val writeResult =
            FileOutputStream(outputFile).use { out ->
                EpubFxlWriter().write(
                    output = out,
                    metadata = metadata,
                    chapters = chapters,
                    coverImage = ExportedPageImage(fakeJpeg, "jpg", 1860, 2480),
                )
            }

        assertEquals(2, writeResult.chapterCount)
        assertEquals(3, writeResult.pageCount)

        ZipFile(outputFile).use { zip ->
            val firstEntry = zip.entries().nextElement()
            assertEquals("mimetype", firstEntry.name)
            assertEquals(ZipEntry.STORED, firstEntry.method)
            assertEquals(20L, firstEntry.size)
            assertEquals("application/epub+zip", zip.getInputStream(firstEntry).readBytes().decodeToString())

            val opfEntry = zip.getEntry("OEBPS/content.opf")
            assertNotNull(opfEntry)
            val opf = zip.getInputStream(opfEntry).readBytes().decodeToString()
            assertTrue(opf.contains("Frieren &amp; Friends &lt;Vol. 1&gt;"))
            assertTrue(opf.contains("original-resolution\" content=\"1860x2480\""))
            assertTrue(opf.contains("primary-writing-mode\" content=\"horizontal-rl\""))
            assertTrue(opf.contains("page-spread-center"))
            assertTrue(opf.contains("page-spread-right"))

            val nav = zip.getInputStream(zip.getEntry("OEBPS/nav.xhtml")).readBytes().decodeToString()
            assertTrue(nav.contains("Chapter 1: Departure"))
            assertTrue(nav.contains("Chapter 2: Next"))
        }

        EpubFile(outputFile).use { epub ->
            val fxl = epub.getFixedLayoutMetadata()
            assertEquals(EpubRenditionLayout.PRE_PAGINATED, fxl.layout)
            assertEquals(EpubPageProgression.RTL, fxl.pageProgression)
            assertEquals(EpubRenditionSpread.LANDSCAPE, fxl.spread)
            assertTrue(fxl.isFixedLayout)

            val images = epub.getImagesFromPages()
            assertEquals(
                listOf(
                    "OEBPS/images/cover.jpg",
                    "OEBPS/images/c0001_p0001.jpg",
                    "OEBPS/images/c0001_p0002.jpg",
                    "OEBPS/images/c0002_p0001.png",
                ),
                images,
            )
        }
    }
}
