package app.akaread.presentation.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmoledColorTransformTest {
    @Test
    fun coloredAmoledPreservesPureBlackBaseAndAscendingChromaticTiers() {
        val base =
            darkColorScheme(
                primary = Color(0xFF82B1FF),
                secondary = Color(0xFFFF80AB),
                background = Color(0xFF121318),
                surface = Color(0xFF181A20),
                onSurface = Color(0xFFE6E1E5),
                onSurfaceVariant = Color(0xFFCAC4D0),
            )

        val colored = base.toColoredAmoled()

        assertEquals(Color.Black, colored.background)
        assertEquals(Color.Black, colored.surface)
        assertEquals(Color.Black, colored.surfaceDim)
        assertEquals(Color.Black, colored.surfaceContainerLowest)

        assertTrue(colored.surfaceContainerLow.luminance() > 0f)
        assertTrue(colored.surfaceContainer.luminance() > colored.surfaceContainerLow.luminance())
        assertTrue(colored.surfaceContainerHigh.luminance() > colored.surfaceContainer.luminance())
        assertTrue(colored.surfaceContainerHighest.luminance() > colored.surfaceContainerHigh.luminance())

        // Blue-dominant primary keeps containers blue-tinted rather than neutral gray.
        assertTrue(colored.surfaceContainer.blue > colored.surfaceContainer.red)
        assertTrue(colored.surfaceVariant.red > colored.surfaceVariant.green)

        assertTrue(wcagContrastRatio(colored.onBackground, colored.background) >= 4.5f)
        assertTrue(wcagContrastRatio(colored.onSurface, colored.surface) >= 4.5f)
        assertTrue(wcagContrastRatio(colored.onSurface, colored.surfaceContainerHighest) >= 4.5f)
        assertTrue(wcagContrastRatio(colored.onSurfaceVariant, colored.surfaceContainerHighest) >= 4.5f)
    }

    @Test
    fun pureBlackAmoledFlattensPrimarySurfacesAndKeepsReadableText() {
        val base =
            darkColorScheme(
                primary = Color(0xFF66BB6A),
                onSurface = Color(0xFF151515),
            )
        val pure = base.toPureBlackAmoled()

        assertEquals(Color.Black, pure.background)
        assertEquals(Color.Black, pure.surface)
        assertEquals(Color.Black, pure.surfaceContainer)
        assertEquals(Color(0xFF0D0D0D), pure.surfaceContainerHigh)
        assertEquals(Color(0xFF1A1A1A), pure.surfaceContainerHighest)
        assertTrue(wcagContrastRatio(pure.onSurface, pure.surface) >= 4.5f)
    }
}
