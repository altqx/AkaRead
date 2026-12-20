package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.network.interceptor.CloudflareInterceptor
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import timber.log.Timber
import uy.kohesive.injekt.injectLazy
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class NetworkHelper(
    val context: Context,
) {
    private val preferences: PreferencesHelper by injectLazy()

    val cookieJar = AndroidCookieJar()

    val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30.seconds)
            .readTimeout(30.seconds)
            .callTimeout(2.minutes)
            .cache(Cache(File(context.cacheDir, "network_cache"), 5L * 1024 * 1024))
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
            .apply {
                if (preferences.verboseLogging().get()) {
                    addNetworkInterceptor(
                        createHttpLoggingInterceptor(preferences.redactSensitiveHeaders().get()),
                    )
                }
            }.withDoh(preferences.dohProvider())
            .addInterceptor(CloudflareInterceptor(context, cookieJar, ::defaultUserAgentProvider))
            .build()
    }

    /**
     * @deprecated The regular client handles Cloudflare by default since extensions-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient
        get() = client

    val defaultUserAgent
        get() =
            preferences
                .defaultUserAgent()
                .get()
                .replace("\n", " ")
                .trim()
                .ifBlank { preferences.defaultUserAgent().defaultValue }

    fun defaultUserAgentProvider() = defaultUserAgent

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"
    }
}

private val SENSITIVE_HEADERS = listOf("Authorization", "Auth", "Cookie", "Set-Cookie")

internal fun createHttpLoggingInterceptor(
    redactSensitiveHeaders: Boolean,
    logger: HttpLoggingInterceptor.Logger = HttpLoggingInterceptor.Logger { Timber.tag("OkHttp").v(it) },
): HttpLoggingInterceptor =
    HttpLoggingInterceptor(logger).apply {
        level = HttpLoggingInterceptor.Level.HEADERS
        if (redactSensitiveHeaders) {
            SENSITIVE_HEADERS.forEach(::redactHeader)
        }
    }
