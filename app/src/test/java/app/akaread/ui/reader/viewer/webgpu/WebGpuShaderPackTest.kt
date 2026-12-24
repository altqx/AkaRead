package app.akaread.ui.reader.viewer.webgpu

import app.akaread.core.preferences.NetworkPreferences
import app.akaread.ui.reader.settings.ScheduledColorFilter
import ca.mpreg.webgpuviewer.renderer.ImageFilterWgsl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebGpuShaderPackTest {
    @Test
    fun allShaderPresetsParseWithValidPassStructureAndHaloLimits() {
        val cases =
            listOf(
                Triple(WebGpuShaderPack.ANIME4K_2X_WGSL, WebGpuShaderPack.LABEL_ANIME4K, 1.5f to "0,1,2"),
                Triple(WebGpuShaderPack.AUTO_LEVELS_WGSL, WebGpuShaderPack.LABEL_AUTO_LEVELS, 1.0f to "0,1,2"),
                Triple(WebGpuShaderPack.COLORIZATION_WGSL, WebGpuShaderPack.LABEL_COLORIZATION, 1.0f to "0,1"),
                Triple(WebGpuShaderPack.KALEIDO_EINK_WGSL, WebGpuShaderPack.LABEL_KALEIDO_EINK, 1.0f to "0"),
            )

        for ((source, label, activeExpectation) in cases) {
            val (activeScale, expectedPasses) = activeExpectation
            val filter = ImageFilterWgsl(source, label)
            assertEquals(label, filter.name)
            assertTrue("$label should apply at scale=$activeScale", filter.applies(activeScale))
            assertTrue(
                "$label signature=${filter.signature(activeScale)} should include active passes $expectedPasses",
                filter.signature(activeScale).contains(expectedPasses),
            )
            assertTrue("$label outputSize must be positive", filter.outputSize(512, activeScale) >= 512)
            for (scale in floatArrayOf(1.0f, 1.5f, 2.0f)) {
                val halo = filter.halo(scale)
                assertTrue("$label halo=$halo out of range at scale=$scale", halo in 0..256)
            }
        }
    }

    @Test
    fun anime4kGatesOnUpscaleFactorAndDoublesOutputDimensionsWhenActive() {
        val filter = WebGpuShaderPack.createAnime4kFilter()

        assertFalse(filter.applies(0.75f))
        assertFalse(filter.applies(1.0f))
        assertFalse(filter.applies(1.15f))
        assertEquals(1.0f, filter.scale(1.0f), 1e-4f)
        assertEquals(512, filter.outputSize(512, 1.0f))

        assertTrue(filter.applies(1.2f))
        assertTrue(filter.applies(1.5f))
        assertTrue(filter.applies(2.0f))
        assertEquals(2.0f, filter.scale(1.5f), 1e-4f)
        assertEquals(1024, filter.outputSize(512, 1.5f))
        assertEquals(4, filter.halo(1.5f))
    }

    @Test
    fun autoLevelsColorizationAndKaleidoApplyAtNativeScaleWithExpectedParameters() {
        val autoLevels = WebGpuShaderPack.createAutoLevelsFilter(whiteThresholdPercent = 88, strengthPercent = 65)
        assertTrue(autoLevels.applies(1.0f))
        assertEquals(1.0f, autoLevels.scale(1.0f), 1e-4f)
        assertEquals(512, autoLevels.outputSize(512, 1.0f))
        assertEquals(0.88f, autoLevels.get("white_threshold"), 1e-4f)
        assertEquals(0.65f, autoLevels.get("strength"), 1e-4f)
        assertEquals(24, autoLevels.halo(1.0f))

        for (preset in WebGpuColorizationPreset.entries.filter { it != WebGpuColorizationPreset.NONE }) {
            val colorizer = WebGpuShaderPack.createColorizationFilter(preset, strength = 0.75f)
            assertTrue(colorizer.applies(1.0f))
            assertEquals(1.0f, colorizer.scale(1.0f), 1e-4f)
            assertEquals(512, colorizer.outputSize(512, 1.0f))
            assertEquals(preset.shaderIndex.toFloat(), colorizer.get("preset"), 1e-4f)
            assertEquals(0.75f, colorizer.get("strength"), 1e-4f)
            assertEquals(16, colorizer.halo(1.0f))
        }

        val kaleido = WebGpuShaderPack.createKaleidoEinkFilter(WebGpuEinkPreset.KALEIDO_3)
        assertTrue(kaleido.applies(1.0f))
        assertEquals(1.0f, kaleido.scale(1.0f), 1e-4f)
        assertEquals(1.65f, kaleido.get("gamma"), 1e-4f)
        assertEquals(1.45f, kaleido.get("saturation"), 1e-4f)
        assertEquals(0.06f, kaleido.get("shadow_lift"), 1e-4f)
        assertEquals(16.0f, kaleido.get("dither_levels"), 1e-4f)
        assertEquals(0, kaleido.halo(1.0f))

        val grayscale = WebGpuShaderPack.createKaleidoEinkFilter(WebGpuEinkPreset.GRAYSCALE_DITHER)
        assertEquals(0.0f, grayscale.get("saturation"), 1e-4f)
        assertEquals(1.35f, grayscale.get("gamma"), 1e-4f)
    }

    @Test
    fun buildWebGpuImageFiltersComposesEnabledStagesInDeterministicOrder() {
        assertTrue(buildWebGpuImageFilters(WebGpuShaderSettings()).isEmpty())

        val filters =
            buildWebGpuImageFilters(
                WebGpuShaderSettings(
                    anime4kEnabled = true,
                    autoLevelsEnabled = true,
                    autoLevelsWhiteThresholdPercent = 90,
                    autoLevelsStrengthPercent = 70,
                    colorizationPreset = WebGpuColorizationPreset.BLUE_CARNATION,
                    einkPreset = WebGpuEinkPreset.KALEIDO_3,
                ),
            )
        assertEquals(
            listOf(
                WebGpuShaderPack.LABEL_AUTO_LEVELS,
                WebGpuShaderPack.LABEL_ANIME4K,
                WebGpuShaderPack.LABEL_COLORIZATION,
                WebGpuShaderPack.LABEL_KALEIDO_EINK,
            ),
            filters.map { it.name },
        )
    }

    @Test
    fun scheduledColorFilterHandlesOvernightDaytimeBoundariesAndNightTintFallback() {
        val startNight = 22 * 60
        val endNight = 6 * 60

        assertFalse(ScheduledColorFilter.isWithinWindow(21 * 60 + 59, startNight, endNight))
        assertTrue(ScheduledColorFilter.isWithinWindow(22 * 60, startNight, endNight))
        assertTrue(ScheduledColorFilter.isWithinWindow(23 * 60 + 59, startNight, endNight))
        assertTrue(ScheduledColorFilter.isWithinWindow(0, startNight, endNight))
        assertTrue(ScheduledColorFilter.isWithinWindow(5 * 60 + 59, startNight, endNight))
        assertFalse(ScheduledColorFilter.isWithinWindow(6 * 60, startNight, endNight))
        assertFalse(ScheduledColorFilter.isWithinWindow(14 * 60, startNight, endNight))

        val startDay = 8 * 60
        val endDay = 17 * 60
        assertFalse(ScheduledColorFilter.isWithinWindow(7 * 60 + 59, startDay, endDay))
        assertTrue(ScheduledColorFilter.isWithinWindow(8 * 60, startDay, endDay))
        assertTrue(ScheduledColorFilter.isWithinWindow(16 * 60 + 59, startDay, endDay))
        assertFalse(ScheduledColorFilter.isWithinWindow(17 * 60, startDay, endDay))

        assertFalse(ScheduledColorFilter.isWithinWindow(12 * 60, 12 * 60, 12 * 60))

        assertTrue(
            ScheduledColorFilter.shouldEnableColorFilter(
                manualEnabled = true,
                scheduleEnabled = false,
                nowMinutes = 14 * 60,
            ),
        )
        assertTrue(
            ScheduledColorFilter.shouldEnableColorFilter(
                manualEnabled = false,
                scheduleEnabled = true,
                nowMinutes = 23 * 60,
            ),
        )
        assertFalse(
            ScheduledColorFilter.shouldEnableColorFilter(
                manualEnabled = false,
                scheduleEnabled = true,
                nowMinutes = 14 * 60,
            ),
        )

        assertEquals(
            ScheduledColorFilter.DEFAULT_NIGHT_TINT_COLOR,
            ScheduledColorFilter.resolveEffectiveColorFilterValue(
                configuredColor = 0,
                manualEnabled = false,
                scheduledActive = true,
            ),
        )
        assertEquals(
            0x40112233,
            ScheduledColorFilter.resolveEffectiveColorFilterValue(
                configuredColor = 0x40112233,
                manualEnabled = false,
                scheduledActive = true,
            ),
        )
        assertEquals(
            0,
            ScheduledColorFilter.resolveEffectiveColorFilterValue(
                configuredColor = 0,
                manualEnabled = true,
                scheduledActive = false,
            ),
        )

        assertEquals(
            (7 * 60 * 60L + 30L) * 1000L,
            ScheduledColorFilter.millisUntilNextBoundary(
                nowMinutes = 22 * 60 + 59,
                nowSecond = 30,
                startMinutes = startNight,
                endMinutes = endNight,
            ),
        )
        assertEquals("22:00", ScheduledColorFilter.formatMinutesOfDay(startNight))
        assertEquals("06:00", ScheduledColorFilter.formatMinutesOfDay(endNight))
    }

    @Test
    fun resolveDefaultUserAgentEnforcesChrome149FloorAndTracksNewerWebView() {
        val floorUa =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"
        assertEquals(floorUa, NetworkPreferences.DEFAULT_USER_AGENT)
        assertEquals(floorUa, NetworkPreferences.resolveDefaultUserAgent(null))
        assertEquals(floorUa, NetworkPreferences.resolveDefaultUserAgent(0))
        assertEquals(floorUa, NetworkPreferences.resolveDefaultUserAgent(-1))
        assertEquals(floorUa, NetworkPreferences.resolveDefaultUserAgent(134))
        assertEquals(floorUa, NetworkPreferences.resolveDefaultUserAgent(148))
        assertEquals(floorUa, NetworkPreferences.resolveDefaultUserAgent(149))
        assertEquals(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/150.0.0.0 Mobile Safari/537.36",
            NetworkPreferences.resolveDefaultUserAgent(150),
        )
        assertEquals(
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/172.0.0.0 Mobile Safari/537.36",
            NetworkPreferences.resolveDefaultUserAgent(172),
        )
    }
}
