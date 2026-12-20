package app.akaread.ui.manga

import app.akaread.data.database.models.MangaImpl
import app.akaread.data.database.models.toReadingModeFlag
import app.akaread.ui.manga.compose.formatCompactCount
import app.akaread.ui.manga.compose.formatMangaRating
import app.akaread.ui.manga.compose.formatMangaStats
import app.akaread.ui.reader.settings.ReadingModeType
import eu.kanade.tachiyomi.source.model.SManga
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RichMangaDetailsTest {
    @Test
    fun readingModeMappingCoversAllModesAndOverridesHeuristics() {
        assertEquals(ReadingModeType.LEFT_TO_RIGHT.flagValue, SManga.ReadingMode.LEFT_TO_RIGHT.toReadingModeFlag())
        assertEquals(ReadingModeType.RIGHT_TO_LEFT.flagValue, SManga.ReadingMode.RIGHT_TO_LEFT.toReadingModeFlag())
        assertEquals(ReadingModeType.VERTICAL.flagValue, SManga.ReadingMode.VERTICAL.toReadingModeFlag())
        assertEquals(ReadingModeType.WEBTOON.flagValue, SManga.ReadingMode.WEBTOON.toReadingModeFlag())
        assertEquals(
            ReadingModeType.CONTINUOUS_VERTICAL.flagValue,
            SManga.ReadingMode.CONTINUOUS_VERTICAL.toReadingModeFlag(),
        )

        val mangaWithWebtoonTags =
            MangaImpl().apply {
                favorite = false
                title = "Override Test"
                genre = "Webtoon, Manhwa, Long Strip"
                readingMode = SManga.ReadingMode.RIGHT_TO_LEFT
            }
        assertEquals(ReadingModeType.RIGHT_TO_LEFT.flagValue, mangaWithWebtoonTags.defaultReaderType())

        mangaWithWebtoonTags.readingMode = SManga.ReadingMode.CONTINUOUS_VERTICAL
        assertEquals(ReadingModeType.CONTINUOUS_VERTICAL.flagValue, mangaWithWebtoonTags.defaultReaderType())
    }

    @Test
    fun formatsCompactCountsRatingsAndStatsAcrossBoundaries() {
        assertEquals("0", formatCompactCount(-5L))
        assertEquals("0", formatCompactCount(0L))
        assertEquals("999", formatCompactCount(999L))
        assertEquals("1K", formatCompactCount(1_000L))
        assertEquals("1.2K", formatCompactCount(1_200L))
        assertEquals("1.3K", formatCompactCount(1_250L))
        assertEquals("12.4K", formatCompactCount(12_400L))
        assertEquals("250K", formatCompactCount(250_000L))
        assertEquals("1M", formatCompactCount(999_950L))
        assertEquals("1.5M", formatCompactCount(1_500_000L))
        assertEquals("2.3B", formatCompactCount(2_300_000_000L))

        assertEquals("4.7/5", formatMangaRating(SManga.Rating(value = 4.7, scale = 5.0)))
        assertEquals("4.7/5 (1.2K)", formatMangaRating(SManga.Rating(value = 4.7, scale = 5.0, count = 1_200L)))
        assertEquals("8.5/10 (999)", formatMangaRating(SManga.Rating(value = 8.5, scale = 10.0, count = 999L)))
        assertEquals("87/100", formatMangaRating(SManga.Rating(value = 87.0, scale = 100.0, count = 0L)))
        assertNull(formatMangaRating(SManga.Rating(value = -1.0, scale = 5.0)))
        assertNull(formatMangaRating(SManga.Rating(value = 4.5, scale = 0.0)))
        assertNull(formatMangaRating(SManga.Rating(value = Double.NaN, scale = 5.0)))

        assertNull(formatMangaStats(SManga.Stats()))
        assertEquals(
            "12.4K followers · 250K views",
            formatMangaStats(SManga.Stats(followers = 12_400L, views = 250_000L)),
        )
        assertEquals(
            "0 followers · 1.5M views · 999 likes",
            formatMangaStats(SManga.Stats(followers = 0L, views = 1_500_000L, likes = 999L)),
        )
    }
}
