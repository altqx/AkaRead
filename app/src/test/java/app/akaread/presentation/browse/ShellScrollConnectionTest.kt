package app.akaread.presentation.browse

import org.junit.Assert.assertEquals
import org.junit.Test

class ShellScrollConnectionTest {
    private val rangePx = 200f
    private val epsilon = 1e-4f

    @Test
    fun twoStageScrollDownProgressesThroughCompactToHidden() {
        var progress = 0f
        progress = computeNextAppBarProgress(progress, deltaPx = 50f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 50)
        assertEquals(0.25f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = 50f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 100)
        assertEquals(0.5f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = 100f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 200)
        assertEquals(1f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = 80f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 280)
        assertEquals(1f, progress, epsilon)
    }

    @Test
    fun twoStageScrollUpMidListRevealsCompactAndNeverExpandsLarge() {
        var progress = 1f
        progress = computeNextAppBarProgress(progress, deltaPx = -50f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 1000)
        assertEquals(0.75f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = -50f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 950)
        assertEquals(0.5f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = -50f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 900)
        assertEquals(0.5f, progress, epsilon)

        val largeUpward =
            computeNextAppBarProgress(
                currentProgress = 1f,
                deltaPx = -400f,
                appBarRangePx = rangePx,
                twoStage = true,
                scrollOffsetFromTopPx = 1000,
            )
        assertEquals(0.5f, largeUpward, epsilon)
    }

    @Test
    fun twoStageScrollUpThroughTopZoneInterpolatesSmoothlyToExpanded() {
        var progress = 0.5f
        progress = computeNextAppBarProgress(progress, deltaPx = -25f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 75)
        assertEquals(0.375f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = -25f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 50)
        assertEquals(0.25f, progress, epsilon)

        progress = computeNextAppBarProgress(progress, deltaPx = -50f, appBarRangePx = rangePx, twoStage = true, scrollOffsetFromTopPx = 0)
        assertEquals(0f, progress, epsilon)
    }

    @Test
    fun twoStageScrollUpNeverPushesProgressUpwardWhenAlreadyBelowPositionFloor() {
        val fromZero =
            computeNextAppBarProgress(
                currentProgress = 0f,
                deltaPx = -10f,
                appBarRangePx = rangePx,
                twoStage = true,
                scrollOffsetFromTopPx = 40,
            )
        assertEquals(0f, fromZero, epsilon)

        val fromPartial =
            computeNextAppBarProgress(
                currentProgress = 0.1f,
                deltaPx = -20f,
                appBarRangePx = rangePx,
                twoStage = true,
                scrollOffsetFromTopPx = 80,
            )
        assertEquals(0.1f, fromPartial, epsilon)
    }

    @Test
    fun flingTargetRespectsPositionForTwoStageAndSingleStage() {
        assertEquals(0.5f, computeFlingTargetAppBarProgress(0.1f, rangePx, twoStage = true, scrollOffsetFromTopPx = 1000), epsilon)
        assertEquals(0.5f, computeFlingTargetAppBarProgress(0.5f, rangePx, twoStage = true, scrollOffsetFromTopPx = 1000), epsilon)
        assertEquals(0.5f, computeFlingTargetAppBarProgress(0.74f, rangePx, twoStage = true, scrollOffsetFromTopPx = 1000), epsilon)
        assertEquals(1f, computeFlingTargetAppBarProgress(0.75f, rangePx, twoStage = true, scrollOffsetFromTopPx = 1000), epsilon)

        assertEquals(0f, computeFlingTargetAppBarProgress(0.24f, rangePx, twoStage = true, scrollOffsetFromTopPx = 50), epsilon)
        assertEquals(0.5f, computeFlingTargetAppBarProgress(0.25f, rangePx, twoStage = true, scrollOffsetFromTopPx = 50), epsilon)
        assertEquals(0.5f, computeFlingTargetAppBarProgress(0.74f, rangePx, twoStage = true, scrollOffsetFromTopPx = 50), epsilon)
        assertEquals(1f, computeFlingTargetAppBarProgress(0.75f, rangePx, twoStage = true, scrollOffsetFromTopPx = 50), epsilon)

        assertEquals(0f, computeFlingTargetAppBarProgress(0.9f, rangePx, twoStage = true, scrollOffsetFromTopPx = 0), epsilon)
        assertEquals(0f, computeFlingTargetAppBarProgress(0.5f, rangePx, twoStage = true, scrollOffsetFromTopPx = -5), epsilon)

        assertEquals(0f, computeFlingTargetAppBarProgress(0.49f, rangePx, twoStage = false, scrollOffsetFromTopPx = 1000), epsilon)
        assertEquals(1f, computeFlingTargetAppBarProgress(0.5f, rangePx, twoStage = false, scrollOffsetFromTopPx = 1000), epsilon)
        assertEquals(
            0f,
            computeNextAppBarProgress(0.5f, deltaPx = -120f, appBarRangePx = rangePx, twoStage = false, scrollOffsetFromTopPx = 1000),
            epsilon,
        )
    }
}
