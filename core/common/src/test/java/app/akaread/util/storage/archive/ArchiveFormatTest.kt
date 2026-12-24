package app.akaread.util.storage.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchiveFormatTest {
    @Test
    fun `supported archive extensions and filenames are classified accurately`() {
        val supported = listOf("zip", "cbz", "rar", "cbr", "7z", "cb7", "tar", "cbt")
        for (ext in supported) {
            assertTrue(ext, ArchiveFormat.isSupportedArchiveExtension(ext))
            assertTrue(ext.uppercase(), ArchiveFormat.isSupportedArchiveExtension(ext.uppercase()))
            assertTrue("chapter.$ext", ArchiveFormat.isSupportedArchiveFile("chapter.$ext"))
            assertTrue("local.$ext", ArchiveFormat.isSupportedLocalChapterExtension(ext))
        }

        assertFalse(ArchiveFormat.isSupportedArchiveExtension("epub"))
        assertTrue(ArchiveFormat.isEpubExtension("EPUB"))
        assertTrue(ArchiveFormat.isSupportedLocalChapterExtension("epub"))

        assertFalse(ArchiveFormat.isSupportedArchiveExtension("pdf"))
        assertTrue(ArchiveFormat.isPdfExtension("PDF"))
        assertTrue(ArchiveFormat.isSupportedLocalChapterExtension("pdf"))

        val unsupported = listOf("txt", "jpg", "gz", "", null)
        for (ext in unsupported) {
            assertFalse(ext.toString(), ArchiveFormat.isSupportedArchiveExtension(ext))
            assertFalse(ext.toString(), ArchiveFormat.isSupportedLocalChapterExtension(ext))
        }
    }

    @Test
    fun `extensionOf handles paths dotfiles trailing dots and compound names`() {
        assertEquals("cb7", ArchiveFormat.extensionOf("vol.01.CB7"))
        assertEquals("tar", ArchiveFormat.extensionOf("series/chapter 1.tar"))
        assertEquals("cbr", ArchiveFormat.extensionOf("series\\chapter 1.cbr"))
        assertEquals("", ArchiveFormat.extensionOf("dir.cbz/chapter1"))
        assertEquals("", ArchiveFormat.extensionOf(".cbz"))
        assertEquals("", ArchiveFormat.extensionOf("chapter."))
        assertEquals("", ArchiveFormat.extensionOf("chapter"))
        assertFalse(ArchiveFormat.isSupportedArchiveFile(".cbz"))
        assertFalse(ArchiveFormat.isSupportedArchiveFile("dir.zip/noext"))
    }

    @Test
    fun `findComicInfoEntry matches root and nested posix or windows paths and skips directories`() {
        val entries =
            sequenceOf(
                ArchiveEntry("ComicInfo.xml/", isFile = false),
                ArchiveEntry("001.jpg", isFile = true),
                ArchiveEntry("sub\\folder\\comicinfo.xml", isFile = true),
                ArchiveEntry("sub/folder/ComicInfo.xml", isFile = true),
            )
        assertEquals("sub\\folder\\comicinfo.xml", ArchiveFormat.findComicInfoEntry(entries)?.name)

        val posixNested =
            sequenceOf(
                ArchiveEntry("ch1/ComicInfo.xml", isFile = true),
                ArchiveEntry("ch1/001.png", isFile = true),
            )
        assertEquals("ch1/ComicInfo.xml", ArchiveFormat.findComicInfoEntry(posixNested)?.name)

        val withoutComicInfo =
            sequenceOf(
                ArchiveEntry("ComicInfo.xml", isFile = false),
                ArchiveEntry("not_ComicInfo.xml", isFile = true),
                ArchiveEntry("001.webp", isFile = true),
            )
        assertNull(ArchiveFormat.findComicInfoEntry(withoutComicInfo))
    }
}
