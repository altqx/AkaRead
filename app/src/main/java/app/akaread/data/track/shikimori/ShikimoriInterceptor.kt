package app.akaread.data.track.shikimori

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import kotlinx.serialization.json.Json

class ShikimoriInterceptor(
    shikimori: Shikimori,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<OAuth>(
        tokenManager =
            shikimori.jsonTokenManager(
                trackerName = "Shikimori",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis / 1000L) },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.access_token}" },
        extraHeaders = mapOf("User-Agent" to TrackerAuthInterceptor.defaultUserAgent()),
        refreshToken = { chain, current ->
            current.refresh_token?.let { refresh ->
                executeTokenRefresh<OAuth>(
                    chain = chain,
                    request = ShikimoriApi.refreshTokenRequest(refresh),
                    json = json,
                )
            }
        },
    ) {
    fun newAuth(oauth: OAuth?) {
        tokenManager.saveToken(oauth)
    }
}
