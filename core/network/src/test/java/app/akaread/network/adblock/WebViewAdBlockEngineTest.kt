package app.akaread.network.adblock

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewAdBlockEngineTest {
    @Test
    fun blocksThirdPartyAdHostsAndPopupsWhilePreservingMainFrameSameSiteAuthAndCloudflare() {
        var pausedHosts = emptySet<String>()
        val engine =
            WebViewAdBlockEngine(
                enabledProvider = { true },
                pausedHostsProvider = { pausedHosts },
            )
        engine.loadFromStrings(
            listOf(
                """
                # Hosts & ABP filter rules
                0.0.0.0 tracker.badads.example
                ||cdn.popnetwork.example^${'$'}third-party
                @@||allowed.badads.example^
                ||challenges.cloudflare.com^
                ||hcaptcha.com^
                ||accounts.google.com^
                """.trimIndent(),
            ),
            includeBuiltInBaseline = true,
        )

        val pageUrl = "https://manga.reader.example/chapter/1".toHttpUrl()

        assertEquals(
            AdBlockDecision.ALLOW,
            engine.evaluate("https://tracker.badads.example/page".toHttpUrl(), pageUrl, isMainFrame = true),
        )

        assertEquals(
            AdBlockDecision.BLOCK,
            engine.evaluate("https://sub.tracker.badads.example/ad.js".toHttpUrl(), pageUrl, isMainFrame = false),
        )
        assertEquals(
            AdBlockDecision.BLOCK,
            engine.evaluate("https://cdn.popnetwork.example/script.js".toHttpUrl(), pageUrl, isMainFrame = false),
        )
        assertEquals(
            AdBlockDecision.BLOCK,
            engine.evaluate("https://doubleclick.net/pixel".toHttpUrl(), pageUrl, isMainFrame = false),
        )

        assertEquals(
            AdBlockDecision.ALLOW,
            engine.evaluate("https://allowed.badads.example/ok.js".toHttpUrl(), pageUrl, isMainFrame = false),
        )

        assertEquals(
            AdBlockDecision.ALLOW,
            engine.evaluate("https://cdn.reader.example/pagead/chapter1.webp".toHttpUrl(), pageUrl, isMainFrame = false),
        )

        for (protectedUrl in listOf(
            "https://challenges.cloudflare.com/turnstile/v0/api.js",
            "https://js.hcaptcha.com/1/api.js",
            "https://www.google.com/recaptcha/api.js",
            "https://accounts.google.com/o/oauth2/v2/auth",
            "https://check.ddos-guard.net/check.js",
        )) {
            assertEquals(
                "Must never block $protectedUrl",
                AdBlockDecision.ALLOW,
                engine.evaluate(protectedUrl.toHttpUrl(), pageUrl, isMainFrame = false),
            )
        }

        assertTrue(engine.shouldBlockPopupNavigation("https://popads.net/click".toHttpUrl(), pageUrl))
        assertFalse(engine.shouldBlockPopupNavigation("https://manga.reader.example/login".toHttpUrl(), pageUrl))

        pausedHosts = setOf("reader.example")
        assertEquals(
            AdBlockDecision.ALLOW,
            engine.evaluate("https://doubleclick.net/pixel".toHttpUrl(), pageUrl, isMainFrame = false),
        )
        assertFalse(engine.shouldBlockPopupNavigation("https://popads.net/click".toHttpUrl(), pageUrl))
    }
}
