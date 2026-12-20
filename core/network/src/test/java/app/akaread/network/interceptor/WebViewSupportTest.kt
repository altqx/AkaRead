package app.akaread.network.interceptor

import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewSupportTest {
    @Test
    fun chromeUserAgentEmitsChromeChromiumAndGreaseClientHints() {
        val mobileUa =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/158.0.0.0 Mobile Safari/537.36"
        val mobileHints =
            resolveClientHintsMetadata(
                userAgent = mobileUa,
                existingFullVersion = "158.0.8127.42",
                defaultPlatform = "Android",
                defaultMobile = true,
            )

        assertEquals(
            listOf(
                ClientHintsBrand("Chromium", "158", "158.0.8127.42"),
                ClientHintsBrand("Not.A/Brand", "24", "24.0.0.0"),
                ClientHintsBrand("Google Chrome", "158", "158.0.8127.42"),
            ),
            mobileHints.brands,
        )
        assertEquals(
            "\"Chromium\";v=\"158\", \"Not.A/Brand\";v=\"24\", \"Google Chrome\";v=\"158\"",
            mobileHints.secChUa,
        )
        assertEquals(
            "\"Chromium\";v=\"158.0.8127.42\", \"Not.A/Brand\";v=\"24.0.0.0\", \"Google Chrome\";v=\"158.0.8127.42\"",
            mobileHints.secChUaFullVersionList,
        )
        assertEquals("?1", mobileHints.secChUaMobile)
        assertEquals("\"Android\"", mobileHints.secChUaPlatform)
        assertEquals("158.0.8127.42", mobileHints.fullVersion)
        assertEquals("\"158.0.8127.42\"", mobileHints.toHeaders()["Sec-CH-UA-Full-Version"])

        val desktopUa =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/157.0.8103.50 Safari/537.36"
        val desktopHints =
            resolveClientHintsMetadata(
                userAgent = desktopUa,
                existingFullVersion = "134.0.6998.135",
                defaultPlatform = "Android",
                defaultMobile = true,
            )

        assertEquals(
            listOf("Not-A.Brand", "Google Chrome", "Chromium"),
            desktopHints.brands.map { it.brand },
        )
        assertEquals("157.0.8103.50", desktopHints.fullVersion)
        assertEquals("?0", desktopHints.secChUaMobile)
        assertEquals("\"Windows\"", desktopHints.secChUaPlatform)
    }

    @Test
    fun nonChromeUserAgentsEmitGreaseOnlyWithoutLeakingChromeBrands() {
        val cases =
            listOf(
                Triple(
                    "Mozilla/5.0 (Android 14; Mobile; rv:128.0) Gecko/128.0 Firefox/128.0",
                    "?1",
                    "\"Android\"",
                ),
                Triple(
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0",
                    "?0",
                    "\"Windows\"",
                ),
                Triple(
                    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 " +
                        "(KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1",
                    "?1",
                    "\"iOS\"",
                ),
                Triple(
                    "Mozilla/5.0 (iPad; CPU OS 17_5 like Mac OS X) AppleWebKit/605.1.15 " +
                        "(KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1",
                    "?0",
                    "\"iOS\"",
                ),
                Triple(
                    "AkaReadCustomAgent/2.0",
                    "?1",
                    "\"Android\"",
                ),
            )

        for ((ua, expectedMobile, expectedPlatform) in cases) {
            val hints =
                resolveClientHintsMetadata(
                    userAgent = ua,
                    existingFullVersion = "134.0.6998.135",
                    defaultPlatform = "Android",
                    defaultMobile = true,
                )
            val headers = hints.toHeaders()

            assertEquals("\"Not?A_Brand\";v=\"99\"", hints.secChUa)
            assertEquals("\"Not?A_Brand\";v=\"99.0.0.0\"", hints.secChUaFullVersionList)
            assertEquals(1, hints.brands.size)
            assertFalse(hints.secChUa.contains("Chromium", ignoreCase = true))
            assertFalse(hints.secChUa.contains("Chrome", ignoreCase = true))
            assertFalse(hints.secChUa.contains("WebView", ignoreCase = true))
            assertNull(hints.fullVersion)
            assertFalse("Sec-CH-UA-Full-Version" in headers)
            assertEquals(expectedMobile, hints.secChUaMobile)
            assertEquals(expectedPlatform, hints.secChUaPlatform)
            assertEquals(expectedMobile, headers["Sec-CH-UA-Mobile"])
            assertEquals(expectedPlatform, headers["Sec-CH-UA-Platform"])
        }
    }

    @Test
    fun toWebViewHeadersStripsAcceptEncodingAndUnsafeHeaders() {
        val headers =
            Headers
                .Builder()
                .add("Accept-Encoding", "gzip, deflate, br")
                .add("User-Agent", "first-agent")
                .add("user-agent", "second-agent")
                .add("Referer", "https://reader.example/")
                .add("ORIGIN", "https://other.example")
                .add("Host", "other.example")
                .add("Content-Length", "42")
                .add("Transfer-Encoding", "chunked")
                .add("Keep-Alive", "timeout=5")
                .add("Set-Cookie", "a=1")
                .add("Cookie2", "old")
                .add("TE", "trailers")
                .add("Trailer", "Expires")
                .add("Upgrade", "websocket")
                .add("Connection", "Upgrade")
                .add("Proxy-Authorization", "secret")
                .add("X-Custom", "kept")
                .build()

        val filtered = headers.toWebViewHeaders()

        assertEquals(
            mapOf(
                "user-agent" to "first-agent",
                "referer" to "https://reader.example/",
                "x-custom" to "kept",
            ),
            filtered,
        )
        assertTrue("accept-encoding" in UNSAFE_HEADER_NAMES)
        assertEquals("https://reader.example", "https://reader.example:443/path".toHttpUrl().webViewOrigin())
        assertEquals("http://[::1]:8080", "http://[::1]:8080/page".toHttpUrl().webViewOrigin())
    }
}
