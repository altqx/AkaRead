package app.akaread.data.track.auth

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
