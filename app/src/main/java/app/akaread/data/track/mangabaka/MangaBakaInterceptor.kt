package app.akaread.data.track.mangabaka

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import app.akaread.data.track.mangabaka.dto.MangaBakaOAuth
import kotlinx.serialization.json.Json

class MangaBakaInterceptor(
    mangaBaka: MangaBaka,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<MangaBakaOAuth>(
        tokenManager =
            mangaBaka.jsonTokenManager(
                trackerName = "MangaBaka",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis / 1000L) },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.accessToken}" },
        refreshToken = { chain, current ->
            executeTokenRefresh<MangaBakaOAuth>(
                chain = chain,
                request = MangaBakaApi.refreshTokenRequest(current.refreshToken),
                json = json,
            )
        },
    ) {
    fun setAuth(oauth: MangaBakaOAuth?) {
        tokenManager.saveToken(oauth)
    }
}
