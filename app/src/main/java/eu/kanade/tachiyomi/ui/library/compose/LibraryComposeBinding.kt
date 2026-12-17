package eu.kanade.tachiyomi.ui.library.compose

import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewbinding.ViewBinding
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.databinding.FilterBottomSheetBinding

class LibraryGridRecyclerShim(
    val recycler: RecyclerView,
)

class LibraryComposeBinding(
    val rootLayout: CoordinatorLayout,
    val composeView: ComposeView,
    val filterBottomSheet: FilterBottomSheetBinding,
    val libraryGridRecycler: LibraryGridRecyclerShim,
    val categoryHopperFrame: FrameLayout,
    val swipeRefresh: SwipeRefreshLayout,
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

    val recycler = RecyclerView(context).apply { visibility = View.GONE }
    root.addView(
        recycler,
        CoordinatorLayout.LayoutParams(1, 1),
    )

    val swipeRefresh =
        SwipeRefreshLayout(context).apply {
            visibility = View.GONE
            isEnabled = false
        }
    root.addView(
        swipeRefresh,
        CoordinatorLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        ),
    )

    @Suppress("RtlHardcoded")
    val categoryHopperFrame = FrameLayout(context).apply { visibility = View.GONE }
    root.addView(
        categoryHopperFrame,
        CoordinatorLayout
            .LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL },
    )

    val filterView = LayoutInflater.from(context).inflate(R.layout.filter_bottom_sheet, root, false)
    root.addView(filterView)

    return LibraryComposeBinding(
        rootLayout = root,
        composeView = composeView,
        filterBottomSheet = FilterBottomSheetBinding.bind(filterView),
        libraryGridRecycler = LibraryGridRecyclerShim(recycler),
        categoryHopperFrame = categoryHopperFrame,
        swipeRefresh = swipeRefresh,
    )
}

fun LibraryComposeBinding.setOwnersFrom(context: Context) {
    (context as? androidx.lifecycle.LifecycleOwner)?.let { composeView.setViewTreeLifecycleOwner(it) }
    (context as? androidx.lifecycle.ViewModelStoreOwner)?.let { composeView.setViewTreeViewModelStoreOwner(it) }
    (context as? androidx.savedstate.SavedStateRegistryOwner)?.let { composeView.setViewTreeSavedStateRegistryOwner(it) }
}
