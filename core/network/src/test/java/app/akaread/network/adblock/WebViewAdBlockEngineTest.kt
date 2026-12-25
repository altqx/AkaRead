package app.akaread.network.adblock

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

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

    @Test
    fun streamingFileParseMatchesInMemoryParseAcrossAllRuleTypes() {
        val mixedRules =
            """
            [Adblock Plus 2.0]
            ! Comment line
            # Hash comment
            example.com##.cosmetic-banner
            example.com#@#.cosmetic-exception
            example.com#?#.cosmetic-extended
            0.0.0.0   WWW.AdHost1.Example   adhost2.example # trailing comment
            127.0.0.1	tracker.example
            :: ipv6-sink.example
            ::1 localhost localdomain ipv6-loop.example
            bare-domain.example
            invalid host line without sinkhole ip
            ||GLOBAL-AD.EXAMPLE^
            ||.dotted.example^
            ||thirdparty.example^${'$'}script,Third-Party
            ||three-p.example^${'$'}3P
            ||first-party-only.example^${'$'}~third-party
            ||first-party-3p.example^${'$'}~3p
            ||both-opts.example^${'$'}~third-party,third-party
            ||path-rejected.example/ads^
            ||caret-mid.example^ads
            @@||Exception.Example^${'$'}document
            /regex-ignored/
            /tiny
            /wildcard*token
            /CustomAdPath/${'$'}script
            """.trimIndent()

        val dir = Files.createTempDirectory("adblock_parity").toFile()
        try {
            val file = File(dir, "list_0.txt")
            file.writeText(mixedRules)

            val fromString = AdBlockRuleParser.parse(listOf(mixedRules), includeBuiltInBaseline = false)
            val fromFile = AdBlockRuleParser.parseFiles(listOf(file), includeBuiltInBaseline = false)
            assertEquals(fromString, fromFile)

            assertEquals(
                setOf(
                    "adhost1.example",
                    "adhost2.example",
                    "tracker.example",
                    "ipv6-sink.example",
                    "ipv6-loop.example",
                    "bare-domain.example",
                    "global-ad.example",
                    "dotted.example",
                ),
                fromFile.blockedDomains,
            )
            assertEquals(
                setOf("thirdparty.example", "three-p.example", "both-opts.example"),
                fromFile.thirdPartyBlockedDomains,
            )
            assertEquals(setOf("exception.example"), fromFile.exceptionDomains)
            assertEquals(listOf("/customadpath/"), fromFile.blockedPathTokens)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun lazyLoadsCachedListsOnceOnFirstThirdPartyUseAndPreservesExplicitLoads() {
        val dir = Files.createTempDirectory("adblock_lazy").toFile()
        try {
            File(dir, "list_0.txt").writeText("0.0.0.0 cached-ad.example\n||cached-pop.example^")
            val enabled = AtomicBoolean(false)
            val engine =
                WebViewAdBlockEngine(
                    enabledProvider = enabled::get,
                    cacheDir = dir,
                )
            val pageUrl = "https://manga.reader.example/ch/1".toHttpUrl()

            assertFalse(engine.isCachedListsLoaded)
            assertEquals(
                AdBlockDecision.ALLOW,
                engine.evaluate("https://cached-ad.example/a.js".toHttpUrl(), pageUrl, isMainFrame = false),
            )
            assertFalse("Disabled engine must not load disk cache", engine.isCachedListsLoaded)

            enabled.set(true)
            assertEquals(
                AdBlockDecision.ALLOW,
                engine.evaluate("https://cached-ad.example/page".toHttpUrl(), pageUrl, isMainFrame = true),
            )
            assertEquals(
                AdBlockDecision.ALLOW,
                engine.evaluate("https://cdn.reader.example/img.webp".toHttpUrl(), pageUrl, isMainFrame = false),
            )
            assertFalse("Main-frame and same-site requests must not trigger disk load", engine.isCachedListsLoaded)

            val pool = Executors.newFixedThreadPool(4)
            val start = CountDownLatch(1)
            val done = CountDownLatch(4)
            val blockedHits = AtomicInteger(0)
            try {
                repeat(4) {
                    pool.submit {
                        start.await()
                        val d = engine.evaluate("https://cached-ad.example/a.js".toHttpUrl(), pageUrl, isMainFrame = false)
                        if (d == AdBlockDecision.BLOCK) blockedHits.incrementAndGet()
                        done.countDown()
                    }
                }
                start.countDown()
                done.await()
            } finally {
                pool.shutdownNow()
            }
            assertTrue(engine.isCachedListsLoaded)
            assertEquals(4, blockedHits.get())
            assertTrue(engine.shouldBlockPopupNavigation("https://cached-pop.example/go".toHttpUrl(), pageUrl))

            val explicitEngine = WebViewAdBlockEngine(enabledProvider = { true }, cacheDir = dir)
            explicitEngine.loadFromStrings(listOf("0.0.0.0 explicit-only.example"), includeBuiltInBaseline = false)
            assertTrue(explicitEngine.isCachedListsLoaded)
            assertEquals(
                AdBlockDecision.BLOCK,
                explicitEngine.evaluate("https://explicit-only.example/ad.js".toHttpUrl(), pageUrl, isMainFrame = false),
            )
            assertEquals(
                AdBlockDecision.ALLOW,
                explicitEngine.evaluate("https://cached-ad.example/ad.js".toHttpUrl(), pageUrl, isMainFrame = false),
            )
        } finally {
            dir.deleteRecursively()
        }
    }
}
