package eu.kanade.tachiyomi.util.system

import androidx.appcompat.app.AppCompatDelegate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemesTest {
    @Test
    fun extraThemesAreRegisteredWithDistinctResourcesAndFollowSystem() {
        val extraNames = listOf("CATPPUCCIN", "NORD", "GREEN_APPLE", "TIDAL_WAVE", "MONOCHROME")
        val allEntries = Themes.entries
        val extraThemes = extraNames.map { Themes.valueOf(it) }

        assertEquals(extraNames, extraThemes.map { it.name })
        assertTrue(allEntries.containsAll(extraThemes))
        assertEquals(allEntries.size, allEntries.map { it.styleRes }.toSet().size)
        assertEquals(allEntries.size, allEntries.map { it.nameRes }.toSet().size)

        extraThemes.forEach { theme ->
            assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, theme.nightMode)
            assertTrue(theme.followsSystem)
            assertEquals(theme.nameRes, theme.darkNameRes)
            assertEquals(theme, Themes.valueOf(theme.name))
        }
    }
}
