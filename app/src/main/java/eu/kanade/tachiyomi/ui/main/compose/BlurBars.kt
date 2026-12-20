package eu.kanade.tachiyomi.ui.main.compose

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.util.system.powerManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
fun rememberBlurBarsEnabled(): Boolean {
    val context = LocalContext.current
    val pref = remember { Injekt.get<PreferencesHelper>().blurBarsEnabled() }
    val enabled by pref.asFlow().collectAsState(initial = pref.get())
    var powerSave by remember(context) { mutableStateOf(context.powerManager.isPowerSaveMode) }
    DisposableEffect(context) {
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    broadcastContext: Context?,
                    intent: Intent?,
                ) {
                    powerSave = context.powerManager.isPowerSaveMode
                }
            }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !powerSave
}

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
