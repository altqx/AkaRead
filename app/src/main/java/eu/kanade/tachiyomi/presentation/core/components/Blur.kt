package eu.kanade.tachiyomi.presentation.core.components

import android.app.Activity
import android.graphics.RenderEffect
import android.graphics.Shader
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
import eu.kanade.tachiyomi.util.system.powerManager

fun Modifier.windowBlurBackground(radius: Float = 20f): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return this
    return graphicsLayer {
        renderEffect = BlurEffect(radiusX = radius, radiusY = radius, edgeTreatment = TileMode.Clamp)
    }
}

@Composable
fun BlurDialog(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
            ),
    ) {
        val view = LocalView.current
        val context = LocalContext.current
        DisposableEffect(view, context) {
            val decorView = view.rootView
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !context.powerManager.isPowerSaveMode) {
                try {
                    val windowManager = (context as? Activity)?.windowManager ?: context.getSystemService(WindowManager::class.java)
                    if (windowManager?.isCrossWindowBlurEnabled == true) {
                        decorView.setRenderEffect(
                            RenderEffect.createBlurEffect(20f, 20f, Shader.TileMode.CLAMP),
                        )
                    }
                } catch (_: Exception) {
                }
            }
            onDispose {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        decorView.setRenderEffect(null)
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
