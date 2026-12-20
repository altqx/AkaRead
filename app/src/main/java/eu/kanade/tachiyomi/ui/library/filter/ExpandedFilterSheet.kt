package eu.kanade.tachiyomi.ui.library.filter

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
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.databinding.ExpandedFilterSheetBinding
import eu.kanade.tachiyomi.ui.library.filter.compose.ExpandedFilterSheetContent
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.view.checkHeightThen
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.widget.StickyFooterBottomSheetDialog
import uy.kohesive.injekt.injectLazy

class ExpandedFilterSheet(
    private val activity: Activity,
    private val filters: List<LibraryFilter>,
    private val trackersFilter: LibraryFilter?,
    private val filterCallback: () -> Unit,
    private val clearFilterCallback: () -> Unit,
) : StickyFooterBottomSheetDialog<ExpandedFilterSheetBinding>(activity) {
    private var tick by mutableIntStateOf(0)

    override fun createBinding(inflater: LayoutInflater) = ExpandedFilterSheetBinding.inflate(inflater)

    override val stickyFooterView: View
        get() = binding.buttonLayout

    internal val preferences by injectLazy<PreferencesHelper>()

    private val trackingName: String by lazy { context.getString(R.string.tracking) }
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
                        filters = displayedFilters(),
                        tick = tick,
                        onOptionSelected = { filter, index -> onOptionSelected(filter, index) },
                    )
                }
            }
        }

        binding.reorderFiltersButton.setOnClickListener {
            openReorderSheet()
        }
    }

    private fun displayedFilters(): List<LibraryFilter> {
        val trackingFilter = filters.find { it.headerName == trackingName }
        val tracker = trackersFilter
        if (trackingFilter == null || tracker == null || trackingFilter.activeFilter <= 0) {
            return filters
        }
        val index = filters.indexOf(trackingFilter)
        return filters.toMutableList().apply { add(index + 1, tracker) }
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
        val trackingFilter = filters.find { it.headerName == trackingName }
        if (trackingFilter?.activeFilter == 0) {
            trackersFilter?.activeFilter = 0
            trackersFilter?.tagGroup?.reset()
            trackersFilter?.tagGroup?.state = -1
        }
        displayedFilters().forEach { filter ->
            val state = filter.activeFilter - 1
            filter.tagGroup.reset()
            filter.tagGroup.state = state
        }
        filterCallback()
    }
}
