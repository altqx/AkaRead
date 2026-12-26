package app.akaread.data.database

import app.akaread.data.backup.BackupRestorer
import app.akaread.data.database.models.ChapterImpl
import app.akaread.data.database.models.MangaImpl
import app.akaread.source.model.toChapter
import app.akaread.util.chapter.ChapterUtil
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
                contentRating = SManga.ContentRating.Teen
                rating = SManga.Rating(score = 87, votes = 12_345)
                externalLinks =
                    listOf(
                        SManga.ExternalLink("Official", "https://example.com/official"),
                        SManga.ExternalLink("Raw", "https://example.com/raw", language = "ja"),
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
                readingMode = SManga.ReadingMode.LongStrip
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
    fun decodesMetadataStoredBeforeRatingAndLabelFieldsWereRenamed() {
        val target = MangaImpl()
        decodeMangaRichMetadata(
            """
            {
              "altTitles": ["Kept"],
              "rating": {"value": 4.5, "count": 10},
              "externalLinks": [{"name": "Official", "url": "https://example.com"}],
              "extraInfo": [{"key": "Year", "value": "2024"}]
            }
            """.trimIndent(),
            target,
        )

        assertEquals(listOf("Kept"), target.altTitles)
        assertNull(target.rating)
        assertEquals(listOf(SManga.ExternalLink("Official", "https://example.com")), target.externalLinks)
        assertEquals(listOf(SManga.ExtraInfo("Year", "2024")), target.extraInfo)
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

    @Test
    fun roundtripsAllChapterRichMetadataFieldsAndCompactDefaults() {
        val original =
            ChapterImpl().apply {
                url = "/ch/12a"
                name = "Side Story"
                thumbnail = SChapter.Thumbnail(url = "https://cdn.example.com/ch12a.webp", aspectRatio = 1.6)
                volume = "Vol. 3"
                number = "12a"
                language = "pt-BR"
                note = "Author afterword included"
                stats = SChapter.Stats(views = 42_000L, likes = 1_337L)
            }

        val encoded = encodeChapterRichMetadata(original)
        val decoded =
            ChapterImpl().apply {
                thumbnail_url = original.thumbnail_url
            }
        decodeChapterRichMetadata(encoded, decoded)

        assertEquals(SChapter.Thumbnail("https://cdn.example.com/ch12a.webp", 1.6), decoded.thumbnail)
        assertEquals("Vol. 3", decoded.volume)
        assertEquals("12a", decoded.number)
        assertEquals(-1f, decoded.chapter_number, 0.0001f)
        assertEquals("pt-BR", decoded.language)
        assertEquals("Author afterword included", decoded.note)
        assertEquals(SChapter.Stats(views = 42_000L, likes = 1_337L), decoded.stats)

        val defaultThumb =
            ChapterImpl().apply {
                url = "/ch/default"
                name = "Default"
                thumbnail = SChapter.Thumbnail("https://cdn.example.com/default.webp", 1.0)
            }
        assertEquals("{}", encodeChapterRichMetadata(defaultThumb))

        val partialTarget =
            ChapterImpl().apply {
                url = "/ch/5"
                name = "Chapter 5"
                chapter_number = 5f
            }
        decodeChapterRichMetadata("""{"volume":"2","unknownFuture":123}""", partialTarget)
        assertEquals("2", partialTarget.volume)
        assertEquals(5f, partialTarget.chapter_number, 0.0001f)
        assertEquals("5", partialTarget.number)

        val malformedTarget = ChapterImpl().apply { chapter_number = 3f }
        decodeChapterRichMetadata("{not json", malformedTarget)
        assertEquals(3f, malformedTarget.chapter_number, 0.0001f)
        assertNull(malformedTarget.volume)
    }

    @Test
    fun chapterImplPreservesThumbnailAspectRatioNonNumericNumberVolumeAndScanlatorBridge() {
        val sourceChapter =
            SChapter.create().apply {
                url = "/ch/ex"
                name = "Bonus Episode"
                thumbnail = SChapter.Thumbnail("https://cdn.example.com/ex.webp", 0.75)
                volume = "4"
                number = "EX"
                scanlators = listOf("Alpha Scans", "Beta Group")
                language = "en"
                note = "Special release"
                stats = SChapter.Stats(views = 900L, likes = 50L)
                hasMusic = true
                contentAccess = SChapter.ContentAccess.Unlocked
            }

        val chapter = sourceChapter.toChapter()
        assertEquals("Alpha Scans & Beta Group", chapter.scanlator)
        assertEquals(listOf("Alpha Scans", "Beta Group"), chapter.scanlators)
        assertEquals(SChapter.Thumbnail("https://cdn.example.com/ex.webp", 0.75), chapter.thumbnail)
        assertEquals("4", chapter.volume)
        assertEquals("EX", chapter.number)
        assertEquals(-1f, chapter.chapter_number, 0.0001f)
        assertEquals("en", chapter.language)
        assertEquals("Special release", chapter.note)
        assertEquals(SChapter.Stats(views = 900L, likes = 50L), chapter.stats)
        assertTrue(chapter.hasMusic)
        assertEquals(SChapter.ContentAccess.Unlocked, chapter.contentAccess)

        val copied = ChapterImpl().apply { copyFrom(chapter) }
        assertEquals(chapter.thumbnail, copied.thumbnail)
        assertEquals("EX", copied.number)
        assertEquals("Alpha Scans & Beta Group", copied.scanlator)

        copied.thumbnail_url = "https://cdn.example.com/ex.webp"
        assertEquals(0.75, copied.thumbnail!!.aspectRatio, 0.0001)
        copied.thumbnail_url = "https://cdn.example.com/other.webp"
        assertEquals(1.0, copied.thumbnail!!.aspectRatio, 0.0001)

        val legacyCommaChapter =
            ChapterImpl().apply {
                url = "/ch/legacy"
                name = "Chapter 1"
                scanlator = "Group One, Group Two"
            }
        assertEquals(listOf("Group One", "Group Two"), legacyCommaChapter.scanlators)

        assertEquals(4, ChapterUtil.getVolumeNumber(chapter))
        assertEquals("4", ChapterUtil.getVolumeLabel(chapter))
        assertEquals("EX", ChapterUtil.preferredChapterNumberLabel(chapter))

        val paddedNumberChapter =
            ChapterImpl().apply {
                url = "/ch/01"
                name = "First"
                number = "01"
            }
        assertEquals(1f, paddedNumberChapter.chapter_number, 0.0001f)
        assertEquals("01", ChapterUtil.preferredChapterNumberLabel(paddedNumberChapter))

        val floatChapter =
            ChapterImpl().apply {
                url = "/ch/float"
                name = "Float"
                chapter_number = 1.12345f
            }
        assertEquals("1.123", ChapterUtil.preferredChapterNumberLabel(floatChapter))

        val singleVolList = listOf(chapter)
        assertFalse(ChapterUtil.hasMultipleVolumes(singleVolList))
        val volFiveChapter =
            ChapterImpl().apply {
                url = "/ch/v5"
                name = "No Vol In Title"
                volume = "5"
            }
        assertTrue(ChapterUtil.hasMultipleVolumes(listOf(chapter, volFiveChapter)))
    }

    @Test
    fun roundtripsChapterScrollFractionClampsBoundsAndKeepsEmptyJsonCompact() {
        val midStrip =
            ChapterImpl().apply {
                url = "/ch/1"
                name = "Episode 1"
                last_page_scroll_fraction = 0.625f
            }

        val encoded = encodeChapterRichMetadata(midStrip)
        assertEquals("""{"sf":0.625}""", encoded)

        val decoded = ChapterImpl()
        decodeChapterRichMetadata(encoded, decoded)
        assertEquals(0.625f, decoded.last_page_scroll_fraction, 0.0001f)

        val copied = ChapterImpl().apply { copyFrom(midStrip) }
        assertEquals(0.625f, copied.last_page_scroll_fraction, 0.0001f)

        val tiny =
            ChapterImpl().apply {
                url = "/ch/2"
                name = "Episode 2"
                last_page_scroll_fraction = 0.001f
            }
        assertEquals("{}", encodeChapterRichMetadata(tiny))

        val nanChapter =
            ChapterImpl().apply {
                url = "/ch/nan"
                name = "NaN"
                last_page_scroll_fraction = Float.NaN
            }
        assertEquals("{}", encodeChapterRichMetadata(nanChapter))

        val overOne =
            ChapterImpl().apply {
                url = "/ch/3"
                name = "Episode 3"
                last_page_scroll_fraction = 1.75f
            }
        val clampedTarget = ChapterImpl()
        decodeChapterRichMetadata(encodeChapterRichMetadata(overOne), clampedTarget)
        assertEquals(1f, clampedTarget.last_page_scroll_fraction, 0.0001f)

        decodeChapterRichMetadata("""{"sf":-0.4}""", clampedTarget)
        assertEquals(0f, clampedTarget.last_page_scroll_fraction, 0.0001f)

        decodeChapterRichMetadata("""{"sf":2.5}""", clampedTarget)
        assertEquals(1f, clampedTarget.last_page_scroll_fraction, 0.0001f)

        decodeChapterRichMetadata("{}", clampedTarget)
        assertEquals(0f, clampedTarget.last_page_scroll_fraction, 0.0001f)
    }

    @Test
    fun backupChapterMergePreservesScrollFractionForWinningProgress() {
        val backupAhead =
            ChapterImpl().apply {
                url = "/ch/1"
                name = "Ch 1"
                last_page_read = 5
                last_page_scroll_fraction = 0.72f
            }
        val dbBehind =
            ChapterImpl().apply {
                id = 10L
                url = "/ch/1"
                name = "Ch 1"
                last_page_read = 2
                last_page_scroll_fraction = 0.35f
            }
        BackupRestorer.mergeBackupChapterWithDb(backupAhead, dbBehind)
        assertEquals(5, backupAhead.last_page_read)
        assertEquals(0.72f, backupAhead.last_page_scroll_fraction, 0.0001f)

        val backupZero =
            ChapterImpl().apply {
                url = "/ch/2"
                name = "Ch 2"
                last_page_read = 0
                last_page_scroll_fraction = 0f
            }
        val dbProgressed =
            ChapterImpl().apply {
                id = 11L
                url = "/ch/2"
                name = "Ch 2"
                last_page_read = 4
                last_page_scroll_fraction = 0.48f
            }
        BackupRestorer.mergeBackupChapterWithDb(backupZero, dbProgressed)
        assertEquals(4, backupZero.last_page_read)
        assertEquals(0.48f, backupZero.last_page_scroll_fraction, 0.0001f)

        val backupSamePageNoFraction =
            ChapterImpl().apply {
                url = "/ch/3"
                name = "Ch 3"
                last_page_read = 3
                last_page_scroll_fraction = 0f
            }
        val dbSamePageWithFraction =
            ChapterImpl().apply {
                id = 12L
                url = "/ch/3"
                name = "Ch 3"
                last_page_read = 3
                last_page_scroll_fraction = 0.81f
            }
        BackupRestorer.mergeBackupChapterWithDb(backupSamePageNoFraction, dbSamePageWithFraction)
        assertEquals(3, backupSamePageNoFraction.last_page_read)
        assertEquals(0.81f, backupSamePageNoFraction.last_page_scroll_fraction, 0.0001f)
    }
}
