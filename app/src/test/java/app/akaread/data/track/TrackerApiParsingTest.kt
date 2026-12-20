package app.akaread.data.track

import app.akaread.data.track.anilist.AnilistApi
import app.akaread.data.track.hikka.HikkaApi
import app.akaread.data.track.kavita.ChapterDto
import app.akaread.data.track.kavita.KavitaApi
import app.akaread.data.track.kavita.VolumeDto
import app.akaread.data.track.kitsu.KitsuApi
import app.akaread.data.track.kitsu.KitsuLibManga
import app.akaread.data.track.kitsu.KitsuSearchManga
import app.akaread.data.track.mangabaka.MangaBakaApi
import app.akaread.data.track.myanimelist.MyAnimeListApi
import app.akaread.data.track.shikimori.ShikimoriApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TrackerApiParsingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesNullableTrackerPayloadsWithoutCrashing() {
        val anilistJson =
            json.parseToJsonElement(
                """
                {
                  "data": {
                    "Page": {
                      "media": [
                        {
                          "id": 101,
                          "title": { "userPreferred": "Alpha" },
                          "coverImage": null,
                          "description": null,
                          "format": null,
                          "status": null,
                          "chapters": null,
                          "startDate": null
                        }
                      ]
                    }
                  }
                }
                """.trimIndent(),
            ).jsonObject
        val anilistTrack = AnilistApi.parseSearchResponse(anilistJson).single()
        assertEquals(101L, anilistTrack.media_id)
        assertEquals("Alpha", anilistTrack.title)
        assertEquals("", anilistTrack.cover_url)
        assertEquals("", anilistTrack.publishing_type)

        val malJson =
            json.parseToJsonElement(
                """
                {
                  "id": 202,
                  "title": "Beta",
                  "synopsis": null,
                  "num_chapters": null,
                  "main_picture": null,
                  "status": "currently_publishing",
                  "media_type": "manga",
                  "start_date": "2020-05-12"
                }
                """.trimIndent(),
            ).jsonObject
        val malTrack = MyAnimeListApi.parseMangaDetails(malJson)
        assertEquals(202L, malTrack.media_id)
        assertEquals("", malTrack.cover_url)
        assertEquals("", malTrack.summary)
        assertEquals(0, malTrack.total_chapters)
        assertEquals("2020-05-12", malTrack.start_date)

        val kitsuSearchJson =
            json.parseToJsonElement(
                """
                {
                  "id": 303,
                  "canonicalTitle": "Gamma",
                  "chapterCount": null,
                  "posterImage": null,
                  "synopsis": null,
                  "startDate": null,
                  "endDate": null
                }
                """.trimIndent(),
            ).jsonObject
        val kitsuSearch = KitsuSearchManga(kitsuSearchJson).toTrack()
        assertEquals(303L, kitsuSearch.media_id)
        assertEquals("", kitsuSearch.cover_url)
        assertEquals("", kitsuSearch.summary)

        val kitsuEntry =
            json.parseToJsonElement(
                """
                {
                  "id": 9001,
                  "attributes": {
                    "status": "current",
                    "progress": 5,
                    "ratingTwenty": null,
                    "startedAt": null,
                    "finishedAt": null
                  }
                }
                """.trimIndent(),
            ).jsonObject
        val kitsuManga =
            json.parseToJsonElement(
                """
                {
                  "id": 303,
                  "attributes": {
                    "canonicalTitle": "Gamma",
                    "posterImage": null,
                    "synopsis": null
                  }
                }
                """.trimIndent(),
            ).jsonObject
        val kitsuLib = KitsuLibManga(kitsuEntry, kitsuManga).toTrack()
        assertEquals("", kitsuLib.cover_url)
        assertEquals("", kitsuLib.summary)
        assertEquals(5f, kitsuLib.last_chapter_read)

        val algoliaParams = KitsuApi.buildAlgoliaSearchParams("a&b=c d")
        assertTrue(algoliaParams.startsWith("query=a%26b%3Dc+d&facetFilters="))

        val shikiJson =
            json.parseToJsonElement(
                """
                {
                  "id": 404,
                  "name": "Delta",
                  "chapters": null,
                  "image": null,
                  "url": "/mangas/404",
                  "status": "ongoing",
                  "kind": "manga",
                  "aired_on": null
                }
                """.trimIndent(),
            ).jsonObject
        val shikiTrack = ShikimoriApi.jsonToSearch(shikiJson)
        assertEquals(404L, shikiTrack.media_id)
        assertEquals("", shikiTrack.cover_url)
        assertEquals(0, shikiTrack.total_chapters)
    }

    @Test
    fun parsesMangaBakaUtcDatesKavitaChaptersAndHikkaSlugs() {
        val expectedMillis = LocalDate.of(2024, 3, 15).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals("2024-03-15", MangaBakaApi.formatIsoDate(expectedMillis))
        assertEquals(expectedMillis, MangaBakaApi.parseIsoDate("2024-03-15"))
        assertEquals(expectedMillis, MangaBakaApi.parseIsoDate("2024-03-15T00:00:00Z"))
        assertEquals(expectedMillis, MangaBakaApi.parseIsoDate("2024-03-15T00:00:00+00:00"))
        assertEquals(0L, MangaBakaApi.parseIsoDate("not-a-date"))

        assertEquals(12.5f, KavitaApi.parseChapterNumber("12,5"))
        assertEquals(3f, KavitaApi.parseChapterNumber("1-3"))
        assertEquals(null, KavitaApi.parseChapterNumber("   "))
        val volumes =
            listOf(
                VolumeDto(1, 1, "Vol 1", 10, 0, "", "", 1, chapters = emptyList()),
                VolumeDto(
                    2,
                    2,
                    "Vol 2",
                    10,
                    0,
                    "",
                    "",
                    1,
                    chapters = listOf(ChapterDto(number = "1,5"), ChapterDto(number = "10-12")),
                ),
            )
        assertEquals(12, KavitaApi.computeTotalChapters(volumes))

        assertEquals("berserk", HikkaApi.extractSlug("https://hikka.io/manga/berserk"))
        assertEquals("berserk", HikkaApi.extractSlug("https://hikka.io/manga/berserk/"))
        assertEquals("berserk", HikkaApi.extractSlug("https://hikka.io/manga/berserk?tab=info"))
        assertThrows(IllegalArgumentException::class.java) { HikkaApi.extractSlug("") }
        assertThrows(IllegalArgumentException::class.java) { HikkaApi.extractSlug("https://hikka.io/manga/") }
    }
}
