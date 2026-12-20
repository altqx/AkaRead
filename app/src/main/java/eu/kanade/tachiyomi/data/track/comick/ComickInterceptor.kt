package eu.kanade.tachiyomi.data.track.comick

import eu.kanade.tachiyomi.data.track.comick.dto.ComickOAuth
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Response

class ComickInterceptor(
    private val comick: Comick,
    private val json: Json,
) : Interceptor {
    @Volatile
    private var oauth: ComickOAuth? = comick.restoreToken()

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()

        var currentAuth = oauth ?: throw Exception("Not authenticated with Comick")

        if (currentAuth.isExpired()) {
            currentAuth =
                synchronized(this) {
                    val latest = oauth ?: throw Exception("Not authenticated with Comick")
                    if (!latest.isExpired()) return@synchronized latest

                    val refreshResponse = chain.proceed(ComickApi.refreshTokenRequest(latest.refreshToken))
                    if (refreshResponse.isSuccessful) {
                        with(json) {
                            refreshResponse.parseAs<ComickOAuth>()
                        }.also {
                            setAuth(it)
                            comick.clearAuthExpired()
                        }
                    } else {
                        val code = refreshResponse.code
                        refreshResponse.close()
                        if (code == 400 || code == 401) {
                            comick.markAuthExpired()
                        }
                        latest
                    }
                }
        }

        val response =
            originalRequest
                .newBuilder()
                .addHeader("Authorization", "Bearer ${currentAuth.accessToken}")
                .build()
                .let(chain::proceed)
        if (response.code == 401) {
            comick.markAuthExpired()
        }
        return response
    }

    fun setAuth(oauth: ComickOAuth?) {
        this.oauth = oauth
        comick.saveToken(oauth)
    }
}
