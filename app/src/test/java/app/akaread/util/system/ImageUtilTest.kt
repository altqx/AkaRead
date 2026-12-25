package app.akaread.util.system

import app.akaread.util.system.ImageUtil.ImageType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale

class ImageUtilTest {
    @Test
    fun findImageTypeAndAnimationCheckPreserveBufferedStreamPosition() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10) + ByteArray(64) { 1 }
        val png = buildPng(includeActl = false)
        val apng = buildPng(includeActl = true)
        val apngAfterIccp = buildPng(includeActl = true, prefixChunkSize = 9000)
        val gif87a = "GIF87a".toByteArray(Charsets.US_ASCII) + ByteArray(64) { 2 }
        val gif89a = "GIF89a".toByteArray(Charsets.US_ASCII) + ByteArray(64) { 3 }
        val staticWebpVp8 =
            "RIFF".toByteArray(Charsets.US_ASCII) +
                byteArrayOf(0x20, 0, 0, 0) +
                "WEBP".toByteArray(Charsets.US_ASCII) +
                "VP8 ".toByteArray(Charsets.US_ASCII) +
                ByteArray(64) { 4 }
        val staticWebpVp8x = buildWebpVp8x(flags = 0x10)
        val animatedWebp = buildWebpVp8x(flags = 0x02)
        val avif = buildFtyp("avif", "mif1")
        val heif = buildFtyp("heic", "mif1")
        val jxlCodestream = byteArrayOf(0xFF.toByte(), 0x0A, 0x10, 0x20, 0x30) + ByteArray(32) { 5 }
        val jxlContainer =
            byteArrayOf(
                0x00, 0x00, 0x00, 0x0C,
                'J'.code.toByte(), 'X'.code.toByte(), 'L'.code.toByte(), ' '.code.toByte(),
                0x0D, 0x0A, 0x87.toByte(), 0x0A,
            ) + ByteArray(32) { 6 }

        val cases =
            listOf(
                TestCase("jpeg", jpeg, ImageType.JPEG, expectedAnimated = false),
                TestCase("png", png, ImageType.PNG, expectedAnimated = false),
                TestCase("apng", apng, ImageType.PNG, expectedAnimated = true),
                TestCase("apng-after-large-chunk", apngAfterIccp, ImageType.PNG, expectedAnimated = true),
                TestCase("gif87a", gif87a, ImageType.GIF, expectedAnimated = true),
                TestCase("gif89a", gif89a, ImageType.GIF, expectedAnimated = true),
                TestCase("webp-vp8", staticWebpVp8, ImageType.WEBP, expectedAnimated = false),
                TestCase("webp-vp8x-static", staticWebpVp8x, ImageType.WEBP, expectedAnimated = false),
                TestCase("webp-vp8x-animated", animatedWebp, ImageType.WEBP, expectedAnimated = true),
                TestCase("avif", avif, ImageType.AVIF, expectedAnimated = false),
                TestCase("heif", heif, ImageType.HEIF, expectedAnimated = false),
                TestCase("jxl-codestream", jxlCodestream, ImageType.JXL, expectedAnimated = false),
                TestCase("jxl-container", jxlContainer, ImageType.JXL, expectedAnimated = false),
            )

        for (case in cases) {
            val stream = BufferedInputStream(ByteArrayInputStream(case.bytes), 16)
            assertEquals(case.name, case.expectedType, ImageUtil.findImageType(stream))
            assertEquals(case.name, case.expectedAnimated, ImageUtil.isAnimatedAndSupported(stream, sdkInt = 28))
            assertArrayEquals("${case.name} stream mutated", case.bytes, stream.readBytes())
        }

        val webpPrePie = BufferedInputStream(ByteArrayInputStream(animatedWebp), 16)
        assertFalse(ImageUtil.isAnimatedAndSupported(webpPrePie, sdkInt = 27))
        assertArrayEquals(animatedWebp, webpPrePie.readBytes())

        assertTrue(ImageUtil.isAnimatedAndSupported(BufferedInputStream(ByteArrayInputStream(animatedWebp)), sdkInt = 28))
        assertNull(ImageUtil.findImageType(BufferedInputStream(ByteArrayInputStream(byteArrayOf(0x01, 0x02)))))
        assertNull(ImageUtil.findImageType(BufferedInputStream(ByteArrayInputStream(ByteArray(0)))))

        val previousLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale("ar", "EG"))
            assertEquals("001__001.jpg", ImageUtil.splitImageFileName("001", 0))
            assertEquals("012__010.jpg", ImageUtil.splitImageFileName("012", 9))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun isImageUsesExtensionFastPathWithoutOpeningStreamAndFallsBackForUnknownOrExtensionless() {
        var streamOpens = 0
        val countingNonImageStream = {
            streamOpens++
            ByteArrayInputStream("not an image".toByteArray())
        }

        val fastPathNames =
            listOf(
                "001.jpg",
                "002.JPEG",
                "vol1/003.png",
                "vol1\\004.GIF",
                "005.webp",
                "006.AVIF",
                "007.jxl",
                "008.heif",
                "009.HEIC",
            )
        for (name in fastPathNames) {
            assertTrue("Expected fast-path match for $name", ImageUtil.isImage(name, countingNonImageStream))
        }
        assertFalse(ImageUtil.isImage("ComicInfo.xml", countingNonImageStream))
        assertFalse(ImageUtil.isImage("readme.txt", countingNonImageStream))
        assertEquals("Known extensions must not open streams", 0, streamOpens)

        val avifBytes = buildFtyp("avif", "mif1")
        val jxlBytes = byteArrayOf(0xFF.toByte(), 0x0A, 0x10, 0x20, 0x30) + ByteArray(16)
        assertTrue(
            ImageUtil.isImage("page_without_ext") {
                streamOpens++
                ByteArrayInputStream(avifBytes)
            },
        )
        assertTrue(
            ImageUtil.isImage("dir.jpg/extensionless") {
                streamOpens++
                ByteArrayInputStream(jxlBytes)
            },
        )
        assertTrue(
            ImageUtil.isImage("page.unknownbin") {
                streamOpens++
                ByteArrayInputStream(avifBytes)
            },
        )
        assertFalse(ImageUtil.isImage("page_without_ext", countingNonImageStream))
        assertFalse(ImageUtil.isImage("page.", countingNonImageStream))
        assertEquals(5, streamOpens)
    }

    private data class TestCase(
        val name: String,
        val bytes: ByteArray,
        val expectedType: ImageType,
        val expectedAnimated: Boolean,
    )

    private fun buildWebpVp8x(flags: Int): ByteArray =
        "RIFF".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0x20, 0, 0, 0) +
            "WEBP".toByteArray(Charsets.US_ASCII) +
            "VP8X".toByteArray(Charsets.US_ASCII) +
            byteArrayOf(0x0A, 0, 0, 0, flags.toByte(), 0, 0, 0) +
            ByteArray(32) { 7 }

    private fun buildFtyp(
        majorBrand: String,
        compatibleBrand: String,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ByteBuffer.allocate(4).putInt(20).array())
        out.write("ftyp".toByteArray(Charsets.US_ASCII))
        out.write(majorBrand.toByteArray(Charsets.US_ASCII))
        out.write(byteArrayOf(0, 0, 0, 0))
        out.write(compatibleBrand.toByteArray(Charsets.US_ASCII))
        out.write(ByteArray(32) { 8 })
        return out.toByteArray()
    }

    private fun buildPng(
        includeActl: Boolean,
        prefixChunkSize: Int = 0,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        out.writeChunk("IHDR", ByteArray(13))
        if (prefixChunkSize > 0) {
            out.writeChunk("iCCP", ByteArray(prefixChunkSize))
        }
        if (includeActl) {
            out.writeChunk("acTL", ByteArray(8))
        }
        out.writeChunk("IDAT", ByteArray(16) { 9 })
        out.writeChunk("IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeChunk(
        type: String,
        data: ByteArray,
    ) {
        write(ByteBuffer.allocate(4).putInt(data.size).array())
        write(type.toByteArray(Charsets.US_ASCII))
        write(data)
        write(ByteArray(4))
    }
}
