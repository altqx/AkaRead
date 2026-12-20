package eu.kanade.tachiyomi.presentation.core.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import eu.kanade.tachiyomi.ui.base.controller.compose.applyDialogWindowBlur
import eu.kanade.tachiyomi.ui.base.controller.compose.clearDialogWindowBlur
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled

fun Modifier.windowBlurBackground(radius: Float = 20f): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    return graphicsLayer {
        renderEffect = BlurEffect(radiusX = radius, radiusY = radius, edgeTreatment = TileMode.Clamp)
    }
}

private tailrec fun Context.findHostActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findHostActivity()
        else -> null
    }

@Composable
fun HostWindowBlurEffect(enabled: Boolean = true) {
    val blurEnabled = rememberBlurBarsEnabled() && enabled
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

@Composable
fun BlurDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    val blurEnabled = rememberBlurBarsEnabled()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
            ),
    ) {
        HostWindowBlurEffect(enabled = blurEnabled)
        val view = LocalView.current
        val context = LocalContext.current
        DisposableEffect(view, context, blurEnabled) {
            val dialogWindow = (view.parent as? DialogWindowProvider)?.window
            if (blurEnabled && dialogWindow != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    val windowManager =
                        context.findHostActivity()?.windowManager
                            ?: context.getSystemService(WindowManager::class.java)
                    if (windowManager?.isCrossWindowBlurEnabled == true) {
                        dialogWindow.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                        dialogWindow.attributes =
                            dialogWindow.attributes.apply {
                                blurBehindRadius = 20
                            }
                    }
                } catch (_: Exception) {
                }
            }
            onDispose {
                if (dialogWindow != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        dialogWindow.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    } catch (_: Exception) {
                    }
                }
            }
        }
        content()
    }
}

@Composable
fun TranslucentBar(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    // No backdrop blur here: an in-window Box owns no window to blur behind, so a translucent surface is the fallback.
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
        content = content,
    )
}
