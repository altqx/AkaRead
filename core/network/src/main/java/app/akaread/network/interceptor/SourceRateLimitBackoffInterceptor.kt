package app.akaread.network.interceptor

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoField
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class SourceRateLimitBackoffInterceptor(
    private val baseDelayMillis: Long = DEFAULT_BASE_DELAY_MILLIS,
    private val maxDelayMillis: Long = DEFAULT_MAX_DELAY_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleeper: (Long) -> Unit = Thread::sleep,
    private val sourceKeyExtractor: (Request) -> String = ::defaultSourceKey,
) : Interceptor {
    private data class HostBackoffState(
        val consecutiveRateLimits: Int,
        val backoffUntilMillis: Long,
    )

    private val hostStates = ConcurrentHashMap<String, HostBackoffState>()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val key = sourceKeyExtractor(request)

        awaitHostBackoff(key, chain)

        val response = chain.proceed(request)
        when {
            response.code == HTTP_TOO_MANY_REQUESTS -> recordRateLimit(key, response.header(RETRY_AFTER_HEADER))
            response.isSuccessful -> hostStates.remove(key)
        }
        return response
    }

    fun remainingBackoffMillis(sourceKey: String): Long {
        val state = hostStates[sourceKey.lowercase(Locale.ROOT)] ?: return 0L
        return (state.backoffUntilMillis - clock()).coerceAtLeast(0L)
    }

    fun consecutiveRateLimitCount(sourceKey: String): Int =
        hostStates[sourceKey.lowercase(Locale.ROOT)]?.consecutiveRateLimits ?: 0

    fun clear(sourceKey: String? = null) {
        if (sourceKey == null) {
            hostStates.clear()
        } else {
            hostStates.remove(sourceKey.lowercase(Locale.ROOT))
        }
    }

    private fun awaitHostBackoff(
        key: String,
        chain: Interceptor.Chain,
    ) {
        while (true) {
            val state = hostStates[key] ?: return
            val now = clock()
            val remaining = state.backoffUntilMillis - now
            if (remaining <= 0L) return
            if (chain.call().isCanceled()) {
                throw IOException("Canceled")
            }
            try {
                sleeper(remaining)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException("Rate-limit backoff interrupted").apply { initCause(e) }
            }
            if (chain.call().isCanceled()) {
                throw IOException("Canceled")
            }
            if (clock() <= now) return
        }
    }

    private fun recordRateLimit(
        key: String,
        retryAfterHeader: String?,
    ) {
        val now = clock()
        val retryAfterMillis = parseRetryAfterMillis(retryAfterHeader, now)
        hostStates.compute(key) { _, existing ->
            val attempts = (existing?.consecutiveRateLimits ?: 0) + 1
            val delayMillis =
                retryAfterMillis?.coerceAtMost(maxDelayMillis)
                    ?: computeExponentialBackoffMillis(attempts, baseDelayMillis, maxDelayMillis)
            val targetUntil = now + delayMillis
            HostBackoffState(
                consecutiveRateLimits = attempts,
                backoffUntilMillis = maxOf(existing?.backoffUntilMillis ?: 0L, targetUntil),
            )
        }
    }

    companion object {
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val RETRY_AFTER_HEADER = "Retry-After"
        const val SOURCE_KEY_HEADER = "X-AkaRead-Source-Key"
        const val DEFAULT_BASE_DELAY_MILLIS = 2_000L
        const val DEFAULT_MAX_DELAY_MILLIS = 300_000L

        private val RFC_850_FORMATTER: DateTimeFormatter =
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("EEEE, dd-MMM-")
                .appendValueReduced(ChronoField.YEAR, 2, 2, 1970)
                .appendPattern(" HH:mm:ss zzz")
                .toFormatter(Locale.US)

        private val ASCTIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("EEE MMM ")
                .padNext(2)
                .appendValue(ChronoField.DAY_OF_MONTH)
                .appendPattern(" HH:mm:ss yyyy")
                .toFormatter(Locale.US)

        fun defaultSourceKey(request: Request): String =
            request
                .header(SOURCE_KEY_HEADER)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.lowercase(Locale.ROOT)
                ?: request.url.host.lowercase(Locale.ROOT)

        fun computeExponentialBackoffMillis(
            attempt: Int,
            baseDelayMillis: Long = DEFAULT_BASE_DELAY_MILLIS,
            maxDelayMillis: Long = DEFAULT_MAX_DELAY_MILLIS,
        ): Long {
            val safeBase = baseDelayMillis.coerceAtLeast(0L)
            val safeMax = maxDelayMillis.coerceAtLeast(safeBase)
            val shift = (attempt - 1).coerceIn(0, 30)
            val multiplier = 1L shl shift
            if (safeBase > 0L && multiplier > safeMax / safeBase) {
                return safeMax
            }
            return (safeBase * multiplier).coerceAtMost(safeMax)
        }

        // RFC 9110 §10.2.3 allows Retry-After as either delta-seconds or an HTTP-date.
        fun parseRetryAfterMillis(
            headerValue: String?,
            nowMillis: Long,
        ): Long? {
            val trimmed = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            trimmed.toLongOrNull()?.let { seconds ->
                if (seconds < 0L) return null
                return if (seconds > Long.MAX_VALUE / 1_000L) Long.MAX_VALUE else seconds * 1_000L
            }
            val parsedEpochMillis = parseHttpDateEpochMillis(trimmed) ?: return null
            return (parsedEpochMillis - nowMillis).coerceAtLeast(0L)
        }

        private fun parseHttpDateEpochMillis(value: String): Long? {
            try {
                return ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
            }
            try {
                return ZonedDateTime.parse(value, RFC_850_FORMATTER).toInstant().toEpochMilli()
            } catch (_: DateTimeParseException) {
            }
            try {
                val localDateTime = LocalDateTime.parse(value, ASCTIME_FORMATTER)
                return Instant.from(localDateTime.atOffset(ZoneOffset.UTC)).toEpochMilli()
            } catch (_: DateTimeParseException) {
            }
            return null
        }
    }
}
