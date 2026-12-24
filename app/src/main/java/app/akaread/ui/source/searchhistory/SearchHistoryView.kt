package app.akaread.ui.source.searchhistory

import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.widget.LinearLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.databinding.SearchHistoryViewBinding
import app.akaread.ui.main.MainActivity
import app.akaread.ui.source.searchhistory.compose.SearchHistoryContent
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.clipboardManager
import app.akaread.util.system.getResourceColor
import app.akaread.util.view.snack
import kotlinx.coroutines.CoroutineScope
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch

class SearchHistoryView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs) {
        private val preferences: PreferencesHelper by fromAppGraph { it.preferencesHelper }
        private val binding: SearchHistoryViewBinding
        private var scope: CoroutineScope? = null
        private var visibilityAnimator: ViewPropertyAnimator? = null
        private var lastHistory: List<SearchHistoryEntry> = emptyList()
        private var lastSaved: List<SearchHistoryEntry> = emptyList()

        private var shownSaved by mutableStateOf<List<SearchHistoryEntry>>(emptyList())
        private var shownHistory by mutableStateOf<List<SearchHistoryEntry>>(emptyList())
        private var contentTopPaddingPx by mutableIntStateOf(0)
        private var contentBottomPaddingPx by mutableIntStateOf(0)
        private val listState = LazyListState()

        /** Tracks the target shown/hidden state immediately, unlike [isVisible] when animated */
        var historyShown = false
            private set

        var onQueryClicked: (SearchHistoryEntry) -> Unit = { _ -> }
        var onQueryFilled: (String) -> Unit = { _ -> }
        var onHistoryEmptied: () -> Unit = { }
        var onSaveHistoryEntry: (SearchHistoryEntry) -> Unit = { _ -> }
        var onEditSavedSearch: (SearchHistoryEntry) -> Unit = { _ -> }
        private var showFilterSnapshots: Boolean = true
        private var currentSourceId: Long? = null

        init {
            orientation = VERTICAL
            setBackgroundColor(context.getResourceColor(R.attr.background))
            binding = SearchHistoryViewBinding.inflate(LayoutInflater.from(context), this)

            val composeView = ComposeView(context)
            composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            composeView.layoutParams =
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
            findComponentActivity(context)?.let { componentActivity ->
                setViewTreeLifecycleOwner(componentActivity)
                setViewTreeViewModelStoreOwner(componentActivity)
                setViewTreeSavedStateRegistryOwner(componentActivity)
                composeView.setViewTreeLifecycleOwner(componentActivity)
                composeView.setViewTreeViewModelStoreOwner(componentActivity)
                composeView.setViewTreeSavedStateRegistryOwner(componentActivity)
            }
            binding.recycler.addView(composeView)
            composeView.setContent {
                val density = LocalDensity.current
                AppComposeTheme {
                    Surface(color = Color.Transparent) {
                        SearchHistoryContent(
                            savedEntries = shownSaved,
                            recentEntries = shownHistory,
                            savedCollapsed = savedSearchesCollapsed,
                            topPadding = with(density) { contentTopPaddingPx.toDp() },
                            bottomPadding = with(density) { contentBottomPaddingPx.toDp() },
                            listState = listState,
                            onEntryClick = { entry -> onEntryClicked(entry) },
                            onFillClick = { query -> onQueryFilled(query) },
                            onTrailingClick = { entry ->
                                if (entry.name != null) {
                                    onEditSavedSearch(entry)
                                } else {
                                    onSaveHistoryEntry(entry)
                                }
                            },
                            onDeleteClick = { entry -> deleteEntry(entry) },
                            onCopyClick = { entry -> copySummary(entry.query, entry.filters) },
                            onClearAllClick = { preferences.clearSearchHistory() },
                            onToggleSavedCollapsed = {
                                savedSearchesCollapsed = !savedSearchesCollapsed
                            },
                        )
                    }
                }
            }
        }

        private fun findComponentActivity(initialContext: Context): ComponentActivity? {
            var current: Context? = initialContext
            while (current is ContextWrapper) {
                if (current is ComponentActivity) return current
                current = current.baseContext
            }
            return current as? ComponentActivity
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
            scope = newScope
            combine(
                preferences.browseSearchHistory().asFlow(),
                preferences.savedSearches().asFlow(),
                ::setHistory,
            ).launchIn(newScope)
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            scope?.cancel()
            scope = null
        }

        /** Fades the whole overlay in or out instead of popping it on/off screen. */
        fun setAnimatedVisible(visible: Boolean) {
            if (historyShown == visible) return
            historyShown = visible
            visibilityAnimator?.cancel()
            if (visible) {
                alpha = 0f
                isVisible = true
                if (isLaidOut) {
                    fadeIn()
                } else {
                    doOnNextLayout { if (historyShown) fadeIn() }
                }
            } else {
                visibilityAnimator =
                    animate()
                        .alpha(0f)
                        .setDuration(FADE_DURATION)
                        .withEndAction {
                            isVisible = false
                            visibilityAnimator = null
                        }
                visibilityAnimator?.start()
            }
        }

