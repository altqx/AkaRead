package app.akaread.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class FlatCbzExporterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportsZeroPaddedFlatStoredCbzWithCoverAndComicInfoAndSanitizedExtensions() {
        val outFile = File(tempFolder.root, "series_flat.cbz")
        val exporter = FlatCbzExporter()
        val result =
            FileOutputStream(outFile).use { out ->
                exporter.export(
                    output = out,
                    chapters =
                        listOf(
                            FlatCbzChapterInput(
                                name = "Ch 1",
                                pages =
                                    listOf(
                                        FlatCbzPageInput("jpg") { byteArrayOf(1, 2, 3) },
                                        FlatCbzPageInput("../evil/png") { byteArrayOf(4, 5) },
                                    ),
                            ),
                            FlatCbzChapterInput(
                                name = "Ch 2",
                                pages = listOf(FlatCbzPageInput("webp") { byteArrayOf(6, 7, 8, 9) }),
                            ),
                        ),
                    coverImage = FlatCbzPageInput("png") { byteArrayOf(9, 9) },
                    comicInfoXml = "<ComicInfo><Series>Test</Series></ComicInfo>",
                )
            }

        assertEquals(2, result.chapterCount)
        assertEquals(3, result.pageCount)

        ZipFile(outFile).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals(
                listOf(
                    "0000_0000_cover.png",
                    "0001_0001.jpg",
                    "0001_0002.jpg",
                    "0002_0001.webp",
                    "ComicInfo.xml",
                ),
                names,
            )
            names.forEach { name ->
                assertTrue("Entry must remain flat at root: $name", '/' !in name && '\\' !in name)
                assertEquals(ZipEntry.STORED, zip.getEntry(name).method)
            }
        }
    }
}
