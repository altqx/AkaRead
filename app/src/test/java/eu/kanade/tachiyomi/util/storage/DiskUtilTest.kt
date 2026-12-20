package eu.kanade.tachiyomi.util.storage

import eu.kanade.tachiyomi.data.download.CHAPTER_HASH_LENGTH
import eu.kanade.tachiyomi.data.download.CHAPTER_HASH_RESERVED_BYTES
import eu.kanade.tachiyomi.data.download.buildChapterDirName
import eu.kanade.tachiyomi.data.download.buildValidChapterDirNames
import eu.kanade.tachiyomi.data.download.chapterNameHash
import eu.kanade.tachiyomi.util.lang.Hash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiskUtilTest {
    @Test
    fun truncatesByUtf8ByteLengthWithoutSplittingCodePoints() {
        val exactCjk = "あ".repeat(100)
        val truncatedCjk = DiskUtil.buildValidFilename(exactCjk)
        assertEquals("あ".repeat(80), truncatedCjk)
        assertEquals(DiskUtil.MAX_FILE_NAME_BYTES, truncatedCjk.toByteArray(Charsets.UTF_8).size)

        val offsetCjk = DiskUtil.buildValidFilename("a" + "あ".repeat(100))
        assertEquals("a" + "あ".repeat(79), offsetCjk)
        assertEquals(238, offsetCjk.toByteArray(Charsets.UTF_8).size)
        assertFalse(offsetCjk.contains('\uFFFD'))

        val exactEmoji = DiskUtil.buildValidFilename("😀".repeat(70))
        assertEquals("😀".repeat(60), exactEmoji)
        assertEquals(DiskUtil.MAX_FILE_NAME_BYTES, exactEmoji.toByteArray(Charsets.UTF_8).size)

        val offsetEmoji = DiskUtil.buildValidFilename("a" + "😀".repeat(70))
        assertEquals("a" + "😀".repeat(59), offsetEmoji)
        assertEquals(237, offsetEmoji.toByteArray(Charsets.UTF_8).size)
        assertFalse(offsetEmoji.contains('\uFFFD'))

        assertEquals("a".repeat(240), DiskUtil.buildValidFilename("a".repeat(300)))
        assertEquals("", DiskUtil.truncateToLength("hello", 0))
        assertEquals("", DiskUtil.truncateToLength("hello", -5))
        assertEquals("ab", DiskUtil.truncateToLength("abcde", 2))
    }

    @Test
    fun replacesInvalidFatCharsAndTrimsDotsAndSpaces() {
        val invalid = "  ..a\"b*c/d:e<f>g?h\\i|j\u0000k\u001fl\u007fm..  "
        assertEquals("a_b_c_d_e_f_g_h_i_j_k_l_m", DiskUtil.buildValidFilename(invalid))
        assertEquals("(invalid)", DiskUtil.buildValidFilename(""))
        assertEquals("(invalid)", DiskUtil.buildValidFilename("   ...  "))
        assertEquals("hidden", DiskUtil.buildValidFilename(".hidden."))
    }

    @Test
    fun hexEncodesNonAsciiCodePointsUniquely() {
        val cjkA = DiskUtil.buildValidFilename("あ", disallowNonAscii = true)
        val cjkB = DiskUtil.buildValidFilename("い", disallowNonAscii = true)
        assertEquals("e38182", cjkA)
        assertEquals("e38184", cjkB)
        assertNotEquals(cjkA, cjkB)

        val emojiA = DiskUtil.buildValidFilename("a😀b", disallowNonAscii = true)
        val emojiB = DiskUtil.buildValidFilename("a🎉b", disallowNonAscii = true)
        assertEquals("af09f9880b", emojiA)
        assertEquals("af09f8e89b", emojiB)
        assertNotEquals(emojiA, emojiB)

        assertEquals("a_b_e38182", DiskUtil.buildValidFilename("a/b:あ", disallowNonAscii = true))
        val encoded = DiskUtil.buildValidFilename("翻訳グループ".repeat(20), disallowNonAscii = true)
        assertTrue(encoded.all { it.code < 0x80 })
        assertTrue(encoded.toByteArray(Charsets.UTF_8).size <= DiskUtil.MAX_FILE_NAME_BYTES)
    }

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
