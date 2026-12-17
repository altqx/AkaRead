package eu.kanade.tachiyomi.network.interceptor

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
        val response =
            Response
                .Builder()
                .request(get)
                .protocol(Protocol.HTTP_2)
                .code(403)
                .message("Forbidden")
                .header("server", "cloudflare")

        assertFalse(response.build().isCloudflareChallenge())
        assertFalse(response.code(503).build().isCloudflareChallenge())
        response.header("CF-Mitigated", "challenge")
        assertTrue(response.build().isCloudflareChallenge())
        assertTrue(
            response
                .code(403)
                .header("Server", "cloudflare-nginx")
                .build()
                .isCloudflareChallenge(),
        )
        assertFalse(response.header("Server", "other").build().isCloudflareChallenge())
        assertFalse(
            response
                .header("Server", "cloudflare")
                .header("cf-mitigated", "other")
                .build()
                .isCloudflareChallenge(),
        )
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
