package app.akaread.presentation.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CustomThemeCodecTest {
    private val validDoc =
        AkaCustomThemeDocument(
            schemaVersion = CustomThemeCodec.CURRENT_SCHEMA_VERSION,
            id = "sakura_night",
            name = "Sakura Night",
            author = "AkaRead",
            light =
                AkaThemePalette(
                    background = "#FFF8FA",
                    surface = "#FFF0F5",
                    onSurface = "#1F1A1C",
                    primary = "#B91C5C",
                    secondary = "#6F4E5A",
                    error = "#BA1A1A",
                ),
            dark =
                AkaThemePalette(
                    background = "#141013",
                    surface = "#1C161A",
                    onSurface = "#F2E7EC",
                    primary = "#FF8CB7",
                    secondary = "#D9B3C1",
                    error = "#FFB4AB",
                ),
        )

    @Test
    fun documentRoundtripPreservesFieldsAndNormalizesSlug() {
        val encoded = CustomThemeCodec.encodeDocument(validDoc)
        val decoded = CustomThemeCodec.parseDocument("\uFEFF  $encoded  ")

        assertEquals(validDoc, decoded)

        val upperId = validDoc.copy(id = "  SAKURA_Night  ", name = "  Sakura Night  ")
        val normalized = CustomThemeCodec.validateDocument(upperId)
        assertEquals("sakura_night", normalized.id)
        assertEquals("Sakura Night", normalized.name)
    }

    @Test
    fun rejectsOversizedPayloadsInvalidSchemaAndMalformedColors() {
        val oversized = "{".repeat(CustomThemeCodec.MAX_DOCUMENT_BYTES + 1)
        assertThrowsValidation { CustomThemeCodec.parseDocument(oversized) }
        assertThrowsValidation { CustomThemeCodec.parseDocument("") }
        assertThrowsValidation {
            CustomThemeCodec.validateDocument(validDoc.copy(schemaVersion = 99))
        }
        assertThrowsValidation {
            CustomThemeCodec.validateDocument(validDoc.copy(id = "../etc/passwd"))
        }
        assertThrowsValidation {
            CustomThemeCodec.validateDocument(validDoc.copy(name = "Bad\u0000Name"))
        }
        assertThrowsValidation {
            CustomThemeCodec.validateDocument(
                validDoc.copy(dark = validDoc.dark.copy(primary = "#ZZZZZZ")),
            )
        }
        assertThrowsValidation {
            CustomThemeCodec.validateDocument(
                validDoc.copy(light = validDoc.light.copy(outline = "#12345")),
            )
        }
    }

    @Test
    fun savedThemesStoreEnforcesCountLimitAndDeduplication() {
        var list = emptyList<AkaCustomThemeDocument>()
        for (i in 1..CustomThemeCodec.MAX_SAVED_THEMES) {
            list = CustomThemeCodec.upsertTheme(list, validDoc.copy(id = "theme_$i", name = "Theme $i"))
        }
        assertEquals(CustomThemeCodec.MAX_SAVED_THEMES, list.size)

        val encoded = CustomThemeCodec.encodeSavedThemes(list)
        val decoded = CustomThemeCodec.parseSavedThemes(encoded)
        assertEquals(CustomThemeCodec.MAX_SAVED_THEMES, decoded.size)

        val replaced = CustomThemeCodec.upsertTheme(list, validDoc.copy(id = "theme_1", name = "Updated 1"))
        assertEquals(CustomThemeCodec.MAX_SAVED_THEMES, replaced.size)
        assertEquals("Updated 1", replaced.last().name)

        assertThrowsValidation {
            CustomThemeCodec.upsertTheme(list, validDoc.copy(id = "theme_overflow", name = "Overflow"))
        }

        val removed = CustomThemeCodec.removeTheme(list, "theme_1")
        assertEquals(CustomThemeCodec.MAX_SAVED_THEMES - 1, removed.size)
    }

    @Test
    fun lowContrastPaletteIsRepairedToMeetWcagAa() {
        val hostile =
            AkaThemePalette(
                background = "#000000",
                surface = "#050505",
                onSurface = "#111111",
                primary = "#222222",
                secondary = "#1A1A1A",
                onPrimary = "#252525",
                onSecondary = "#1E1E1E",
            )
        val scheme = hostile.toColorScheme(isDark = true)

        assertTrue(wcagContrastRatio(scheme.onBackground, scheme.background) >= 4.5f)
        assertTrue(wcagContrastRatio(scheme.onSurface, scheme.surface) >= 4.5f)
        assertTrue(wcagContrastRatio(scheme.onPrimary, scheme.primary) >= 4.5f)
        assertTrue(wcagContrastRatio(scheme.onSecondary, scheme.secondary) >= 4.5f)
        assertTrue(wcagContrastRatio(scheme.onSurfaceVariant, scheme.surfaceContainerHighest) >= 4.5f)
    }

    @Test
    fun exportFromColorSchemesRoundtripsCleanly() {
        val exported =
            CustomThemeCodec.fromColorSchemes(
                id = CustomThemeCodec.slugify("Tokyo Night!"),
                name = "Tokyo Night",
                light = lightColorScheme(),
                dark = darkColorScheme(),
            )
        assertEquals("tokyo-night", exported.id)
        val json = CustomThemeCodec.encodeDocument(exported)
        val reparsed = CustomThemeCodec.parseDocument(json)
        assertEquals(exported, reparsed)
        assertEquals("#FF00AA", Color(0xFFFF00AA).toHexRgb())
    }

    private fun assertThrowsValidation(block: () -> Unit) {
        try {
            block()
            fail("Expected CustomThemeValidationException")
        } catch (_: CustomThemeValidationException) {
            // Expected.
        }
    }
}
