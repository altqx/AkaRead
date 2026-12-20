package app.akaread.data.track.comick

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import app.akaread.data.track.comick.dto.ComickOAuth
import kotlinx.serialization.json.Json

class ComickInterceptor(
    comick: Comick,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<ComickOAuth>(
        tokenManager =
            comick.jsonTokenManager(
                trackerName = "Comick",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis / 1000L) },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.accessToken}" },
        refreshToken = { chain, current ->
            executeTokenRefresh<ComickOAuth>(
                chain = chain,
                request = ComickApi.refreshTokenRequest(current.refreshToken),
                json = json,
            )
        },
    ) {
    fun setAuth(oauth: ComickOAuth?) {
        tokenManager.saveToken(oauth)
    }
}
