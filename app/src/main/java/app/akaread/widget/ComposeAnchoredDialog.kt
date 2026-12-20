package app.akaread.widget

import android.app.Dialog
import android.content.DialogInterface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat.Type.captionBar
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.akaread.R
import app.akaread.ui.base.controller.compose.applyDialogWindowBlur
import app.akaread.ui.base.controller.compose.clearDialogWindowBlur
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.compose.rememberBlurBarsEnabled
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.dpToPx
import app.akaread.util.system.end
import app.akaread.util.system.ignoredSystemInsets
import app.akaread.util.system.isLTR
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.system.start
import app.akaread.util.view.doOnApplyWindowInsetsCompat

/**
 * A [Dialog] that hosts Compose content anchored below [anchor] and pinned to the end (right, in
 * LTR) of the screen - the OverflowDialog/Discord-style dropdown look, rather than a bottom sheet.
 */
class ComposeAnchoredDialog(
    private val activity: MainActivity,
    private val anchor: View,
    private val widthFraction: Float = 0.74f,
    private val minWidth: Dp = 264.dp,
    private val maxWidth: Dp = 480.dp,
    private val cornerRadius: Dp = 22.dp,
) : Dialog(activity, R.style.SearchDialogTheme) {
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

        val touchOutside =
            View(activity).apply {
                setOnClickListener { dismiss() }
            }

        val anchorLocation = IntArray(2)
        anchor.getLocationInWindow(anchorLocation)

        val captionTop =
            activity.window.decorView.rootWindowInsetsCompat
                ?.getInsets(captionBar())
                ?.top ?: 0
        val shellAnchorBottom =
            when {
                activity.shellState.filterButtonAnchorBottomPx > 0 &&
                    anchor.id == R.id.toolbar_filter_button ->
                    activity.shellState.filterButtonAnchorBottomPx
                activity.shellState.statusBarHeightPx > 0 ->
                    activity.shellState.statusBarHeightPx + 56.dpToPx
                else -> anchorLocation[1] + anchor.height
            }

        val insets = activity.cachedSystemInsets
        val root =
            FrameLayout(activity).apply {
                addView(
                    touchOutside,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
                addView(
                    composeView,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        gravity = Gravity.TOP or Gravity.END
                        topMargin = (shellAnchorBottom + 4.dpToPx - captionTop).coerceAtLeast(insets.top + 8.dpToPx)
                        marginEnd = 14.dpToPx + insets.end(context.resources.isLTR)
                        marginStart = 14.dpToPx + insets.start(context.resources.isLTR)
                        bottomMargin = 4.dpToPx + insets.bottom
                    },
                )
            }

        root.doOnApplyWindowInsetsCompat { _, windowInsets, _ ->
            composeView.updateLayoutParams<FrameLayout.LayoutParams> {
                bottomMargin = 4.dpToPx + windowInsets.ignoredSystemInsets.bottom
            }
        }

        // Compose's window-level recomposer looks up these owners starting from the dialog's
        // actual content root (root), not from composeView itself.
        root.setViewTreeLifecycleOwner(activity)
        root.setViewTreeViewModelStoreOwner(activity)
        root.setViewTreeSavedStateRegistryOwner(activity)

        setContentView(root)
        super.setOnShowListener { dialog ->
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

        window?.let { dialogWindow ->
            dialogWindow.decorView.fitsSystemWindows = false
            val activityWic = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
            val wic = WindowInsetsControllerCompat(dialogWindow, dialogWindow.decorView)
            WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
            wic.isAppearanceLightStatusBars = activityWic.isAppearanceLightStatusBars
            wic.isAppearanceLightNavigationBars = activityWic.isAppearanceLightNavigationBars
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
            val preferredWidth = LocalWindowInfo.current.containerDpSize.width * widthFraction
            val width = preferredWidth.coerceIn(minWidth, maxWidth)

            AppComposeTheme {
                val blurEnabled = rememberBlurBarsEnabled()
                Surface(
                    modifier = Modifier.width(width),
                    shape = RoundedCornerShape(cornerRadius),
                    tonalElevation = 4.dp,
                    shadowElevation = 10.dp,
                    color =
                        if (blurEnabled) {
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                ) {
                    content()
                }
            }
        }
    }
}
