package app.akaread.network

import eu.kanade.tachiyomi.network.POST

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlareSolverrTest {
    @Test
    fun acceptsBaseOrApiUrlsWithoutCredentials() {
        val api = "https://solver.example/prefix/v1".toHttpUrl()
        assertEquals(api, FlareSolverr.endpoint(" solver.example/prefix "))
        assertEquals(api, FlareSolverr.endpoint("https://solver.example/prefix/v1/"))
        assertEquals("http://127.0.0.1:8191/v1".toHttpUrl(), FlareSolverr.endpoint("http://127.0.0.1:8191/"))
        for (input in listOf(
            " ",
            "bad address",
            "ftp://solver.example",
            "https://id:secret@solver.example",
            "https://solver.example/?key=secret",
            "https://solver.example/#fragment",
        )) {
            assertNull(input, FlareSolverr.endpoint(input))
        }
    }

    @Test
    fun sendsOnlyTheSiteOriginAndAcceptsOnlyClearanceForThatHost() {
        val site = "https://reader.example.org:8443/private/series?token=secret".toHttpUrl()
        val solution =
            """
            {
                "status":"ok",
                "message":"Challenge solved!",
                "solution":{
                    "url":"https://reader.example.org:8443/",
                    "status":200,
                    "userAgent":"Browser/123",
                    "cookies":[
                        {"domain":"reader.example.org","name":"session","value":"other"},
                        {"domain":".example.org","name":"cf_clearance","value":"passed","secure":true,"path":"/"}
                    ]
                }
            }
            """.trimIndent()
        val endpoint = requireNotNull(FlareSolverr.endpoint("http://127.0.0.1:8191/proxy"))
        val request = FlareSolverr.request(endpoint, site)
        val body = Buffer()
        requireNotNull(request.body).writeTo(body)
        val result = requireNotNull(FlareSolverr.parseClearance(site, solution))
        assertEquals("POST", request.method)
        assertEquals("http://127.0.0.1:8191/proxy/v1", request.url.toString())
        assertEquals(
            buildJsonObject {
                put("cmd", "request.get")
                put("url", "https://reader.example.org:8443/")
                put("returnOnlyCookies", true)
                put("maxTimeout", 60_000)
            },
            Json.parseToJsonElement(body.readUtf8()),
        )
        assertEquals("Browser/123", result.userAgent)
        assertEquals("cf_clearance", result.cookie.name)
        assertEquals("passed", result.cookie.value)
        assertTrue(result.cookie.hostOnly && result.cookie.httpOnly && result.cookie.secure)
        assertTrue(result.cookie.matches(site))
        assertFalse(result.cookie.matches("https://other.example.org/".toHttpUrl()))

        for (invalid in listOf(
            solution.replace("\"ok\"", "\"error\""),
            solution.replace("https://reader.", "https://different."),
            solution.replace("\".example.org\"", "\".unrelated.org\""),
            solution.replace("passed", "invalid; Domain=example.org"),
            solution.replace("Browser/123", "bad\\nheader"),
            "not json",
        )) {
            assertNull(FlareSolverr.parseClearance(site, invalid))
        }
    }
}
