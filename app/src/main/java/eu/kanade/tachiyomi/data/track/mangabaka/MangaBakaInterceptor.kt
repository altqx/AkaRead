package eu.kanade.tachiyomi.data.track.mangabaka

import eu.kanade.tachiyomi.data.track.mangabaka.dto.MangaBakaOAuth
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.Response
import uy.kohesive.injekt.injectLazy

class MangaBakaInterceptor(
    private val mangaBaka: MangaBaka,
) : Interceptor {
    private val json: Json by injectLazy()

    private var oauth: MangaBakaOAuth? = mangaBaka.restoreToken()

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()

        var currentAuth = oauth ?: throw Exception("Not authenticated with MangaBaka")

        if (currentAuth.isExpired()) {
            val refreshResponse = chain.proceed(MangaBakaApi.refreshTokenRequest(currentAuth.refreshToken))
            if (refreshResponse.isSuccessful) {
                currentAuth = json.decodeFromString<MangaBakaOAuth>(refreshResponse.body.string())
                setAuth(currentAuth)
                mangaBaka.clearAuthExpired()
            } else {
                val code = refreshResponse.code
                refreshResponse.close()
                if (code == 400 || code == 401) {
                    mangaBaka.markAuthExpired()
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
            mangaBaka.markAuthExpired()
        }
        return response
    }

    fun setAuth(oauth: MangaBakaOAuth?) {
        this.oauth = oauth

        mangaBaka.saveToken(oauth)
    }
}
