package app.akaread.data.track.anilist

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.auth.TrackerAuthInterceptor
import app.akaread.data.track.auth.defaultTrackerJson
import app.akaread.data.track.auth.jsonTokenManager
import kotlinx.serialization.json.Json

class AnilistInterceptor(
    anilist: Anilist,
    json: Json = defaultTrackerJson,
    clock: Clock = SystemClock,
) : TrackerAuthInterceptor<OAuth>(
        tokenManager =
            anilist.jsonTokenManager(
                trackerName = "Anilist",
                json = json,
                clock = clock,
                // AniList returns epoch seconds; expire 1 minute early.
                isExpired = { token, nowMillis -> nowMillis > token.expires * 1000L - EXPIRY_BUFFER_MILLIS },
            ),
        authorizationHeader = { "Authorization" to "Bearer ${it.access_token}" },
    ) {
    fun setAuth(oauth: OAuth?) {
        tokenManager.saveToken(oauth)
    }

    companion object {
        private const val EXPIRY_BUFFER_MILLIS = 60_000L
    }
}
