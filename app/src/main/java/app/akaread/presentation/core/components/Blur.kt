package app.akaread.presentation.core.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import app.akaread.ui.base.controller.compose.applyDialogWindowBlur
import app.akaread.ui.base.controller.compose.clearDialogWindowBlur
import app.akaread.ui.main.compose.LocalBlurBarsEnabled

private tailrec fun Context.findHostActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findHostActivity()
        else -> null
    }

@Composable
fun HostWindowBlurEffect(enabled: Boolean = true) {
    val blurEnabled = LocalBlurBarsEnabled.current && enabled
    val context = LocalContext.current
    DisposableEffect(context, blurEnabled) {
        val activity = if (blurEnabled) context.findHostActivity() else null
        if (activity != null) {
            applyDialogWindowBlur(activity)
        }
        onDispose {
            if (activity != null) {
                clearDialogWindowBlur(activity)
            }
        }
    }
}
