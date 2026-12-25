package app.akaread.ui.reader.posture

import androidx.window.layout.FoldingFeature
import app.akaread.ui.reader.settings.PageLayout

data class FoldingFeatureSnapshot(
    val boundsLeft: Int,
    val boundsTop: Int,
    val boundsRight: Int,
    val boundsBottom: Int,
    val isVertical: Boolean,
    val isHalfOpened: Boolean,
    val isSeparating: Boolean,
    val isOccluding: Boolean,
)

fun FoldingFeature.toSnapshot(): FoldingFeatureSnapshot =
    FoldingFeatureSnapshot(
        boundsLeft = bounds.left,
        boundsTop = bounds.top,
        boundsRight = bounds.right,
        boundsBottom = bounds.bottom,
        isVertical = orientation == FoldingFeature.Orientation.VERTICAL,
        isHalfOpened = state == FoldingFeature.State.HALF_OPENED,
        isSeparating = isSeparating,
        isOccluding = occlusionType == FoldingFeature.OcclusionType.FULL,
    )

sealed interface ReaderPosture {
    data object Flat : ReaderPosture

    data class Book(
        val hingeLeftPx: Int,
        val hingeRightPx: Int,
        val isHalfOpened: Boolean,
        val isOccluding: Boolean,
    ) : ReaderPosture {
        val hingeWidthPx: Int
            get() = (hingeRightPx - hingeLeftPx).coerceAtLeast(0)

        val hingeCenterPx: Int
            get() = hingeLeftPx + hingeWidthPx / 2

        val rightPaneStartPx: Int
            get() = hingeRightPx.coerceAtLeast(0)

        fun rightPaneWidthPx(windowWidthPx: Int): Int = (windowWidthPx - rightPaneStartPx).coerceAtLeast(0)

        fun effectiveSpreadGapPx(minCreasePaddingPx: Int): Int =
            if (isOccluding) {
                hingeWidthPx
            } else {
                maxOf(hingeWidthPx, minCreasePaddingPx.coerceAtLeast(0))
            }
    }

    data class Tabletop(
        val hingeTopPx: Int,
        val hingeBottomPx: Int,
    ) : ReaderPosture {
        val hingeHeightPx: Int
            get() = (hingeBottomPx - hingeTopPx).coerceAtLeast(0)

        val topPaneHeightPx: Int
            get() = hingeTopPx.coerceAtLeast(0)

        val bottomPaneTopPx: Int
            get() = hingeBottomPx.coerceAtLeast(topPaneHeightPx)

        fun bottomPaneHeightPx(windowHeightPx: Int): Int = (windowHeightPx - bottomPaneTopPx).coerceAtLeast(0)
    }
}

data class ReaderPostureLayout(
    val posture: ReaderPosture,
    val viewerBottomMarginPx: Int,
    val tabletopBottomPaneHeightPx: Int,
    val hingeGapForViewerPx: Int,
    val chaptersSheetWidthPx: Int,
    val chaptersSheetGravityEnd: Boolean,
    val pleaseWaitMarginStartPx: Int,
    val pageNumberMarginStartPx: Int,
    val bookRightPaneStartPx: Int,
    val bookRightPaneWidthPx: Int,
    val forceDualPage: Boolean,
)

