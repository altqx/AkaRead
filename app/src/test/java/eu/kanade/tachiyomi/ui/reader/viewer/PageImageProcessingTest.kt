package eu.kanade.tachiyomi.ui.reader.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageImageProcessingTest {
    @Test
    fun rotatesWideStaticPagesWithInvertControl() {
        assertTrue(shouldRotateWidePage(width = 2000, height = 1400, isAnimated = false, rotateToFit = true))
        assertEquals(90f, widePageRotationDegrees(2000, 1400, isAnimated = false, rotateToFit = true, invert = false), 0f)
        assertEquals(-90f, widePageRotationDegrees(2000, 1400, isAnimated = false, rotateToFit = true, invert = true), 0f)
    }

    @Test
    fun skipsNonWideAnimatedDisabledAndInvalidImages() {
        assertFalse(shouldRotateWidePage(width = 1400, height = 2000, isAnimated = false, rotateToFit = true))
        assertFalse(shouldRotateWidePage(width = 1500, height = 1500, isAnimated = false, rotateToFit = true))
        assertFalse(shouldRotateWidePage(width = 2000, height = 1400, isAnimated = true, rotateToFit = true))
        assertFalse(shouldRotateWidePage(width = 2000, height = 1400, isAnimated = false, rotateToFit = false))
        assertFalse(shouldRotateWidePage(width = 0, height = 0, isAnimated = false, rotateToFit = true))
        assertFalse(shouldRotateWidePage(width = -100, height = -200, isAnimated = false, rotateToFit = true))

        assertEquals(0f, widePageRotationDegrees(1400, 2000, isAnimated = false, rotateToFit = true, invert = false), 0f)
        assertEquals(0f, widePageRotationDegrees(1500, 1500, isAnimated = false, rotateToFit = true, invert = true), 0f)
        assertEquals(0f, widePageRotationDegrees(2000, 1400, isAnimated = true, rotateToFit = true, invert = false), 0f)
        assertEquals(0f, widePageRotationDegrees(2000, 1400, isAnimated = false, rotateToFit = false, invert = true), 0f)
        assertEquals(0f, widePageRotationDegrees(0, 0, isAnimated = false, rotateToFit = true, invert = false), 0f)
    }
}
