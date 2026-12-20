package app.akaread.data.track.bangumi

import app.akaread.BuildConfig
import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.executeTokenRefresh
import app.akaread.data.track.auth.jsonTokenManager
import kotlinx.serialization.json.Json

class BangumiInterceptor(
    bangumi: Bangumi,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<OAuth>(
        tokenManager =
            bangumi.jsonTokenManager(
                trackerName = "Bangumi",
                json = json,
                clock = clock,
                isExpired = { token, nowMillis -> token.isExpired(nowMillis / 1000L) },
                normalizeOnSet = { current, incoming ->
                    incoming.copy(
                        created_at = clock.nowMillis() / 1000L,
                        user_id = incoming.user_id ?: current?.user_id,
                    )
                },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.access_token}" },
        extraHeaders =
            mapOf(
                "User-Agent" to
                    "AkaRead/${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID}) " +
                    "(Android) (https://github.com/altqx/AkaRead)",
            ),
        refreshToken = { chain, current ->
            current.refresh_token?.let { refresh ->
                executeTokenRefresh<OAuth>(
                    chain = chain,
                    request = BangumiApi.refreshTokenRequest(refresh),
                    json = json,
                )
            }
        },
    ) {
    fun newAuth(oauth: OAuth?) {
        tokenManager.saveToken(oauth)
    }
}
