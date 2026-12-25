package app.akaread.network

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class SourceBaseUrlRewriteInterceptorTest {
    @Test
    fun rewritesUrlAndMatchingRefererOriginWhilePreservingThirdPartyHeadersAndNonMatchingHosts() {
        assertNull(SourceUrlOverrideValidator.parseAndNormalize("ftp://mirror.example"))
        assertNull(SourceUrlOverrideValidator.parseAndNormalize("https://user:pass@mirror.example"))
        assertNull(SourceUrlOverrideValidator.parseAndNormalize("https://mirror.example/path?a=1"))
        assertEquals("https://mirror.example/reader", SourceUrlOverrideValidator.normalizeString("https://mirror.example/reader/"))

        val registry = SourceUrlOverrideRegistry()
        registry.updateSources(mapOf(42L to "https://blocked.example.com"))
        registry.updateOverrides(mapOf(42L to "https://mirror.example.org/alt/"))

        val captured = AtomicReference<Request>()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(BaseUrlRewriteInterceptor(registry))
                .addInterceptor { chain ->
                    captured.set(chain.request())
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body("ok".toResponseBody())
                        .build()
                }.build()

        client
            .newCall(
                Request
                    .Builder()
                    .url("https://blocked.example.com/series/12?page=3#top")
                    .header("Host", "blocked.example.com")
                    .header("Referer", "https://blocked.example.com/series/12")
                    .header("Origin", "https://blocked.example.com")
                    .build(),
            ).execute()
            .close()
        assertEquals("https://mirror.example.org/alt/series/12?page=3#top", captured.get().url.toString())
        assertEquals("https://mirror.example.org/alt/series/12", captured.get().header("Referer"))
        assertEquals("https://mirror.example.org", captured.get().header("Origin"))
        assertNull(captured.get().header("Host"))

        client
            .newCall(
                Request
                    .Builder()
                    .url("https://blocked.example.com/img/1.jpg")
                    .header("Referer", "https://external.example.net/list")
                    .build(),
            ).execute()
            .close()
        assertEquals("https://external.example.net/list", captured.get().header("Referer"))

        client.newCall(Request.Builder().url("https://other.example.com/api").build()).execute().close()
        assertEquals("https://other.example.com/api", captured.get().url.toString())

        assertEquals(
            "https://mirror.example.org/alt/home",
            registry.effectiveHomeUrl(42L, "https://blocked.example.com/home"),
        )
    }

    @Test
    fun defersSourceBaseUrlIndexingWhenOverridesEmptyAndMaterializesWhenOverrideAdded() {
        var providerCalls = 0
        val registry = SourceUrlOverrideRegistry()
        registry.registerSourcesProvider {
            providerCalls++
            mapOf(7L to "https://origin.example.com")
        }
        registry.invalidateSources()
        assertFalse(registry.hasAnyOverrides())
        assertEquals(0, providerCalls)

        registry.updateOverrides(mapOf(7L to "https://mirror.example.net"))
        assertTrue(registry.hasAnyOverrides())
        assertEquals(1, providerCalls)
        assertEquals(
            "https://mirror.example.net/chapter/1",
            registry.effectiveHomeUrl(7L, "https://origin.example.com/chapter/1"),
        )

        registry.updateOverrides(emptyMap())
        assertFalse(registry.hasAnyOverrides())
        registry.invalidateSources()
        assertEquals(1, providerCalls)
    }
}
