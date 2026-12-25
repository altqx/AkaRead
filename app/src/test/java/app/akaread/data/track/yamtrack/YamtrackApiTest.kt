package app.akaread.data.track.yamtrack

import app.akaread.data.backup.BackupConst
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackPreferences
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class YamtrackApiTest {
    @Test
    fun normalizesBaseUrlAndRejectsUnsafeSchemesOrEmbeddedCredentials() {
        assertEquals("https://yamtrack.home.lan", YamtrackApi.normalizeBaseUrl("https://yamtrack.home.lan/"))
        assertEquals("http://192.168.1.50:8000", YamtrackApi.normalizeBaseUrl("http://192.168.1.50:8000/api/v1/"))
        assertEquals("https://host.example/sub", YamtrackApi.normalizeBaseUrl("https://host.example/sub/api/v1"))

        for (bad in listOf("ftp://yamtrack.local", "javascript:alert(1)", "https://user:pass@yamtrack.local", "not-a-url")) {
            try {
                YamtrackApi.normalizeBaseUrl(bad)
                fail("Expected IllegalArgumentException for $bad")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun mapsStatusesMaxProgressPlaceholderRemoteIdsDatesAndExcludesPrivateCredsFromBackup() {
        assertEquals(0, Yamtrack.PLANNING)
        assertEquals(1, Yamtrack.READING)
        assertEquals(2, Yamtrack.PAUSED)
        assertEquals(3, Yamtrack.COMPLETED)
        assertEquals(4, Yamtrack.DROPPED)

        assertEquals(0, YamtrackApi.normalizeTotalChapters(null))
        assertEquals(0, YamtrackApi.normalizeTotalChapters(0))
        assertEquals(0, YamtrackApi.normalizeTotalChapters(1))
        assertEquals(135, YamtrackApi.normalizeTotalChapters(135))

        val id1 = YamtrackApi.stableRemoteId("mangaupdates", "abc123xyz")
        val id2 = YamtrackApi.stableRemoteId("mangaupdates", "abc123xyz")
        val id3 = YamtrackApi.stableRemoteId("mal", "abc123xyz")
        assertTrue(id1 > 0L)
        assertEquals(id1, id2)
        assertNotEquals(id1, id3)

        val parsedA = YamtrackApi.parseTrackingTarget("https://yam.lan/media/manga/mangaupdates/7x9ab")
        assertEquals(YamtrackTarget("mangaupdates", "7x9ab"), parsedA)
        val parsedB = YamtrackApi.parseTrackingTarget("https://yam.lan/details/mal/manga/151971/slug")
        assertEquals(YamtrackTarget("mal", "151971"), parsedB)

        val epoch = YamtrackApi.parseIsoDate("2026-10-26T16:18:18Z")
        assertEquals("2026-10-26", YamtrackApi.formatIsoDate(epoch))
        assertEquals(epoch, YamtrackApi.parseIsoDate("2026-10-26"))

        assertFalse(
            BackupConst.shouldBackupAppPreference(
                TrackPreferences.trackUsername(TrackManager.YAMTRACK),
                includePrivate = false,
            ),
        )
    }

    @Test
    fun apiAndInterceptorSendBearerAuthEncodeAlphanumericPathSegmentsAndFlag401() =
        runBlocking {
            val captured = mutableListOf<Request>()
            var unauthorizedFlagged = false
            val fakeClient =
                OkHttpClient
                    .Builder()
                    .addInterceptor(
                        YamtrackInterceptor(
                            tokenProvider = { "tok_secret_123" },
                            onUnauthorized = { unauthorizedFlagged = true },
                        ),
                    ).addInterceptor { chain ->
                        val req = chain.request()
                        captured.add(req)
                        val (code, body) =
                            when {
                                req.url.encodedPath.endsWith("/api/v1/statistics/") ->
                                    200 to """{"total":5}"""
                                req.url.encodedPath.endsWith("/api/v1/search/manga/") ->
                                    200 to """{"results":[{"media_id":"mu_42/a","source":"mangaupdates","media_type":"manga","title":"Frieren","image":"https://img/1.jpg"}]}"""
                                req.method == "GET" && req.url.encodedPath.contains("/api/v1/media/manga/") ->
                                    200 to """{"media_id":"mu_42/a","source":"mangaupdates","title":"Frieren","max_progress":1,"tracked":true,"consumptions":[{"status":1,"progress":42,"score":9.5,"start_date":"2026-01-02"}]}"""
                                req.method == "DELETE" ->
                                    401 to """{"detail":"Invalid token"}"""
                                else ->
                                    200 to """{"tracked":true,"status":1,"progress":10}"""
                            }
                        Response
                            .Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(code)
                            .message(if (code == 200) "OK" else "Unauthorized")
                            .body(body.toResponseBody("application/json".toMediaType()))
                            .build()
                    }.build()

            val api = YamtrackApi(client = fakeClient, baseUrlProvider = { "https://yamtrack.lan" })

            assertEquals("https://yamtrack.lan", api.verifyCredentials("https://yamtrack.lan/", "tok_secret_123"))
            assertEquals("Bearer tok_secret_123", captured.last().header("Authorization"))

            val searchResults = api.search("Frieren")
            assertEquals(1, searchResults.size)
            assertEquals("mu_42/a", searchResults.first().mediaId)

            val details = api.getMedia("mangaupdates", "mu_42/a")
            assertEquals("Bearer tok_secret_123", captured.last().header("Authorization"))
            assertTrue(captured.last().url.encodedPath.contains("mu_42%2Fa"))
            assertEquals(0, YamtrackApi.normalizeTotalChapters(details.maxProgress))
            assertEquals(9.5f, details.consumptions.first().score)

            try {
                api.deleteMedia("mangaupdates", "mu_42/a")
                fail("Expected HTTP 401 exception")
            } catch (_: Exception) {
            }
            assertTrue(unauthorizedFlagged)
        }
}
