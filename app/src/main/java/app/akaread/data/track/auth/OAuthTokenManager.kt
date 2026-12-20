package app.akaread.data.track.auth

import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.data.track.TrackService
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

class OAuthTokenManager<T : Any>(
    private val trackerName: String,
    private val loadToken: () -> T?,
    private val persistToken: (T) -> Unit,
    private val deleteToken: () -> Unit,
    private val isExpired: (token: T, nowMillis: Long) -> Boolean,
    private val markAuthExpired: () -> Unit = {},
    private val clearAuthExpired: () -> Unit = {},
    private val clock: Clock = SystemClock,
    private val normalizeOnSet: (current: T?, incoming: T) -> T = { _, incoming -> incoming },
) {
    private val lock = Any()

    @Volatile
    private var cachedToken: T? = null

    @Volatile
    private var loaded: Boolean = false

    fun getToken(): T? {
        if (loaded) return cachedToken
        return synchronized(lock) {
            loadTokenIfNeededLocked()
        }
    }

    fun isExpired(
        token: T,
        nowMillis: Long = clock.nowMillis(),
    ): Boolean = isExpired.invoke(token, nowMillis)

    fun saveToken(token: T?) {
        synchronized(lock) {
            if (token == null) {
                cachedToken = null
                loaded = true
                deleteToken()
            } else {
                val normalized = normalizeOnSet(cachedToken, token)
                cachedToken = normalized
                loaded = true
                persistToken(normalized)
                clearAuthExpired()
            }
        }
    }

    fun clear() {
        saveToken(null)
    }

    fun markAuthExpired() {
        markAuthExpired.invoke()
    }

    fun clearAuthExpired() {
        clearAuthExpired.invoke()
    }

    fun requireValidToken(refreshToken: (T) -> T?): T {
        val current = getToken() ?: throw IOException("Not authenticated with $trackerName")
        if (!isExpired(current, clock.nowMillis())) {
            return current
        }
        synchronized(lock) {
            val latest = loadTokenIfNeededLocked() ?: throw IOException("Not authenticated with $trackerName")
            if (!isExpired(latest, clock.nowMillis())) {
                return latest
            }
            val refreshed =
                try {
                    refreshToken(latest)
                } catch (e: IOException) {
                    markAuthExpired()
                    throw e
                } catch (e: Exception) {
                    markAuthExpired()
                    throw IOException("Failed to refresh token for $trackerName", e)
                } ?: run {
                    markAuthExpired()
                    throw IOException("Token expired for $trackerName")
                }
            val normalized = normalizeOnSet(latest, refreshed)
            cachedToken = normalized
            loaded = true
            persistToken(normalized)
            clearAuthExpired()
            return normalized
        }
    }

    private fun loadTokenIfNeededLocked(): T? {
        if (!loaded) {
            cachedToken = loadToken()
            loaded = true
        }
        return cachedToken
    }
}

internal val defaultTrackerJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

internal inline fun <reified T : Any> TrackService.jsonTokenManager(
    trackerName: String,
    json: Json,
    clock: Clock = SystemClock,
    noinline isExpired: (token: T, nowMillis: Long) -> Boolean,
    noinline normalizeOnSet: (current: T?, incoming: T) -> T = { _, incoming -> incoming },
): OAuthTokenManager<T> {
    val preference = trackPreferences.trackToken(this)
    return OAuthTokenManager(
        trackerName = trackerName,
        loadToken = {
            val raw = preference.get()
            if (raw.isBlank() || raw == "null") {
                null
            } else {
                runCatching { json.decodeFromString<T>(raw) }.getOrNull()
            }
        },
        persistToken = { token -> preference.set(json.encodeToString(token)) },
        deleteToken = { preference.delete() },
        isExpired = isExpired,
        markAuthExpired = { markAuthExpired() },
        clearAuthExpired = { clearAuthExpired() },
        clock = clock,
        normalizeOnSet = normalizeOnSet,
    )
}
