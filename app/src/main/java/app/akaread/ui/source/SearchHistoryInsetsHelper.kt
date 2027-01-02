package app.akaread.ui.source

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import com.bluelinelabs.conductor.Controller
import app.akaread.ui.source.searchhistory.SearchHistoryDelegate
import app.akaread.util.view.activityBinding
import app.akaread.util.view.fullAppBarHeight
import app.akaread.util.view.requestApplyInsetsWhenAttached

internal class SearchHistoryInsetsHelper(
    private val controller: Controller,
    private val searchHistory: SearchHistoryDelegate,
    private val extraBottomPaddingPx: () -> Int = { 0 },
) {
    private var topPaddingPx = 0
    private var bottomPaddingPx = 0

    fun attach(targetView: View) {
        ViewCompat.setOnApplyWindowInsetsListener(targetView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (controller.fullAppBarHeight ?: 0)
            bottomPaddingPx =
                insets
                    .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                    .bottom
            updatePadding()
            insets
        }
        targetView.requestApplyInsetsWhenAttached()
        controller.activityBinding?.appBar?.doOnLayout { targetView.requestApplyInsets() }
    }

    fun updatePadding() {
        val historyView = searchHistory.view ?: return
        val appBar = controller.activityBinding?.appBar
        val visibleAppBarHeight =
            ((appBar?.height ?: 0) + (appBar?.translationY ?: 0f)).toInt().coerceAtLeast(0)
        historyView.setContentPadding(
            top = visibleAppBarHeight.takeIf { it > 0 } ?: topPaddingPx,
            bottom = bottomPaddingPx + extraBottomPaddingPx(),
        )
    }
}
