package eu.kanade.tachiyomi.widget

import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.material.bottomsheet.BottomSheetDialog
import eu.kanade.tachiyomi.util.compose.AppComposeTheme

open class ComposeBottomSheetDialog(
    private val activity: ComponentActivity,
    private val sheetShape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
) : BottomSheetDialog(activity) {
    private val composeView = ComposeView(activity)

    init {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.setViewTreeLifecycleOwner(activity)
        composeView.setViewTreeViewModelStoreOwner(activity)
        composeView.setViewTreeSavedStateRegistryOwner(activity)

        setContentView(composeView)

        setOnShowListener {
            findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundColor(Color.TRANSPARENT)
        }

        val activityWic = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        window?.let { dialogWindow ->
            dialogWindow.decorView.setViewTreeLifecycleOwner(activity)
            dialogWindow.decorView.setViewTreeViewModelStoreOwner(activity)
            dialogWindow.decorView.setViewTreeSavedStateRegistryOwner(activity)
            val wic = WindowInsetsControllerCompat(dialogWindow, composeView)
            wic.isAppearanceLightNavigationBars = activityWic.isAppearanceLightNavigationBars
            wic.isAppearanceLightStatusBars = activityWic.isAppearanceLightStatusBars
        }
    }

    fun setContent(content: @Composable () -> Unit) {
        composeView.setContent {
            AppComposeTheme {
                Surface(
                    shape = sheetShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                ) {
                    content()
                }
            }
        }
    }
}
