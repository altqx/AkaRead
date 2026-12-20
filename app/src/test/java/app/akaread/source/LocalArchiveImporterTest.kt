package app.akaread.source

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class LocalArchiveImporterTest {
    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun validatesSupportedArchiveNamesAndMimeTypes() {
        for (name in listOf(
            "One Piece 01.cbz",
            "Chapter 12.CBR",
            "Volume 3.cb7",
            "bundle.zip",
            "Light Novel.EPUB",
            "folder/sub/My Manga.cbz",
            "C:\\Comics\\Issue 4.cbr",
        )) {
            assertTrue("Expected supported: $name", LocalArchiveImporter.isSupportedArchiveName(name))
        }

        for (name in listOf(
            null,
            "",
            "   ",
            ".cbz",
            "archive.",
            "chapter.pdf",
            "notes.txt",
            "image.png",
            "extension.apk",
            "evil.cbz\u0000.txt",
            "..",
        )) {
            assertFalse("Expected unsupported: $name", LocalArchiveImporter.isSupportedArchiveName(name))
        }

        for (mime in listOf(
            "application/vnd.comicbook+zip",
            "application/vnd.comicbook-rar",
            "application/x-cbz",
            "application/x-cbr",
            "application/x-cb7",
            "application/epub+zip",
            "APPLICATION/VND.COMICBOOK+ZIP; charset=utf-8",
        )) {
            assertTrue("Expected supported MIME: $mime", LocalArchiveImporter.isSupportedArchiveMimeType(mime))
        }
        assertFalse(LocalArchiveImporter.isSupportedArchiveMimeType("text/plain"))
        assertFalse(LocalArchiveImporter.isSupportedArchiveMimeType("application/pdf"))
        assertFalse(LocalArchiveImporter.isSupportedArchiveMimeType(null))

        assertTrue(LocalArchiveImporter.canAcceptDragMimeTypes(emptyList()))
        assertTrue(LocalArchiveImporter.canAcceptDragMimeTypes(listOf("application/vnd.comicbook+zip")))
        assertTrue(LocalArchiveImporter.canAcceptDragMimeTypes(listOf("application/octet-stream")))
        assertTrue(LocalArchiveImporter.canAcceptDragMimeTypes(listOf("text/uri-list")))
        assertTrue(LocalArchiveImporter.canAcceptDragMimeTypes(listOf("*/*")))
        assertFalse(LocalArchiveImporter.canAcceptDragMimeTypes(listOf("text/plain")))
        assertFalse(LocalArchiveImporter.canAcceptDragMimeTypes(listOf("image/png", "text/html")))

        assertEquals(
            "One Piece Vol. 1.cbz",
            LocalArchiveImporter.resolveEffectiveFileName("One Piece Vol. 1", "application/vnd.comicbook+zip"),
        )
        assertEquals(
            "Chapter 1.zip",
            LocalArchiveImporter.resolveEffectiveFileName("Chapter 1", "application/zip"),
        )
        assertEquals(
            "Imported.epub",
            LocalArchiveImporter.resolveEffectiveFileName(null, "application/epub+zip"),
        )
        assertNull(LocalArchiveImporter.resolveEffectiveFileName("notes.txt", "application/zip"))
        assertNull(LocalArchiveImporter.resolveEffectiveFileName("notes.txt", "text/plain"))
    }

    @Test
    fun derivesSeriesFolderAndSanitizesTraversalPaths() {
        assertEquals("One Piece Vol 01", LocalArchiveImporter.deriveSeriesFolderName("One Piece Vol 01.cbz"))
        assertEquals(
            "One Piece Vol 01",
            LocalArchiveImporter.deriveSeriesFolderName("../../etc/passwd/One Piece Vol 01.cbz"),
        )
        assertEquals(
            "My_Comic__",
            LocalArchiveImporter.deriveSeriesFolderName("..\\..\\My:Comic*?.CBZ"),
        )
        assertEquals("Imported", LocalArchiveImporter.deriveSeriesFolderName("../../../...cbz"))
        assertEquals("Imported", LocalArchiveImporter.deriveSeriesFolderName(".."))

        val safeFile = LocalArchiveImporter.sanitizeArchiveFileName("../../dir/My:Comic*?.CBZ")
        assertEquals("My_Comic__.cbz", safeFile)
        assertFalse(safeFile.contains('/'))
        assertFalse(safeFile.contains('\\'))
        assertFalse(safeFile.contains(".."))
    }

    @Test
    fun copiesArchiveAtomicallyIntoLocalSourceAndCleansTempFileOnFailure() {
        val localDir = tempFolder.newFolder("local")
        val payload = "PK\u0003\u0004fake-cbz-bytes".toByteArray()

        val success =
            LocalArchiveImporter.copyStreamToLocalDir(
                localDir = localDir,
                fileName = "../../escaped/Chapter 01.CBZ",
                input = ByteArrayInputStream(payload),
            )
        assertEquals(
            LocalArchiveImporter.ImportResult.Success(
                seriesName = "Chapter 01",
                fileName = "Chapter 01.cbz",
            ),
            success,
        )

        val imported = File(localDir, "Chapter 01/Chapter 01.cbz")
        assertTrue(imported.isFile)
        assertArrayEquals(payload, imported.readBytes())
        assertTrue(imported.canonicalPath.startsWith(localDir.canonicalPath + File.separator))
        assertTrue(
            File(localDir, "Chapter 01")
                .listFiles()
                .orEmpty()
                .none { it.name.endsWith(".tmp") },
        )

        val unsupported =
            LocalArchiveImporter.copyStreamToLocalDir(
                localDir = localDir,
                fileName = "notes.txt",
                input = ByteArrayInputStream(payload),
            )
        assertTrue(unsupported is LocalArchiveImporter.ImportResult.Failure)

        val failingInput =
            object : InputStream() {
                private var reads = 0

                override fun read(): Int {
                    if (reads++ > 4) throw IOException("disk interrupted")
                    return 0x41
                }
            }
        val failure =
            LocalArchiveImporter.copyStreamToLocalDir(
                localDir = localDir,
                fileName = "Broken Series.cbz",
                input = failingInput,
            )
        assertTrue(failure is LocalArchiveImporter.ImportResult.Failure)
        val brokenDir = File(localDir, "Broken Series")
        assertFalse(File(brokenDir, "Broken Series.cbz").exists())
        assertTrue(brokenDir.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }
}
