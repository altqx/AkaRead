package app.akaread.network

import eu.kanade.tachiyomi.network.AndroidCookieJar

import android.content.Context
import app.akaread.extension.abi.NetworkDelegate
import app.akaread.data.preference.PreferencesHelper
import app.akaread.network.interceptor.CloudflareInterceptor
import app.akaread.network.interceptor.UncaughtExceptionInterceptor
import app.akaread.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class AppNetworkFactory(
    private val context: Context,
    private val preferences: PreferencesHelper,
) : NetworkDelegate {
    override val cookieJar = AndroidCookieJar()

    override val client: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .cookieJar(cookieJar)
            .connectTimeout(30.seconds)
            .readTimeout(30.seconds)
            .callTimeout(2.minutes)
            .cache(Cache(File(context.cacheDir, "network_cache"), 5L * 1024 * 1024))
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor(UserAgentInterceptor(::defaultUserAgent))
            .apply {
                if (preferences.verboseLogging().get()) {
                    addNetworkInterceptor(
                        createHttpLoggingInterceptor(preferences.redactSensitiveHeaders().get()),
                    )
                }
            }.withDoh(preferences.dohProvider())
            .addInterceptor(CloudflareInterceptor(context, cookieJar, ::defaultUserAgent))
            .build()
    }

    override val defaultUserAgent: String
        get() =
            preferences
                .defaultUserAgent()
                .get()
                .replace("\n", " ")
                .trim()
                .ifBlank { preferences.defaultUserAgent().defaultValue }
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
