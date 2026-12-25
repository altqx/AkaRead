package app.akaread.network.proxy

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator

class LocalProxyRelayTest {
    @Test
    fun rejectsUnauthenticatedOrWrongTokenClientsWith407() {
        val relay = LocalProxyRelay(routeResolver = { ResolvedProxy.DIRECT })
        try {
            val port = relay.ensureStarted()
            Socket(LocalProxyRelay.LOOPBACK_HOST, port).use { socket ->
                socket.soTimeout = 5_000
                socket.getOutputStream().write("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\n\r\n".toByteArray())
                socket.getOutputStream().flush()
                val response = socket.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
                assertTrue(response.startsWith("HTTP/1.1 407 Proxy Authentication Required"))
                assertTrue(response.contains("Proxy-Authenticate: Basic realm=\"${LocalProxyRelay.RELAY_REALM}\""))
            }

            Socket(LocalProxyRelay.LOOPBACK_HOST, port).use { socket ->
                socket.soTimeout = 5_000
                val badAuth = "Basic d3Jvbmc6dG9rZW4="
                socket
                    .getOutputStream()
                    .write("CONNECT example.com:443 HTTP/1.1\r\nHost: example.com:443\r\nProxy-Authorization: $badAuth\r\n\r\n".toByteArray())
                socket.getOutputStream().flush()
                val response = socket.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
                assertTrue(response.startsWith("HTTP/1.1 407 Proxy Authentication Required"))
            }
        } finally {
            relay.stop()
        }
        assertFalse(relay.isRunning)
    }

