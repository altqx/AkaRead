package eu.kanade.tachiyomi.ui.base.controller.compose

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.base.controller.DialogController
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.powerManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.WeakHashMap

abstract class ComposeDialogController(
    bundle: Bundle? = null,
) : DialogController(bundle) {
    @Composable
    abstract fun DialogContent()

    private var standaloneDialog: Dialog? = null
    private var blurApplied = false

    private fun acquireBlur(hostActivity: Activity?) {
        if (blurApplied || hostActivity == null) return
        blurApplied = true
        applyDialogWindowBlur(hostActivity)
    }

    private fun releaseBlur(hostActivity: Activity?) {
        if (!blurApplied) return
        blurApplied = false
        clearDialogWindowBlur(hostActivity)
    }

    override fun onCreateDialog(savedViewState: Bundle?): Dialog = createComposeDialog(activity!!)

    protected fun createComposeDialog(hostActivity: Activity): Dialog {
        val composeView = ComposeView(hostActivity)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)

        val root = FrameLayout(hostActivity)
        root.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        (hostActivity as? ComponentActivity)?.let { componentActivity ->
            root.setViewTreeLifecycleOwner(componentActivity)
            root.setViewTreeViewModelStoreOwner(componentActivity)
            root.setViewTreeSavedStateRegistryOwner(componentActivity)
        }

        val metrics = hostActivity.resources.displayMetrics
        val targetWidth = minOf(metrics.widthPixels, (552 * metrics.density).toInt())

        val createdDialog = Dialog(hostActivity)
        createdDialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        createdDialog.setContentView(root)
        createdDialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            decorView.setPadding(0, 0, 0, 0)
            setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        composeView.setContent {
            AppComposeTheme {
                val blurEnabled = rememberBlurBarsEnabled()
                val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.85f
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 20.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color =
                            if (blurEnabled) {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                        shadowElevation = 8.dp,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .widthIn(max = 520.dp)
                                .heightIn(max = maxHeight),
                    ) {
                        DialogContent()
                    }
                }
            }
        }
        createdDialog.setOnShowListener {
            createdDialog.window?.setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            acquireBlur(hostActivity)
        }
        createdDialog.setOnCancelListener { releaseBlur(hostActivity) }
        createdDialog.setOnDismissListener {
            releaseBlur(hostActivity)
            if (standaloneDialog === createdDialog) {
                standaloneDialog = null
            }
        }
        return createdDialog
    }

    protected fun showStandaloneDialog(hostActivity: Activity) {
        standaloneDialog = createComposeDialog(hostActivity)
        standaloneDialog?.show()
    }

    protected fun dismissShowingDialog() {
        val standalone = standaloneDialog
        if (standalone?.isShowing == true) {
            standalone.dismiss()
        } else {
            dismissDialog()
        }
    }

    protected fun setShowingDialogCancelable(cancelable: Boolean) {
        val showingDialog = dialog ?: standaloneDialog ?: return
        showingDialog.setCancelable(cancelable)
        showingDialog.setCanceledOnTouchOutside(cancelable)
    }

    override fun onDetach(view: View) {
        releaseBlur(activity)
        super.onDetach(view)
    }

    override fun onDestroyView(view: View) {
        releaseBlur(activity)
        super.onDestroyView(view)
    }
}

private val activeDialogBlurCount = WeakHashMap<Activity, Int>()

internal fun applyDialogWindowBlur(activity: Activity) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val blurEnabled = runCatching { Injekt.get<PreferencesHelper>().blurBarsEnabled().get() }.getOrDefault(false)
    if (!blurEnabled) return
    try {
        if (activity.powerManager.isPowerSaveMode) return
        val window = activity.window ?: return
        val nextCount = (activeDialogBlurCount[activity] ?: 0) + 1
        activeDialogBlurCount[activity] = nextCount
        if (nextCount == 1) {
            window.decorView.setRenderEffect(
                RenderEffect.createBlurEffect(18f, 18f, Shader.TileMode.CLAMP),
            )
        }
    } catch (_: Exception) {
    }
}

internal fun clearDialogWindowBlur(activity: Activity?) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || activity == null) return
    val current = activeDialogBlurCount[activity] ?: 0
    if (current <= 0) return
    val next = current - 1
    if (next == 0) {
        activeDialogBlurCount.remove(activity)
        try {
            activity.window?.decorView?.setRenderEffect(null)
        } catch (_: Exception) {
        }
    } else {
        activeDialogBlurCount[activity] = next
    }
}
