package app.akaread.network.interceptor

import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.Cookie
import okhttp3.FormBody
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class CloudflareInterceptorTest {
    private val get = Request.Builder().url("https://reader.example:8443/books/1?page=2").build()

    @Test
    fun onlyCloudflareChallengeResponsesStartVerification() {
        fun response(
            code: Int,
            server: String? = null,
            cfMitigated: String? = null,
        ): Response =
            Response
                .Builder()
                .request(get)
                .protocol(Protocol.HTTP_2)
                .code(code)
                .message("status")
                .apply {
                    if (server != null) header("Server", server)
                    if (cfMitigated != null) header("CF-Mitigated", cfMitigated)
                }.build()

        assertTrue(response(403, server = "cloudflare").isCloudflareChallenge())
        assertTrue(response(503, server = "cloudflare-nginx").isCloudflareChallenge())
        assertTrue(response(403, server = "cloudflare (edge)").isCloudflareChallenge())
        assertTrue(response(403, server = "other", cfMitigated = "challenge").isCloudflareChallenge())
        assertTrue(response(200, cfMitigated = "challenge").isCloudflareChallenge())

        assertFalse(response(200, server = "cloudflare").isCloudflareChallenge())
        assertFalse(response(404, server = "cloudflare").isCloudflareChallenge())
        assertFalse(response(500, server = "cloudflare").isCloudflareChallenge())
        assertFalse(response(403, server = "nginx").isCloudflareChallenge())
        assertFalse(response(503, server = "Apache").isCloudflareChallenge())
        assertFalse(response(403, server = "cloudflare", cfMitigated = "other").isCloudflareChallenge())
    }

    @Test
    fun webViewLoadsTheGetUrlOrTheOriginOfAnApiRequest() {
        val post = get.newBuilder().post(FormBody.Builder().add("page", "2").build()).build()
        assertEquals(get.url, get.challengeUrl())
        assertEquals("https://reader.example:8443/", post.challengeUrl().toString())
        assertEquals(get.url, post.url)
    }

    @Test
    fun verificationErrorsReachTheCallerWithoutExtraExceptionNames() {
        val failure = IOException("Open the site in WebView")
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(UncaughtExceptionInterceptor())
                .addInterceptor { throw failure }
                .build()
        val error = assertThrows(IOException::class.java) { client.newCall(get).execute() }
        assertSame(failure, error)
        assertEquals("Open the site in WebView", error.message)
    }

    @Test
    fun slowReaderDoesNotBlockChallengeOrFastReadersAndDeduplicatesConcurrentChallenges() {
        val slowEntered = CountDownLatch(1)
        val releaseSlow = CountDownLatch(1)
        val cleared = AtomicBoolean(false)
        val resolverCalls = AtomicInteger(0)

        val resolver =
            object : ChallengeResolver {
                override fun resolve(
                    url: HttpUrl,
                    requestHeaders: Headers,
                ): ChallengeResolution {
                    resolverCalls.incrementAndGet()
                    cleared.set(true)
                    val cookie =
                        Cookie
                            .Builder()
                            .domain(url.host)
                            .path("/")
                            .name(CLEARANCE)
                            .value("fresh-clearance")
                            .build()
                    return ChallengeResolution.Cleared(cookie = cookie)
                }
            }

        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    CloudflareInterceptor(
                        cookieJar = AndroidCookieJar(),
                        userAgentProvider = { "TestUA" },
                        challengeResolver = resolver,
                    ),
                ).addInterceptor { chain ->
                    val path = chain.request().url.encodedPath
                    when {
                        path == "/slow" -> {
                            slowEntered.countDown()
                            assertTrue(releaseSlow.await(5, TimeUnit.SECONDS))
                            okResponse(chain.request())
                        }
                        path == "/challenge" && !cleared.get() -> challengeResponse(chain.request())
                        else -> okResponse(chain.request())
                    }
                }.build()

        val pool = Executors.newFixedThreadPool(8)
        try {
            val slowFuture =
                pool.submit<Int> {
                    client.newCall(Request.Builder().url("https://nonblocking.example/slow").build()).execute().use { it.code }
                }
            assertTrue(slowEntered.await(5, TimeUnit.SECONDS))

            val challengeCode =
                pool
                    .submit<Int> {
                        client
                            .newCall(Request.Builder().url("https://nonblocking.example/challenge").build())
                            .execute()
                            .use { it.code }
                    }.get(5, TimeUnit.SECONDS)
            assertEquals(200, challengeCode)
            assertEquals(1, resolverCalls.get())

            val fastCodes =
                (0 until 5)
                    .map { i ->
                        pool.submit<Int> {
                            client
                                .newCall(Request.Builder().url("https://nonblocking.example/fast/$i").build())
                                .execute()
                                .use { it.code }
                        }
                    }.map { it.get(5, TimeUnit.SECONDS) }
            assertEquals(List(5) { 200 }, fastCodes)

            releaseSlow.countDown()
            assertEquals(200, slowFuture.get(5, TimeUnit.SECONDS))
        } finally {
            releaseSlow.countDown()
            pool.shutdownNow()
        }

        val allChallenged = CountDownLatch(4)
        val singleFlightCleared = AtomicBoolean(false)
        val singleFlightResolves = AtomicInteger(0)
        val singleFlightClient =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    CloudflareInterceptor(
                        cookieJar = AndroidCookieJar(),
                        userAgentProvider = { "TestUA" },
                        challengeResolver =
                            object : ChallengeResolver {
                                override fun resolve(
                                    url: HttpUrl,
                                    requestHeaders: Headers,
                                ): ChallengeResolution {
                                    singleFlightResolves.incrementAndGet()
                                    assertTrue(allChallenged.await(5, TimeUnit.SECONDS))
                                    singleFlightCleared.set(true)
                                    return ChallengeResolution.Cleared()
                                }
                            },
                    ),
                ).addInterceptor { chain ->
                    if (!singleFlightCleared.get()) {
                        allChallenged.countDown()
                        challengeResponse(chain.request())
                    } else {
                        okResponse(chain.request())
                    }
                }.build()

        val sfPool = Executors.newFixedThreadPool(4)
        try {
            val codes =
                (0 until 4)
                    .map { i ->
                        sfPool.submit<Int> {
                            singleFlightClient
                                .newCall(Request.Builder().url("https://singleflight.example/item/$i").build())
                                .execute()
                                .use { it.code }
                        }
                    }.map { it.get(5, TimeUnit.SECONDS) }
            assertEquals(List(4) { 200 }, codes)
            assertEquals(1, singleFlightResolves.get())
        } finally {
            sfPool.shutdownNow()
        }
    }

    private fun okResponse(request: Request): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(200)
            .message("OK")
            .body("ok".toResponseBody())
            .build()

    private fun challengeResponse(request: Request): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(403)
            .message("Forbidden")
            .header("Server", "cloudflare")
            .header("cf-mitigated", "challenge")
            .body("challenge".toResponseBody())
            .build()
}
