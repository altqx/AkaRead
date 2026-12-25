package app.akaread.presentation.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

private const val WCAG_AA_NORMAL_CONTRAST = 4.5f
private const val WCAG_AA_TARGET_CONTRAST = 4.55f

fun wcagContrastRatio(
    a: Color,
    b: Color,
): Float {
    val lumA = a.luminance()
    val lumB = b.luminance()
    return (maxOf(lumA, lumB) + 0.05f) / (minOf(lumA, lumB) + 0.05f)
}

fun blendRgb(
    base: Color,
    overlay: Color,
    ratio: Float,
): Color {
    val t = ratio.coerceIn(0f, 1f)
    return Color(
        red = base.red + (overlay.red - base.red) * t,
        green = base.green + (overlay.green - base.green) * t,
        blue = base.blue + (overlay.blue - base.blue) * t,
        alpha = 1f,
    )
}

fun bestInkOn(background: Color): Color =
    if (wcagContrastRatio(Color.White, background) >= wcagContrastRatio(Color.Black, background)) {
        Color.White
    } else {
        Color.Black
    }

fun Color.ensureReadableOn(
    background: Color,
    minRatio: Float = WCAG_AA_NORMAL_CONTRAST,
): Color {
    if (wcagContrastRatio(this, background) >= minRatio) return this
    val target = bestInkOn(background)
    var low = 0f
    var high = 1f
    repeat(12) {
        val mid = (low + high) * 0.5f
        if (wcagContrastRatio(blendRgb(this, target, mid), background) >= maxOf(minRatio, WCAG_AA_TARGET_CONTRAST)) {
            high = mid
        } else {
            low = mid
        }
    }
    return blendRgb(this, target, high)
}

fun ColorScheme.ensureReadablePairs(): ColorScheme =
    copy(
        onPrimary = onPrimary.ensureReadableOn(primary),
        onPrimaryContainer = onPrimaryContainer.ensureReadableOn(primaryContainer),
        onSecondary = onSecondary.ensureReadableOn(secondary),
        onSecondaryContainer = onSecondaryContainer.ensureReadableOn(secondaryContainer),
        onTertiary = onTertiary.ensureReadableOn(tertiary),
        onTertiaryContainer = onTertiaryContainer.ensureReadableOn(tertiaryContainer),
        onBackground = onBackground.ensureReadableOn(background),
        onSurface = onSurface.ensureReadableOn(surface),
        onSurfaceVariant = onSurfaceVariant.ensureReadableOn(surfaceContainerHighest),
        inverseOnSurface = inverseOnSurface.ensureReadableOn(inverseSurface),
        onError = onError.ensureReadableOn(error),
        onErrorContainer = onErrorContainer.ensureReadableOn(errorContainer),
    )

fun ColorScheme.toPureBlackAmoled(): ColorScheme =
    copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color.Black,
        surfaceContainer = Color.Black,
        surfaceContainerHigh = Color(0xFF0D0D0D),
        surfaceContainerHighest = Color(0xFF1A1A1A),
    ).ensureReadablePairs()

fun ColorScheme.toColoredAmoled(): ColorScheme {
    val accentTint = primary
    val secondaryTint = secondary
    return copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceBright = blendRgb(Color.Black, accentTint, 0.22f),
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = blendRgb(Color.Black, accentTint, 0.05f),
        surfaceContainer = blendRgb(Color.Black, accentTint, 0.09f),
        surfaceContainerHigh = blendRgb(Color.Black, accentTint, 0.14f),
        surfaceContainerHighest = blendRgb(Color.Black, accentTint, 0.19f),
        surfaceVariant = blendRgb(Color.Black, secondaryTint, 0.12f),
        surfaceTint = accentTint,
        outlineVariant = blendRgb(Color.Black, outline, 0.35f),
    ).ensureReadablePairs()
}
