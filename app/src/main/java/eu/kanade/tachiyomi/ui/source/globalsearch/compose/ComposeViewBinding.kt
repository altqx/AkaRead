package eu.kanade.tachiyomi.ui.source.globalsearch.compose

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.viewbinding.ViewBinding

class ComposeViewBinding(
    val container: FrameLayout,
    val composeView: ComposeView,
) : ViewBinding {
    override fun getRoot(): View = container
}

fun createComposeViewBinding(context: Context): ComposeViewBinding {
    val container =
        FrameLayout(context).apply {
            layoutParams =
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
        }
    val composeView =
        ComposeView(context).apply {
            layoutParams =
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                )
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        }
    container.addView(composeView)
    return ComposeViewBinding(container, composeView)
}

fun ComposeViewBinding.setOwnersFrom(context: Context) {
    (context as? androidx.lifecycle.LifecycleOwner)?.let { composeView.setViewTreeLifecycleOwner(it) }
    (context as? androidx.lifecycle.ViewModelStoreOwner)?.let { composeView.setViewTreeViewModelStoreOwner(it) }
    (context as? androidx.savedstate.SavedStateRegistryOwner)?.let { composeView.setViewTreeSavedStateRegistryOwner(it) }
}
