package app.akaread.data.track.auth

import app.akaread.core.common.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthStateValidatorTest {
    @Test
    fun stateRoundtripIsSingleUseAndRejectsInvalidInputs() {
        val validator = OAuthStateValidator()

        assertFalse(validator.verify(null))
        assertFalse(validator.verify(""))
        assertFalse(validator.verify("uninitialized"))

        val first = validator.createState()
        assertFalse(first.isEmpty())
        assertFalse(validator.verify(null))
        assertFalse(validator.verify(""))
        assertFalse(validator.verify("${first}x"))
        assertFalse(validator.verify(first.dropLast(1)))

        assertTrue(validator.verify(first))
        assertFalse(validator.verify(first))

        val second = validator.createState()
        assertNotEquals(first, second)
        val third = validator.createState()
        assertNotEquals(second, third)
        assertFalse(validator.verify(second))
        assertTrue(validator.verify(third))
    }

    @Test
    fun pendingLoginGuardConsumesOnce() {
        val guard = PendingLoginGuard()

        assertFalse(guard.consumePending())
        guard.markPending()
        assertTrue(guard.consumePending())
        assertFalse(guard.consumePending())
    }

    @Test
    fun pendingStateAndPkceVerifierSurviveProcessDeathWithinTtl() {
        val backing = mutableMapOf<String, String>()
        val store =
            object : OAuthPendingStore {
                override fun getString(key: String): String? = backing[key]

                override fun putString(
                    key: String,
                    value: String,
                ) {
                    backing[key] = value
                }

                override fun remove(key: String) {
                    backing.remove(key)
                }
            }
        var now = 1_000_000L
        val clock = Clock { now }

        val beforeDeath = OAuthStateValidator("mal", store, clock, ttlMillis = 60_000L)
        val state = beforeDeath.createState(codeVerifier = "pkce_verifier_123")

        now += 30_000L
        val afterDeath = OAuthStateValidator("mal", store, clock, ttlMillis = 60_000L)
        assertTrue(afterDeath.verify(state))
        assertFalse(afterDeath.verify(state))
        assertEquals("pkce_verifier_123", afterDeath.consumeCodeVerifier())
        assertEquals("", afterDeath.consumeCodeVerifier())

        val expiredState = afterDeath.createState(codeVerifier = "expired_verifier")
        now += 60_001L
        val afterExpiry = OAuthStateValidator("mal", store, clock, ttlMillis = 60_000L)
        assertFalse(afterExpiry.verify(expiredState))
        assertEquals("", afterExpiry.consumeCodeVerifier())

        val guardBefore = PendingLoginGuard("hikka", store, clock, ttlMillis = 60_000L)
        guardBefore.markPending()
        now += 10_000L
        val guardAfter = PendingLoginGuard("hikka", store, clock, ttlMillis = 60_000L)
        assertTrue(guardAfter.consumePending())
        assertFalse(guardAfter.consumePending())

        guardAfter.markPending()
        now += 60_001L
        val guardExpired = PendingLoginGuard("hikka", store, clock, ttlMillis = 60_000L)
        assertFalse(guardExpired.consumePending())
    }

    @Test
    fun parseFragmentParamHandlesPositionEncodingAndMissingValues() {
        assertEquals("tok123", parseFragmentParam("access_token=tok123&token_type=Bearer&state=st456", "access_token"))
        assertEquals("Bearer", parseFragmentParam("access_token=tok123&token_type=Bearer&state=st456", "token_type"))
        assertEquals("st456", parseFragmentParam("access_token=tok123&token_type=Bearer&state=st456", "state"))
        assertEquals("a=b+c/d", parseFragmentParam("state=a%3Db%2Bc%2Fd&access_token=t", "state"))
        assertEquals("eq=val", parseFragmentParam("access_token=eq=val", "access_token"))
        assertEquals("", parseFragmentParam("access_token=&state=abc", "access_token"))
        assertNull(parseFragmentParam("flag_only&state=abc", "flag_only"))
        assertNull(parseFragmentParam("state=abc", "access_token"))
        assertNull(parseFragmentParam(null, "state"))
        assertNull(parseFragmentParam("", "state"))
        assertNull(parseFragmentParam("state=%ZZ", "state"))
    }
}
