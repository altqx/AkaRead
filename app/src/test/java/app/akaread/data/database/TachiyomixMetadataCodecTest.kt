package app.akaread.data.database

import app.akaread.data.database.models.MangaImpl
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Instant

class TachiyomixMetadataCodecTest {
    @Test
    fun roundtripsAllElevenMangaRichMetadataFields() {
        val original =
            MangaImpl().apply {
                url = "/m/1"
                title = "Rich Title"
                altTitles = listOf("Alt One", "別名")
                banner = "https://cdn.example.com/banner.webp"
                language = "en"
                originalLanguage = "ja"
                contentRating = SManga.ContentRating.SUGGESTIVE
                rating = SManga.Rating(value = 8.75, scale = 10.0, count = 12_345L)
                externalLinks =
                    listOf(
                        SManga.ExternalLink("Official", "https://example.com/official"),
                        SManga.ExternalLink("Raw", "https://example.com/raw"),
                    )
                extraInfo =
                    listOf(
                        SManga.ExtraInfo("Demographic", "Seinen"),
                        SManga.ExtraInfo("Year", "2024"),
                    )
                trackers =
                    mapOf(
                        SManga.Tracker.AniList to "12345",
                        SManga.Tracker.MyAnimeList to "67890",
                        SManga.Tracker.MangaBaka to "mb-99",
                        SManga.Tracker.NovelUpdates to "nu-7",
                    )
                stats = SManga.Stats(followers = 5_000L, views = 250_000L, likes = 9_100L)
                readingMode = SManga.ReadingMode.WEBTOON
            }

        val encoded = encodeMangaRichMetadata(original)
        val decoded = MangaImpl()
        decodeMangaRichMetadata(encoded, decoded)

        assertEquals(original.altTitles, decoded.altTitles)
        assertEquals(original.banner, decoded.banner)
        assertEquals(original.language, decoded.language)
        assertEquals(original.originalLanguage, decoded.originalLanguage)
        assertEquals(original.contentRating, decoded.contentRating)
        assertEquals(original.rating, decoded.rating)
        assertEquals(original.externalLinks, decoded.externalLinks)
        assertEquals(original.extraInfo, decoded.extraInfo)
        assertEquals(original.trackers, decoded.trackers)
        assertEquals(original.stats, decoded.stats)
        assertEquals(original.readingMode, decoded.readingMode)
    }

    @Test
    fun emptyFastPathReturnsEmptyJsonAndLeavesDefaultsUntouched() {
        val empty = MangaImpl()
        assertEquals("{}", encodeMangaRichMetadata(empty))

        val target = MangaImpl()
        decodeMangaRichMetadata(null, target)
        decodeMangaRichMetadata("", target)
        decodeMangaRichMetadata("   ", target)
        decodeMangaRichMetadata("{}", target)

        assertEquals(emptyList<String>(), target.altTitles)
        assertNull(target.banner)
        assertNull(target.language)
        assertNull(target.originalLanguage)
        assertNull(target.contentRating)
        assertNull(target.rating)
        assertEquals(emptyList<SManga.ExternalLink>(), target.externalLinks)
        assertEquals(emptyList<SManga.ExtraInfo>(), target.extraInfo)
        assertEquals(emptyMap<SManga.Tracker, String>(), target.trackers)
        assertEquals(SManga.Stats(), target.stats)
        assertNull(target.readingMode)
    }

    @Test
    fun ignoresUnknownEnumValuesAndMalformedJsonGracefully() {
        val futureJson =
            """
            {
              "altTitles": ["Known"],
              "contentRating": "FUTURE_RATING",
              "readingMode": "FUTURE_MODE",
              "trackers": {
                "AniList": "42",
                "FutureTracker": "999"
              },
              "unknownFutureField": {"nested": true}
            }
            """.trimIndent()

        val target = MangaImpl()
        decodeMangaRichMetadata(futureJson, target)

        assertEquals(listOf("Known"), target.altTitles)
        assertNull(target.contentRating)
        assertNull(target.readingMode)
        assertEquals(mapOf(SManga.Tracker.AniList to "42"), target.trackers)

        val malformedTarget = MangaImpl()
        decodeMangaRichMetadata("{not valid json", malformedTarget)
        assertEquals(emptyList<String>(), malformedTarget.altTitles)
        assertEquals(emptyMap<SManga.Tracker, String>(), malformedTarget.trackers)
    }

    @Test
    fun roundtripsAllContentAccessVariantsAndFallsBackToOpen() {
        assertEquals("open", encodeContentAccess(SChapter.ContentAccess.Open))
        assertEquals(SChapter.ContentAccess.Open, decodeContentAccess("open"))

        assertEquals("unlocked", encodeContentAccess(SChapter.ContentAccess.Unlocked))
        assertEquals(SChapter.ContentAccess.Unlocked, decodeContentAccess("unlocked"))

        assertEquals("locked", encodeContentAccess(SChapter.ContentAccess.Locked))
        assertEquals(SChapter.ContentAccess.Locked, decodeContentAccess("locked"))

        val unlockAt = Instant.fromEpochMilliseconds(1_750_000_123_456L)
        val scheduled = SChapter.ContentAccess.Scheduled(unlockAt)
        val encodedScheduled = encodeContentAccess(scheduled)
        assertEquals("scheduled:1750000123456", encodedScheduled)
        assertEquals(scheduled, decodeContentAccess(encodedScheduled))

        assertEquals(SChapter.ContentAccess.Open, decodeContentAccess(null))
        assertEquals(SChapter.ContentAccess.Open, decodeContentAccess(""))
        assertEquals(SChapter.ContentAccess.Open, decodeContentAccess("scheduled:not-a-number"))
        assertEquals(SChapter.ContentAccess.Open, decodeContentAccess("future_access_state"))
    }
}
