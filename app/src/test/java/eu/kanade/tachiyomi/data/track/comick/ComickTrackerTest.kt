package eu.kanade.tachiyomi.data.track.comick

import eu.kanade.tachiyomi.data.preference.Preference
import eu.kanade.tachiyomi.data.track.TrackManager
import eu.kanade.tachiyomi.data.track.TrackPreferences
import eu.kanade.tachiyomi.data.track.comick.dto.ComickLibraryEntry
import eu.kanade.tachiyomi.data.track.comick.dto.ComickOAuth
import eu.kanade.tachiyomi.data.track.comick.dto.ComickSearchResult
import eu.kanade.tachiyomi.data.track.comick.dto.ComickTitleLookupResult
import eu.kanade.tachiyomi.data.track.comick.dto.ComickUser
import eu.kanade.tachiyomi.data.track.extractTrackSearchId
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComickTrackerTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun comickIdAndStatusScoreMappingsRoundTrip() {
        assertEquals(12, TrackManager.COMICK)
        assertEquals(
            listOf(
                Comick.READING,
                Comick.COMPLETED,
                Comick.ON_HOLD,
                Comick.DROPPED,
                Comick.PLAN_TO_READ,
            ),
            Comick.STATUS_LIST,
        )
        assertEquals(Comick.PLAN_TO_READ, Comick.DEFAULT_STATUS)
        assertEquals(0, Comick.DEFAULT_SCORE)

        Comick.STATUS_LIST.forEach { status ->
            assertEquals(status, status.toApiListStatus().fromApiListStatus())
        }

        assertEquals(IntRange(0, 10).map(Int::toString), Comick.SCORE_LIST)
        for (score in 0..10) {
            assertEquals(score.toString(), Comick.displayScore(score.toFloat()))
        }
        assertEquals("7", Comick.displayScore(7.9f))
        assertEquals("0", Comick.displayScore(0f))
    }

    @Test
    fun comickHidAndIdPrefixLookupRoundTripAndRejectInvalidInput() {
        val hid = "AbCd1234"
        val numericId = hid.asHidToLong()
        assertEquals(hid, numericId.toHid())
        assertEquals("AAAAAAAA", 0L.toHid())
        assertEquals(0L, "AAAAAAAA".asHidToLong())

        assertEquals(hid, "id:$hid".extractTrackSearchId()?.let(::parseComickHid))
        assertEquals(hid, "id: $hid ".extractTrackSearchId()?.let(::parseComickHid))
        assertNull("id:short".extractTrackSearchId()?.let(::parseComickHid))
        assertNull("id:toolonghid".extractTrackSearchId()?.let(::parseComickHid))
        assertNull("id:bad!char".extractTrackSearchId()?.let(::parseComickHid))
        assertNull("one piece".extractTrackSearchId())
    }

    @Test
    fun parsesComickDtosAndOAuthExpiry() {
        val searchResult =
            json.decodeFromString<ComickSearchResult>(
                """
                {
                  "data": [
                    {
                      "hid": "AbCd1234",
                      "title": "Solo Leveling",
                      "year": 2018,
                      "description": "Weakest hunter rises.",
                      "status": 2,
                      "bayesian_rating": 8.9,
                      "cover_url": "https://meo.comick.pictures/cover.jpg",
                      "country": "kr",
                      "url": "https://comick.io/comic/solo-leveling"
                    },
                    {
                      "hid": "EfGh5678",
                      "title": "Untitled Draft",
                      "year": null,
                      "description": null,
                      "status": null,
                      "bayesian_rating": null,
                      "cover_url": null,
                      "country": "jp",
                      "url": "https://comick.io/comic/untitled"
                    }
                  ]
                }
                """.trimIndent(),
            )
        val first = searchResult.data[0].toTrackSearch(TrackManager.COMICK)
        assertEquals(TrackManager.COMICK, first.sync_id)
        assertEquals("AbCd1234".asHidToLong(), first.media_id)
        assertEquals("Solo Leveling", first.title)
        assertEquals("2018", first.start_date)
        assertEquals("Weakest hunter rises.", first.summary)
        assertEquals("Completed", first.publishing_status)
        assertEquals("Manhwa", first.publishing_type)
        assertEquals(8.9f, first.score, 0.001f)
        assertEquals("https://meo.comick.pictures/cover.jpg", first.cover_url)
        assertEquals("https://comick.io/comic/solo-leveling", first.tracking_url)

        val second = searchResult.data[1].toTrackSearch(TrackManager.COMICK)
        assertEquals("", second.start_date)
        assertEquals("", second.summary)
        assertEquals("", second.publishing_status)
        assertEquals("Manga", second.publishing_type)
        assertEquals(-1f, second.score, 0.001f)
        assertEquals("", second.cover_url)

        val lookup =
            json
                .decodeFromString<ComickTitleLookupResult>(
                    """
                    {
                      "data": {
                        "hid": "AbCd1234",
                        "title": "Solo Leveling",
                        "year": 2018,
                        "status": 1,
                        "country": "cn",
                        "url": "https://comick.io/comic/solo-leveling"
                      }
                    }
                    """.trimIndent(),
                ).data
                .toTrackSearch(TrackManager.COMICK)
        assertEquals("Ongoing", lookup.publishing_status)
        assertEquals("Manhua", lookup.publishing_type)

        val libraryTrack =
            json
                .decodeFromString<ComickLibraryEntry>(
                    """
                    {
                      "data": {
                        "hid": "AbCd1234",
                        "title": "Solo Leveling",
                        "status": 2,
                        "progress": { "number": "179.5" },
                        "rating": 9.0
                      }
                    }
                    """.trimIndent(),
                ).toTrack(TrackManager.COMICK)
        assertEquals(TrackManager.COMICK, libraryTrack.sync_id)
        assertEquals("AbCd1234".asHidToLong(), libraryTrack.media_id)
        assertEquals(Comick.COMPLETED, libraryTrack.status)
        assertEquals(179.5f, libraryTrack.last_chapter_read, 0.001f)
        assertEquals(9f, libraryTrack.score, 0.001f)

        val user = json.decodeFromString<ComickUser>("""{"id":"u1","username":"reader"}""")
        assertEquals("u1", user.id)
        assertEquals("reader", user.username)

        val oauth =
            json.decodeFromString<ComickOAuth>(
                """
                {
                  "access_token": "tok",
                  "expires_at": 1000,
                  "refresh_token": "ref",
                  "scope": "library:read library:write offline_access"
                }
                """.trimIndent(),
            )
        assertFalse(oauth.isExpired(nowSeconds = 939))
        assertTrue(oauth.isExpired(nowSeconds = 940))
    }

    @Test
    fun trackerDisplayUsernameAndAuthExpiredKeysArePrivate() {
        assertTrue(Preference.isPrivate(TrackPreferences.trackUsername(TrackManager.COMICK)))
        assertTrue(Preference.isPrivate(TrackPreferences.trackDisplayUsername(TrackManager.COMICK)))
        assertTrue(Preference.isPrivate(TrackPreferences.trackAuthExpired(TrackManager.COMICK)))
    }
}
