package app.akaread.ui.reader.settings

import app.akaread.data.backup.BackupConst
import app.akaread.data.preference.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebtoonAspectDetectorTest {
    @Test
    fun detectsTallWebtoonStripsIgnoresCoverAndTinyBannersAndRejectsPagedManga() {
        val mangaPages =
            listOf(
                PageDimensions(0, 1000, 1450),
                PageDimensions(1, 1000, 1440),
                PageDimensions(2, 2000, 1440),
            )
        val mangaResult = WebtoonAspectDetector.evaluate(mangaPages, totalChapterPages = 20, threshold = 2.0f)
        assertTrue(mangaResult is WebtoonDetectionResult.StandardPaged)

        val webtoonWithCover =
            listOf(
                PageDimensions(0, 800, 1100),
                PageDimensions(1, 800, 1920),
                PageDimensions(2, 800, 2100),
            )
        val coverResult = WebtoonAspectDetector.evaluate(webtoonWithCover, totalChapterPages = 15, threshold = 2.0f)
        assertTrue(coverResult is WebtoonDetectionResult.WebtoonDetected)

        val singleExtremeStrip = listOf(PageDimensions(0, 800, 3200))
        val extremeResult = WebtoonAspectDetector.evaluate(singleExtremeStrip, totalChapterPages = 10, threshold = 2.0f)
        assertTrue(extremeResult is WebtoonDetectionResult.WebtoonDetected)

        val tinyCreditBanner = listOf(PageDimensions(0, 120, 600))
        assertEquals(
            WebtoonDetectionResult.Undecided,
            WebtoonAspectDetector.evaluate(tinyCreditBanner, totalChapterPages = 10, threshold = 2.0f),
        )

        val singleTallNonExtreme = listOf(PageDimensions(0, 800, 1800))
        assertEquals(
            WebtoonDetectionResult.Undecided,
            WebtoonAspectDetector.evaluate(singleTallNonExtreme, totalChapterPages = 10, threshold = 2.0f),
        )
        assertTrue(
            WebtoonAspectDetector.evaluate(singleTallNonExtreme, totalChapterPages = 1, threshold = 2.0f)
                is WebtoonDetectionResult.WebtoonDetected,
        )
    }

    @Test
    fun honorsOverridePrecedenceAndViewerFlagsOptOutBitWithoutClobberingOtherFlags() {
        assertFalse(
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = AutoWebtoonMode.OFF,
                effectiveReadingModeFlag = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                explicitSeriesReadingModeFlag = 0,
                sourceReadingModePresent = false,
                overrideSourceHint = false,
                seriesDeclined = false,
            ),
        )
        assertFalse(
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = AutoWebtoonMode.CHAPTER_ONLY,
                effectiveReadingModeFlag = ReadingModeType.WEBTOON.flagValue,
                explicitSeriesReadingModeFlag = 0,
                sourceReadingModePresent = false,
                overrideSourceHint = false,
                seriesDeclined = false,
            ),
        )
        assertFalse(
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = AutoWebtoonMode.PERSIST_SERIES,
                effectiveReadingModeFlag = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                explicitSeriesReadingModeFlag = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                sourceReadingModePresent = false,
                overrideSourceHint = true,
                seriesDeclined = false,
            ),
        )
        assertFalse(
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = AutoWebtoonMode.CHAPTER_ONLY,
                effectiveReadingModeFlag = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                explicitSeriesReadingModeFlag = 0,
                sourceReadingModePresent = true,
                overrideSourceHint = false,
                seriesDeclined = false,
            ),
        )
        assertTrue(
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = AutoWebtoonMode.CHAPTER_ONLY,
                effectiveReadingModeFlag = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                explicitSeriesReadingModeFlag = 0,
                sourceReadingModePresent = true,
                overrideSourceHint = true,
                seriesDeclined = false,
            ),
        )
        assertFalse(
            WebtoonAspectDetector.shouldAttemptDetection(
                mode = AutoWebtoonMode.CHAPTER_ONLY,
                effectiveReadingModeFlag = ReadingModeType.RIGHT_TO_LEFT.flagValue,
                explicitSeriesReadingModeFlag = 0,
                sourceReadingModePresent = false,
                overrideSourceHint = false,
                seriesDeclined = true,
            ),
        )

        assertFalse(ViewerFlagsExt.isAutoWebtoonDeclined(-1))
        val fromUninitialized = ViewerFlagsExt.withAutoWebtoonDeclined(-1, true)
        assertTrue(ViewerFlagsExt.isAutoWebtoonDeclined(fromUninitialized))
        assertEquals(0, fromUninitialized and ReadingModeType.MASK)
        assertEquals(0, fromUninitialized and OrientationType.MASK)

        val combined = ReadingModeType.RIGHT_TO_LEFT.flagValue or OrientationType.LANDSCAPE.flagValue
        val declined = ViewerFlagsExt.withAutoWebtoonDeclined(combined, true)
        assertTrue(ViewerFlagsExt.isAutoWebtoonDeclined(declined))
        assertEquals(ReadingModeType.RIGHT_TO_LEFT.flagValue, declined and ReadingModeType.MASK)
        assertEquals(OrientationType.LANDSCAPE.flagValue, declined and OrientationType.MASK)

        val cleared = ViewerFlagsExt.withAutoWebtoonDeclined(declined, false)
        assertFalse(ViewerFlagsExt.isAutoWebtoonDeclined(cleared))
        assertEquals(combined, cleared)
    }

    @Test
    fun autoWebtoonPreferencesAreIncludedInBackup() {
        assertTrue(BackupConst.shouldBackupAppPreference(PreferenceKeys.autoDetectWebtoonMode, includePrivate = false))
        assertTrue(BackupConst.shouldBackupAppPreference(PreferenceKeys.autoWebtoonAspectThreshold, includePrivate = false))
        assertTrue(BackupConst.shouldBackupAppPreference(PreferenceKeys.autoWebtoonOverrideSourceHint, includePrivate = false))
    }
}
