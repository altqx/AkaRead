package app.akaread.data.track.myanimelist

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import kotlinx.serialization.json.Json

class MyAnimeListInterceptor(
    myanimelist: MyAnimeList,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<OAuth>(
        tokenManager =
            myanimelist.jsonTokenManager(
                trackerName = "MyAnimeList",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis) },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.access_token}" },
        refreshToken = { chain, current ->
            executeTokenRefresh<OAuth>(
                chain = chain,
                request = MyAnimeListApi.refreshTokenRequest(current),
                json = json,
            )
        },
    ) {
    fun setAuth(oauth: OAuth?) {
        tokenManager.saveToken(oauth)
    }
}
