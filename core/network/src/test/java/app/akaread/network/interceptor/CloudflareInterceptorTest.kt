package app.akaread.network.interceptor

import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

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
}
