package app.akaread.network.interceptor

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SourceRateLimitBackoffInterceptorTest {
    @Test
    fun parsesRetryAfterDeltaSecondsAndHttpDates() {
        val nowMillis = Instant.parse("2026-12-24T12:00:00Z").toEpochMilli()

        assertEquals(0L, SourceRateLimitBackoffInterceptor.parseRetryAfterMillis("0", nowMillis))
        assertEquals(120_000L, SourceRateLimitBackoffInterceptor.parseRetryAfterMillis(" 120 ", nowMillis))
        assertNull(SourceRateLimitBackoffInterceptor.parseRetryAfterMillis("-5", nowMillis))
        assertNull(SourceRateLimitBackoffInterceptor.parseRetryAfterMillis("not-a-date", nowMillis))
        assertNull(SourceRateLimitBackoffInterceptor.parseRetryAfterMillis("   ", nowMillis))

        assertEquals(
            45_000L,
            SourceRateLimitBackoffInterceptor.parseRetryAfterMillis(
                "Thu, 24 Dec 2026 12:00:45 GMT",
                nowMillis,
            ),
        )
        assertEquals(
            0L,
            SourceRateLimitBackoffInterceptor.parseRetryAfterMillis(
                "Thu, 24 Dec 2026 11:55:00 GMT",
                nowMillis,
            ),
        )
        assertEquals(
            30_000L,
            SourceRateLimitBackoffInterceptor.parseRetryAfterMillis(
                "Thursday, 24-Dec-26 12:00:30 GMT",
                nowMillis,
            ),
        )
        assertEquals(
            15_000L,
            SourceRateLimitBackoffInterceptor.parseRetryAfterMillis(
                "Thu Dec 24 12:00:15 2026",
                nowMillis,
            ),
        )
    }

    @Test
    fun isolatesRateLimitBackoffPerHostAndSourceKey() {
        var now = 10_000L
        val sleeps = mutableListOf<Long>()
        val interceptor =
            SourceRateLimitBackoffInterceptor(
                baseDelayMillis = 2_000L,
                maxDelayMillis = 30_000L,
                clock = { now },
                sleeper = { delay ->
                    sleeps += delay
                    now += delay
                },
            )

        val responses = ArrayDeque(listOf(429, 200, 200, 429, 200))
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(interceptor)
                .addInterceptor { chain ->
                    val code = responses.removeFirst()
                    fakeResponse(chain.request(), code)
                }.build()

        client.newCall(request("https://source-a.example/chapters")).execute().close()
        assertEquals(2_000L, interceptor.remainingBackoffMillis("source-a.example"))
        assertEquals(0L, interceptor.remainingBackoffMillis("source-b.example"))

        client.newCall(request("https://source-b.example/chapters")).execute().close()
        assertEquals(emptyList<Long>(), sleeps)

        client.newCall(request("https://source-a.example/chapters")).execute().close()
        assertEquals(listOf(2_000L), sleeps)

        val sharedHostSource1 =
            Request
                .Builder()
                .url("https://cdn.shared.example/series/1")
                .header(SourceRateLimitBackoffInterceptor.SOURCE_KEY_HEADER, "source-101")
                .build()
        val sharedHostSource2 =
            Request
                .Builder()
                .url("https://cdn.shared.example/series/2")
                .header(SourceRateLimitBackoffInterceptor.SOURCE_KEY_HEADER, "source-202")
                .build()

        client.newCall(sharedHostSource1).execute().close()
        assertEquals(2_000L, interceptor.remainingBackoffMillis("source-101"))
        assertEquals(0L, interceptor.remainingBackoffMillis("source-202"))

        client.newCall(sharedHostSource2).execute().close()
        assertEquals(listOf(2_000L), sleeps)
    }

    @Test
    fun progressesExponentialBackoffWithCapAndHonorsRetryAfter() {
        var now = 1_000_000L
        val sleeps = mutableListOf<Long>()
        val interceptor =
            SourceRateLimitBackoffInterceptor(
                baseDelayMillis = 1_000L,
                maxDelayMillis = 5_000L,
                clock = { now },
                sleeper = { delay ->
                    sleeps += delay
                    now += delay
                },
            )

        val scripted =
            ArrayDeque(
                listOf(
                    429 to null,
                    429 to null,
                    429 to null,
                    429 to null,
                    429 to "3",
                    429 to "999",
                    200 to null,
                ),
            )
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(interceptor)
                .addInterceptor { chain ->
                    val (code, retryAfter) = scripted.removeFirst()
                    fakeResponse(chain.request(), code, retryAfter)
                }.build()

        repeat(7) {
            client.newCall(request("https://rate-limited.example/page")).execute().close()
        }

        assertEquals(
            listOf(1_000L, 2_000L, 4_000L, 5_000L, 3_000L, 5_000L),
            sleeps,
        )
    }

    @Test
    fun resetsBackoffStateAfterSuccessfulResponse() {
        var now = 50_000L
        val sleeps = mutableListOf<Long>()
        val interceptor =
            SourceRateLimitBackoffInterceptor(
                baseDelayMillis = 1_500L,
                maxDelayMillis = 60_000L,
                clock = { now },
                sleeper = { delay ->
                    sleeps += delay
                    now += delay
                },
            )

        val codes = ArrayDeque(listOf(429, 429, 200, 200, 429, 200))
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(interceptor)
                .addInterceptor { chain -> fakeResponse(chain.request(), codes.removeFirst()) }
                .build()

        client.newCall(request("https://reset.example/ch/1")).execute().close()
        assertEquals(1, interceptor.consecutiveRateLimitCount("reset.example"))

        client.newCall(request("https://reset.example/ch/2")).execute().close()
        assertEquals(2, interceptor.consecutiveRateLimitCount("reset.example"))

        client.newCall(request("https://reset.example/ch/3")).execute().close()
        assertEquals(0, interceptor.consecutiveRateLimitCount("reset.example"))
        assertEquals(0L, interceptor.remainingBackoffMillis("reset.example"))

        client.newCall(request("https://reset.example/ch/4")).execute().close()
        client.newCall(request("https://reset.example/ch/5")).execute().close()
        assertEquals(1, interceptor.consecutiveRateLimitCount("reset.example"))
        client.newCall(request("https://reset.example/ch/6")).execute().close()

        assertEquals(listOf(1_500L, 3_000L, 1_500L), sleeps)
    }

    private fun request(url: String): Request = Request.Builder().url(url).build()

    private fun fakeResponse(
        request: Request,
        code: Int,
        retryAfter: String? = null,
    ): Response =
        Response
            .Builder()
            .request(request)
            .protocol(Protocol.HTTP_2)
            .code(code)
            .message(if (code == 429) "Too Many Requests" else "OK")
            .body("".toResponseBody())
            .apply {
                if (retryAfter != null) {
                    header(SourceRateLimitBackoffInterceptor.RETRY_AFTER_HEADER, retryAfter)
                }
            }.build()
}
