package app.akaread.ui.reader.posture

import app.akaread.data.backup.BackupConst
import app.akaread.data.preference.PreferenceKeys
import app.akaread.ui.reader.settings.PageLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPostureClassifierTest {
    @Test
    fun classifiesModernNonOccludingBookAndTabletopPosturesAndResetsOnFlat() {
        val bookFeature =
            FoldingFeatureSnapshot(
                boundsLeft = 900,
                boundsTop = 0,
                boundsRight = 900,
                boundsBottom = 2200,
                isVertical = true,
                isHalfOpened = true,
                isSeparating = true,
                isOccluding = false,
            )
        val bookPosture =
            ReaderPostureClassifier.classify(
                features = listOf(bookFeature),
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minTabletopPanePx = 300,
            )
        assertEquals(
            ReaderPosture.Book(
                hingeLeftPx = 900,
                hingeRightPx = 900,
                isHalfOpened = true,
                isOccluding = false,
            ),
            bookPosture,
        )

        val tabletopFeature =
            FoldingFeatureSnapshot(
                boundsLeft = 0,
                boundsTop = 1080,
                boundsRight = 2200,
                boundsBottom = 1120,
                isVertical = false,
                isHalfOpened = true,
                isSeparating = true,
                isOccluding = false,
            )
        val tabletopPosture =
            ReaderPostureClassifier.classify(
                features = listOf(tabletopFeature),
                windowWidthPx = 2200,
                windowHeightPx = 2200,
                minTabletopPanePx = 300,
            )
        assertEquals(
            ReaderPosture.Tabletop(hingeTopPx = 1080, hingeBottomPx = 1120),
            tabletopPosture,
        )

        val flatUnfoldedNonOccluding = bookFeature.copy(isHalfOpened = false, isSeparating = false)
        assertEquals(
            ReaderPosture.Flat,
            ReaderPostureClassifier.classify(
                features = listOf(flatUnfoldedNonOccluding),
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minTabletopPanePx = 300,
            ),
        )
        assertEquals(
            ReaderPosture.Flat,
            ReaderPostureClassifier.classify(
                features = emptyList(),
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minTabletopPanePx = 300,
            ),
        )
    }

    @Test
    fun supportsOccludingDualScreenHingeAndRejectsTooSmallTabletopPanes() {
        val duoFeature =
            FoldingFeatureSnapshot(
                boundsLeft = 1350,
                boundsTop = 0,
                boundsRight = 1434,
                boundsBottom = 1800,
                isVertical = true,
                isHalfOpened = false,
                isSeparating = true,
                isOccluding = true,
            )
        val duoPosture =
            ReaderPostureClassifier.classify(
                features = listOf(duoFeature),
                windowWidthPx = 2784,
                windowHeightPx = 1800,
                minTabletopPanePx = 300,
            ) as ReaderPosture.Book
        assertEquals(84, duoPosture.hingeWidthPx)
        assertEquals(1392, duoPosture.hingeCenterPx)
        assertEquals(1434, duoPosture.rightPaneStartPx)
        assertEquals(1350, duoPosture.rightPaneWidthPx(2784))
        assertEquals(84, duoPosture.effectiveSpreadGapPx(minCreasePaddingPx = 24))

        val crampedTabletop =
            FoldingFeatureSnapshot(
                boundsLeft = 0,
                boundsTop = 180,
                boundsRight = 1080,
                boundsBottom = 200,
                isVertical = false,
                isHalfOpened = true,
                isSeparating = true,
                isOccluding = false,
            )
        assertEquals(
            ReaderPosture.Flat,
            ReaderPostureClassifier.classify(
                features = listOf(crampedTabletop),
                windowWidthPx = 1080,
                windowHeightPx = 2000,
                minTabletopPanePx = 300,
            ),
        )
    }

    @Test
    fun computeLayoutAppliesAndResetsBookTabletopAndOverridesCleanly() {
        val book =
            ReaderPosture.Book(
                hingeLeftPx = 900,
                hingeRightPx = 900,
                isHalfOpened = true,
                isOccluding = false,
            )
        val bookLayout =
            ReaderPostureClassifier.computeLayout(
                posture = book,
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minCreasePaddingPx = 24,
                userPageLayoutValue = PageLayout.AUTOMATIC.value,
                userOverrodePostureLayout = false,
                isWebtoon = false,
                posturesEnabled = true,
            )
        assertEquals(24, bookLayout.hingeGapForViewerPx)
        assertEquals(900, bookLayout.chaptersSheetWidthPx)
        assertTrue(bookLayout.chaptersSheetGravityEnd)
        assertEquals(900, bookLayout.pleaseWaitMarginStartPx)
        assertEquals(900, bookLayout.pageNumberMarginStartPx)
        assertTrue(bookLayout.forceDualPage)

        val singlePageRespect =
            ReaderPostureClassifier.computeLayout(
                posture = book,
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minCreasePaddingPx = 24,
                userPageLayoutValue = PageLayout.SINGLE_PAGE.value,
                userOverrodePostureLayout = false,
                isWebtoon = false,
                posturesEnabled = true,
            )
        assertFalse(singlePageRespect.forceDualPage)

        val userOverridden =
            ReaderPostureClassifier.computeLayout(
                posture = book,
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minCreasePaddingPx = 24,
                userPageLayoutValue = PageLayout.AUTOMATIC.value,
                userOverrodePostureLayout = true,
                isWebtoon = false,
                posturesEnabled = true,
            )
        assertFalse(userOverridden.forceDualPage)

        val tabletop = ReaderPosture.Tabletop(hingeTopPx = 1080, hingeBottomPx = 1120)
        val tabletopLayout =
            ReaderPostureClassifier.computeLayout(
                posture = tabletop,
                windowWidthPx = 2200,
                windowHeightPx = 2200,
                minCreasePaddingPx = 24,
                userPageLayoutValue = PageLayout.AUTOMATIC.value,
                userOverrodePostureLayout = false,
                isWebtoon = false,
                posturesEnabled = true,
            )
        assertEquals(1120, tabletopLayout.viewerBottomMarginPx)
        assertEquals(1080, tabletopLayout.tabletopBottomPaneHeightPx)
        assertEquals(ReaderPostureClassifier.MATCH_PARENT_WIDTH, tabletopLayout.chaptersSheetWidthPx)
        assertFalse(tabletopLayout.chaptersSheetGravityEnd)
        assertEquals(0, tabletopLayout.pleaseWaitMarginStartPx)
        assertEquals(0, tabletopLayout.pageNumberMarginStartPx)

        val resetLayout =
            ReaderPostureClassifier.computeLayout(
                posture = ReaderPosture.Flat,
                windowWidthPx = 1800,
                windowHeightPx = 2200,
                minCreasePaddingPx = 24,
                userPageLayoutValue = PageLayout.AUTOMATIC.value,
                userOverrodePostureLayout = false,
                isWebtoon = false,
                posturesEnabled = true,
            )
        assertEquals(0, resetLayout.viewerBottomMarginPx)
        assertEquals(0, resetLayout.tabletopBottomPaneHeightPx)
        assertEquals(0, resetLayout.hingeGapForViewerPx)
        assertEquals(ReaderPostureClassifier.MATCH_PARENT_WIDTH, resetLayout.chaptersSheetWidthPx)
        assertFalse(resetLayout.chaptersSheetGravityEnd)
        assertEquals(0, resetLayout.pleaseWaitMarginStartPx)
        assertEquals(0, resetLayout.pageNumberMarginStartPx)
        assertFalse(resetLayout.forceDualPage)

        val disabledLayout =
            ReaderPostureClassifier.computeLayout(
                posture = tabletop,
                windowWidthPx = 2200,
                windowHeightPx = 2200,
                minCreasePaddingPx = 24,
                userPageLayoutValue = PageLayout.AUTOMATIC.value,
                userOverrodePostureLayout = false,
                isWebtoon = false,
                posturesEnabled = false,
            )
        assertEquals(resetLayout, disabledLayout)
    }

    @Test
    fun foldablePosturesPreferenceIsDeviceOnlyAndExcludedFromBackup() {
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.readerFoldablePostures))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.readerFoldablePostures, includePrivate = true))
    }
}
