package app.akaread.data.track.auth

import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Single-use OAuth `state` CSRF token generator and constant-time verifier.
 */
class OAuthStateValidator {
    private val pendingState = AtomicReference<String?>(null)
    private val random = SecureRandom()

    fun createState(): String {
        val bytes = ByteArray(STATE_BYTE_LENGTH)
        random.nextBytes(bytes)
        val state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        pendingState.set(state)
        return state
    }

    fun verify(received: String?): Boolean {
        if (received.isNullOrEmpty()) return false
        val expected = pendingState.get()
        if (expected.isNullOrEmpty()) return false
        val matches =
            MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8),
                received.toByteArray(Charsets.UTF_8),
            )
        return matches && pendingState.compareAndSet(expected, null)
    }

    private companion object {
        const val STATE_BYTE_LENGTH = 16
    }
}

/**
 * Single-use flag guarding OAuth providers that cannot echo a `state` parameter.
 */
class PendingLoginGuard {
    private val pending = AtomicBoolean(false)

    fun markPending() {
        pending.set(true)
    }

    fun consumePending(): Boolean = pending.compareAndSet(true, false)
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
