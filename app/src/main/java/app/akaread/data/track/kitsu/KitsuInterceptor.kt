package app.akaread.data.track.kitsu

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import kotlinx.serialization.json.Json

class KitsuInterceptor(
    kitsu: Kitsu,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<OAuth>(
        tokenManager =
            kitsu.jsonTokenManager(
                trackerName = "Kitsu",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis / 1000L) },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.access_token}" },
        extraHeaders =
            mapOf(
                "Accept" to "application/vnd.api+json",
                "Content-Type" to "application/vnd.api+json",
            ),
        refreshToken = { chain, current ->
            current.refresh_token?.let { refresh ->
                executeTokenRefresh<OAuth>(
                    chain = chain,
                    request = KitsuApi.refreshTokenRequest(refresh),
                    json = json,
                )
            }
        },
    ) {
    fun newAuth(oauth: OAuth?) {
        tokenManager.saveToken(oauth)
    }
}
