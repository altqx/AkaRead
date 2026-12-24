package app.akaread.ui.setting.compose

import android.content.Context
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext

data class SettingsSurfacePalette(
    val canvas: Color,
    val card: Color,
    val cardElevated: Color,
    val cardBorder: Color?,
    val isAmoled: Boolean,
)

enum class SegmentedSlot {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
}

data class SegmentedItemPosition(
    val index: Int,
    val count: Int,
) {
    val slot: SegmentedSlot
        get() =
            when {
                count <= 1 -> SegmentedSlot.SINGLE
                index == 0 -> SegmentedSlot.FIRST
                index == count - 1 -> SegmentedSlot.LAST
                else -> SegmentedSlot.MIDDLE
            }
}

private val AmoledCardFallback = Color(0xFF0E0E10)
private val AmoledCardElevatedFallback = Color(0xFF1A1A1F)
private val LightCanvasFallback = Color(0xFFF2F2F5)
private val DarkCardFallback = Color(0xFF28282E)

fun resolveSettingsSurfacePalette(
    surface: Color,
    background: Color,
    surfaceContainer: Color,
    surfaceContainerLowest: Color,
    surfaceContainerHigh: Color,
    surfaceContainerHighest: Color,
    outlineVariant: Color,
): SettingsSurfacePalette {
    val isAmoled =
        surface == Color.Black &&
            background == Color.Black &&
            surfaceContainer == Color.Black
    if (isAmoled) {
        val card = if (surfaceContainerHigh != Color.Black) surfaceContainerHigh else AmoledCardFallback
        val elevated =
            if (surfaceContainerHighest != Color.Black && surfaceContainerHighest != card) {
                surfaceContainerHighest
            } else {
                AmoledCardElevatedFallback
            }
        return SettingsSurfacePalette(
            canvas = Color.Black,
            card = card,
            cardElevated = elevated,
            cardBorder = outlineVariant.copy(alpha = 0.25f),
            isAmoled = true,
        )
    }

    val isTrueEink =
        surface == Color.White &&
            background == Color.White &&
            surfaceContainer == Color.White &&
            outlineVariant == Color.Black
    if (isTrueEink) {
        return SettingsSurfacePalette(
            canvas = Color.White,
            card = Color.White,
            cardElevated = Color.White,
            cardBorder = Color.Black,
            isAmoled = false,
        )
    }

    val isLight = surface.luminance() > 0.5f
    if (isLight) {
        val card = surfaceContainerLowest
        val canvas =
            when {
                surfaceContainer != card -> surfaceContainer
                surfaceContainerHighest != card -> surfaceContainerHighest
                else -> LightCanvasFallback
            }
        val elevated = if (surfaceContainerHigh != card) surfaceContainerHigh else canvas
        val border = if (surfaceContainer == card) outlineVariant.copy(alpha = 0.45f) else null
        return SettingsSurfacePalette(
            canvas = canvas,
            card = card,
            cardElevated = elevated,
            cardBorder = border,
            isAmoled = false,
        )
    }

    val canvas = surface
    val card =
        when {
            surfaceContainer != canvas -> surfaceContainer
            surfaceContainerHigh != canvas -> surfaceContainerHigh
            else -> DarkCardFallback
        }
    val elevated =
        when {
            surfaceContainerHigh != card && surfaceContainerHigh != canvas -> surfaceContainerHigh
            surfaceContainerHighest != card -> surfaceContainerHighest
            else -> card
        }
    return SettingsSurfacePalette(
        canvas = canvas,
        card = card,
        cardElevated = elevated,
        cardBorder = null,
        isAmoled = false,
    )
}

fun ColorScheme.toSettingsSurfacePalette(): SettingsSurfacePalette =
    resolveSettingsSurfacePalette(
        surface = surface,
        background = background,
        surfaceContainer = surfaceContainer,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outlineVariant = outlineVariant,
    )

@Composable
fun rememberSettingsSurfacePalette(): SettingsSurfacePalette {
    val colorScheme = MaterialTheme.colorScheme
    return remember(colorScheme) { colorScheme.toSettingsSurfacePalette() }
}

fun <T> computeSegmentedPositions(visibleItems: List<T>): List<Pair<T, SegmentedItemPosition>> {
    val count = visibleItems.size
    return visibleItems.mapIndexed { index, item ->
        item to SegmentedItemPosition(index = index, count = count)
    }
}

fun Context.isReducedMotionEnabled(): Boolean =
    runCatching {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) { context.isReducedMotionEnabled() }
}
