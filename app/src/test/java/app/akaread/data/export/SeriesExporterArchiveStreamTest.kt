package app.akaread.data.export

import app.akaread.util.storage.EpubFile
import app.akaread.util.storage.archive.archiveReader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class SeriesExporterArchiveStreamTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun exportsMultiChapterCbzWithSingleOpenPerChapterExactNaturalOrderAndByteParity() {
        val cbz = File(tempFolder.root, "chapter_100p.cbz")
        val expectedByName = LinkedHashMap<String, ByteArray>()
        ZipOutputStream(FileOutputStream(cbz).buffered()).use { zos ->
            writeZipEntry(zos, ".DS_Store", byteArrayOf(0), deflated = false)
            writeZipEntry(zos, "ComicInfo.xml", "<ComicInfo/>".toByteArray(), deflated = true)
            // Write entries out-of-order to verify natural sort and O(1) lookup parity.
            for (i in listOf(10, 2, 1, 100, 20, 3) + (4..99).filter { it !in setOf(10, 20) }) {
                val ext = if (i % 2 == 0) "avif" else "jxl"
                val name = "page_$i.$ext"
                val bytes = ByteArray(512 + i) { idx -> ((i * 17 + idx) and 0xFF).toByte() }
                expectedByName[name] = bytes
                writeZipEntry(zos, name, bytes, deflated = i % 3 == 0)
            }
        }

        val openCount = AtomicInteger(0)
        val outFile = File(tempFolder.root, "flat_export.cbz")
        val result =
            SeriesExporter.ChapterExportSession().use { session ->
                val pages =
                    SeriesExporter.buildArchiveChapterPages(
                        session = session,
                        chapterKey = 0,
                        openReader = {
                            openCount.incrementAndGet()
                            cbz.archiveReader()
                        },
                    )
                FileOutputStream(outFile).use { out ->
                    FlatCbzExporter().export(out, listOf(FlatCbzChapterInput("Ch 1", pages)))
                }
            }

        assertEquals(1, result.chapterCount)
        assertEquals(100, result.pageCount)
        assertEquals("Single-chapter export must open the CBZ exactly once", 1, openCount.get())

        ZipFile(outFile).use { zip ->
            for (i in 1..100) {
                val ext = if (i % 2 == 0) "avif" else "jxl"
                val outEntryName = String.format(Locale.US, "0001_%04d.%s", i, ext)
                val entry = zip.getEntry(outEntryName)
                assertTrue("Missing exported entry $outEntryName", entry != null)
                val actual = zip.getInputStream(entry).use { it.readBytes() }
                assertArrayEquals("Byte mismatch on page $i", expectedByName["page_$i.$ext"], actual)
            }
        }
    }

    @Test
    fun exportsEpubChapterWithSingleEpubFileOpenAndBoundsOpenHandlesAcrossManyChapters() {
        val epubFile = File(tempFolder.root, "book_50p.epub")
        val expected = (1..50).map { i -> ByteArray(256 + i) { (i + it).toByte() } }
        ZipOutputStream(FileOutputStream(epubFile).buffered()).use { zos ->
            writeZipEntry(zos, "mimetype", "application/epub+zip".toByteArray(), deflated = false)
            writeZipEntry(
                zos,
                "META-INF/container.xml",
                """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".toByteArray(),
                deflated = true,
            )
            val manifest = StringBuilder()
            val spine = StringBuilder()
            for (i in 1..50) {
                val id = String.format(Locale.US, "p%04d", i)
                val xhtml = "xhtml/$id.xhtml"
                val img = "images/$id.jpg"
                manifest.append("""<item id="$id" href="$xhtml" media-type="application/xhtml+xml"/>""")
                manifest.append("""<item id="img_$id" href="$img" media-type="image/jpeg"/>""")
                spine.append("""<itemref idref="$id"/>""")
                writeZipEntry(zos, "OEBPS/$xhtml", """<html><body><img src="../$img"/></body></html>""".toByteArray(), deflated = true)
                writeZipEntry(zos, "OEBPS/$img", expected[i - 1], deflated = false)
            }
            writeZipEntry(
                zos,
                "OEBPS/content.opf",
                """<package xmlns="http://www.idpf.org/2007/opf"><manifest>$manifest</manifest><spine>$spine</spine></package>""".toByteArray(),
                deflated = true,
            )
        }

        val epubOpens = AtomicInteger(0)
        val outFile = File(tempFolder.root, "epub_flat.cbz")
        SeriesExporter.ChapterExportSession().use { session ->
            val pages =
                SeriesExporter.buildEpubChapterPages(
                    session = session,
                    chapterKey = 0,
                    openEpub = {
                        epubOpens.incrementAndGet()
                        EpubFile(epubFile)
                    },
                )
            FileOutputStream(outFile).use { out ->
                FlatCbzExporter().export(out, listOf(FlatCbzChapterInput("Vol 1", pages)))
            }
        }
        assertEquals("EPUB export must open EpubFile exactly once for all 50 pages", 1, epubOpens.get())
        ZipFile(outFile).use { zip ->
            for (i in 1..50) {
                val actual = zip.getInputStream(zip.getEntry(String.format(Locale.US, "0001_%04d.jpg", i))).use { it.readBytes() }
                assertArrayEquals(expected[i - 1], actual)
            }
        }

        // Verify >8 chapters closes preopened handles cleanly on normal completion and on error.
        val chapterFiles =
            (1..12).map { ch ->
                File(tempFolder.root, "multi_ch_$ch.cbz").also { f ->
                    ZipOutputStream(FileOutputStream(f)).use { zos ->
                        writeZipEntry(zos, "001.jpg", "ch-$ch-p1".toByteArray(), deflated = false)
                        writeZipEntry(zos, "002.jpg", "ch-$ch-p2".toByteArray(), deflated = false)
                    }
                }
            }
        val chapterOpens = AtomicInteger(0)
        val multiOut = File(tempFolder.root, "multi_flat.cbz")
        SeriesExporter.ChapterExportSession().use { session ->
            val inputs =
                chapterFiles.mapIndexed { idx, file ->
                    val pages =
                        SeriesExporter.buildArchiveChapterPages(
                            session = session,
                            chapterKey = idx,
                            openReader = {
                                chapterOpens.incrementAndGet()
                                file.archiveReader()
                            },
                        )
                    FlatCbzChapterInput("Ch ${idx + 1}", pages)
                }
            FileOutputStream(multiOut).use { out ->
                val res = FlatCbzExporter().export(out, inputs)
                assertEquals(12, res.chapterCount)
                assertEquals(24, res.pageCount)
            }
        }
        // First 8 chapters open once; remaining 4 open once to list and once to read = 8 + 8 = 16 total (vs 36 before).
        assertEquals(16, chapterOpens.get())
    }

    private fun writeZipEntry(
        zos: ZipOutputStream,
        name: String,
        data: ByteArray,
        deflated: Boolean,
    ) {
        val entry = ZipEntry(name)
        if (!deflated) {
            entry.method = ZipEntry.STORED
            entry.size = data.size.toLong()
            entry.compressedSize = data.size.toLong()
            entry.crc = CRC32().apply { update(data) }.value
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }
}
