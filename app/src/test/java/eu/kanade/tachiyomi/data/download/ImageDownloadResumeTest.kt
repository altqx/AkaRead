package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.runBlocking
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileOutputStream
import java.nio.file.Files
import kotlin.coroutines.Continuation

class ImageDownloadResumeTest {
    private val imageUrl = "https://cdn.example/chapter/001.jpg"
    private val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
    private val fullPayload = jpegHeader + "0123456789abcdefghijklmnopqrstuvwxyz".toByteArray()

    @Test
    fun httpSourceBuildsRangeHeaderAndPreservesExtensionOverrides() =
        runBlocking {
            val legacyMethod = HttpSource::class.java.getMethod("getImage", Page::class.java, Continuation::class.java)
            assertEquals(HttpSource::class.java, legacyMethod.declaringClass)

            val seenRanges = mutableListOf<String?>()
            val testClient =
                OkHttpClient
                    .Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        seenRanges += request.header("Range")
                        response(request, 200, fullPayload)
                    }.build()

            val standardSource = testSource(testClient)
            val page = Page(0, imageUrl = imageUrl)
            standardSource.getImage(page, 0L).close()
            standardSource.getImage(page, 12L).close()

            val customRangeSource =
                testSource(
                    testClient,
                    customHeaders = Headers.headersOf("Range", "bytes=3-9"),
                )
            customRangeSource.getImage(page, 12L).close()

            var customOverrideCalls = 0
            val overrideSource =
                object : HttpSource() {
                    override val name = "Override"
                    override val baseUrl = "https://cdn.example"
                    override val lang = "en"
                    override val supportsLatest = false
                    override val client = testClient

                    override fun imageRequest(page: Page): Request = GET(page.imageUrl!!, Headers.Builder().build())

                    override suspend fun getImage(page: Page): Response {
                        customOverrideCalls++
                        return response(imageRequest(page), 200, fullPayload)
                    }
                }
            overrideSource.getImage(page, 12L).close()

