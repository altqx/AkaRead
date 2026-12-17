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

    // MUST KILL: temporary compat shim. Detached stand-ins so legacy callers compile unchanged:
    // MainActivity's shared-element exit callback (binding.recycler.findViewHolderForItemId -> null,
    // gracefully no-ops) and the now-unused MangaHeaderHolder. Remove with those callers.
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
