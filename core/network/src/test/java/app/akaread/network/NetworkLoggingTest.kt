package app.akaread.network

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkLoggingTest {
    private val request =
        Request
            .Builder()
            .url("https://reader.example/chapter/1")
            .header("Authorization", "Bearer req-secret")
            .header("Auth", "auth-secret")
            .header("Cookie", "sid=cookie-secret")
            .header("Proxy-Authorization", "Basic proxy-req-secret")
            .header("X-Custom", "visible-header")
            .build()

    @Test
    fun redactsSensitiveHeadersOnlyWhenEnabled() {
        val redactedLogs = captureLogs(redactSensitiveHeaders = true)
        assertTrue(redactedLogs.contains("Authorization: ██"))
        assertTrue(redactedLogs.contains("Auth: ██"))
        assertTrue(redactedLogs.contains("Cookie: ██"))
        assertTrue(redactedLogs.contains("Proxy-Authorization: ██"))
        assertTrue(redactedLogs.contains("Set-Cookie: ██"))
        assertTrue(redactedLogs.contains("Proxy-Authenticate: ██"))
        assertTrue(redactedLogs.contains("X-Custom: visible-header"))
        assertTrue(redactedLogs.contains("X-Response-Id: ok-resp"))
        for (secret in listOf("req-secret", "auth-secret", "cookie-secret", "proxy-req-secret", "resp-secret", "proxy-resp-secret")) {
            assertFalse(secret, redactedLogs.any { secret in it })
        }

        val unredactedLogs = captureLogs(redactSensitiveHeaders = false)
        assertTrue(unredactedLogs.contains("Authorization: Bearer req-secret"))
        assertTrue(unredactedLogs.contains("Auth: auth-secret"))
        assertTrue(unredactedLogs.contains("Cookie: sid=cookie-secret"))
        assertTrue(unredactedLogs.contains("Proxy-Authorization: Basic proxy-req-secret"))
        assertTrue(unredactedLogs.contains("Set-Cookie: session=resp-secret"))
        assertTrue(unredactedLogs.contains("Proxy-Authenticate: Basic realm=proxy-resp-secret"))
    }

    private fun captureLogs(redactSensitiveHeaders: Boolean): List<String> {
        val logs = mutableListOf<String>()
        val interceptor =
            createHttpLoggingInterceptor(
                redactSensitiveHeaders = redactSensitiveHeaders,
                logger = logs::add,
            )
        assertEquals(HttpLoggingInterceptor.Level.HEADERS, interceptor.level)

        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(interceptor)
                .addInterceptor { chain ->
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Set-Cookie", "session=resp-secret")
                        .header("Proxy-Authenticate", "Basic realm=proxy-resp-secret")
                        .header("X-Response-Id", "ok-resp")
                        .build()
                }.build()

        client.newCall(request).execute().close()
        return logs
    }
}