            assertEquals(listOf(null, "bytes=12-", "bytes=3-9"), seenRanges)
            assertEquals(1, customOverrideCalls)
        }

    @Test
    fun resumesPartialDownloadOn206AndOverwritesOn200() =
        runBlocking {
            val tempDir = Files.createTempDirectory("resume-206-200").toFile()
            try {
                val partialFile = tempDir.resolve("001.tmp")
                val split = 10
                partialFile.writeBytes(fullPayload.copyOfRange(0, split))

                val rangeHeaders206 = mutableListOf<String?>()
                val source206 =
                    testSource(
                        OkHttpClient
                            .Builder()
                            .addInterceptor { chain ->
                                val req = chain.request()
                                rangeHeaders206 += req.header("Range")
                                response(
                                    req,
                                    206,
                                    fullPayload.copyOfRange(split, fullPayload.size),
                                    contentRange = "bytes $split-${fullPayload.lastIndex}/${fullPayload.size}",
                                )
                            }.build(),
                    )
                var resets206 = 0
                val ext206 =
                    fetchAndWriteResumableImage(
                        existingSize = { partialFile.takeIf { it.exists() }?.length() ?: 0L },
                        openOutput = { append -> FileOutputStream(partialFile, append) },
                        deleteTemp = { partialFile.delete() },
                        resetTemp = {
                            resets206++
                            partialFile.delete()
                        },
                        fetch = { size -> source206.getImage(Page(0, imageUrl = imageUrl), size) },
                        hasValidImageHeader = { partialFile.readBytes().startsWithJpegHeader() },
                        getExtension = { "jpg" },
                    )
                assertEquals("jpg", ext206)
                assertEquals(listOf("bytes=$split-"), rangeHeaders206)
                assertEquals(0, resets206)
                assertArrayEquals(fullPayload, partialFile.readBytes())

                val staleLongData = ByteArray(fullPayload.size + 64) { 0x5A }
                partialFile.writeBytes(staleLongData)

                val rangeHeaders200 = mutableListOf<String?>()
                val source200 =
                    testSource(
                        OkHttpClient
                            .Builder()
                            .addInterceptor { chain ->
                                val req = chain.request()
                                rangeHeaders200 += req.header("Range")
                                response(req, 200, fullPayload)
                            }.build(),
                    )
                var resets200 = 0
                fetchAndWriteResumableImage(
                    existingSize = { partialFile.takeIf { it.exists() }?.length() ?: 0L },
                    openOutput = { append -> FileOutputStream(partialFile, append) },
                    deleteTemp = { partialFile.delete() },
                    resetTemp = {
                        resets200++
                        partialFile.delete()
                    },
                    fetch = { size -> source200.getImage(Page(0, imageUrl = imageUrl), size) },
                    hasValidImageHeader = { partialFile.readBytes().startsWithJpegHeader() },
                    getExtension = { "jpg" },
                )
                assertEquals(listOf("bytes=${staleLongData.size}-"), rangeHeaders200)
                assertEquals(1, resets200)
                assertArrayEquals(fullPayload, partialFile.readBytes())
            } finally {
                tempDir.deleteRecursively()
            }
        }

    @Test
    fun recoversFrom416MismatchedContentRangeAndCorruptResume() =
        runBlocking {
            assertTrue(isMatchingContentRange(null, 512L))
            assertTrue(isMatchingContentRange("   ", 512L))
            assertTrue(isMatchingContentRange("bytes 512-1023/1024", 512L))
            assertTrue(isMatchingContentRange("BYTES 512-1023/*", 512L))
            assertFalse(isMatchingContentRange("bytes 0-1023/1024", 512L))
            assertFalse(isMatchingContentRange("bytes */1024", 512L))
            assertFalse(isMatchingContentRange("items 512-1023/1024", 512L))

            val tempDir = Files.createTempDirectory("resume-recovery").toFile()
            try {
                val file416 = tempDir.resolve("416.tmp")
                file416.writeBytes(ByteArray(fullPayload.size + 16) { 0x01 })
                val ranges416 = mutableListOf<String?>()
                var deletes416 = 0
                val source416 =
                    testSource(
                        OkHttpClient
                            .Builder()
                            .addInterceptor { chain ->
                                val req = chain.request()
                                ranges416 += req.header("Range")
                                if (req.header("Range") != null) {
                                    response(req, 416, ByteArray(0), contentRange = "bytes */${fullPayload.size}")
                                } else {
                                    response(req, 200, fullPayload)
                                }
                            }.build(),
                    )
                fetchAndWriteResumableImage(
                    existingSize = { file416.takeIf { it.exists() }?.length() ?: 0L },
                    openOutput = { append -> FileOutputStream(file416, append) },
                    deleteTemp = {
                        deletes416++
                        file416.delete()
                    },
                    resetTemp = { file416.delete() },
                    fetch = { size -> source416.getImage(Page(0, imageUrl = imageUrl), size) },
                    hasValidImageHeader = { file416.readBytes().startsWithJpegHeader() },
                    getExtension = { "jpg" },
                )
                assertEquals(listOf("bytes=${fullPayload.size + 16}-", null), ranges416)
                assertEquals(1, deletes416)
                assertArrayEquals(fullPayload, file416.readBytes())

                val fileMismatch = tempDir.resolve("mismatch.tmp")
                fileMismatch.writeBytes(fullPayload.copyOfRange(0, 8))
                val rangesMismatch = mutableListOf<String?>()
                var deletesMismatch = 0
                val sourceMismatch =
                    testSource(
                        OkHttpClient
                            .Builder()
                            .addInterceptor { chain ->
                                val req = chain.request()
                                rangesMismatch += req.header("Range")
                                if (req.header("Range") != null) {
                                    response(req, 206, fullPayload, contentRange = "bytes 0-${fullPayload.lastIndex}/${fullPayload.size}")
                                } else {
                                    response(req, 200, fullPayload)
                                }
                            }.build(),
                    )
                fetchAndWriteResumableImage(
                    existingSize = { fileMismatch.takeIf { it.exists() }?.length() ?: 0L },
                    openOutput = { append -> FileOutputStream(fileMismatch, append) },
                    deleteTemp = {
                        deletesMismatch++
                        fileMismatch.delete()
                    },
                    resetTemp = { fileMismatch.delete() },
                    fetch = { size -> sourceMismatch.getImage(Page(0, imageUrl = imageUrl), size) },
                    hasValidImageHeader = { fileMismatch.readBytes().startsWithJpegHeader() },
                    getExtension = { "jpg" },
                )
                assertEquals(listOf("bytes=8-", null), rangesMismatch)
                assertEquals(1, deletesMismatch)
                assertArrayEquals(fullPayload, fileMismatch.readBytes())

                val fileCorrupt = tempDir.resolve("corrupt.tmp")
                fileCorrupt.writeBytes("corrupted!".toByteArray())
                val rangesCorrupt = mutableListOf<String?>()
                var deletesCorrupt = 0
                val sourceCorrupt =
                    testSource(
                        OkHttpClient
                            .Builder()
                            .addInterceptor { chain ->
                                val req = chain.request()
                                rangesCorrupt += req.header("Range")
                                if (req.header("Range") != null) {
                                    response(
                                        req,
                                        206,
                                        fullPayload.copyOfRange(10, fullPayload.size),
                                        contentRange = "bytes 10-${fullPayload.lastIndex}/${fullPayload.size}",
                                    )
                                } else {
                                    response(req, 200, fullPayload)
                                }
                            }.build(),
                    )
                fetchAndWriteResumableImage(
                    existingSize = { fileCorrupt.takeIf { it.exists() }?.length() ?: 0L },
                    openOutput = { append -> FileOutputStream(fileCorrupt, append) },
                    deleteTemp = {
                        deletesCorrupt++
                        fileCorrupt.delete()
                    },
                    resetTemp = { fileCorrupt.delete() },
                    fetch = { size -> sourceCorrupt.getImage(Page(0, imageUrl = imageUrl), size) },
                    hasValidImageHeader = { fileCorrupt.readBytes().startsWithJpegHeader() },
                    getExtension = { "jpg" },
                )
                assertEquals(listOf("bytes=10-", null), rangesCorrupt)
                assertEquals(1, deletesCorrupt)
                assertArrayEquals(fullPayload, fileCorrupt.readBytes())

                val filePersistent416 = tempDir.resolve("always416.tmp")
                filePersistent416.writeBytes(ByteArray(12))
                var requestsPersistent416 = 0
                val sourcePersistent416 =
                    testSource(
                        OkHttpClient
                            .Builder()
                            .addInterceptor { chain ->
                                requestsPersistent416++
                                response(chain.request(), 416, ByteArray(0))
                            }.build(),
                    )
                val thrown =
                    assertThrows(HttpException::class.java) {
                        runBlocking {
                            fetchAndWriteResumableImage(
                                existingSize = { filePersistent416.takeIf { it.exists() }?.length() ?: 0L },
                                openOutput = { append -> FileOutputStream(filePersistent416, append) },
                                deleteTemp = { filePersistent416.delete() },
                                resetTemp = { filePersistent416.delete() },
                                fetch = { size -> sourcePersistent416.getImage(Page(0, imageUrl = imageUrl), size) },
                                hasValidImageHeader = { false },
                                getExtension = { "jpg" },
                            )
                        }
                    }
                assertEquals(416, thrown.code)
                assertEquals(2, requestsPersistent416)
                assertFalse(filePersistent416.exists())
            } finally {
                tempDir.deleteRecursively()
            }
        }

    private fun testSource(
        testClient: OkHttpClient,
        customHeaders: Headers = Headers.Builder().build(),
    ): HttpSource =
        object : HttpSource() {
            override val name = "Test"
            override val baseUrl = "https://cdn.example"
            override val lang = "en"
            override val supportsLatest = false
            override val client = testClient

            override fun imageRequest(page: Page): Request = GET(page.imageUrl!!, customHeaders)
        }

    private fun response(
        request: Request,
        code: Int,
        body: ByteArray,
        contentRange: String? = null,
    ): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(
                when (code) {
                    200 -> "OK"
                    206 -> "Partial Content"
                    416 -> "Range Not Satisfiable"
                    else -> "Status $code"
                },
            ).apply {
                if (contentRange != null) {
                    header("Content-Range", contentRange)
                }
            }.body(body.toResponseBody("image/jpeg".toMediaType()))
            .build()

    private fun ByteArray.startsWithJpegHeader(): Boolean =
        size >= jpegHeader.size && copyOfRange(0, jpegHeader.size).contentEquals(jpegHeader)
}
