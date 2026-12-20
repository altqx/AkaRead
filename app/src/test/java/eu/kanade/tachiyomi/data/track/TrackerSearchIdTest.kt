package eu.kanade.tachiyomi.data.track

import eu.kanade.tachiyomi.data.track.anilist.AnilistApi
import eu.kanade.tachiyomi.data.track.bangumi.Subject
import eu.kanade.tachiyomi.data.track.hikka.HikkaApi
import eu.kanade.tachiyomi.data.track.hikka.dto.HKManga
import eu.kanade.tachiyomi.data.track.hikka.stringToNumber
import eu.kanade.tachiyomi.data.track.kitsu.KitsuApi
import eu.kanade.tachiyomi.data.track.mangaupdates.dto.Record
import eu.kanade.tachiyomi.data.track.shikimori.ShikimoriApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerSearchIdTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesIdPrefixAndRejectsInvalidIds() {
        assertEquals("123", "id:123".extractTrackSearchId())
        assertEquals("456", "id: 456 ".extractTrackSearchId())
        assertEquals("one-piece-slug", "id: one-piece-slug ".extractTrackSearchId())
        assertEquals("", "id:".extractTrackSearchId())
        assertEquals("", "id:   ".extractTrackSearchId())
        assertNull("one piece".extractTrackSearchId())
        assertNull("ID:INVADED".extractTrackSearchId())

        assertEquals(123, parseTrackIntId("123"))
        assertEquals(42, parseTrackIntId(" 42 "))
        assertNull(parseTrackIntId("0"))
        assertNull(parseTrackIntId("-5"))
        assertNull(parseTrackIntId("abc"))
        assertNull(parseTrackIntId(""))
        assertNull(parseTrackIntId("999999999999"))

        assertEquals(19507943898L, parseMangaUpdatesId("19507943898"))
        assertEquals(12345L, parseMangaUpdatesId(" 12345 "))
        assertEquals(35359653256L, parseMangaUpdatesId("g8s832g"))
        assertNull(parseMangaUpdatesId("0"))
        assertNull(parseMangaUpdatesId("-1"))
        assertNull(parseMangaUpdatesId(""))
        assertNull(parseMangaUpdatesId("foo-bar"))
        assertNull(parseMangaUpdatesId("+abc"))
        assertNull(parseMangaUpdatesId("zzzzzzzzzzzzzzzzzz"))
    }

    @Test
    fun parsesAnilistDetailsFixtureAndEmptyGraphQlResponses() {
        val response =
            json.decodeFromString<JsonObject>(
                """
                {
                  "data": {
                    "Page": {
                      "media": [
                        {
                          "id": 30013,
                          "title": { "userPreferred": "One Piece" },
                          "coverImage": { "large": "https://s4.anilist.co/file/anilistcdn/media/manga/cover/medium/bx30013.png" },
                          "format": "MANGA",
                          "status": "RELEASING",
                          "chapters": null,
                          "description": "A pirate adventure.",
                          "startDate": { "year": 1997, "month": 7, "day": 22 }
                        }
                      ]
                    }
                  }
                }
                """.trimIndent(),
            )

        val track = AnilistApi.parseSearchResponse(response).single()
        assertEquals(TrackManager.ANILIST, track.sync_id)
        assertEquals(30013L, track.media_id)
        assertEquals("One Piece", track.title)
        assertEquals(0, track.total_chapters)
        assertEquals("MANGA", track.publishing_type)
        assertEquals("RELEASING", track.publishing_status)
        assertEquals("A pirate adventure.", track.summary)
        assertEquals("https://anilist.co/manga/30013", track.tracking_url)
        assertEquals("1997-07-22", track.start_date)

        assertTrue(AnilistApi.parseSearchResponse(json.decodeFromString("""{"data":{"Page":{"media":[]}}}""")).isEmpty())
        assertTrue(AnilistApi.parseSearchResponse(json.decodeFromString("""{"data":{"Page":null}}""")).isEmpty())
    }

    @Test
    fun parsesKitsuDetailsFixtureAndHandlesNullFields() {
        val ongoing =
            json.decodeFromString<JsonObject>(
                """
                {
                  "id": "38",
                  "type": "manga",
                  "attributes": {
                    "canonicalTitle": "One Piece",
                    "synopsis": "Gol D. Roger was known as the Pirate King.",
                    "chapterCount": null,
                    "subtype": "manga",
                    "startDate": "1997-07-22",
                    "endDate": null,
                    "posterImage": { "original": "https://media.kitsu.app/manga/poster_images/38/original.jpg" }
                  }
                }
                """.trimIndent(),
            )
        val ongoingTrack = KitsuApi.parseMangaDetails(ongoing)
        assertEquals(TrackManager.KITSU, ongoingTrack.sync_id)
        assertEquals(38L, ongoingTrack.media_id)
        assertEquals("One Piece", ongoingTrack.title)
        assertEquals(0, ongoingTrack.total_chapters)
        assertEquals("Publishing", ongoingTrack.publishing_status)
        assertEquals("manga", ongoingTrack.publishing_type)
        assertEquals("1997-07-22", ongoingTrack.start_date)
        assertEquals("https://media.kitsu.app/manga/poster_images/38/original.jpg", ongoingTrack.cover_url)
        assertEquals("https://kitsu.io/manga/38", ongoingTrack.tracking_url)

        val finished =
            json.decodeFromString<JsonObject>(
                """
                {
                  "id": "100",
                  "type": "manga",
                  "attributes": {
                    "canonicalTitle": "Completed Series",
                    "synopsis": null,
                    "chapterCount": 42,
                    "subtype": null,
                    "mangaType": "manhwa",
                    "startDate": "2010-01-01",
                    "endDate": "2015-06-01",
                    "posterImage": null
                  }
                }
                """.trimIndent(),
            )
        val finishedTrack = KitsuApi.parseMangaDetails(finished)
        assertEquals(100L, finishedTrack.media_id)
        assertEquals(42, finishedTrack.total_chapters)
        assertEquals("Finished", finishedTrack.publishing_status)
        assertEquals("manhwa", finishedTrack.publishing_type)
        assertEquals("", finishedTrack.cover_url)
        assertEquals("", finishedTrack.summary)
    }

    @Test
    fun parsesBangumiShikimoriHikkaAndMangaUpdatesFixtures() {
        val bangumi =
            json
                .decodeFromString<Subject>(
                    """
                    {
                      "id": 3510,
                      "name": "ONE PIECE",
                      "name_cn": "海贼王",
                      "summary": "  Adventure story.  ",
                      "date": "1997-07-22",
                      "images": { "common": "https://lain.bgm.tv/pic/cover/c/12/34/3510.jpg" },
                      "eps": 1100,
                      "rating": { "score": 9.1 },
                      "platform": "漫画"
                    }
                    """.trimIndent(),
                ).toTrackSearch()
        assertEquals(TrackManager.BANGUMI, bangumi.sync_id)
        assertEquals(3510L, bangumi.media_id)
        assertEquals("海贼王", bangumi.title)
        assertEquals(1100, bangumi.total_chapters)
        assertEquals(9.1f, bangumi.score, 0.001f)
        assertEquals("https://bangumi.tv/subject/3510", bangumi.tracking_url)
        assertEquals("1997-07-22", bangumi.start_date)

        val shikimori =
            ShikimoriApi.jsonToSearch(
                json.decodeFromString(
                    """
                    {
                      "id": 13,
                      "name": "One Piece",
                      "chapters": null,
                      "image": { "preview": "/system/mangas/preview/13.jpg" },
                      "url": "/mangas/13-one-piece",
                      "status": "ongoing",
                      "kind": "manga",
                      "aired_on": "1997-07-22"
                    }
                    """.trimIndent(),
                ),
            )
        assertEquals(TrackManager.SHIKIMORI, shikimori.sync_id)
        assertEquals(13L, shikimori.media_id)
        assertEquals("One Piece", shikimori.title)
        assertEquals(0, shikimori.total_chapters)
        assertEquals("https://shikimori.one/system/mangas/preview/13.jpg", shikimori.cover_url)
        assertEquals("https://shikimori.one/mangas/13-one-piece", shikimori.tracking_url)
        assertEquals("manga", shikimori.publishing_type)
        assertEquals("ongoing", shikimori.publishing_status)

        val hikka =
            json
                .decodeFromString<HKManga>(
                    """
                    {
                      "data_type": "manga",
                      "title_original": "One Piece",
                      "title_en": "One Piece",
                      "media_type": "manga",
                      "chapters": 1100,
                      "translated_ua": true,
                      "status": "ongoing",
                      "image": "https://cdn.hikka.io/one-piece.jpg",
                      "scored_by": 1000,
                      "score": 9.2,
                      "slug": "one-piece-1234",
                      "start_date": 1562328000
                    }
                    """.trimIndent(),
                ).toTrack(TrackManager.HIKKA)
        assertEquals(TrackManager.HIKKA, hikka.sync_id)
        assertEquals(stringToNumber("one-piece-1234"), hikka.media_id)
        assertEquals("One Piece", hikka.title)
        assertEquals(1100, hikka.total_chapters)
        assertEquals("${HikkaApi.BASE_URL}/manga/one-piece-1234", hikka.tracking_url)
        assertEquals("2019-07-05", hikka.start_date)

        val mangaUpdates =
            json.decodeFromString<Record>(
                """
                {
                  "series_id": 19507943898,
                  "title": "One Piece",
                  "url": "https://www.mangaupdates.com/series/g8s832g/one-piece",
                  "image": { "url": { "original": "https://cdn.mangaupdates.com/image/i123.jpg" } },
                  "type": "Manga",
                  "year": "1997"
                }
                """.trimIndent(),
            )
        assertEquals(19507943898L, mangaUpdates.seriesId)
        assertEquals("One Piece", mangaUpdates.title)
        assertEquals("https://cdn.mangaupdates.com/image/i123.jpg", mangaUpdates.image?.url?.original)
        assertEquals("Manga", mangaUpdates.type)
        assertEquals("1997", mangaUpdates.year)
    }
}
