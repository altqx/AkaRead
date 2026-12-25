package app.akaread.network.proxy

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.atomic.AtomicReference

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
