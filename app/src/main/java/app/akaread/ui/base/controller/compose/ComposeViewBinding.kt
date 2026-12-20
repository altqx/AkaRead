package app.akaread.ui.base.controller.compose

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.viewbinding.ViewBinding

class ComposeViewBinding(
    val composeView: ComposeView,
) : ViewBinding {
    override fun getRoot(): View = composeView
}

fun createComposeViewBinding(context: Context): ComposeViewBinding {
    val composeView = ComposeView(context)
    composeView.layoutParams =
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    return ComposeViewBinding(composeView)
}

fun ComposeViewBinding.setOwnersFrom(context: Context) {
    (context as? LifecycleOwner)?.let { composeView.setViewTreeLifecycleOwner(it) }
    (context as? ViewModelStoreOwner)?.let { composeView.setViewTreeViewModelStoreOwner(it) }
    (context as? SavedStateRegistryOwner)?.let { composeView.setViewTreeSavedStateRegistryOwner(it) }
}
