package eu.kanade.tachiyomi.ui.source.browse

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.davidea.flexibleadapter.items.IFlexible
import eu.kanade.tachiyomi.databinding.SourceFilterSheetBinding
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.source.browse.compose.SourceFilterSheetContent
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.view.checkHeightThen
import eu.kanade.tachiyomi.util.view.collapse
import eu.kanade.tachiyomi.util.view.doOnApplyWindowInsetsCompat
import eu.kanade.tachiyomi.widget.StickyFooterBottomSheetDialog

class SourceFilterSheet(
    val activity: Activity,
) : StickyFooterBottomSheetDialog<SourceFilterSheetBinding>(activity) {
    private var filterChanged = true

    private var filterItems by mutableStateOf<List<IFlexible<*>>>(emptyList())

    private var hasSavedSearches by mutableStateOf(false)

    var onSearchClicked = {}
    var onResetClicked = {}
    var onSaveClicked = {}
    var onSavedSearchesClicked = {}

    override fun createBinding(inflater: LayoutInflater) = SourceFilterSheetBinding.inflate(inflater)

    override val stickyFooterView: View
        get() = binding.titleLayout

    init {
        binding.searchBtn.setOnClickListener { dismiss() }
        binding.resetBtn.setOnClickListener { onResetClicked() }
        binding.saveBtn.setOnClickListener { onSaveClicked() }

        sheetBehavior.peekHeight = 450.dpToPx
        sheetBehavior.collapse()

        binding.titleLayout.checkHeightThen {
            val insetTop = (activity as? MainActivity)?.cachedSystemInsets?.top ?: 0
            setCardViewMax(insetTop)
        }

        binding.cardView.doOnApplyWindowInsetsCompat { _, insets, _ ->
            binding.cardView.updateLayoutParams<ConstraintLayout.LayoutParams> {
                val fullHeight = activity.window.decorView.height
                matchConstraintMaxHeight =
                    fullHeight - insets.getInsets(systemBars()).top -
                    binding.titleLayout.height - 75.dpToPx
            }
        }

        val attrsArray = intArrayOf(android.R.attr.actionBarSize)
        val array = context.obtainStyledAttributes(attrsArray)
        val headerHeight = array.getDimensionPixelSize(0, 0)
        array.recycle()
        binding.root.doOnApplyWindowInsetsCompat { _, insets, _ ->
            binding.titleLayout.updatePaddingRelative(
                bottom = insets.getInsets(systemBars()).bottom,
            )
            binding.titleLayout.updateLayoutParams<ConstraintLayout.LayoutParams> {
                height = headerHeight + binding.titleLayout.paddingBottom
            }
            setCardViewMax(insets.getInsets(systemBars()).top)
        }

        val composeView = ComposeView(activity)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        (activity as? ComponentActivity)?.let { componentActivity ->
            binding.root.setViewTreeLifecycleOwner(componentActivity)
            binding.root.setViewTreeViewModelStoreOwner(componentActivity)
            binding.root.setViewTreeSavedStateRegistryOwner(componentActivity)
            composeView.setViewTreeLifecycleOwner(componentActivity)
            composeView.setViewTreeViewModelStoreOwner(componentActivity)
            composeView.setViewTreeSavedStateRegistryOwner(componentActivity)
        }
        binding.filtersRecycler.addView(composeView)
        composeView.setContent {
            AppComposeTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    SourceFilterSheetContent(
                        items = filterItems,
                        showSavedSearchesHeader = hasSavedSearches,
                        onSavedSearchesClicked = {
                            dismiss(triggerSearch = false)
                            onSavedSearchesClicked()
                        },
                    )
                }
            }
        }
    }

    fun setCardViewMax(topInset: Int) {
        val fullHeight = activity.window.decorView.height
        val newHeight =
            fullHeight - topInset -
                binding.titleLayout.height - 75.dpToPx
        if ((binding.cardView.layoutParams as ConstraintLayout.LayoutParams).matchConstraintMaxHeight != newHeight) {
            binding.cardView.updateLayoutParams<ConstraintLayout.LayoutParams> {
                matchConstraintMaxHeight = newHeight
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sheetBehavior.collapse()
        updateStickyFooterPosition()
        binding.root.post {
            updateStickyFooterPosition()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val attrsArray = intArrayOf(android.R.attr.actionBarSize)
        val array = context.obtainStyledAttributes(attrsArray)
        val headerHeight = array.getDimensionPixelSize(0, 0)
        binding.titleLayout.updatePaddingRelative(
            bottom = (activity as? MainActivity)?.cachedSystemInsets?.bottom ?: 0,
        )

        binding.titleLayout.updateLayoutParams<ConstraintLayout.LayoutParams> {
            height = headerHeight + binding.titleLayout.paddingBottom
        }
        array.recycle()
    }

    override fun dismiss() = dismiss(triggerSearch = true)

    private fun dismiss(triggerSearch: Boolean) {
        super.dismiss()
        if (triggerSearch && filterChanged) {
            onSearchClicked()
        }
    }

    fun setSavedSearchesVisible(visible: Boolean) {
        hasSavedSearches = visible
    }

    fun setFilters(items: List<IFlexible<*>>) {
        filterItems = items
    }
}
