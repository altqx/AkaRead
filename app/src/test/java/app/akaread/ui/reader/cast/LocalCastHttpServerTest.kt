package app.akaread.ui.reader.cast

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.Socket

class LocalCastHttpServerTest {
    @Test
    fun enforcesTokenAuthOriginHostConfinementAndMemoryOnlyPageServing() {
        val pageBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x01, 0x02, 0x03)
        val state =
            MutableStateFlow(
                CastSessionState(
                    mode = CastMode.WEB_RECEIVER,
                    seriesTitle = "Yotsubato",
                    chapterName = "Ch. 1",
                    chapterId = 42L,
                    pageIndex = 0,
                    totalPages = 3,
                    version = 1L,
                ),
            )
        val receivedCommands = mutableListOf<CastRemoteCommand>()
        val server =
            LocalCastHttpServer(
                stateFlow = state,
                pageLoader = { chapterId, pageIndex ->
                    if (chapterId == 42L && pageIndex == 0) {
                        CastPagePayload("image/png", pageBytes)
                    } else {
                        null
                    }
                },
                onCommand = { receivedCommands.add(it) },
                bindAddress = InetAddress.getByName("127.0.0.1"),
                preferredPort = 0,
                sessionToken = "fixed-csprng-test-token",
            )

        val port = server.start()
        try {
            val host = "127.0.0.1:$port"

            assertEquals(401, rawHttp(port, "GET / HTTP/1.1\r\nHost: $host\r\n\r\n").status)
            assertEquals(401, rawHttp(port, "GET /api/state HTTP/1.1\r\nHost: $host\r\n\r\n").status)
            assertEquals(401, rawHttp(port, "GET /api/page/42/0 HTTP/1.1\r\nHost: $host\r\n\r\n").status)
            assertEquals(401, rawHttp(port, "POST /api/control?action=next_page HTTP/1.1\r\nHost: $host\r\n\r\n").status)

            val pairResp = rawHttp(port, "GET /?t=fixed-csprng-test-token HTTP/1.1\r\nHost: $host\r\n\r\n")
            assertEquals(302, pairResp.status)
            assertEquals("/", pairResp.headers["location"])
            assertTrue(pairResp.headers["set-cookie"].orEmpty().contains("HttpOnly"))
            assertTrue(pairResp.headers["set-cookie"].orEmpty().contains("SameSite=Strict"))

            assertEquals(
                403,
                rawHttp(
                    port,
                    "GET /api/state HTTP/1.1\r\nHost: $host\r\nOrigin: https://evil.example\r\nX-Cast-Token: fixed-csprng-test-token\r\n\r\n",
                ).status,
            )
            assertEquals(
                403,
                rawHttp(
                    port,
                    "GET /api/state HTTP/1.1\r\nHost: evil.example:$port\r\nX-Cast-Token: fixed-csprng-test-token\r\n\r\n",
                ).status,
            )

            val pageResp =
                rawHttp(
                    port,
                    "GET /api/page/42/0 HTTP/1.1\r\nHost: $host\r\nCookie: aka_cast=fixed-csprng-test-token\r\n\r\n",
                )
            assertEquals(200, pageResp.status)
            assertEquals("image/png", pageResp.headers["content-type"])
            assertTrue(pageResp.headers["cache-control"].orEmpty().contains("no-store"))
            assertEquals("DENY", pageResp.headers["x-frame-options"])
            assertEquals("nosniff", pageResp.headers["x-content-type-options"])
            assertArrayEquals(pageBytes, pageResp.body)

            assertEquals(
                404,
                rawHttp(port, "GET /api/page/999/0 HTTP/1.1\r\nHost: $host\r\nX-Cast-Token: fixed-csprng-test-token\r\n\r\n").status,
            )
            assertEquals(
                404,
                rawHttp(port, "GET /api/page/42/99 HTTP/1.1\r\nHost: $host\r\nX-Cast-Token: fixed-csprng-test-token\r\n\r\n").status,
            )
            assertEquals(
                400,
                rawHttp(
                    port,
                    "GET /api/page/../../etc/passwd HTTP/1.1\r\nHost: $host\r\nX-Cast-Token: fixed-csprng-test-token\r\n\r\n",
                ).status,
            )

            val ctrlResp =
                rawHttp(
                    port,
                    "POST /api/control?action=next_page HTTP/1.1\r\nHost: $host\r\nX-Cast-Token: fixed-csprng-test-token\r\nContent-Length: 0\r\n\r\n",
                )
            assertEquals(200, ctrlResp.status)
            assertEquals(listOf(CastRemoteCommand.NEXT_PAGE), receivedCommands)
        } finally {
            server.close()
        }
    }

    private data class RawHttpResponse(
        val status: Int,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private fun rawHttp(
        port: Int,
        rawRequest: String,
    ): RawHttpResponse {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().write(rawRequest.toByteArray(Charsets.ISO_8859_1))
            socket.getOutputStream().flush()
            val all = BufferedInputStream(socket.getInputStream()).readBytes()
            val sep = findHeaderSeparator(all)
            val headerText = String(all, 0, sep, Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val status = lines[0].split(' ')[1].toInt()
            val headers =
                lines
                    .drop(1)
                    .mapNotNull { line ->
                        val idx = line.indexOf(':')
                        if (idx <= 0) null else line.substring(0, idx).trim().lowercase() to line.substring(idx + 1).trim()
                    }.toMap()
            val body = ByteArrayOutputStream().apply { write(all, sep + 4, all.size - sep - 4) }.toByteArray()
            return RawHttpResponse(status, headers, body)
        }
    }

    private fun findHeaderSeparator(bytes: ByteArray): Int {
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == '\r'.code.toByte() &&
                bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() &&
                bytes[i + 3] == '\n'.code.toByte()
            ) {
                return i
            }
        }
        return bytes.size
    }
}
