package app.akaread.ui.setting

import androidx.compose.ui.graphics.Color
import app.akaread.ui.setting.compose.AboutUpdateEvent
import app.akaread.ui.setting.compose.AboutUpdateStatus
import app.akaread.ui.setting.compose.SegmentedSlot
import app.akaread.ui.setting.compose.computeSegmentedPositions
import app.akaread.ui.setting.compose.nextAboutUpdateStatus
import app.akaread.ui.setting.compose.resolveSettingsSurfacePalette
import app.akaread.ui.setting.search.SettingsSearchHelper
import app.akaread.ui.setting.search.extractTopLevelSearchCategory
import app.akaread.ui.setting.search.groupSearchResultsByCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsExpressivePolicyTest {
    @Test
    fun surfacePaletteGuaranteesCardContrastAcrossLightYinYangDarkAndAmoled() {
        val light =
            resolveSettingsSurfacePalette(
                surface = Color(0xFFFDFBFF),
                background = Color(0xFFFDFBFF),
                surfaceContainer = Color(0xFFE5ECF4),
                surfaceContainerLowest = Color(0xFFFFFFFF),
                surfaceContainerHigh = Color(0xFFDEE7F1),
                surfaceContainerHighest = Color(0xFFD7E2EE),
                outlineVariant = Color(0xFFC5C6D0),
            )
        assertFalse(light.isAmoled)
        assertEquals(Color(0xFFE5ECF4), light.canvas)
        assertEquals(Color(0xFFFFFFFF), light.card)
        assertNotEquals(light.canvas, light.card)
        assertNull(light.cardBorder)

        val yinYangLight =
            resolveSettingsSurfacePalette(
                surface = Color.White,
                background = Color.White,
                surfaceContainer = Color.White,
                surfaceContainerLowest = Color.White,
                surfaceContainerHigh = Color(0xFFFAFAFA),
                surfaceContainerHighest = Color(0xFFF5F5F5),
                outlineVariant = Color(0xFFC5C6D0),
            )
        assertFalse(yinYangLight.isAmoled)
        assertEquals(Color.White, yinYangLight.card)
        assertNotEquals(yinYangLight.canvas, yinYangLight.card)
        assertNotNull(yinYangLight.cardBorder)

        val dark =
            resolveSettingsSurfacePalette(
                surface = Color(0xFF1B1B1E),
                background = Color(0xFF1B1B1E),
                surfaceContainer = Color(0xFF28282E),
                surfaceContainerLowest = Color(0xFF151518),
                surfaceContainerHigh = Color(0xFF34343C),
                surfaceContainerHighest = Color(0xFF404049),
                outlineVariant = Color(0xFF44464F),
            )
        assertFalse(dark.isAmoled)
        assertEquals(Color(0xFF1B1B1E), dark.canvas)
        assertEquals(Color(0xFF28282E), dark.card)
        assertNotEquals(dark.canvas, dark.card)

        val amoled =
            resolveSettingsSurfacePalette(
                surface = Color.Black,
                background = Color.Black,
                surfaceContainer = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerHigh = Color(0xFF0D0D0D),
                surfaceContainerHighest = Color(0xFF1A1A1A),
                outlineVariant = Color(0xFF44464F),
            )
        assertTrue(amoled.isAmoled)
        assertEquals(Color.Black, amoled.canvas)
        assertEquals(Color(0xFF0D0D0D), amoled.card)
        assertNotEquals(Color.Black, amoled.card)
        assertNotEquals(amoled.card, amoled.cardElevated)
        assertNotNull(amoled.cardBorder)
    }

    @Test
    fun segmentedPositionsMapSinglePairAndMultiItemGroups() {
        val single = computeSegmentedPositions(listOf("only"))
        assertEquals(listOf(SegmentedSlot.SINGLE), single.map { it.second.slot })

        val pair = computeSegmentedPositions(listOf("a", "b"))
        assertEquals(listOf(SegmentedSlot.FIRST, SegmentedSlot.LAST), pair.map { it.second.slot })

        val quad = computeSegmentedPositions(listOf("a", "b", "c", "d"))
        assertEquals(
            listOf(SegmentedSlot.FIRST, SegmentedSlot.MIDDLE, SegmentedSlot.MIDDLE, SegmentedSlot.LAST),
            quad.map { it.second.slot },
        )
        assertTrue(computeSegmentedPositions(emptyList<String>()).isEmpty())
    }

    @Test
    fun aboutUpdateStatusTransitionsGuardDuplicateChecksAndResetCleanly() {
        val checking = nextAboutUpdateStatus(AboutUpdateStatus.IDLE, AboutUpdateEvent.START_CHECK)
        assertEquals(AboutUpdateStatus.CHECKING, checking)
        assertEquals(AboutUpdateStatus.CHECKING, nextAboutUpdateStatus(checking, AboutUpdateEvent.START_CHECK))

        val upToDate = nextAboutUpdateStatus(checking, AboutUpdateEvent.NO_UPDATE)
        assertEquals(AboutUpdateStatus.UP_TO_DATE, upToDate)
        assertEquals(AboutUpdateStatus.IDLE, nextAboutUpdateStatus(upToDate, AboutUpdateEvent.RESET))

        val available = nextAboutUpdateStatus(checking, AboutUpdateEvent.FOUND_UPDATE)
        assertEquals(AboutUpdateStatus.UPDATE_AVAILABLE, available)

        val failed = nextAboutUpdateStatus(checking, AboutUpdateEvent.FAILED)
        assertEquals(AboutUpdateStatus.IDLE, failed)
    }

    @Test
    fun searchCategoryGroupingHandlesLtrAndRtlBreadcrumbs() {
        assertEquals("Appearance", extractTopLevelSearchCategory("Appearance > App theme"))
        assertEquals("Appearance", extractTopLevelSearchCategory("App theme < Appearance"))
        assertEquals("General", extractTopLevelSearchCategory("General"))

        val results =
            listOf(
                SettingsSearchHelper.SettingsSearchResult(
                    key = "k1",
                    title = "App theme",
                    summary = "",
                    breadcrumb = "Appearance > App theme",
                    searchControllerClass = SettingsAppearanceController::class,
                ),
                SettingsSearchHelper.SettingsSearchResult(
                    key = "k2",
                    title = "Background color",
                    summary = "",
                    breadcrumb = "Reader > Display",
                    searchControllerClass = SettingsReaderController::class,
                ),
                SettingsSearchHelper.SettingsSearchResult(
                    key = "k3",
                    title = "Pure black dark mode",
                    summary = "",
                    breadcrumb = "Appearance > App theme",
                    searchControllerClass = SettingsAppearanceController::class,
                ),
            )
        val groups = groupSearchResultsByCategory(results)
        assertEquals(listOf("Appearance", "Reader"), groups.map { it.category })
        assertEquals(listOf("k1", "k3"), groups[0].items.map { it.key })
        assertEquals(listOf("k2"), groups[1].items.map { it.key })
    }
}
