package app.akaread.ui.setting.database

import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.core.view.forEach
import app.akaread.R
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.ui.setting.database.compose.ClearDatabaseScreen
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.view.snack

class ClearDatabaseController : BaseCoroutineController<ComposeViewBinding, ClearDatabasePresenter>() {
    private var sourceItems by mutableStateOf<List<ClearDatabaseSourceItem>>(emptyList())
    private var selectedSourceIds by mutableStateOf<Set<Long>>(emptySet())
    private var showClearDialog by mutableStateOf(false)
    private var menu: Menu? = null

    override fun createBinding(inflater: LayoutInflater): ComposeViewBinding = createComposeViewBinding(inflater.context)

    override val presenter = ClearDatabasePresenter()

    override fun getTitle(): String? = activity?.getString(R.string.clear_database)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        binding.composeView.setContent {
            val shellState = mainShellState
            val contentPadding =
                rememberShellContentPadding(
                    shellState = shellState,
                    includeTop = true,
                    includeBottom = true,
                )
            AppComposeTheme {
                val listState = rememberLazyListState()
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
                        scrollOffsetFromTopPx = { listState.scrollOffsetFromTopPx() },
                    )
                ClearDatabaseScreen(
                    items = sourceItems,
                    selectedSourceIds = selectedSourceIds,
                    showClearDialog = showClearDialog,
                    topPadding = contentPadding.calculateTopPadding(),
                    bottomPadding = contentPadding.calculateBottomPadding(),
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
                    modifier = Modifier.nestedScroll(scrollConnection),
                    listState = listState,
                )
            }
        }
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
