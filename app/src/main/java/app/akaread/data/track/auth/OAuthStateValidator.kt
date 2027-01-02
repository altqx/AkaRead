package app.akaread.data.track.auth

import android.content.Context
import android.content.SharedPreferences
import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.di.AppGraph
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

interface OAuthPendingStore {
    fun getString(key: String): String?

    fun putString(
        key: String,
        value: String,
    )

    fun remove(key: String)
}

private object SharedPreferencesOAuthPendingStore : OAuthPendingStore {
    private const val PREFS_NAME = "oauth_pending_state"

    private fun prefs(): SharedPreferences? =
        runCatching {
            AppGraph.get().application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }.getOrNull()

    override fun getString(key: String): String? = prefs()?.getString(key, null)

    override fun putString(
        key: String,
        value: String,
    ) {
        prefs()?.edit()?.putString(key, value)?.apply()
    }

    override fun remove(key: String) {
        prefs()?.edit()?.remove(key)?.apply()
    }
}

/**
 * Single-use OAuth `state` CSRF token and PKCE `code_verifier` manager with short-TTL persistence
 * across process death.
 */
class OAuthStateValidator(
    private val storageKey: String? = null,
    private val store: OAuthPendingStore? = if (storageKey != null) SharedPreferencesOAuthPendingStore else null,
    private val clock: Clock = SystemClock,
    private val ttlMillis: Long = DEFAULT_TTL_MILLIS,
) {
    private val lock = Any()
    private val stateSlot = PendingSlot("state")
    private val verifierSlot = PendingSlot("verifier")
    private val random = SecureRandom()

    fun createState(codeVerifier: String? = null): String {
        val bytes = ByteArray(STATE_BYTE_LENGTH)
        random.nextBytes(bytes)
        val state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val now = clock.nowMillis()
        synchronized(lock) {
            stateSlot.setLocked(state, now)
            verifierSlot.setLocked(codeVerifier, now)
        }
        return state
    }

    fun verify(received: String?): Boolean {
        if (received.isNullOrEmpty()) return false
        val now = clock.nowMillis()
        synchronized(lock) {
            val expected = stateSlot.loadLocked(now) ?: return false
            val matches =
                MessageDigest.isEqual(
                    expected.toByteArray(Charsets.UTF_8),
                    received.toByteArray(Charsets.UTF_8),
                )
            if (matches) {
                stateSlot.clearLocked()
            }
            return matches
        }
    }

    fun consumeCodeVerifier(): String {
        val now = clock.nowMillis()
        synchronized(lock) {
            val verifier = verifierSlot.loadLocked(now)
            verifierSlot.clearLocked()
            return verifier.orEmpty()
        }
    }

    private inner class PendingSlot(
        private val suffix: String,
    ) {
        private var value: String? = null
        private var createdAt: Long = 0L

        fun setLocked(
            newValue: String?,
            now: Long,
        ) {
            if (newValue == null) {
                clearLocked()
                return
            }
            value = newValue
            createdAt = now
            val prefix = storageKey
            if (prefix != null && store != null) {
                store.putString("${prefix}_$suffix", newValue)
                store.putString("${prefix}_${suffix}_ts", now.toString())
            }
        }

        fun loadLocked(now: Long): String? {
            val inMemory = value
            if (inMemory != null) {
                if (isExpired(createdAt, now)) {
                    clearLocked()
                    return null
                }
                return inMemory
            }
            val prefix = storageKey ?: return null
            val persistedStore = store ?: return null
            val persisted = persistedStore.getString("${prefix}_$suffix") ?: return null
            val persistedTs = persistedStore.getString("${prefix}_${suffix}_ts")?.toLongOrNull() ?: 0L
            if (isExpired(persistedTs, now)) {
                clearLocked()
                return null
            }
            return persisted
        }

        fun clearLocked() {
            value = null
            createdAt = 0L
            val prefix = storageKey ?: return
            val persistedStore = store ?: return
            persistedStore.remove("${prefix}_$suffix")
            persistedStore.remove("${prefix}_${suffix}_ts")
        }
    }

    private fun isExpired(
        createdAt: Long,
        now: Long,
    ): Boolean = createdAt <= 0L || now < createdAt || now - createdAt > ttlMillis

    companion object {
        private const val STATE_BYTE_LENGTH = 16
        const val DEFAULT_TTL_MILLIS = 15L * 60L * 1000L
    }
}

/**
 * Single-use flag guarding OAuth providers that cannot echo a `state` parameter.
 */
class PendingLoginGuard(
    private val storageKey: String? = null,
    private val store: OAuthPendingStore? = if (storageKey != null) SharedPreferencesOAuthPendingStore else null,
    private val clock: Clock = SystemClock,
    private val ttlMillis: Long = OAuthStateValidator.DEFAULT_TTL_MILLIS,
) {
    private val lock = Any()
    private var pendingCreatedAt: Long? = null

    fun markPending() {
        val now = clock.nowMillis()
        synchronized(lock) {
            pendingCreatedAt = now
            val prefix = storageKey
            if (prefix != null && store != null) {
                store.putString("${prefix}_pending_ts", now.toString())
            }
        }
    }

    fun consumePending(): Boolean {
        val now = clock.nowMillis()
        synchronized(lock) {
            val createdAt =
                pendingCreatedAt
                    ?: storageKey?.let { prefix -> store?.getString("${prefix}_pending_ts")?.toLongOrNull() }
            pendingCreatedAt = null
            storageKey?.let { prefix -> store?.remove("${prefix}_pending_ts") }
            return createdAt != null && createdAt > 0L && now >= createdAt && now - createdAt <= ttlMillis
        }
    }
}

fun parseFragmentParam(
    fragment: String?,
    key: String,
): String? {
    if (fragment.isNullOrEmpty()) return null
    val charset = Charsets.UTF_8.name()
    for (part in fragment.split('&')) {
        val sep = part.indexOf('=')
        if (sep < 0) continue
        if (part.substring(0, sep) != key) continue
        return try {
            URLDecoder.decode(part.substring(sep + 1), charset)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
    return null
}
