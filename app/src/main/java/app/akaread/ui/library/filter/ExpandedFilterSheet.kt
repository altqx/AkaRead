package app.akaread.ui.library.filter

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.davidea.flexibleadapter.FlexibleAdapter
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.databinding.ExpandedFilterSheetBinding
import app.akaread.presentation.browse.TriStateFilterState
import app.akaread.ui.library.filter.compose.ExpandedFilterSheetContent
import app.akaread.ui.main.MainActivity
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.dpToPx
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.view.checkHeightThen
import app.akaread.util.view.expand
import app.akaread.widget.StickyFooterBottomSheetDialog
import uy.kohesive.injekt.injectLazy

class ExpandedFilterSheet(
    private val activity: Activity,
    private val filters: List<LibraryFilter>,
    initialTrackerFilters: List<TrackerFilterOption>,
    private val filterCallback: (Map<Int, TriStateFilterState>) -> Unit,
    private val clearFilterCallback: () -> Unit,
) : StickyFooterBottomSheetDialog<ExpandedFilterSheetBinding>(activity) {
    private var tick by mutableIntStateOf(0)
    private var trackerFilters by mutableStateOf(initialTrackerFilters)

    override fun createBinding(inflater: LayoutInflater) = ExpandedFilterSheetBinding.inflate(inflater)

    override val stickyFooterView: View
        get() = binding.buttonLayout

    internal val preferences by injectLazy<PreferencesHelper>()

    private val readProgressName: String by lazy { context.getString(R.string.read_progress) }
    private val unreadName: String by lazy { context.getString(R.string.unread) }

    init {
        binding.categoryRecyclerView.updateLayoutParams<ConstraintLayout.LayoutParams> {
            height = 100.dpToPx
        }
        binding.titleLayout.checkHeightThen {
            binding.categoryRecyclerView.updateLayoutParams<ConstraintLayout.LayoutParams> {
                val fullHeight = activity.window.decorView.height
                val insetTop = (activity as? MainActivity)?.cachedSystemInsets?.top ?: 0
                height =
                    fullHeight - insetTop -
                    binding.titleLayout.height - binding.buttonLayout.height - 45.dpToPx
            }
            sheetBehavior.expand()
        }

        val composeView = ComposeView(activity)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        (activity as? ComponentActivity)?.let { componentActivity ->
            binding.root.setViewTreeLifecycleOwner(componentActivity)
            binding.root.setViewTreeViewModelStoreOwner(componentActivity)
            binding.root.setViewTreeSavedStateRegistryOwner(componentActivity)
            composeView.setViewTreeLifecycleOwner(componentActivity)
            composeView.setViewTreeViewModelStoreOwner(componentActivity)
            composeView.setViewTreeSavedStateRegistryOwner(componentActivity)
        }
        binding.categoryRecyclerView.addView(composeView)
        composeView.setContent {
            AppComposeTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    ExpandedFilterSheetContent(
                        filters = filters,
                        tick = tick,
                        onOptionSelected = { filter, index -> onOptionSelected(filter, index) },
                        trackerFilters = trackerFilters,
                        onTrackerStateChanged = { trackerId, nextState ->
                            trackerFilters =
                                trackerFilters.map { option ->
                                    if (option.trackerId == trackerId) option.copy(state = nextState) else option
                                }
                        },
                    )
                }
            }
        }

        binding.reorderFiltersButton.setOnClickListener {
            openReorderSheet()
        }
    }

    private fun onOptionSelected(
        filter: LibraryFilter,
        index: Int,
    ) {
        filter.activeFilter = index
        when (filter.headerName) {
            readProgressName, unreadName -> {
                if (index != 0) {
                    val otherName =
                        if (filter.headerName == readProgressName) unreadName else readProgressName
                    val otherFilter = filters.find { it.headerName == otherName }
                    if (otherFilter != null && otherFilter.activeFilter != 0) {
                        otherFilter.activeFilter = 0
                    }
                }
            }

            else -> Unit
        }
        tick++
    }

    private fun openReorderSheet() {
        val recycler = RecyclerView(context)
        val filterOrder = preferences.filterOrder().get().toMutableList()
        FilterBottomSheet.Filters.entries.forEach {
            if (it.value !in filterOrder) {
                filterOrder.add(it.value)
            }
        }
        val adapter =
            FlexibleAdapter(
                filterOrder.mapNotNull { char ->
                    FilterBottomSheet.Filters.filterOf(char)?.let { ManageFilterItem(char) }
                },
                this,
                true,
            )
        recycler.layoutManager = LinearLayoutManager(context)
        recycler.adapter = adapter
        adapter.isHandleDragEnabled = true
        adapter.isLongPressDragEnabled = true
        context
            .materialAlertDialog()
            .setTitle(R.string.reorder_filters)
            .setView(recycler)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.reorder) { _, _ ->
                val order = adapter.currentItems.map { it.char }.joinToString("")
                preferences.filterOrder().set(order)
                recycler.adapter = null
            }.show()
        dismiss()
    }

    override fun onStart() {
        super.onStart()
        sheetBehavior.expand()
        sheetBehavior.skipCollapsed = true
        updateStickyFooterPosition()
        binding.root.post {
            updateStickyFooterPosition()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.bottomSpacer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            height = (activity as? MainActivity)?.cachedSystemInsets?.bottom ?: 0
        }

        binding.clearFiltersButton.setOnClickListener {
            clearFilters()
            dismiss()
        }
        binding.closeButton.setOnClickListener {
            dismiss()
        }

        binding.applyButton.setOnClickListener {
            applyFilters()
            dismiss()
        }
    }

    private fun clearFilters() {
        clearFilterCallback()
    }

    private fun applyFilters() {
        filters.forEach { filter ->
            val state = filter.activeFilter - 1
            filter.tagGroup.reset()
            filter.tagGroup.state = state
        }
        filterCallback(trackerFilters.associate { it.trackerId to it.state })
    }
}
