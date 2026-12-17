package eu.kanade.tachiyomi.ui.main.compose

import com.bluelinelabs.conductor.Controller
import eu.kanade.tachiyomi.ui.main.MainActivity

val Controller.mainShellState: MainShellState?
    get() = (activity as? MainActivity)?.shellState

fun Controller.recordAppBarScrollProgress(progress: Float) {
    mainShellState?.appBarScrollProgress = progress.coerceIn(0f, 1f)
}

fun Controller.recordBottomBarHiddenProgress(progress: Float) {
    mainShellState?.bottomBarHiddenProgress = progress.coerceIn(0f, 1f)
}
