package app.akaread.ui.main.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource

val LocalHazeState = compositionLocalOf<HazeState?> { null }

val LocalBlurBarsEnabled = compositionLocalOf { false }

@OptIn(ExperimentalHazeApi::class)
fun Modifier.blurBarSource(blurState: HazeState?): Modifier = if (blurState == null) this else hazeSource(blurState)

@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.blurBarBackground(
    blurState: HazeState?,
    tint: Color,
    blurRadius: Dp = 20.dp,
): Modifier {
    if (blurState == null) return this
    val style =
        remember(blurState, tint, blurRadius) {
            HazeBlurStyle {
                blurRadius(blurRadius)
                colorEffects(listOf(HazeColorEffect.tint(tint)))
                fallbackColorEffect(HazeColorEffect.tint(tint.copy(alpha = 0.92f)))
            }
        }
    val input = remember(blurState) { HazeInput.Backdrop(blurState) }
    return hazeBlur(input = input, style = style)
}
