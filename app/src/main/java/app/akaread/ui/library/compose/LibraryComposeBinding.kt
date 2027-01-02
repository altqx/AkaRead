package app.akaread.ui.library.compose

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.viewbinding.ViewBinding
import app.akaread.R
import app.akaread.databinding.FilterBottomSheetBinding

class LibraryComposeBinding(
    val rootLayout: CoordinatorLayout,
    val composeView: ComposeView,
    val filterBottomSheet: FilterBottomSheetBinding,
) : ViewBinding {
    override fun getRoot(): View = rootLayout
}

fun createLibraryComposeBinding(context: Context): LibraryComposeBinding {
    val root = CoordinatorLayout(context)
    root.layoutParams =
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

    val composeView = ComposeView(context)
    composeView.layoutParams =
        CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    root.addView(composeView)

    val filterView = LayoutInflater.from(context).inflate(R.layout.filter_bottom_sheet, root, false)
    root.addView(filterView)

    return LibraryComposeBinding(
        rootLayout = root,
        composeView = composeView,
        filterBottomSheet = FilterBottomSheetBinding.bind(filterView),
    )
}

fun LibraryComposeBinding.setOwnersFrom(context: Context) {
    (context as? androidx.lifecycle.LifecycleOwner)?.let { composeView.setViewTreeLifecycleOwner(it) }
    (context as? androidx.lifecycle.ViewModelStoreOwner)?.let { composeView.setViewTreeViewModelStoreOwner(it) }
    (context as? androidx.savedstate.SavedStateRegistryOwner)?.let { composeView.setViewTreeSavedStateRegistryOwner(it) }
}
