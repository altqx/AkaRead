package app.akaread.util.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubFileTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolveZipPathNormalizesLexicallyAndFallsBackToPercentDecoding() {
        assertEquals("OEBPS/content.opf", EpubFile.resolveZipPath("OEBPS", "content.opf"))
        assertEquals("OEBPS/Images/01.jpg", EpubFile.resolveZipPath("OEBPS/Text", "../Images/01.jpg"))
        assertEquals("OEBPS/Text/01.jpg", EpubFile.resolveZipPath("OEBPS/Text", "./01.jpg"))
        assertEquals("Images/01.jpg", EpubFile.resolveZipPath("OEBPS/Text", "/Images/01.jpg"))
        assertEquals("", EpubFile.resolveZipPath("OEBPS/Text", "../../../../etc/passwd"))
        assertEquals("", EpubFile.resolveZipPath("OEBPS/Text", "%2e%2e/%2e%2e/%2e%2e/etc/passwd"))
        assertNull(EpubFile.normalizeConfinedZipPath("OEBPS", "../../outside.jpg"))
        assertNull(EpubFile.normalizeConfinedZipPath("OEBPS", "C:/Windows/win.ini"))
        assertEquals("OEBPS\\Images\\01.jpg", EpubFile.resolveZipPath("OEBPS\\Text", "..\\Images\\01.jpg", "\\"))
        assertEquals("OEBPS/Images/01.jpg", EpubFile.resolveZipPath("OEBPS/Text", "../Images/01.jpg?v=1#frag"))

        val entries = setOf("OEBPS/Images/page 01+a.jpg")
        assertEquals(
            "OEBPS/Images/page 01+a.jpg",
            EpubFile.resolveZipPath("OEBPS/Text", "../Images/page%2001+a.jpg", entryExists = { it in entries }),
        )
        assertEquals(
            "OEBPS/Images/page%2001+a.jpg",
            EpubFile.resolveZipPath(
                "OEBPS/Text",
                "../Images/page%2001+a.jpg",
                entryExists = { it == "OEBPS/Images/page%2001+a.jpg" },
            ),
        )
    }

    @Test
    fun readsValidImagesSkipsMissingSpineAndExternalUrlsAndThrowsOnMissingPackage() {
        val validEpub = tempFolder.newFile("valid.epub")
        writeZip(
            validEpub,
            mapOf(
                "META-INF/container.xml" to
                    """
                    <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
                    """.trimIndent(),
                "OEBPS/content.opf" to
                    """
                    <package>
                      <manifest>
                        <item id="p1" href="Text/p1.xhtml" media-type="application/xhtml+xml"/>
                        <item id="missing" href="Text/missing.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine>
                        <itemref idref="p1"/>
                        <itemref idref="missing"/>
                      </spine>
                    </package>
                    """.trimIndent(),
                "OEBPS/Text/p1.xhtml" to
                    """
                    <html><body>
                      <img src="../Images/page%2001.jpg"/>
                      <svg>
                        <image xlink:href="../Images/02.png"/>
                        <image href="../Images/03.webp"/>
                        <image href="https://example.com/remote.jpg"/>
                        <image href="http://example.com/remote2.jpg"/>
                        <image href="data:image/png;base64,AAAA"/>
                        <image href="   "/>
                        <img src="../Images/does-not-exist.jpg"/>
                      </svg>
                    </body></html>
                    """.trimIndent(),
                "OEBPS/Images/page 01.jpg" to "img1",
                "OEBPS/Images/02.png" to "img2",
                "OEBPS/Images/03.webp" to "img3",
            ),
        )

        EpubFile(validEpub).use { epub ->
            assertEquals(
                listOf("OEBPS/Images/page 01.jpg", "OEBPS/Images/02.png", "OEBPS/Images/03.webp"),
                epub.getImagesFromPages(),
            )
        }

        val brokenEpub = tempFolder.newFile("broken.epub")
        writeZip(
            brokenEpub,
            mapOf(
                "META-INF/container.xml" to
                    """
                    <container><rootfiles><rootfile full-path="OEBPS/missing.opf"/></rootfiles></container>
                    """.trimIndent(),
            ),
        )

        EpubFile(brokenEpub).use { epub ->
            try {
                epub.getImagesFromPages()
                fail("Expected IOException for missing package document")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("OEBPS/missing.opf"))
            }
        }
    }

    @Test
    fun parsesEpub33FixedLayoutMetadataDecodesCjkHrefsAndRejectsPathTraversal() {
        val fxlEpub = tempFolder.newFile("fxl-manga.epub")
        writeZip(
            fxlEpub,
            mapOf(
                "META-INF/container.xml" to
                    """
                    <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
                    """.trimIndent(),
                "OEBPS/content.opf" to
                    """
                    <package version="3.0">
                      <metadata>
                        <meta property="rendition:layout">pre-paginated</meta>
                        <meta property="rendition:spread">landscape</meta>
                      </metadata>
                      <manifest>
                        <item id="p1" href="Text/%E7%AC%AC1%E8%A9%B1.xhtml" media-type="application/xhtml+xml"/>
                      </manifest>
                      <spine page-progression-direction="rtl">
                        <itemref idref="p1"/>
                      </spine>
                    </package>
                    """.trimIndent(),
                "OEBPS/Text/第1話.xhtml" to
                    """
                    <html><body>
                      <img src="../Images/%E7%AC%AC1%E8%A9%B1_01.jpg"/>
                      <img src="../../../etc/passwd"/>
                      <img src="../%2e%2e/%2e%2e/secret.jpg"/>
                    </body></html>
                    """.trimIndent(),
                "OEBPS/Images/第1話_01.jpg" to "cjk-img",
            ),
        )

        EpubFile(fxlEpub).use { epub ->
            val fxl = epub.getFixedLayoutMetadata()
            assertTrue(fxl.isFixedLayout)
            assertEquals(EpubRenditionLayout.PRE_PAGINATED, fxl.layout)
            assertEquals(EpubPageProgression.RTL, fxl.pageProgression)
            assertEquals(EpubRenditionSpread.LANDSCAPE, fxl.spread)
            assertEquals(listOf("OEBPS/Images/第1話_01.jpg"), epub.getImagesFromPages())
        }

        val reflowableEpub = tempFolder.newFile("reflowable.epub")
        writeZip(
            reflowableEpub,
            mapOf(
                "META-INF/container.xml" to
                    """
                    <container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>
                    """.trimIndent(),
                "OEBPS/content.opf" to
                    """
                    <package version="3.0">
                      <metadata>
                        <meta property="rendition:layout">reflowable</meta>
                        <meta property="rendition:spread">none</meta>
                      </metadata>
                      <manifest/>
                      <spine page-progression-direction="ltr"/>
                    </package>
                    """.trimIndent(),
            ),
        )

        EpubFile(reflowableEpub).use { epub ->
            val meta = epub.getFixedLayoutMetadata()
            assertFalse(meta.isFixedLayout)
            assertEquals(EpubRenditionLayout.REFLOWABLE, meta.layout)
            assertEquals(EpubPageProgression.LTR, meta.pageProgression)
            assertEquals(EpubRenditionSpread.NONE, meta.spread)
        }

        val escapingRootEpub = tempFolder.newFile("escaping-root.epub")
        writeZip(
            escapingRootEpub,
            mapOf(
                "META-INF/container.xml" to
                    """
                    <container><rootfiles><rootfile full-path="../../etc/passwd"/></rootfiles></container>
                    """.trimIndent(),
            ),
        )

        EpubFile(escapingRootEpub).use { epub ->
            try {
                epub.getImagesFromPages()
                fail("Expected IOException for escaping rootfile path")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("escapes archive root"))
            }
        }
    }

    @Test
    fun fastScanMatchesJsoupParityAndFallsBackOnCommentsEntitiesAndNonUtf8() {
        val standardXhtml =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <html><body>
              <IMG data-src="../Images/ignored.jpg" src='../Images/01.jpg' alt="a>b"/>
              <svg><image xlink:href="../Images/02.png" href="../Images/unused.png"/></svg>
              <svg><image href=../Images/03.webp /></svg>
            </body></html>
            """.trimIndent().toByteArray(Charsets.UTF_8)
        val fastStandard = EpubFile.extractImageHrefsFast(standardXhtml)
        assertEquals(
            EpubFile.extractImageHrefsWithJsoup(standardXhtml),
            fastStandard,
        )
        assertEquals(listOf("../Images/01.jpg", "../Images/02.png", "../Images/03.webp"), fastStandard)

        val commentedXhtml =
            """<html><body><!-- <img src="../Images/commented.jpg"/> --><img src="../Images/live.jpg"/></body></html>"""
                .toByteArray(Charsets.UTF_8)
        assertNull(EpubFile.extractImageHrefsFast(commentedXhtml))

        val entityXhtml =
            """<html><body><img src="../Images/a&amp;b.jpg"/></body></html>"""
                .toByteArray(Charsets.UTF_8)
        assertNull(EpubFile.extractImageHrefsFast(entityXhtml))

        val latin1Xhtml =
            """<?xml version="1.0" encoding="ISO-8859-1"?><html><body><img src="../Images/café.jpg"/></body></html>"""
                .toByteArray(Charsets.ISO_8859_1)
        assertNull(EpubFile.extractImageHrefsFast(latin1Xhtml))

        val utf16Xhtml =
            """<html><body><img src="../Images/utf16.jpg"/></body></html>"""
                .toByteArray(Charsets.UTF_16)
        assertNull(EpubFile.extractImageHrefsFast(utf16Xhtml))

        val parityEpub = tempFolder.newFile("parity.epub")
        ZipOutputStream(parityEpub.outputStream()).use { zipOut ->
            fun putBytes(
                name: String,
                data: ByteArray,
            ) {
                zipOut.putNextEntry(ZipEntry(name))
                zipOut.write(data)
                zipOut.closeEntry()
            }
            putBytes(
                "META-INF/container.xml",
                """<container><rootfiles><rootfile full-path="OEBPS/content.opf"/></rootfiles></container>""".toByteArray(),
            )
            putBytes(
                "OEBPS/content.opf",
                """
                <package>
                  <manifest>
                    <item id="p1" href="Text/comments.xhtml" media-type="application/xhtml+xml"/>
                    <item id="p2" href="Text/entities.xhtml" media-type="application/xhtml+xml"/>
                    <item id="p3" href="Text/utf16.xhtml" media-type="application/xhtml+xml"/>
                    <item id="p4" href="Text/script.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="p1"/>
                    <itemref idref="p2"/>
                    <itemref idref="p3"/>
                    <itemref idref="p4"/>
                  </spine>
                </package>
                """.trimIndent().toByteArray(),
            )
            putBytes("OEBPS/Text/comments.xhtml", commentedXhtml)
            putBytes("OEBPS/Text/entities.xhtml", entityXhtml)
            putBytes("OEBPS/Text/utf16.xhtml", utf16Xhtml)
            putBytes(
                "OEBPS/Text/script.xhtml",
                """<html><body><script>var x = '<img src="../Images/commented.jpg"/>';</script><img src="../Images/real.jpg"/></body></html>"""
                    .toByteArray(Charsets.UTF_8),
            )
            putBytes("OEBPS/Images/commented.jpg", byteArrayOf(1))
            putBytes("OEBPS/Images/live.jpg", byteArrayOf(2))
            putBytes("OEBPS/Images/a&b.jpg", byteArrayOf(3))
            putBytes("OEBPS/Images/utf16.jpg", byteArrayOf(4))
            putBytes("OEBPS/Images/real.jpg", byteArrayOf(5))
        }

        EpubFile(parityEpub).use { epub ->
            assertEquals(
                listOf(
                    "OEBPS/Images/live.jpg",
                    "OEBPS/Images/a&b.jpg",
                    "OEBPS/Images/utf16.jpg",
                    "OEBPS/Images/real.jpg",
                ),
                epub.getImagesFromPages(),
            )
        }
    }

    private fun writeZip(
        target: File,
        entries: Map<String, String>,
    ) {
        ZipOutputStream(target.outputStream()).use { zipOut ->
            entries.forEach { (name, content) ->
                zipOut.putNextEntry(ZipEntry(name))
                zipOut.write(content.toByteArray(Charsets.UTF_8))
                zipOut.closeEntry()
            }
        }
    }
}