        private fun fadeIn() {
            visibilityAnimator =
                animate()
                    .alpha(1f)
                    .setDuration(FADE_DURATION)
                    .withEndAction { visibilityAnimator = null }
            visibilityAnimator?.start()
        }

        fun setHistoryScope(
            showFilterSnapshots: Boolean,
            sourceId: Long?,
        ) {
            if (this.showFilterSnapshots == showFilterSnapshots && currentSourceId == sourceId) return
            this.showFilterSnapshots = showFilterSnapshots
            currentSourceId = sourceId
            setHistory(lastHistory, lastSaved)
        }

        fun setContentPadding(
            top: Int,
            bottom: Int,
        ) {
            contentTopPaddingPx = top
            contentBottomPaddingPx = bottom
        }

        fun scrollToTop() {
            scope?.launch { listState.scrollToItem(0) }
        }

        private fun onEntryClicked(entry: SearchHistoryEntry) {
            if (entry.name == null) {
                preferences.addToSearchHistory(entry.query, entry.filters, entry.sourceId)
            }
            onQueryClicked(entry)
        }

        private fun copySummary(
            query: String,
            filters: List<SavedFilter>,
        ) {
            val summary =
                (
                    listOfNotNull(query.takeIf { it.isNotBlank() }) +
                        filters.map { it.copyName }
                ).joinToString(", ")
            if (summary.isBlank()) return
            val label = context.getString(R.string.search)
            context.clipboardManager.setPrimaryClip(ClipData.newPlainText(label, summary))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                snack(context.getString(R.string._copied_to_clipboard, label))
                    .moveAboveSafeAreas(context)
            }
        }

        private fun deleteEntry(entry: SearchHistoryEntry) {
            val isSaved = entry.name != null
            if (isSaved) preferences.removeSavedSearch(entry.id) else preferences.removeFromSearchHistory(entry)
            val undoSnack =
                snack(R.string.search_removed) {
                    setAction(R.string.undo) {
                        if (isSaved) preferences.reinsertSavedSearch(entry) else preferences.reinsertIntoSearchHistory(entry)
                    }
                }
            undoSnack.moveAboveSafeAreas(context)
            (context as? MainActivity)?.setUndoSnackBar(undoSnack)
        }

        private fun computeShownSaved(): List<SearchHistoryEntry> =
            lastSaved
                .applicableTo(currentSourceId)
                .let { if (showFilterSnapshots) it else it.filter { entry -> entry.query.isNotBlank() } }
                .distinctBy { it.id }
                .sortedBy { it.name?.lowercase() ?: "" }

        private fun setHistory(
            history: List<SearchHistoryEntry>,
            saved: List<SearchHistoryEntry>,
        ) {
            lastHistory = history
            lastSaved = saved
            val nextHistory =
                (if (showFilterSnapshots) history else history.filter { it.query.isNotBlank() })
                    .distinctBy { it.id }
            val nextSaved = computeShownSaved()
            shownHistory = nextHistory
            shownSaved = nextSaved
            if (nextHistory.isEmpty() && nextSaved.isEmpty() && isVisible) {
                onHistoryEmptied()
            }
        }

        companion object {
            private var savedSearchesCollapsed by mutableStateOf(false)

            fun hasHistory(
                preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
                includeFilterSnapshots: Boolean = true,
                sourceId: Long? = null,
            ): Boolean =
                preferences.showBrowseSearchHistory().get() &&
                    (
                        preferences.browseSearchHistory().get().any { includeFilterSnapshots || it.query.isNotBlank() } ||
                            preferences
                                .savedSearches()
                                .get()
                                .applicableTo(sourceId)
                                .any { includeFilterSnapshots || it.query.isNotBlank() }
                    )
        }
    }

fun Snackbar.moveAboveSafeAreas(context: Context): Snackbar {
    val mainActivity = context as? MainActivity
    val bottomNav = mainActivity?.binding?.bottomNav?.takeIf { it.isVisible }
    val bottomNavHeight = bottomNav?.let { (it.height - it.translationY).toInt().coerceAtLeast(0) } ?: 0
    ViewCompat.setOnApplyWindowInsetsListener(view) { snackView, insets ->
        val bottomInset =
            insets
                .getInsets(WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.systemBars())
                .bottom
        snackView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = maxOf(bottomInset, bottomNavHeight)
        }
        insets
    }
    return this
}

private const val FADE_DURATION = 150L
