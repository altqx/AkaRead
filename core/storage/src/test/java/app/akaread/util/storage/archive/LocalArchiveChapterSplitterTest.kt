package app.akaread.util.storage.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalArchiveChapterSplitterTest {
    @Test
    fun splitsTankobonWithDisjointChapterFoldersAtRootOrInsideVolumeWrapper() {
        val rootChapters =
            sequenceOf(
                ArchiveEntry("Chapter 002/001.jpg", isFile = true),
                ArchiveEntry("Chapter 001/001.jpg", isFile = true),
                ArchiveEntry("Chapter 001/002.jpg", isFile = true),
                ArchiveEntry("ComicInfo.xml", isFile = true),
                ArchiveEntry("__MACOSX/Chapter 001/._001.jpg", isFile = true),
            )
        val rootResult = LocalArchiveChapterSplitter.analyze(rootChapters)
        assertTrue(rootResult is LocalArchiveSplitResult.SplitChapters)
        val rootFolders = (rootResult as LocalArchiveSplitResult.SplitChapters).folders
        assertEquals(listOf("Chapter 001", "Chapter 002"), rootFolders.map { it.normalizedPath })
        assertEquals(listOf("Chapter 001", "Chapter 002"), rootFolders.map { it.displayName })

        val wrappedVolume =
            sequenceOf(
                ArchiveEntry("Volume 01/Ch 001/001.png", isFile = true),
                ArchiveEntry("Volume 01/Ch 002/001.png", isFile = true),
                ArchiveEntry("Volume 01/Ch 003/001.webp", isFile = true),
            )
        val wrappedResult = LocalArchiveChapterSplitter.analyze(wrappedVolume)
        assertTrue(wrappedResult is LocalArchiveSplitResult.SplitChapters)
        val wrappedFolders = (wrappedResult as LocalArchiveSplitResult.SplitChapters).folders
        assertEquals(
            listOf("Volume 01/Ch 001", "Volume 01/Ch 002", "Volume 01/Ch 003"),
            wrappedFolders.map { it.normalizedPath },
        )
        assertEquals(listOf("Ch 001", "Ch 002", "Ch 003"), wrappedFolders.map { it.displayName })
    }

    @Test
    fun keepsSingleChapterForFlatSingleFolderLooseCoverOrNestedImages() {
        val flat =
            sequenceOf(
                ArchiveEntry("001.jpg", isFile = true),
                ArchiveEntry("002.jpg", isFile = true),
            )
        assertEquals(LocalArchiveSplitResult.SingleChapter, LocalArchiveChapterSplitter.analyze(flat))

        val singleFolder =
            sequenceOf(
                ArchiveEntry("Ch 001/001.jpg", isFile = true),
                ArchiveEntry("Ch 001/002.jpg", isFile = true),
            )
        assertEquals(LocalArchiveSplitResult.SingleChapter, LocalArchiveChapterSplitter.analyze(singleFolder))

        val looseCoverNextToFolders =
            sequenceOf(
                ArchiveEntry("cover.jpg", isFile = true),
                ArchiveEntry("Ch 001/001.jpg", isFile = true),
                ArchiveEntry("Ch 002/001.jpg", isFile = true),
            )
        assertEquals(LocalArchiveSplitResult.SingleChapter, LocalArchiveChapterSplitter.analyze(looseCoverNextToFolders))

        val parentFolderAlsoHoldingImage =
            sequenceOf(
                ArchiveEntry("Vol 01/cover.jpg", isFile = true),
                ArchiveEntry("Vol 01/Ch 001/001.jpg", isFile = true),
                ArchiveEntry("Vol 01/Ch 002/001.jpg", isFile = true),
            )
        assertEquals(LocalArchiveSplitResult.SingleChapter, LocalArchiveChapterSplitter.analyze(parentFolderAlsoHoldingImage))
    }

    @Test
    fun rejectsTraversalEntriesAndMatchesOnlyDirectChildren() {
        assertNull(LocalArchiveChapterSplitter.normalizeEntryPath("../evil/001.jpg"))
        assertNull(LocalArchiveChapterSplitter.normalizeEntryPath("Ch 01/../../secret.jpg"))
        assertNull(LocalArchiveChapterSplitter.normalizeEntryPath("C:/Windows/001.jpg"))
        assertNull(LocalArchiveChapterSplitter.normalizeEntryPath("Ch 01/001\u0000.jpg"))

        assertTrue(LocalArchiveChapterSplitter.matchesFolderDirectChild("Vol 01/Ch 01/001.jpg", "Vol 01/Ch 01"))
        assertFalse(LocalArchiveChapterSplitter.matchesFolderDirectChild("Vol 01/Ch 01/Sub/001.jpg", "Vol 01/Ch 01"))
        assertFalse(LocalArchiveChapterSplitter.matchesFolderDirectChild("Vol 01/Ch 010/001.jpg", "Vol 01/Ch 01"))
    }
}
