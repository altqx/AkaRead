package app.akaread.network.proxy

import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

class ProxyRoutingInterceptorTest {
    @Test
    fun resolvesPrecedenceBypassOverSourceOverrideOverGlobalAndAppliesOkHttp5PerCallProxy() {
        val creds =
            mapOf(
                "global" to ProxyCredentials("guser", "gpass"),
                "source_20" to ProxyCredentials("suser", "spass"),
            )
        val resolver = ProxyRuleResolver(credentialsProvider = { creds[it] })
        resolver.updateGlobal(ProxyEndpoint(ProxyType.HTTP, "global.proxy.local", 8080, credentialId = "global"))
        resolver.updateSourceHosts(
            mapOf(
                10L to listOf("https://direct.example.org"),
                20L to listOf("https://socks.example.net"),
                30L to listOf("https://unauth-socks.example.com"),
            ),
        )
        resolver.updateSourceOverrides(
            mapOf(
                10L to SourceProxyOverride(SourceProxyMode.DIRECT),
                20L to SourceProxyOverride(SourceProxyMode.CUSTOM, ProxyEndpoint(ProxyType.SOCKS5, "socks.proxy.local", 1080, "source_20")),
                30L to SourceProxyOverride(SourceProxyMode.CUSTOM, ProxyEndpoint(ProxyType.SOCKS5, "open-socks.local", 1081)),
            ),
        )
        resolver.updateBypassHosts("*.corp.internal, bypassed.example.org")

        val relay = LocalProxyRelay(routeResolver = resolver::resolveForHost)
        val capturedProxy = AtomicReference<Proxy>()
        val capturedHasAuth = AtomicReference<Boolean>()

        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(ProxyRoutingInterceptor(resolver, relay))
                .addInterceptor { chain ->
                    capturedProxy.set(chain.proxy)
                    capturedHasAuth.set(chain.proxyAuthenticator != okhttp3.Authenticator.NONE)
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("ok".toResponseBody())
                        .build()
                }.build()

        try {
            client.newCall(Request.Builder().url("https://other.different.org/").build()).execute().close()
            assertEquals(Proxy.Type.HTTP, capturedProxy.get().type())
            assertEquals("global.proxy.local", (capturedProxy.get().address() as InetSocketAddress).hostString)
            assertTrue(capturedHasAuth.get())

            client.newCall(Request.Builder().url("https://direct.example.org/manga").build()).execute().close()
            assertEquals(Proxy.NO_PROXY, capturedProxy.get())
            assertFalse(capturedHasAuth.get())

            client.newCall(Request.Builder().url("https://unauth-socks.example.com/ch").build()).execute().close()
            assertEquals(Proxy.Type.SOCKS, capturedProxy.get().type())
            assertEquals("open-socks.local", (capturedProxy.get().address() as InetSocketAddress).hostString)
            assertFalse(relay.isRunning)

            client.newCall(Request.Builder().url("https://socks.example.net/page").build()).execute().close()
            assertTrue(relay.isRunning)
            assertEquals(Proxy.Type.HTTP, capturedProxy.get().type())
            assertEquals(LocalProxyRelay.LOOPBACK_HOST, (capturedProxy.get().address() as InetSocketAddress).hostString)
            assertEquals(relay.port, (capturedProxy.get().address() as InetSocketAddress).port)
            assertTrue(capturedHasAuth.get())

            for (url in listOf("http://127.0.0.1:8191/v1", "http://192.168.1.50:8080/", "https://api.corp.internal/", "https://bypassed.example.org/")) {
                client.newCall(Request.Builder().url(url).build()).execute().close()
                assertEquals("Expected DIRECT for $url", Proxy.NO_PROXY, capturedProxy.get())
            }
        } finally {
            relay.stop()
        }
    }

    @Test
    fun preservesSystemOrClientProxyWhenNoAkaReadProxyIsConfigured() {
        val resolver = ProxyRuleResolver()
        val relay = LocalProxyRelay(routeResolver = resolver::resolveForHost)
        val systemProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("wifi.proxy.local", 3128))
        val capturedProxy = AtomicReference<Proxy>()

        val client =
            OkHttpClient
                .Builder()
                .proxy(systemProxy)
                .addInterceptor(ProxyRoutingInterceptor(resolver, relay))
                .addInterceptor { chain ->
                    capturedProxy.set(chain.proxy)
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("ok".toResponseBody())
                        .build()
                }.build()

