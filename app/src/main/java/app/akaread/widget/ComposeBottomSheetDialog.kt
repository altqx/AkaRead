package app.akaread.widget

import android.content.DialogInterface
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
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
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import app.akaread.ui.base.controller.compose.applyDialogWindowBlur
import app.akaread.ui.base.controller.compose.clearDialogWindowBlur
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.util.compose.AppComposeTheme

internal fun revealBottomSheetFromBottom(sheet: View) {
    // BottomSheetDialog places design_bottom_sheet with top gravity before Compose measures height;
    // defer drawing until BottomSheetBehavior offsets the measured sheet to the bottom edge.
    sheet.alpha = 0f
    var deferredFrames = 0
    val observer = sheet.viewTreeObserver
    observer.addOnPreDrawListener(
        object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val parentHeight = (sheet.parent as? View)?.height ?: 0
                val ready =
                    sheet.height > 0 &&
                        parentHeight > 0 &&
                        (sheet.height >= parentHeight || sheet.top >= parentHeight - sheet.height - 4)
                if (!ready && deferredFrames < 8) {
                    deferredFrames++
                    return false
                }
                if (sheet.viewTreeObserver.isAlive) {
                    sheet.viewTreeObserver.removeOnPreDrawListener(this)
                }
                val startOffset =
                    sheet.height
                        .toFloat()
                        .coerceAtMost(320f * sheet.resources.displayMetrics.density)
                        .coerceAtLeast(0f)
                sheet.translationY = startOffset
                sheet.alpha = 1f
                sheet
                    .animate()
                    .translationY(0f)
                    .setDuration(180L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
                return true
            }
        },
    )
}

open class ComposeBottomSheetDialog(
    private val activity: ComponentActivity,
    private val sheetShape: Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
) : BottomSheetDialog(activity) {
    private val composeView = ComposeView(activity)
    private var blurApplied = false
    private var externalShowListener: DialogInterface.OnShowListener? = null
    private var externalDismissListener: DialogInterface.OnDismissListener? = null
    private var externalCancelListener: DialogInterface.OnCancelListener? = null

    private fun acquireBlur() {
        if (blurApplied) return
        blurApplied = true
        applyDialogWindowBlur(activity)
    }

    private fun releaseBlur() {
        if (!blurApplied) return
        blurApplied = false
        clearDialogWindowBlur(activity)
    }

    init {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.setViewTreeLifecycleOwner(activity)
        composeView.setViewTreeViewModelStoreOwner(activity)
        composeView.setViewTreeSavedStateRegistryOwner(activity)

        setContentView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        behavior.apply {
            isFitToContents = true
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }

        super.setOnShowListener { dialog ->
            findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    isFitToContents = true
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_EXPANDED
                }
                revealBottomSheetFromBottom(sheet)
            }
            acquireBlur()
            externalShowListener?.onShow(dialog)
        }
        super.setOnCancelListener { dialog ->
            releaseBlur()
            externalCancelListener?.onCancel(dialog)
        }
        super.setOnDismissListener { dialog ->
            releaseBlur()
            externalDismissListener?.onDismiss(dialog)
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

    override fun setOnShowListener(listener: DialogInterface.OnShowListener?) {
        externalShowListener = listener
    }

    override fun setOnDismissListener(listener: DialogInterface.OnDismissListener?) {
        externalDismissListener = listener
    }

    override fun setOnCancelListener(listener: DialogInterface.OnCancelListener?) {
        externalCancelListener = listener
    }

    fun setContent(content: @Composable () -> Unit) {
        composeView.setContent {
            AppComposeTheme {
                val blurEnabled = rememberBlurBarsEnabled()
                Surface(
                    shape = sheetShape,
                    color =
                        if (blurEnabled) {
                            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                ) {
                    content()
                }
            }
        }
    }
}
