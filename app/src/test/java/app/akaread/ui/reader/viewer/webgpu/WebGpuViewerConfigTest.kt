package app.akaread.ui.reader.viewer.webgpu

import app.akaread.ui.reader.settings.ReadingModeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WebGpuViewerConfigTest {
    @Test
    fun mapsReadingModesToWebGpuSpecsAndFallsBackForDefault() {
        assertEquals(
            WebGpuReadingModeSpec(isContinuous = false, isReversed = false, isVertical = false, useGap = false),
            ReadingModeType.LEFT_TO_RIGHT.toWebGpuSpec(),
        )
        assertEquals(
            WebGpuReadingModeSpec(isContinuous = false, isReversed = true, isVertical = false, useGap = false),
            ReadingModeType.RIGHT_TO_LEFT.toWebGpuSpec(),
        )
        assertEquals(
            WebGpuReadingModeSpec(isContinuous = false, isReversed = false, isVertical = true, useGap = false),
            ReadingModeType.VERTICAL.toWebGpuSpec(),
        )
        assertEquals(
            WebGpuReadingModeSpec(isContinuous = true, isReversed = false, isVertical = true, useGap = false),
            ReadingModeType.WEBTOON.toWebGpuSpec(),
        )
        assertEquals(
            WebGpuReadingModeSpec(isContinuous = true, isReversed = false, isVertical = true, useGap = true),
            ReadingModeType.CONTINUOUS_VERTICAL.toWebGpuSpec(),
        )
        assertNull(ReadingModeType.DEFAULT.toWebGpuSpec())

        val rtlSpec = ReadingModeType.RIGHT_TO_LEFT.toWebGpuSpec()!!
        assertEquals(rtlSpec, resolveWebGpuModeSpec(ReadingModeType.DEFAULT.flagValue))
        assertEquals(rtlSpec, resolveWebGpuModeSpec(999))
        assertEquals(
            ReadingModeType.CONTINUOUS_VERTICAL.toWebGpuSpec(),
            resolveWebGpuModeSpec(ReadingModeType.CONTINUOUS_VERTICAL.flagValue),
        )
    }

    @Test
    fun resolvesSamplerAndTransitionPreferencesWithSafeFallbacks() {
        val defaults = WebGpuViewerPreferences.resolve(null, "", "unknown_transition")
        assertEquals(WebGpuUpscaler.CATMULL_ROM, defaults.upscaler)
        assertEquals(WebGpuDownscaler.BOX, defaults.downscaler)
        assertEquals(WebGpuTransitionAnimation.BASIC, defaults.transitionAnimation)

        val custom = WebGpuViewerPreferences.resolve("box", "catmull_rom", "cube_outside")
        assertEquals(WebGpuUpscaler.BOX, custom.upscaler)
        assertEquals(WebGpuDownscaler.CATMULL_ROM, custom.downscaler)
        assertEquals(WebGpuTransitionAnimation.CUBE_OUTSIDE, custom.transitionAnimation)

        for (upscaler in WebGpuUpscaler.entries) {
            assertEquals(upscaler, WebGpuUpscaler.fromPreference(upscaler.prefValue))
        }
        for (downscaler in WebGpuDownscaler.entries) {
            assertEquals(downscaler, WebGpuDownscaler.fromPreference(downscaler.prefValue))
        }
        for (transition in WebGpuTransitionAnimation.entries) {
            assertEquals(transition, WebGpuTransitionAnimation.fromPreference(transition.prefValue))
        }
    }

    @Test
    fun flattensChapterTimelineAndLooksUpPageIndices() {
        val withTransitions =
            flattenChapterTimeline(
                prevChapter = 1L,
                prevPages = listOf("1a", "1b"),
                currChapter = 2L,
                currPages = listOf("2a", "2b", "2c"),
                nextChapter = 3L,
                nextPages = listOf("3a"),
                alwaysShowTransition = true,
            )

        assertEquals(
            listOf(
                WebGpuTimelineItem.Page(1L, "1a", 0),
                WebGpuTimelineItem.Page(1L, "1b", 1),
                WebGpuTimelineItem.Transition(1L, 2L),
                WebGpuTimelineItem.Page(2L, "2a", 0),
                WebGpuTimelineItem.Page(2L, "2b", 1),
                WebGpuTimelineItem.Page(2L, "2c", 2),
                WebGpuTimelineItem.Transition(2L, 3L),
                WebGpuTimelineItem.Page(3L, "3a", 0),
            ),
            withTransitions,
        )
        assertEquals(3, findPageTimelineIndex(withTransitions, { it == 2L }, pageIndex = 0))
        assertEquals(5, findPageTimelineIndex(withTransitions, { it == 2L }, pageIndex = 2))
        assertEquals(7, findPageTimelineIndex(withTransitions, { it == 3L }, pageIndex = 0))
        assertEquals(-1, findPageTimelineIndex(withTransitions, { it == 2L }, pageIndex = 9))
        assertEquals(-1, findPageTimelineIndex(withTransitions, { it == 99L }, pageIndex = 0))

        val withoutMiddleTransitions =
            flattenChapterTimeline(
                prevChapter = 1L,
                prevPages = listOf("1a"),
                currChapter = 2L,
                currPages = listOf("2a", "2b"),
                nextChapter = 3L,
                nextPages = listOf("3a"),
                alwaysShowTransition = false,
            )
        assertEquals(
            listOf(
                WebGpuTimelineItem.Page(1L, "1a", 0),
                WebGpuTimelineItem.Page(2L, "2a", 0),
                WebGpuTimelineItem.Page(2L, "2b", 1),
                WebGpuTimelineItem.Page(3L, "3a", 0),
            ),
            withoutMiddleTransitions,
        )

        val boundaryOnly =
            flattenChapterTimeline(
                prevChapter = null,
                prevPages = emptyList(),
                currChapter = 2L,
                currPages = listOf("2a"),
                nextChapter = null,
                nextPages = emptyList(),
                alwaysShowTransition = false,
            )
        assertEquals(
            listOf(
                WebGpuTimelineItem.Transition(null, 2L),
                WebGpuTimelineItem.Page(2L, "2a", 0),
                WebGpuTimelineItem.Transition(2L, null),
            ),
            boundaryOnly,
        )
    }

    @Test
    fun clampsNormalizedWebGpuTapCoordinatesWithoutReDividingByViewport() {
        assertEquals(0.1f to 0.5f, clampWebGpuTapCoordinate(0.1f, 0.5f))
        assertEquals(0.5f to 0.5f, clampWebGpuTapCoordinate(0.5f, 0.5f))
        assertEquals(0.9f to 0.85f, clampWebGpuTapCoordinate(0.9f, 0.85f))
        assertEquals(0f to 1f, clampWebGpuTapCoordinate(-0.2f, 1.4f))
        assertNull(clampWebGpuTapCoordinate(Float.NaN, 0.5f))
        assertNull(clampWebGpuTapCoordinate(0.5f, Float.POSITIVE_INFINITY))
    }
}
