package app.akaread.data.track.hikka

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.OAuthRefreshHttpException
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import app.akaread.data.track.hikka.dto.HKAuthTokenInfo
import app.akaread.data.track.hikka.dto.HKOAuth
import kotlinx.serialization.json.Json
import okhttp3.internal.closeQuietly

class HikkaInterceptor(
    hikka: Hikka,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<HKOAuth>(
        tokenManager =
            hikka.jsonTokenManager(
                trackerName = "Hikka",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis / 1000L) },
            ),
        authorizationHeader = { "auth" to it.accessToken },
        extraHeaders = mapOf("accept" to "application/json"),
        refreshToken = { chain, current ->
            val refreshResponse = chain.proceed(HikkaApi.refreshTokenRequest(current.accessToken))
            if (!refreshResponse.isSuccessful) {
                val code = refreshResponse.code
                refreshResponse.closeQuietly()
                throw OAuthRefreshHttpException(code)
            }
            refreshResponse.closeQuietly()

            val tokenInfo =
                executeTokenRefresh<HKAuthTokenInfo>(
                    chain = chain,
                    request = HikkaApi.authTokenInfo(current.accessToken),
                    json = json,
                )
            HKOAuth(current.accessToken, tokenInfo.expiration, tokenInfo.created)
        },
    ) {
    fun setAuth(oauth: HKOAuth?) {
        tokenManager.saveToken(oauth)
    }
}