object ReaderPostureClassifier {
    fun classify(
        features: List<FoldingFeatureSnapshot>,
        windowWidthPx: Int,
        windowHeightPx: Int,
        minTabletopPanePx: Int,
    ): ReaderPosture {
        if (features.isEmpty() || windowWidthPx <= 0 || windowHeightPx <= 0) {
            return ReaderPosture.Flat
        }

        val prioritized =
            features.sortedWith(
                compareByDescending<FoldingFeatureSnapshot> { it.isHalfOpened }
                    .thenByDescending { it.isOccluding && it.isSeparating },
            )

        for (feature in prioritized) {
            if (!feature.isVertical && feature.isHalfOpened) {
                val topHeight = feature.boundsTop.coerceIn(0, windowHeightPx)
                val bottomHeight = (windowHeightPx - feature.boundsBottom).coerceIn(0, windowHeightPx)
                if (topHeight >= minTabletopPanePx && bottomHeight >= minTabletopPanePx) {
                    return ReaderPosture.Tabletop(
                        hingeTopPx = topHeight,
                        hingeBottomPx = feature.boundsBottom.coerceIn(topHeight, windowHeightPx),
                    )
                }
            }

            if (feature.isVertical && (feature.isHalfOpened || (feature.isSeparating && feature.isOccluding))) {
                val left = feature.boundsLeft.coerceIn(0, windowWidthPx)
                val right = feature.boundsRight.coerceIn(left, windowWidthPx)
                if (left > 0 && right < windowWidthPx) {
                    return ReaderPosture.Book(
                        hingeLeftPx = left,
                        hingeRightPx = right,
                        isHalfOpened = feature.isHalfOpened,
                        isOccluding = feature.isOccluding,
                    )
                }
            }
        }

        return ReaderPosture.Flat
    }

    fun computeLayout(
        posture: ReaderPosture,
        windowWidthPx: Int,
        windowHeightPx: Int,
        minCreasePaddingPx: Int,
        userPageLayoutValue: Int,
        userOverrodePostureLayout: Boolean,
        isWebtoon: Boolean,
        posturesEnabled: Boolean,
    ): ReaderPostureLayout {
        if (!posturesEnabled) {
            return flatLayout()
        }

        return when (posture) {
            ReaderPosture.Flat -> flatLayout()
            is ReaderPosture.Book -> {
                val rightPaneWidth = posture.rightPaneWidthPx(windowWidthPx)
                val hingeGap = posture.effectiveSpreadGapPx(minCreasePaddingPx)
                val shouldForceDual =
                    !isWebtoon &&
                        !userOverrodePostureLayout &&
                        userPageLayoutValue != PageLayout.SINGLE_PAGE.value &&
                        userPageLayoutValue != PageLayout.SPLIT_PAGES.value
                ReaderPostureLayout(
                    posture = posture,
                    viewerBottomMarginPx = 0,
                    tabletopBottomPaneHeightPx = 0,
                    hingeGapForViewerPx = hingeGap,
                    chaptersSheetWidthPx = rightPaneWidth,
                    chaptersSheetGravityEnd = rightPaneWidth > 0,
                    pleaseWaitMarginStartPx = posture.rightPaneStartPx,
                    pageNumberMarginStartPx = posture.rightPaneStartPx,
                    bookRightPaneStartPx = posture.rightPaneStartPx,
                    bookRightPaneWidthPx = rightPaneWidth,
                    forceDualPage = shouldForceDual,
                )
            }
            is ReaderPosture.Tabletop -> {
                val bottomPaneHeight = posture.bottomPaneHeightPx(windowHeightPx)
                val viewerBottomMargin = (windowHeightPx - posture.topPaneHeightPx).coerceAtLeast(0)
                ReaderPostureLayout(
                    posture = posture,
                    viewerBottomMarginPx = viewerBottomMargin,
                    tabletopBottomPaneHeightPx = bottomPaneHeight,
                    hingeGapForViewerPx = 0,
                    chaptersSheetWidthPx = MATCH_PARENT_WIDTH,
                    chaptersSheetGravityEnd = false,
                    pleaseWaitMarginStartPx = 0,
                    pageNumberMarginStartPx = 0,
                    bookRightPaneStartPx = 0,
                    bookRightPaneWidthPx = 0,
                    forceDualPage = false,
                )
            }
        }
    }

    private fun flatLayout(): ReaderPostureLayout =
        ReaderPostureLayout(
            posture = ReaderPosture.Flat,
            viewerBottomMarginPx = 0,
            tabletopBottomPaneHeightPx = 0,
            hingeGapForViewerPx = 0,
            chaptersSheetWidthPx = MATCH_PARENT_WIDTH,
            chaptersSheetGravityEnd = false,
            pleaseWaitMarginStartPx = 0,
            pageNumberMarginStartPx = 0,
            bookRightPaneStartPx = 0,
            bookRightPaneWidthPx = 0,
            forceDualPage = false,
        )

    const val MATCH_PARENT_WIDTH = -1
}
