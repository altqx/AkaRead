package app.akaread.data.track.auth

import app.akaread.BuildConfig
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.internal.closeQuietly
import java.io.IOException

open class TrackerAuthInterceptor<T : Any>(
    protected val tokenManager: OAuthTokenManager<T>,
    private val authorizationHeader: (T) -> Pair<String, String>,
    private val extraHeaders: Map<String, String> = emptyMap(),
    private val refreshToken: (Interceptor.Chain, T) -> T? = { _, _ -> null },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenManager.requireValidToken { current -> refreshToken(chain, current) }
        val (headerName, headerValue) = authorizationHeader(token)
        val requestBuilder =
            chain
                .request()
                .newBuilder()
                .header(headerName, headerValue)
        extraHeaders.forEach { (name, value) ->
            requestBuilder.header(name, value)
        }
        val response = chain.proceed(requestBuilder.build())
        if (response.code == 401) {
            tokenManager.markAuthExpired()
        }
        return response
    }

    companion object {
        fun defaultUserAgent(): String = "AkaRead/${BuildConfig.VERSION_NAME}"
    }
}

internal inline fun <reified T : Any> executeTokenRefresh(
    chain: Interceptor.Chain,
    request: Request,
    json: Json,
): T {
    val response = chain.proceed(request)
    if (!response.isSuccessful) {
        val code = response.code
        response.closeQuietly()
        throw IOException("Token refresh failed with HTTP $code")
    }
    return response.use {
        json.decodeFromString<T>(it.body.string())
    }
}
