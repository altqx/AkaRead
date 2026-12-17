package eu.kanade.tachiyomi.util.system

import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class WebViewUtilTest {
    @Test
    fun sourceHeadersCannotOverrideTheWebViewOriginOrTransport() {
        val headers =
            Headers
                .Builder()
                .add("User-Agent", "source")
                .add("user-agent", "second")
                .add("Referer", "https://reader.example/")
                .add("ORIGIN", "https://other.example")
                .add("Connection", "Upgrade")
                .add("Host", "other.example")
                .add("Content-Length", "25")
                .add("Proxy-Authorization", "secret")
                .build()

        assertEquals(
            mapOf("user-agent" to "source", "referer" to "https://reader.example/"),
            headers.toWebViewHeaders(),
        )
        assertEquals("https://reader.example", "https://user:pass@reader.example:443/api?token=test".toHttpUrl().webViewOrigin())
        assertEquals("http://[::1]:8080", "http://[::1]:8080/page".toHttpUrl().webViewOrigin())
    }

    @Test
    fun clientHintBrandsFollowTheAdvertisedChromeVersion() {
        assertEquals(
            listOf(
                Triple("Chromium", "158", "158.0.8127.42"),
                Triple("Not.A/Brand", "24", "24.0.0.0"),
                Triple("Google Chrome", "158", "158.0.8127.42"),
            ),
            chromeBrandVersions(158, "158.0.8127.42"),
        )
        assertEquals(
            listOf("Not-A.Brand", "Google Chrome", "Chromium"),
            chromeBrandVersions(157, "157.0.8103.50").map { it.first },
        )
    }
}
