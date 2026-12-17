package eu.kanade.tachiyomi.ui.setting.database

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.forEach
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.controller.BaseCoroutineController
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.ui.setting.database.compose.ClearDatabaseScreen
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import eu.kanade.tachiyomi.util.view.snack

class ClearDatabaseController : BaseCoroutineController<ComposeViewBinding, ClearDatabasePresenter>() {
    private var sourceItems by mutableStateOf<List<ClearDatabaseSourceItem>>(emptyList())
    private var selectedSourceIds by mutableStateOf<Set<Long>>(emptySet())
    private var showClearDialog by mutableStateOf(false)
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)
    private var menu: Menu? = null

    override fun createBinding(inflater: LayoutInflater): ComposeViewBinding = createComposeViewBinding(inflater.context)

    override val presenter = ClearDatabasePresenter()

    override fun getTitle(): String? = activity?.getString(R.string.clear_database)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setupWindowInsets()
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                ClearDatabaseScreen(
                    items = sourceItems,
                    selectedSourceIds = selectedSourceIds,
                    showClearDialog = showClearDialog,
                    topPadding = with(density) { topPaddingPx.toDp() },
                    bottomPadding = with(density) { bottomPaddingPx.toDp() },
                    onItemClick = ::onItemClick,
                    onClearClick = {
                        if (selectedSourceIds.isNotEmpty()) {
                            showClearDialog = true
                        }
                    },
                    onClearDialogDismiss = { showClearDialog = false },
                    onClearConfirm = { keepReadManga ->
                        showClearDialog = false
                        clearDatabaseForSelectedSources(keepReadManga)
                    },
                )
            }
        }
    }

    private fun setupWindowInsets() {
        val composeView = binding.composeView
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx = systemInsets.bottom
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { composeView.requestApplyInsets() }
    }

    override fun onDestroyView(view: View) {
        menu = null
        super.onDestroyView(view)
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        inflater.inflate(R.menu.clear_database, menu)
        this.menu = menu
        val id =
            when (presenter.sortBy) {
                ClearDatabasePresenter.SortSources.ALPHA -> R.id.action_sort_alpha
                ClearDatabasePresenter.SortSources.MOST_ENTRIES -> R.id.action_sort_largest
            }
        menu.findItem(id).isChecked = true
        val hasItems = sourceItems.isNotEmpty()
        menu.forEach { menuItem -> menuItem.isVisible = hasItems }
        setUninstalledMenuItem()
    }

    private fun setUninstalledMenuItem() {
        menu?.findItem(R.id.action_select_uninstalled)?.isVisible =
            presenter.hasStubSources &&
            sourceItems.isNotEmpty()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_select_all -> {
                selectedSourceIds = sourceItems.map { it.source.id }.toSet()
            }
            R.id.action_select_inverse -> {
                val allIds = sourceItems.map { it.source.id }.toSet()
                selectedSourceIds = allIds - selectedSourceIds
            }
            R.id.action_sort_alpha, R.id.action_sort_largest -> {
                val sortBy =
                    when (item.itemId) {
                        R.id.action_sort_alpha -> ClearDatabasePresenter.SortSources.ALPHA
                        R.id.action_sort_largest -> ClearDatabasePresenter.SortSources.MOST_ENTRIES
                        else -> return false
                    }
                presenter.reorder(sortBy)
                item.isChecked = true
                selectedSourceIds = emptySet()
            }
            R.id.action_select_uninstalled -> {
                selectedSourceIds = sourceItems.filter { it.isStub }.map { it.source.id }.toSet()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu) {
        super.onPrepareOptionsMenu(menu)
        val hasItems = sourceItems.isNotEmpty()
        menu.forEach { menuItem -> menuItem.isVisible = hasItems }
        setUninstalledMenuItem()
    }

    fun setItems(items: List<ClearDatabaseSourceItem>) {
        this.sourceItems = items
        val itemIds = items.map { it.source.id }.toSet()
        selectedSourceIds = selectedSourceIds.intersect(itemIds)
        menu?.findItem(R.id.action_select_uninstalled)?.isVisible =
            presenter.hasStubSources &&
            items.isNotEmpty()
    }

    private fun onItemClick(item: ClearDatabaseSourceItem) {
        val id = item.source.id
        selectedSourceIds =
            if (id in selectedSourceIds) {
                selectedSourceIds - id
            } else {
                selectedSourceIds + id
            }
    }

    private fun clearDatabaseForSelectedSources(keepReadManga: Boolean) {
        val selectedIds = sourceItems.filter { it.source.id in selectedSourceIds }.map { it.source.id }
        presenter.clearDatabaseForSourceIds(selectedIds, keepReadManga)
        selectedSourceIds = emptySet()
        view?.snack(R.string.clear_database_completed)
    }
}