        client.newCall(Request.Builder().url("https://reader.example/").build()).execute().close()
        assertEquals(systemProxy, capturedProxy.get())
        assertFalse(relay.isRunning)
    }

    @Test
    fun basicProxyAuthenticatorUsesStructuralEqualityAndRedactsCredentials() {
        val a1 = ProxyRoutingInterceptor.BasicProxyAuthenticator("Basic dXNlcjpwYXNz")
        val a2 = ProxyRoutingInterceptor.BasicProxyAuthenticator("Basic dXNlcjpwYXNz")
        val other = ProxyRoutingInterceptor.BasicProxyAuthenticator("Basic b3RoZXI6cGFzcw==")

        assertEquals(a1, a2)
        assertEquals(a1.hashCode(), a2.hashCode())
        assertNotEquals(a1, other)
        assertFalse(a1.toString().contains("dXNlcjpwYXNz"))
    }

    @Test
    fun reusesPooledConnectionsAcrossAuthenticatedHttpProxyAndSocks5RelayTunnels() {
        val httpProxyServer = ServerSocket(0, 32, InetAddress.getLoopbackAddress())
        val httpRunning = AtomicBoolean(true)
        val httpProxyAccepts = AtomicInteger(0)
        val httpThread =
            Thread {
                while (httpRunning.get() && !httpProxyServer.isClosed) {
                    val s =
                        try {
                            httpProxyServer.accept()
                        } catch (_: Exception) {
                            break
                        }
                    httpProxyAccepts.incrementAndGet()
                    Thread {
                        try {
                            s.use { sock ->
                                sock.soTimeout = 5_000
                                val input = BufferedInputStream(sock.getInputStream())
                                val output = sock.getOutputStream()
                                while (httpRunning.get() && !sock.isClosed) {
                                    val headers = readHttpHeaderBlock(input) ?: break
                                    val response =
                                        if (headers.contains("Proxy-Authorization: Basic ")) {
                                            "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: keep-alive\r\n\r\nok"
                                        } else {
                                            "HTTP/1.1 407 Proxy Authentication Required\r\n" +
                                                "Proxy-Authenticate: Basic realm=\"test\"\r\n" +
                                                "Content-Length: 0\r\nConnection: keep-alive\r\n\r\n"
                                        }
                                    output.write(response.toByteArray(Charsets.ISO_8859_1))
                                    output.flush()
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }.apply { isDaemon = true; start() }
                }
            }.apply { isDaemon = true; start() }

        val httpResolver = ProxyRuleResolver(credentialsProvider = { ProxyCredentials("u", "p") })
        httpResolver.updateGlobal(ProxyEndpoint(ProxyType.HTTP, "127.0.0.1", httpProxyServer.localPort, credentialId = "global"))
        val httpRelay = LocalProxyRelay(routeResolver = httpResolver::resolveForHost)
        val httpPool = ConnectionPool(16, 5, TimeUnit.MINUTES)
        val httpConnects = AtomicInteger(0)
        val httpClient =
            OkHttpClient
                .Builder()
                .connectionPool(httpPool)
                .eventListener(
                    object : EventListener() {
                        override fun connectStart(
                            call: Call,
                            inetSocketAddress: InetSocketAddress,
                            proxy: Proxy,
                        ) {
                            httpConnects.incrementAndGet()
                        }
                    },
                ).addInterceptor(ProxyRoutingInterceptor(httpResolver, httpRelay))
                .build()

        try {
            repeat(10) { idx ->
                httpClient.newCall(Request.Builder().url("http://pooled.example.org/item/$idx").build()).execute().use { resp ->
                    assertEquals(200, resp.code)
                    assertEquals("ok", resp.body.string())
                }
            }
            assertEquals(1, httpConnects.get())
            assertEquals(1, httpProxyAccepts.get())
            assertEquals(1, httpPool.connectionCount())
        } finally {
            httpRunning.set(false)
            try {
                httpProxyServer.close()
            } catch (_: Exception) {
            }
            httpRelay.stop()
            httpClient.dispatcher.executorService.shutdown()
            httpPool.evictAll()
            httpThread.join(1_000)
        }

        val (sslContext, trustManager) = createSelfSignedSslContext("socks-pool.example.org")
        val originServer = sslContext.serverSocketFactory.createServerSocket(0, 32, InetAddress.getLoopbackAddress())
        val socksServer = ServerSocket(0, 32, InetAddress.getLoopbackAddress())
        val socksRunning = AtomicBoolean(true)
        val socksHandshakes = AtomicInteger(0)

        val originThread =
            Thread {
                while (socksRunning.get() && !originServer.isClosed) {
                    val s =
                        try {
                            originServer.accept()
                        } catch (_: Exception) {
                            break
                        }
                    Thread {
                        try {
                            s.use { sock ->
                                sock.soTimeout = 5_000
                                val input = BufferedInputStream(sock.getInputStream())
                                val output = sock.getOutputStream()
                                while (socksRunning.get() && !sock.isClosed) {
                                    readHttpHeaderBlock(input) ?: break
                                    output.write(
                                        "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: keep-alive\r\n\r\nok".toByteArray(),
                                    )
                                    output.flush()
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }.apply { isDaemon = true; start() }
                }
            }.apply { isDaemon = true; start() }

        val socksThread =
            Thread {
                while (socksRunning.get() && !socksServer.isClosed) {
                    val s =
                        try {
                            socksServer.accept()
                        } catch (_: Exception) {
                            break
                        }
                    Thread {
                        try {
                            s.use { client ->
                                val input = client.getInputStream()
                                val output = client.getOutputStream()
                                if (input.read() != 0x05) return@use
                                val nMethods = input.read()
                                readExact(input, nMethods)
                                output.write(byteArrayOf(0x05, 0x02))
                                output.flush()
                                input.read()
                                val uLen = input.read()
                                readExact(input, uLen)
                                val pLen = input.read()
                                readExact(input, pLen)
                                output.write(byteArrayOf(0x01, 0x00))
                                output.flush()
                                val head = readExact(input, 4)
                                when (head[3].toInt() and 0xFF) {
                                    0x01 -> readExact(input, 6)
                                    0x03 -> readExact(input, (input.read() and 0xFF) + 2)
                                    0x04 -> readExact(input, 18)
                                }
                                socksHandshakes.incrementAndGet()
                                Socket(InetAddress.getLoopbackAddress(), originServer.localPort).use { up ->
                                    output.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                                    output.flush()
                                    val pump =
                                        Thread {
                                            try {
                                                input.copyTo(up.getOutputStream())
                                                up.shutdownOutput()
                                            } catch (_: Exception) {
                                            }
                                        }.apply { isDaemon = true; start() }
                                    up.getInputStream().copyTo(output)
                                    output.flush()
                                    pump.join(1_000)
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }.apply { isDaemon = true; start() }
                }
            }.apply { isDaemon = true; start() }

        val socksResolver = ProxyRuleResolver(credentialsProvider = { ProxyCredentials("u", "p") })
        socksResolver.updateGlobal(ProxyEndpoint(ProxyType.SOCKS5, "127.0.0.1", socksServer.localPort, credentialId = "global"))
        val socksRelay = LocalProxyRelay(routeResolver = socksResolver::resolveForHost)
        val socksPool = ConnectionPool(16, 5, TimeUnit.MINUTES)
        val socksConnects = AtomicInteger(0)
        val socksClient =
            OkHttpClient
                .Builder()
                .connectionPool(socksPool)
                .sslSocketFactory(sslContext.socketFactory, trustManager)
                .hostnameVerifier { _, _ -> true }
                .eventListener(
                    object : EventListener() {
                        override fun connectStart(
                            call: Call,
                            inetSocketAddress: InetSocketAddress,
                            proxy: Proxy,
                        ) {
                            socksConnects.incrementAndGet()
                        }
                    },
                ).addInterceptor(ProxyRoutingInterceptor(socksResolver, socksRelay))
                .build()

        try {
            repeat(10) { idx ->
                socksClient
                    .newCall(Request.Builder().url("https://socks-pool.example.org:${originServer.localPort}/p/$idx").build())
                    .execute()
                    .use { resp ->
                        assertEquals(200, resp.code)
                        assertEquals("ok", resp.body.string())
                    }
            }
            assertEquals(1, socksConnects.get())
            assertEquals(1, socksHandshakes.get())
            assertEquals(1, socksPool.connectionCount())
            val liveRelayWorkers =
                Thread.getAllStackTraces().keys.count { it.name.startsWith("akaread-proxy-relay-worker") }
            assertTrue("Expected <= 4 relay workers, got $liveRelayWorkers", liveRelayWorkers <= 4)
        } finally {
            socksRunning.set(false)
            socksRelay.stop()
            try {
                socksServer.close()
            } catch (_: Exception) {
            }
            try {
                originServer.close()
            } catch (_: Exception) {
            }
            socksClient.dispatcher.executorService.shutdown()
            socksPool.evictAll()
            socksThread.join(1_000)
            originThread.join(1_000)
        }
    }

    private fun createSelfSignedSslContext(host: String): Pair<SSLContext, X509TrustManager> {
        val ksFile = File.createTempFile("akaread-proxy-test", ".p12").apply { delete() }
        val pass = "changeit".toCharArray()
        try {
            val keytool = File(System.getProperty("java.home"), "bin/keytool").absolutePath
            val proc =
                ProcessBuilder(
                    keytool,
                    "-genkeypair",
                    "-alias",
                    "test",
                    "-keyalg",
                    "RSA",
                    "-keysize",
                    "2048",
                    "-validity",
                    "1",
                    "-dname",
                    "CN=$host",
                    "-ext",
                    "SAN=dns:$host,ip:127.0.0.1",
                    "-storetype",
                    "PKCS12",
                    "-keystore",
                    ksFile.absolutePath,
                    "-storepass",
                    String(pass),
                    "-keypass",
                    String(pass),
                ).redirectErrorStream(true).start()
            val output = proc.inputStream.readBytes().toString(Charsets.UTF_8)
            check(proc.waitFor() == 0) { "keytool failed: $output" }

            val ks = KeyStore.getInstance("PKCS12")
            FileInputStream(ksFile).use { ks.load(it, pass) }
            val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(ks, pass) }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(ks) }
            val tm = tmf.trustManagers.first { it is X509TrustManager } as X509TrustManager
            val ctx = SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, arrayOf(tm), null) }
            return ctx to tm
        } finally {
            ksFile.delete()
        }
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

    private fun readHttpHeaderBlock(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        var state = 0
        while (true) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            state =
                when (state) {
                    0 -> if (b == '\r'.code) 1 else 0
                    1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                    2 -> if (b == '\r'.code) 3 else 0
                    3 -> if (b == '\n'.code) 4 else if (b == '\r'.code) 1 else 0
                    else -> 0
                }
            if (state == 4) return out.toByteArray().toString(Charsets.ISO_8859_1)
        }
    }

    @Test
    fun defersSourceHostIndexingWhenProxyInactiveAndMaterializesOnDynamicToggle() {
        var providerCalls = 0
        var sources = mapOf(10L to listOf("https://direct.example.org"))
        val resolver = ProxyRuleResolver()
        resolver.registerSourceHostsProvider {
            providerCalls++
            sources
        }
        resolver.invalidateSourceHosts()
        assertEquals(0, providerCalls)
        assertTrue(resolver.resolveForHost("direct.example.org").isDirect)

        resolver.updateSourceOverrides(mapOf(10L to SourceProxyOverride(SourceProxyMode.DIRECT)))
        assertEquals("DIRECT-only override with inactive global must not trigger indexing", 0, providerCalls)

        resolver.updateGlobal(ProxyEndpoint(ProxyType.HTTP, "global.proxy.local", 8080))
        assertEquals(1, providerCalls)
        assertTrue(resolver.resolveForHost("direct.example.org").isDirect)
        assertEquals("global.proxy.local", resolver.resolveForHost("other.example.net").endpoint.host)

        sources = mapOf(10L to listOf("https://direct.example.org"), 20L to listOf("https://custom.manga.net"))
        resolver.invalidateSourceHosts()
        assertEquals(2, providerCalls)
        resolver.updateSourceOverrides(
            mapOf(
                10L to SourceProxyOverride(SourceProxyMode.DIRECT),
                20L to SourceProxyOverride(SourceProxyMode.CUSTOM, ProxyEndpoint(ProxyType.SOCKS5, "s.proxy.local", 1080)),
            ),
        )
        assertEquals("s.proxy.local", resolver.resolveForHost("sub.custom.manga.net").endpoint.host)

        resolver.updateGlobal(null)
        resolver.updateSourceOverrides(emptyMap())
        resolver.invalidateSourceHosts()
        assertEquals(2, providerCalls)

        val directUpdateResolver = ProxyRuleResolver()
        directUpdateResolver.updateSourceHosts(mapOf(42L to listOf("https://later.example.org")))
        directUpdateResolver.updateSourceOverrides(
            mapOf(42L to SourceProxyOverride(SourceProxyMode.CUSTOM, ProxyEndpoint(ProxyType.HTTP, "later.proxy.local", 8080))),
        )
        assertEquals("later.proxy.local", directUpdateResolver.resolveForHost("later.example.org").endpoint.host)
    }
}
