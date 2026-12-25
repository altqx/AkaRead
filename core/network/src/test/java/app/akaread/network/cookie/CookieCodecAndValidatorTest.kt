package app.akaread.network.cookie

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CookieCodecAndValidatorTest {
    private val fixedNow = 1_800_000_000L

    @Test
    fun netscapeAndJsonCodecsRoundTripAndAutoDetect() {
        val original =
            listOf(
                ManagedCookie(
                    domain = "reader.example.com",
                    name = "cf_clearance",
                    value = "tok_12345",
                    path = "/",
                    hostOnly = false,
                    expiresAtEpochSeconds = fixedNow + 3600L,
                    secure = true,
                    httpOnly = true,
                    sameSite = CookieSameSite.LAX,
                ),
                ManagedCookie(
                    domain = "api.example.com",
                    name = "session",
                    value = "abc",
                    path = "/v1",
                    hostOnly = true,
                    expiresAtEpochSeconds = null,
                    secure = false,
                    httpOnly = false,
                    sameSite = CookieSameSite.UNSPECIFIED,
                ),
            )

        val netscapeText = NetscapeCookieCodec.format(original)
        assertTrue(netscapeText.contains("#HttpOnly_.reader.example.com\tTRUE\t/\tTRUE\t${fixedNow + 3600L}\tcf_clearance\ttok_12345"))
        val parsedNetscape = CookieImportCodec.parseAuto(netscapeText)
        assertEquals(2, parsedNetscape.size)
        assertTrue(parsedNetscape[0].httpOnly)
        assertEquals("cf_clearance", parsedNetscape[0].name)
        assertNull(parsedNetscape[1].expiresAtEpochSeconds)
        assertTrue(parsedNetscape[1].hostOnly)

        val jsonText = JsonCookieCodec.format(original)
        val parsedJson = CookieImportCodec.parseAuto(jsonText)
        assertEquals(original, parsedJson)
    }

    @Test
    fun validatorEnforcesDomainConfinementPublicSuffixPrefixesAndHeaderInjectionGuards() {
        val sourceUrl = "https://www.manga.example.co.uk/home".toHttpUrl()

        // Same eTLD+1 subdomain is accepted.
        val validSubdomain =
            ManagedCookie(
                domain = "cdn.manga.example.co.uk",
                name = "cf_clearance",
                value = "valid-token",
                path = "/",
                hostOnly = false,
                expiresAtEpochSeconds = fixedNow + 600L,
                secure = true,
                httpOnly = true,
                sameSite = CookieSameSite.NONE,
            )
        assertNull(CookieDomainValidator.validate(validSubdomain, requiredSourceUrl = sourceUrl, nowEpochSeconds = fixedNow))

        // Public suffixes must be rejected (no supercookies).
        assertEquals(
            CookieRejectionReason.PUBLIC_SUFFIX_DOMAIN,
            CookieDomainValidator.validate(ManagedCookie(domain = "co.uk", name = "a", value = "b"), nowEpochSeconds = fixedNow),
        )
        assertEquals(
            CookieRejectionReason.PUBLIC_SUFFIX_DOMAIN,
            CookieDomainValidator.validate(ManagedCookie(domain = ".com", name = "a", value = "b"), nowEpochSeconds = fixedNow),
        )

        // Cross-domain cookies rejected in per-Source import.
        assertEquals(
            CookieRejectionReason.DOMAIN_MISMATCH,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "evil.other.co.uk", name = "sid", value = "1"),
                requiredSourceUrl = sourceUrl,
                nowEpochSeconds = fixedNow,
            ),
        )
        assertEquals(
            CookieRejectionReason.DOMAIN_MISMATCH,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "evil.com", name = "sid", value = "1"),
                requiredSourceUrl = sourceUrl,
                nowEpochSeconds = fixedNow,
            ),
        )

        // CRLF / semicolon injection rejected.
        assertEquals(
            CookieRejectionReason.INVALID_VALUE,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "manga.example.co.uk", name = "sid", value = "1\r\nSet-Cookie: evil=1"),
                requiredSourceUrl = sourceUrl,
                nowEpochSeconds = fixedNow,
            ),
        )
        assertEquals(
            CookieRejectionReason.INVALID_VALUE,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "manga.example.co.uk", name = "sid", value = "1; Domain=.co.uk"),
                requiredSourceUrl = sourceUrl,
                nowEpochSeconds = fixedNow,
            ),
        )
        assertEquals(
            CookieRejectionReason.INVALID_NAME,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "manga.example.co.uk", name = "bad name", value = "1"),
                requiredSourceUrl = sourceUrl,
                nowEpochSeconds = fixedNow,
            ),
        )

        // SameSite=None requires Secure; __Secure- and __Host- enforce RFC 6265bis invariants.
        assertEquals(
            CookieRejectionReason.SAMESITE_NONE_REQUIRES_SECURE,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "manga.example.co.uk", name = "s", value = "1", secure = false, sameSite = CookieSameSite.NONE),
                nowEpochSeconds = fixedNow,
            ),
        )
        assertEquals(
            CookieRejectionReason.PREFIX_INVARIANT,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "manga.example.co.uk", name = "__Secure-tok", value = "1", secure = false),
                nowEpochSeconds = fixedNow,
            ),
        )
        assertEquals(
            CookieRejectionReason.PREFIX_INVARIANT,
            CookieDomainValidator.validate(
                ManagedCookie(
                    domain = "manga.example.co.uk",
                    name = "__Host-tok",
                    value = "1",
                    secure = true,
                    hostOnly = false,
                    path = "/",
                ),
                nowEpochSeconds = fixedNow,
            ),
        )
        assertEquals(
            CookieRejectionReason.EXPIRED,
            CookieDomainValidator.validate(
                ManagedCookie(domain = "manga.example.co.uk", name = "old", value = "1", expiresAtEpochSeconds = fixedNow - 1),
                nowEpochSeconds = fixedNow,
            ),
        )
    }
}
