package app.akaread.ui.reader.viewer.webtoon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebtoonStripPlannerTest {
    @Test
    fun decidesStripedRenderingOnlyForTallStaticImages() {
        assertTrue(shouldUseStripedRendering(width = 800, height = 2049, isAnimated = false, maxStripHeight = 2048))
        assertFalse(shouldUseStripedRendering(width = 800, height = 2048, isAnimated = false, maxStripHeight = 2048))
        assertFalse(shouldUseStripedRendering(width = 800, height = 5000, isAnimated = true, maxStripHeight = 2048))
        assertFalse(shouldUseStripedRendering(width = 0, height = 5000, isAnimated = false, maxStripHeight = 2048))
        assertFalse(shouldUseStripedRendering(width = 800, height = -1, isAnimated = false, maxStripHeight = 2048))
        assertFalse(shouldUseStripedRendering(width = 800, height = 5000, isAnimated = false, maxStripHeight = 0))
    }

    @Test
    fun partitionsExactMultiplesRemainderTinyAndInvalidImages() {
        assertEquals(
            listOf(StripSlice(0, 2048), StripSlice(2048, 2048)),
            planStrips(width = 1000, height = 4096, maxStripHeight = 2048, sampleSize = 1),
        )
        assertEquals(
            listOf(StripSlice(0, 2048), StripSlice(2048, 2048), StripSlice(4096, 904)),
            planStrips(width = 1000, height = 5000, maxStripHeight = 2048, sampleSize = 1),
        )
        assertEquals(
            listOf(StripSlice(0, 500)),
            planStrips(width = 800, height = 500, maxStripHeight = 2048, sampleSize = 1),
        )
        assertTrue(planStrips(width = 0, height = 5000, maxStripHeight = 2048).isEmpty())
        assertTrue(planStrips(width = 800, height = 0, maxStripHeight = 2048).isEmpty())
        assertTrue(planStrips(width = 800, height = 5000, maxStripHeight = -10).isEmpty())

        val slices = planStrips(width = 1080, height = 10000, maxStripHeight = 2048, sampleSize = 1)
        assertEquals(0, slices.first().top)
        assertEquals(10000, slices.last().bottom)
        for (i in 1 until slices.size) {
            assertEquals(slices[i - 1].bottom, slices[i].top)
            assertTrue(slices[i].height in 1..2048)
        }
    }

    @Test
    fun computesPowerOfTwoSampleSizeAndScalesStripPlan() {
        assertEquals(1, computeSampleSize(sourceWidth = 800, targetWidth = 1080))
        assertEquals(1, computeSampleSize(sourceWidth = 1080, targetWidth = 1080))
        assertEquals(1, computeSampleSize(sourceWidth = 2000, targetWidth = 1080))
        assertEquals(2, computeSampleSize(sourceWidth = 2160, targetWidth = 1080))
        assertEquals(4, computeSampleSize(sourceWidth = 4500, targetWidth = 1080))
        assertEquals(1, computeSampleSize(sourceWidth = 0, targetWidth = 1080))
        assertEquals(1, computeSampleSize(sourceWidth = 2000, targetWidth = 0))

        assertEquals(1, normalizeSampleSize(0))
        assertEquals(1, normalizeSampleSize(-4))
        assertEquals(2, normalizeSampleSize(3))
        assertEquals(4, normalizeSampleSize(5))

        val plan = createStripPlan(width = 2400, height = 10000, targetWidth = 1080, maxStripHeight = 2048)
        assertEquals(2, plan.sampleSize)
        assertEquals(
            listOf(StripSlice(0, 4096), StripSlice(4096, 4096), StripSlice(8192, 1808)),
            plan.slices,
        )
        assertEquals(2048, clampMaxStripHeight(glMaxTextureSize = 8192))
        assertEquals(1024, clampMaxStripHeight(glMaxTextureSize = 1024))
        assertEquals(2048, clampMaxStripHeight(glMaxTextureSize = 0))
    }

    @Test
    fun findsVisibleStripRangeAndScaledHeight() {
        val heights = listOf(1000, 1000, 1000, 500)
        assertEquals(0..1, visibleStripRange(heights, imageWidth = 1000, viewWidth = 1000, clipTop = 0, clipBottom = 1500))
        assertEquals(1..2, visibleStripRange(heights, imageWidth = 1000, viewWidth = 1000, clipTop = 1000, clipBottom = 2500))
        assertEquals(3..3, visibleStripRange(heights, imageWidth = 1000, viewWidth = 1000, clipTop = 3000, clipBottom = 3500))
        assertEquals(0..1, visibleStripRange(heights, imageWidth = 1000, viewWidth = 500, clipTop = 0, clipBottom = 750))
        assertEquals(2..2, visibleStripRange(heights, imageWidth = 1000, viewWidth = 500, clipTop = 1000, clipBottom = 1200))
        assertEquals(IntRange.EMPTY, visibleStripRange(heights, imageWidth = 1000, viewWidth = 1000, clipTop = 3500, clipBottom = 4000))
        assertEquals(IntRange.EMPTY, visibleStripRange(heights, imageWidth = 1000, viewWidth = 1000, clipTop = 500, clipBottom = 500))
        assertEquals(IntRange.EMPTY, visibleStripRange(emptyList(), imageWidth = 1000, viewWidth = 1000, clipTop = 0, clipBottom = 1000))

        assertEquals(5000, computeScaledHeight(viewWidth = 1000, imageWidth = 800, imageHeight = 4000))
        assertEquals(0, computeScaledHeight(viewWidth = 1000, imageWidth = 0, imageHeight = 4000))
    }

    @Test
    fun estimatesDecodedBytesAndEnforcesSixtyFourMbEvictionThreshold() {
        val sixtyFourMb = 64L * 1024 * 1024
        assertFalse(shouldEvictOffScreen(totalBytes = 0L))
        assertFalse(shouldEvictOffScreen(totalBytes = sixtyFourMb - 1))
        assertFalse(shouldEvictOffScreen(totalBytes = sixtyFourMb))
        assertTrue(shouldEvictOffScreen(totalBytes = sixtyFourMb + 1))

        assertEquals(4L * 1000 * 10000, estimateDecodedBytes(width = 1000, height = 10000, sampleSize = 1))
        assertEquals(4L * 500 * 5000, estimateDecodedBytes(width = 1000, height = 10000, sampleSize = 2))
        assertEquals(4L * 501 * 5001, estimateDecodedBytes(width = 1001, height = 10001, sampleSize = 2))
        assertEquals(0L, estimateDecodedBytes(width = 0, height = 10000))
    }

    @Test
    fun sizesWebtoonStripDecodePermitsByRamAndCores() {
        val gb = 1024L * 1024 * 1024
        assertEquals(1, WebtoonStripDecoder.computeDecodePermits(isLowRamDevice = true, totalMemBytes = 8 * gb, availableProcessors = 8))
        assertEquals(2, WebtoonStripDecoder.computeDecodePermits(isLowRamDevice = false, totalMemBytes = 4 * gb, availableProcessors = 8))
        assertEquals(2, WebtoonStripDecoder.computeDecodePermits(isLowRamDevice = false, totalMemBytes = 8 * gb, availableProcessors = 4))
        assertEquals(3, WebtoonStripDecoder.computeDecodePermits(isLowRamDevice = false, totalMemBytes = 8 * gb, availableProcessors = 8))
    }
}
