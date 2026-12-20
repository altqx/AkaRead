package app.akaread.data.track.kavita

import app.akaread.data.track.auth.TrackerAuthInterceptor
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

class KavitaInterceptor(
    private val kavita: Kavita,
) : Interceptor {
    private val lock = Any()

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val apiUrl = kavita.api.getApiFromUrl(originalRequest.url.toString())
        val authentications =
            kavita.authentications ?: synchronized(lock) {
                kavita.authentications ?: run {
                    kavita.loadOAuth()
                    kavita.authentications
                }
            }
        val jwtToken = authentications?.getToken(apiUrl)
        if (jwtToken.isNullOrEmpty()) {
            throw IOException("Not authenticated with Kavita")
        }

        val authRequest =
            originalRequest
                .newBuilder()
                .header("Authorization", "Bearer $jwtToken")
                .header("User-Agent", TrackerAuthInterceptor.defaultUserAgent())
                .build()

        val response = chain.proceed(authRequest)
        if (response.code == 401) {
            kavita.markAuthExpired()
        }
        return response
    }
}
