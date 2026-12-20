package app.akaread.data.track.mangaupdates

import app.akaread.data.track.auth.OAuthTokenManager
import app.akaread.data.track.auth.TrackerAuthInterceptor

class MangaUpdatesInterceptor(
    mangaUpdates: MangaUpdates,
) : TrackerAuthInterceptor<String>(
        tokenManager =
            OAuthTokenManager(
                trackerName = "MangaUpdates",
                loadToken = mangaUpdates::restoreSession,
                persistToken = {},
                deleteToken = {},
                isExpired = { _, _ -> false },
                markAuthExpired = mangaUpdates::markAuthExpired,
                clearAuthExpired = mangaUpdates::clearAuthExpired,
            ),
        authorizationHeader = { "Authorization" to "Bearer $it" },
    ) {
    fun newAuth(token: String?) {
        tokenManager.saveToken(token)
    }
}
