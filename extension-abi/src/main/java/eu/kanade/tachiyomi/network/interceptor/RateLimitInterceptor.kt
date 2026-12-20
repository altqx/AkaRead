package eu.kanade.tachiyomi.network.interceptor

import android.os.SystemClock
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.ArrayDeque
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toDuration
import kotlin.time.toDurationUnit

/**
 * An OkHttp interceptor that handles rate limiting.
 *
 * This uses `java.util.concurrent` APIs and is the legacy method, kept
 * for compatibility reasons with existing extensions.
 *
 * Examples:
 *
 * permits = 5,  period = 1, unit = seconds  =>  5 requests per second
 * permits = 10, period = 2, unit = minutes  =>  10 requests per 2 minutes
 *
 * @since extension-lib 1.3
 *
 * @param permits {Int}   Number of requests allowed within a period of units.
 * @param period {Long}   The limiting duration. Defaults to 1.
 * @param unit {TimeUnit} The unit of time for the period. Defaults to seconds.
 */
@Deprecated("Use the version with kotlin.time APIs instead.")
fun OkHttpClient.Builder.rateLimit(
    permits: Int,
    period: Long = 1,
    unit: TimeUnit = TimeUnit.SECONDS,
) = addInterceptor(RateLimitInterceptor(null, permits, period.toDuration(unit.toDurationUnit())))

/**
 * An OkHttp interceptor that handles rate limiting.
 *
 * Examples:
 *
 * permits = 5,  period = 1.seconds  =>  5 requests per second
 * permits = 10, period = 2.minutes  =>  10 requests per 2 minutes
 *
 * @since extension-lib 1.5
 *
 * @param permits {Int}     Number of requests allowed within a period of units.
 * @param period {Duration} The limiting duration. Defaults to 1.seconds.
 */
fun OkHttpClient.Builder.rateLimit(
    permits: Int,
    period: Duration = 1.seconds,
) = addInterceptor(RateLimitInterceptor(null, permits, period))

@Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
internal class RateLimitInterceptor(
    private val host: String?,
    private val permits: Int,
    period: Duration,
) : Interceptor {
    private val requestQueue = ArrayDeque<Long>(permits)
    private val rateLimitMillis = period.inWholeMilliseconds
    private val fairLock = Semaphore(1, true)

    init {
        require(permits > 0)
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val call = chain.call()
        if (call.isCanceled()) throw IOException("Canceled")
        val request = chain.request()
        if (host != null && host != request.url.host) return chain.proceed(request)

        val timestamp = reservePermit(call)
        val response = chain.proceed(request)
        if (response.networkResponse == null) {
            synchronized(requestQueue) {
                if (requestQueue.removeFirstOccurrence(timestamp)) {
                    (requestQueue as Object).notifyAll()
                }
            }
        }
        return response
    }

    private fun reservePermit(call: Call): Long =
        try {
            fairLock.acquire()
            try {
                synchronized(requestQueue) { awaitPermit(call) }
            } finally {
                fairLock.release()
            }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException(e)
        }

    private fun awaitPermit(call: Call): Long {
        while (requestQueue.size >= permits) {
            if (call.isCanceled()) throw IOException("Canceled")
            val periodStart = SystemClock.elapsedRealtime() - rateLimitMillis
            while (requestQueue.isNotEmpty() && requestQueue.first <= periodStart) {
                requestQueue.removeFirst()
            }
            if (requestQueue.size >= permits) {
                (requestQueue as Object).wait(requestQueue.first - periodStart)
            }
        }
        if (call.isCanceled()) throw IOException("Canceled")
        return SystemClock.elapsedRealtime().also(requestQueue::addLast)
    }
}
