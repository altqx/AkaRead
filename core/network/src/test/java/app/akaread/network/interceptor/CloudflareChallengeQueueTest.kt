package app.akaread.network.interceptor

import eu.kanade.tachiyomi.network.AndroidCookieJar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class CloudflareChallengeQueueTest {
    @Test
    fun gatesInteractiveChallengesOnEnabledFlagAndForegroundSubscribers() =
        runTest {
            var enabled = true
            val queue = CloudflareChallengeQueue(enabledProvider = { enabled })

            val backgroundChallenge =
                InteractiveCloudflareChallenge(
                    id = queue.nextChallengeId(),
                    host = "bg.example",
                    url = "https://bg.example/",
                    webView = null,
                    onCancel = {},
                )
            // Zero foreground subscribers -> reject immediately so background workers never block.
            assertFalse(queue.enqueue(backgroundChallenge))
            assertTrue(queue.challenges.value.isEmpty())

            val collected = mutableListOf<List<InteractiveCloudflareChallenge>>()
            val collectorJob =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    queue.challenges.collect { collected += it }
                }

            val first =
                InteractiveCloudflareChallenge(
                    id = queue.nextChallengeId(),
                    host = "first.example",
                    url = "https://first.example/",
                    webView = null,
                    onCancel = {},
                )
            val second =
                InteractiveCloudflareChallenge(
                    id = queue.nextChallengeId(),
                    host = "second.example",
                    url = "https://second.example/",
                    webView = null,
                    onCancel = {},
                )

            assertTrue(queue.enqueue(first))
            assertTrue(queue.enqueue(second))
            assertEquals(listOf("first.example", "second.example"), queue.challenges.value.map { it.host })

            enabled = false
            val disabledChallenge =
                InteractiveCloudflareChallenge(
                    id = queue.nextChallengeId(),
                    host = "disabled.example",
                    url = "https://disabled.example/",
                    webView = null,
                    onCancel = {},
                )
            assertFalse(queue.enqueue(disabledChallenge))

            queue.remove(first)
            assertEquals(listOf("second.example"), queue.challenges.value.map { it.host })
            collectorJob.cancel()
        }

    @Test
    fun userCancellationPreventsWaitingSiblingCallsOnSameHostFromRePrompting() {
        val resolverEntered = CountDownLatch(1)
        val releaseCancel = CountDownLatch(1)
        val resolverCalls = AtomicInteger(0)

        val resolver =
            object : ChallengeResolver {
                override fun resolve(
                    url: HttpUrl,
                    requestHeaders: Headers,
                ): ChallengeResolution {
                    resolverCalls.incrementAndGet()
                    resolverEntered.countDown()
                    releaseCancel.await(5, TimeUnit.SECONDS)
                    return ChallengeResolution.CanceledByUser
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
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(403)
                        .message("Forbidden")
                        .header("Server", "cloudflare")
                        .header("cf-mitigated", "challenge")
                        .body("challenge".toResponseBody())
                        .build()
                }.build()

        val executor = Executors.newFixedThreadPool(2)
        try {
            val firstFuture =
                executor.submit {
                    assertThrows(CloudflareBypassException::class.java) {
                        client.newCall(Request.Builder().url("https://samehost.example/1").build()).execute()
                    }
                }
            assertTrue(resolverEntered.await(5, TimeUnit.SECONDS))

            val secondFuture =
                executor.submit {
                    assertThrows(CloudflareBypassException::class.java) {
                        client.newCall(Request.Builder().url("https://samehost.example/2").build()).execute()
                    }
                }
            // Wait until the sibling call blocks on the host write lock, then cancel the first.
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            while (System.nanoTime() < deadline && !secondFuture.isDone) {
                Thread.yield()
                if (System.nanoTime() > deadline - TimeUnit.MILLISECONDS.toNanos(1800)) break
            }
            releaseCancel.countDown()

            firstFuture.get(5, TimeUnit.SECONDS)
            secondFuture.get(5, TimeUnit.SECONDS)
            assertEquals(1, resolverCalls.get())
        } finally {
            executor.shutdownNow()
        }
    }
}
