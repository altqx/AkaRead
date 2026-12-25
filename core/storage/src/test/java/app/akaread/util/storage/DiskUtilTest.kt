package app.akaread.util.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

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
        assertEquals("a".repeat(238), DiskUtil.buildValidFilename("a".repeat(238) + " . " + "b".repeat(10)))
        assertEquals("a", DiskUtil.buildValidFilename("a...b", maxBytes = 4))
        assertEquals("a", DiskUtil.buildValidFilename("a   b", maxBytes = 3))
        assertEquals("(invalid)", DiskUtil.buildValidFilename("abc", maxBytes = 0))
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
    fun hashKeyForDiskMatchesReferenceMd5AcrossInputsAndThreads() {
        val inputs =
            listOf(
                "",
                "https://cdn.example.com/covers/series-1.jpg",
                "https://cdn.example.com/covers/日本語/表紙.webp?w=600&h=900",
                "a".repeat(4096),
            )
        val expected =
            inputs.associateWith { input ->
                MessageDigest
                    .getInstance("MD5")
                    .digest(input.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            }

        for ((input, hash) in expected) {
            assertEquals(hash, DiskUtil.hashKeyForDisk(input))
            assertEquals(hash, DiskUtil.hashKeyForDisk(input))
        }

        val threadCount = 8
        val startGate = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threadCount)
        try {
            val futures =
                (0 until threadCount).map { worker ->
                    pool.submit(
                        Callable {
                            startGate.await(5, TimeUnit.SECONDS)
                            for (i in 0 until 500) {
                                val input = inputs[(worker + i) % inputs.size]
                                assertEquals(expected[input], DiskUtil.hashKeyForDisk(input))
                            }
                        },
                    )
                }
            startGate.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }
}
