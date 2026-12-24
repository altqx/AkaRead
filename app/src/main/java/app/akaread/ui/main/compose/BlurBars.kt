package app.akaread.ui.main.compose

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
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import app.akaread.di.AppGraph
import app.akaread.util.system.powerManager

@Composable
fun rememberBlurBarsEnabled(): Boolean {
    val context = LocalContext.current
    val prefs = remember { AppGraph.get().preferencesHelper }
    val pref = remember(prefs) { prefs.blurBarsEnabled() }
    val enabled by pref.asFlow().collectAsState(initial = pref.get())
    val trueEinkPref = remember(prefs) { prefs.trueEinkMode() }
    val trueEinkEnabled by trueEinkPref.asFlow().collectAsState(initial = trueEinkPref.get())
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
    return enabled && !trueEinkEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !powerSave
}
