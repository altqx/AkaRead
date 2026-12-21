package app.akaread.ui.reader.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousSeekMathTest {
    @Test
    fun mapsProgressContinuouslyAcrossMultiPageAndSinglePageChapters() {
        assertEquals(ContinuousSeekTarget(0, 0f), computeContinuousSeekTarget(10, 0f))
        val midFirst = computeContinuousSeekTarget(10, 0.05f)
        assertEquals(0, midFirst.pageIndex)
        assertEquals(0.5f, midFirst.inPageFraction, 0.001f)

        val midSixth = computeContinuousSeekTarget(10, 0.55f)
        assertEquals(5, midSixth.pageIndex)
        assertEquals(0.5f, midSixth.inPageFraction, 0.001f)

        assertEquals(ContinuousSeekTarget(9, 1f), computeContinuousSeekTarget(10, 1f))
        assertEquals(ContinuousSeekTarget(9, 1f), computeContinuousSeekTarget(10, 1.5f))
        assertEquals(ContinuousSeekTarget(0, 0f), computeContinuousSeekTarget(10, -0.3f))

        val singlePageMid = computeContinuousSeekTarget(1, 0.42f)
        assertEquals(0, singlePageMid.pageIndex)
        assertEquals(0.42f, singlePageMid.inPageFraction, 0.001f)
    }

    @Test
    fun clampsLastPageOffsetToViewportBottomAndRoundTripsProgress() {
        assertEquals(2000, computeContinuousScrollOffsetPx(4000, 1000, 0.5f, isLastPage = false))
        assertEquals(3000, computeContinuousScrollOffsetPx(4000, 1000, 1f, isLastPage = true))
        assertEquals(1500, computeContinuousScrollOffsetPx(4000, 1000, 0.5f, isLastPage = true))
        assertEquals(0, computeContinuousScrollOffsetPx(800, 1000, 1f, isLastPage = true))

        val roundTripMid = computeContinuousChapterProgress(5, 10, 2000, 4000, 1000)
        assertEquals(0.55f, roundTripMid, 0.001f)

        val roundTripEnd = computeContinuousChapterProgress(9, 10, 3000, 4000, 1000)
        assertEquals(1f, roundTripEnd, 0.001f)

        val roundTripSingle = computeContinuousChapterProgress(0, 1, 1500, 4000, 1000)
        assertEquals(0.5f, roundTripSingle, 0.001f)
    }

    @Test
    fun scalesFineScrubbingSmoothlyAsFingerMovesInward() {
        assertEquals(1f, computeFineScrubScale(0f, 60f), 0.001f)
        assertEquals(1f, computeFineScrubScale(60f, 60f), 0.001f)
        val halfway = computeFineScrubScale(120f, 60f)
        assertTrue(halfway in 0.6f..0.75f)
        assertEquals(0.35f, computeFineScrubScale(180f, 60f), 0.001f)
        assertEquals(0.35f, computeFineScrubScale(400f, 60f), 0.001f)
    }
}
