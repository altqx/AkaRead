package eu.kanade.tachiyomi.ui.manga.compose

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewbinding.ViewBinding

class MangaDetailsBinding(
    val composeView: ComposeView,
) : ViewBinding {
    override fun getRoot(): View = composeView

    // MUST KILL: detached stand-ins for MangaHeaderHolder + MangaDetailsController.zoomImageFromThumb; remove with them.
    val recycler: RecyclerView = RecyclerView(composeView.context)
    val swipeRefresh: SwipeRefreshLayout = SwipeRefreshLayout(composeView.context)
    val mangaCoverFull: ImageView = ImageView(composeView.context)
}

fun createMangaDetailsBinding(context: Context): MangaDetailsBinding {
    val composeView = ComposeView(context)
    composeView.layoutParams =
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
    return MangaDetailsBinding(composeView)
}

fun MangaDetailsBinding.setOwnersFrom(context: Context) {
    (context as? androidx.lifecycle.LifecycleOwner)?.let { composeView.setViewTreeLifecycleOwner(it) }
    (context as? androidx.lifecycle.ViewModelStoreOwner)?.let { composeView.setViewTreeViewModelStoreOwner(it) }
    (context as? androidx.savedstate.SavedStateRegistryOwner)?.let { composeView.setViewTreeSavedStateRegistryOwner(it) }
}
