package app.akaread.util.storage

import app.akaread.data.download.CHAPTER_HASH_LENGTH
import app.akaread.data.download.CHAPTER_HASH_RESERVED_BYTES
import app.akaread.data.download.buildChapterDirName
import app.akaread.data.download.buildValidChapterDirNames
import app.akaread.data.download.chapterNameHash
import app.akaread.util.lang.Hash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiskUtilTest {
    @Test
    fun chapterNameHashIsDeterministicAndPreventsCollisions() {
        val urlA = "/manga/1/chapter-1-a"
        val urlB = "/manga/1/chapter-1-b"
        val expectedHashA = Hash.md5(urlA).take(CHAPTER_HASH_LENGTH)

        assertEquals(expectedHashA, chapterNameHash(urlA))
        assertEquals(chapterNameHash(urlA), chapterNameHash(urlA))
        assertNotEquals(chapterNameHash(urlA), chapterNameHash(urlB))

        val dirA = buildChapterDirName("Chapter 1", "Group", urlA, enableHash = true)
        val dirB = buildChapterDirName("Chapter 1", "Group", urlB, enableHash = true)
        assertEquals("Group_Chapter 1_$expectedHashA", dirA)
        assertNotEquals(dirA, dirB)

        assertEquals(
            buildChapterDirName("Chapter 1", null, urlA, enableHash = true),
            buildChapterDirName("Chapter 1", "   ", urlA, enableHash = true),
        )

        val longTitle = "話".repeat(100)
        val longHashed = buildChapterDirName(longTitle, "Group", urlA, enableHash = true)
        assertTrue(longHashed.endsWith("_$expectedHashA"))
        assertTrue("$longHashed.cbz".toByteArray(Charsets.UTF_8).size <= DiskUtil.MAX_FILE_NAME_BYTES)
        assertTrue(
            longHashed.removeSuffix("_$expectedHashA").toByteArray(Charsets.UTF_8).size <=
                DiskUtil.MAX_FILE_NAME_BYTES - CHAPTER_HASH_RESERVED_BYTES,
        )

        val validNames =
            buildValidChapterDirNames(
                chapterName = "翻訳",
                chapterScanlator = "組",
                chapterUrl = urlA,
                disallowNonAscii = true,
                enableHash = true,
            )
        assertEquals(
            buildChapterDirName("翻訳", "組", urlA, disallowNonAscii = true, enableHash = true),
            validNames.first(),
        )
        assertTrue(validNames.contains(buildChapterDirName("翻訳", "組", urlA, false, false)))
        assertTrue(validNames.contains(buildChapterDirName("翻訳", "組", urlA, false, true)))
        assertTrue(validNames.contains(buildChapterDirName("翻訳", "組", urlA, true, false)))
        assertTrue(validNames.contains(buildChapterDirName("翻訳", "組", urlA, true, true)))
        assertTrue(validNames.contains(DiskUtil.buildValidFilename("翻訳")))

        val legacyLong =
            buildValidChapterDirNames(
                chapterName = longTitle,
                chapterScanlator = "Group",
                chapterUrl = urlA,
                disallowNonAscii = false,
                enableHash = true,
            )
        assertTrue(legacyLong.contains(DiskUtil.buildValidFilename("Group_$longTitle")))

        val blankScanlatorNames =
            buildValidChapterDirNames(
                chapterName = "Chapter 1",
                chapterScanlator = null,
                chapterUrl = urlA,
                disallowNonAscii = false,
                enableHash = false,
            )
        assertTrue(blankScanlatorNames.contains("_Chapter 1"))
    }
}