    @Test
    fun authenticatedConnectTunnelsThroughSocks5WithRemoteDomainNameAndRfc1929Auth() {
        val echoServer = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val echoThread =
            Thread {
                try {
                    echoServer.accept().use { s ->
                        val data = s.getInputStream().readBytes()
                        s.getOutputStream().write("ECHO:".toByteArray() + data)
                        s.getOutputStream().flush()
                    }
                } catch (_: Exception) {
                }
            }.apply { start() }

        val capturedAtyp = AtomicReference<Int>()
        val capturedDomain = AtomicReference<String>()
        val capturedPort = AtomicReference<Int>()
        val capturedUser = AtomicReference<String>()
        val capturedPass = AtomicReference<String>()
        val handshakeDone = CountDownLatch(1)

        val socksServer = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val socksThread =
            Thread {
                try {
                    socksServer.accept().use { client ->
                        val input = client.getInputStream()
                        val output = client.getOutputStream()
                        val ver = input.read()
                        val nMethods = input.read()
                        val methods = readExact(input, nMethods)
                        assertEquals(0x05, ver)
                        assertTrue(methods.contains(0x02.toByte()))
                        output.write(byteArrayOf(0x05, 0x02))
                        output.flush()

                        val authVer = input.read()
                        val uLen = input.read()
                        val user = String(readExact(input, uLen), Charsets.UTF_8)
                        val pLen = input.read()
                        val pass = String(readExact(input, pLen), Charsets.UTF_8)
                        assertEquals(0x01, authVer)
                        capturedUser.set(user)
                        capturedPass.set(pass)
                        output.write(byteArrayOf(0x01, 0x00))
                        output.flush()

                        val reqHead = readExact(input, 4)
                        assertEquals(0x05, reqHead[0].toInt() and 0xFF)
                        assertEquals(0x01, reqHead[1].toInt() and 0xFF)
                        val atyp = reqHead[3].toInt() and 0xFF
                        capturedAtyp.set(atyp)
                        assertEquals(0x03, atyp)
                        val domainLen = input.read()
                        capturedDomain.set(String(readExact(input, domainLen), Charsets.US_ASCII))
                        val portBytes = readExact(input, 2)
                        capturedPort.set(((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF))
                        handshakeDone.countDown()

                        // Connect to our local echo server instead of DNS-resolving the fake domain.
                        Socket(InetAddress.getLoopbackAddress(), echoServer.localPort).use { upstream ->
                            output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                            output.flush()
                            val t =
                                Thread {
                                    try {
                                        input.copyTo(upstream.getOutputStream())
                                        upstream.shutdownOutput()
                                    } catch (_: Exception) {
                                    }
                                }.apply { start() }
                            upstream.getInputStream().copyTo(output)
                            output.flush()
                            t.join(5_000)
                        }
                    }
                } catch (_: Exception) {
                }
            }.apply { start() }

        val socksRoute =
            ResolvedProxy(
                endpoint = ProxyEndpoint(ProxyType.SOCKS5, LocalProxyRelay.LOOPBACK_HOST, socksServer.localPort),
                credentials = ProxyCredentials("manga-user", "s3cr3t-pass"),
            )
        val relay =
            LocalProxyRelay(
                routeResolver = { host ->
                    if (host == "blocked.source.example") socksRoute else ResolvedProxy.DIRECT
                },
            )

        try {
            val relayPort = relay.ensureStarted()
            Socket(LocalProxyRelay.LOOPBACK_HOST, relayPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val req =
                    "CONNECT blocked.source.example:8443 HTTP/1.1\r\n" +
                        "Host: blocked.source.example:8443\r\n" +
                        "Proxy-Authorization: ${relay.basicAuthHeaderValue}\r\n\r\n"
                out.write(req.toByteArray(Charsets.ISO_8859_1))
                out.flush()

                val input = client.getInputStream()
                val statusBlock = readHeaderBlock(input)
                assertTrue(statusBlock.startsWith("HTTP/1.1 200 Connection Established"))

                out.write("hello-through-socks5".toByteArray(Charsets.UTF_8))
                out.flush()
                client.shutdownOutput()

                val echoed = input.readBytes().toString(Charsets.UTF_8)
                assertEquals("ECHO:hello-through-socks5", echoed)
            }
            assertTrue(handshakeDone.await(5, TimeUnit.SECONDS))
            assertEquals("manga-user", capturedUser.get())
            assertEquals("s3cr3t-pass", capturedPass.get())
            assertEquals(0x03, capturedAtyp.get())
            assertEquals("blocked.source.example", capturedDomain.get())
            assertEquals(8443, capturedPort.get())
        } finally {
            relay.stop()
            try {
                socksServer.close()
            } catch (_: Exception) {
            }
            try {
                echoServer.close()
            } catch (_: Exception) {
            }
            socksThread.join(2_000)
            echoThread.join(2_000)
        }
    }

    @Test
    fun proxyCredentialStoreEncryptsRoundTripsAndRejectsTampering() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = AesGcmInMemoryCipher(key)
        var backing = ""

        val store =
            ProxyCredentialStore(
                readEncoded = { backing },
                writeEncoded = { backing = it },
                cipher = cipher,
            )
        assertTrue(store.put("global", ProxyCredentials("alice", "hunter2")))
        assertTrue(backing.isNotEmpty())
        assertFalse(backing.contains("alice"))
        assertFalse(backing.contains("hunter2"))

        val reloaded =
            ProxyCredentialStore(
                readEncoded = { backing },
                writeEncoded = { backing = it },
                cipher = cipher,
            )
        assertEquals(ProxyCredentials("alice", "hunter2"), reloaded.get("global"))

        // Tampering with ciphertext must fail decryption cleanly without crashing.
        val tampered = backing.dropLast(4) + "AAAA"
        val tamperedStore =
            ProxyCredentialStore(
                readEncoded = { tampered },
                writeEncoded = { backing = it },
                cipher = cipher,
            )
        assertNull(tamperedStore.get("global"))

        // Cipher rejects wrong AAD.
        val ct = cipher.encrypt("aad-1", "secret".toByteArray())
        assertArrayEquals("secret".toByteArray(), cipher.decrypt("aad-1", ct))
        var failed = false
        try {
            cipher.decrypt("aad-2", ct)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
    }

    private fun readExact(
        input: InputStream,
        count: Int,
    ): ByteArray {
        val out = ByteArray(count)
        var off = 0
        while (off < count) {
            val r = input.read(out, off, count - off)
            if (r == -1) throw EOFException()
            off += r
        }
        return out
    }

    private fun readHeaderBlock(input: InputStream): String {
        val out = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) break
            out.write(b)
            state =
                when (state) {
                    0 -> if (b == '\r'.code) 1 else 0
                    1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                    2 -> if (b == '\r'.code) 3 else 0
                    3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                    else -> 0
                }
            if (state == 4) break
        }
        return out.toByteArray().toString(Charsets.ISO_8859_1)
    }
}
