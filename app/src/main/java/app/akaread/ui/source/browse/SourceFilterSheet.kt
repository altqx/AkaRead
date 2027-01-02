package app.akaread.ui.source.browse

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.davidea.flexibleadapter.items.IFlexible
import app.akaread.databinding.SourceFilterSheetBinding
import app.akaread.ui.main.MainActivity
import app.akaread.ui.source.browse.compose.SourceFilterSheetContent
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.dpToPx
import app.akaread.util.view.doOnApplyWindowInsetsCompat
import app.akaread.util.view.expand
import app.akaread.widget.E2EBottomSheetDialog

class SourceFilterSheet(
    val activity: Activity,
) : E2EBottomSheetDialog<SourceFilterSheetBinding>(activity) {
    private var filterChanged = true

    private var filterItems by mutableStateOf<List<IFlexible<*>>>(emptyList())

    private var hasSavedSearches by mutableStateOf(false)

    private val headerHeight: Int

    var onSearchClicked = {}
    var onResetClicked = {}
    var onSaveClicked = {}
    var onSavedSearchesClicked = {}

    override fun createBinding(inflater: LayoutInflater) = SourceFilterSheetBinding.inflate(inflater)

    init {
        binding.searchBtn.setOnClickListener { dismiss() }
        binding.resetBtn.setOnClickListener { onResetClicked() }
        binding.saveBtn.setOnClickListener { onSaveClicked() }

        sheetBehavior.skipCollapsed = true

        val attrsArray = intArrayOf(android.R.attr.actionBarSize)
        val array = context.obtainStyledAttributes(attrsArray)
        headerHeight = array.getDimensionPixelSize(0, 0)
        array.recycle()

        val initialInsets = (activity as? MainActivity)?.cachedSystemInsets
        applyInsets(
            topInset = initialInsets?.top ?: 0,
            bottomInset = initialInsets?.bottom ?: 0,
        )

        binding.root.doOnApplyWindowInsetsCompat { _, insets, _ ->
            val sysBars = insets.getInsets(systemBars())
            val bottom = insets.getInsets(systemBars() or ime()).bottom
            applyInsets(topInset = sysBars.top, bottomInset = bottom)
        }

        val composeView = ComposeView(activity)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        ViewCompat.setNestedScrollingEnabled(composeView, true)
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
                        onCanScrollBackwardChange = { canScrollBackward ->
                            sheetBehavior.isDraggable = !canScrollBackward
                        },
                    )
                }
            }
        }
    }

    private fun applyInsets(
        topInset: Int,
        bottomInset: Int,
    ) {
        binding.titleLayout.updatePaddingRelative(bottom = bottomInset)
        val footerHeight = headerHeight + bottomInset
        if (binding.titleLayout.layoutParams.height != footerHeight) {
            binding.titleLayout.updateLayoutParams<ConstraintLayout.LayoutParams> {
                height = footerHeight
            }
        }
        setCardViewMax(topInset, footerHeight)
    }

    fun setCardViewMax(
        topInset: Int,
        footerHeight: Int = binding.titleLayout.height.takeIf { it > 0 } ?: headerHeight,
    ) {
        val fullHeight = activity.window.decorView.height
        if (fullHeight <= 0) return
        val newHeight =
            (fullHeight - topInset - footerHeight - 48.dpToPx).coerceAtLeast(0)
        if ((binding.cardView.layoutParams as ConstraintLayout.LayoutParams).matchConstraintMaxHeight != newHeight) {
            binding.cardView.updateLayoutParams<ConstraintLayout.LayoutParams> {
                matchConstraintMaxHeight = newHeight
            }
        }
    }

    override fun onStart() {
        super.onStart()
        sheetBehavior.skipCollapsed = true
        sheetBehavior.expand()
        binding.root.post {
            val sysInsets = (activity as? MainActivity)?.cachedSystemInsets
            applyInsets(
                topInset = sysInsets?.top ?: 0,
                bottomInset = binding.titleLayout.paddingBottom.takeIf { it > 0 } ?: (sysInsets?.bottom ?: 0),
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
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
