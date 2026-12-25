package app.akaread.data.track.yamtrack

import okhttp3.Interceptor
import okhttp3.Response

class YamtrackInterceptor(
    private val tokenProvider: () -> String,
    private val onUnauthorized: () -> Unit = {},
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val request =
            if (original.header("Authorization") != null) {
                original
            } else {
                val token = tokenProvider().trim()
                original
                    .newBuilder()
                    .apply {
                        if (token.isNotEmpty()) {
                            header("Authorization", "Bearer $token")
                        }
                        header("Accept", "application/json")
                    }.build()
            }
        val response = chain.proceed(request)
        if (response.code == 401) {
            onUnauthorized()
        }
        return response
    }
}
