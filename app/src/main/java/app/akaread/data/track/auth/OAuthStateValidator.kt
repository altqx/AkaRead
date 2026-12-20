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
    private var pendingState: String? = null
    private var pendingStateCreatedAt: Long = 0L
    private var pendingCodeVerifier: String? = null
    private var pendingVerifierCreatedAt: Long = 0L
    private val random = SecureRandom()

    fun createState(codeVerifier: String? = null): String {
        val bytes = ByteArray(STATE_BYTE_LENGTH)
        random.nextBytes(bytes)
        val state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        val now = clock.nowMillis()
        synchronized(lock) {
            pendingState = state
            pendingStateCreatedAt = now
            pendingCodeVerifier = codeVerifier
            pendingVerifierCreatedAt = if (codeVerifier != null) now else 0L
            val prefix = storageKey
            if (prefix != null && store != null) {
                store.putString("${prefix}_state", state)
                store.putString("${prefix}_state_ts", now.toString())
                if (codeVerifier != null) {
                    store.putString("${prefix}_verifier", codeVerifier)
                    store.putString("${prefix}_verifier_ts", now.toString())
                } else {
                    store.remove("${prefix}_verifier")
                    store.remove("${prefix}_verifier_ts")
                }
            }
        }
        return state
    }

    fun verify(received: String?): Boolean {
        if (received.isNullOrEmpty()) return false
        val now = clock.nowMillis()
        synchronized(lock) {
            val expected = loadStateLocked(now) ?: return false
            val matches =
                MessageDigest.isEqual(
                    expected.toByteArray(Charsets.UTF_8),
                    received.toByteArray(Charsets.UTF_8),
                )
            if (matches) {
                clearStateLocked()
            }
            return matches
        }
    }

    fun consumeCodeVerifier(): String {
        val now = clock.nowMillis()
        synchronized(lock) {
            val verifier = loadVerifierLocked(now)
            clearVerifierLocked()
            return verifier.orEmpty()
        }
    }

    private fun loadStateLocked(now: Long): String? {
        val inMemory = pendingState
        if (inMemory != null) {
            if (isExpired(pendingStateCreatedAt, now)) {
                clearStateLocked()
                return null
            }
            return inMemory
        }
        val prefix = storageKey ?: return null
        val persistedStore = store ?: return null
        val persistedState = persistedStore.getString("${prefix}_state") ?: return null
        val persistedTs = persistedStore.getString("${prefix}_state_ts")?.toLongOrNull() ?: 0L
        if (isExpired(persistedTs, now)) {
            clearStateLocked()
            return null
        }
        return persistedState
    }

    private fun loadVerifierLocked(now: Long): String? {
        val inMemory = pendingCodeVerifier
        if (inMemory != null) {
            if (isExpired(pendingVerifierCreatedAt, now)) {
                clearVerifierLocked()
                return null
            }
            return inMemory
        }
        val prefix = storageKey ?: return null
        val persistedStore = store ?: return null
        val persistedVerifier = persistedStore.getString("${prefix}_verifier") ?: return null
        val persistedTs = persistedStore.getString("${prefix}_verifier_ts")?.toLongOrNull() ?: 0L
        if (isExpired(persistedTs, now)) {
            clearVerifierLocked()
            return null
        }
        return persistedVerifier
    }

    private fun clearStateLocked() {
        pendingState = null
        pendingStateCreatedAt = 0L
        val prefix = storageKey ?: return
        val persistedStore = store ?: return
        persistedStore.remove("${prefix}_state")
        persistedStore.remove("${prefix}_state_ts")
    }

    private fun clearVerifierLocked() {
        pendingCodeVerifier = null
        pendingVerifierCreatedAt = 0L
        val prefix = storageKey ?: return
        val persistedStore = store ?: return
        persistedStore.remove("${prefix}_verifier")
        persistedStore.remove("${prefix}_verifier_ts")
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
