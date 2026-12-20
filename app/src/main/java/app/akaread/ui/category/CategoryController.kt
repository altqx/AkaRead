package app.akaread.ui.category

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.category.CategoryPresenter.Companion.CREATE_CATEGORY_ORDER
import app.akaread.ui.category.compose.CategoryScreen
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.ui.main.compose.rememberShellContentPadding
import app.akaread.ui.base.controller.compose.ComposeViewBinding
import app.akaread.ui.base.controller.compose.createComposeViewBinding
import app.akaread.ui.base.controller.compose.setOwnersFrom
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.toast
import app.akaread.util.view.snack

class CategoryController(
    bundle: Bundle? = null,
) : BaseController<ComposeViewBinding>(bundle),
    SmallToolbarInterface,
    CategoryAdapter.CategoryItemListener {
    private var categoryItems by mutableStateOf<List<CategoryItem>>(emptyList())
    private var editingCategoryId by mutableStateOf<Int?>(null)
    private var pendingDeleteItem by mutableStateOf<CategoryItem?>(null)
    private var deletedItem: CategoryItem? = null
    private var deletedIndex = -1
    private var snack: Snackbar? = null

    private val presenter = CategoryPresenter(this)

    override fun getTitle(): String? = resources?.getString(R.string.edit_categories)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        binding.composeView.setContent {
            AppComposeTheme {
                val shellState = mainShellState
                val scrollConnection =
                    rememberShellScrollConnection(
                        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
                        setAppBarProgress = ::recordAppBarScrollProgress,
                        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
                        setBottomBarProgress = ::recordBottomBarHiddenProgress,
                        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
                    )
                val layoutDirection = LocalLayoutDirection.current
                val shellPadding = rememberShellContentPadding(shellState)
                val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                val contentPadding =
                    PaddingValues(
                        start = shellPadding.calculateStartPadding(layoutDirection),
                        top = shellPadding.calculateTopPadding(),
                        end = shellPadding.calculateEndPadding(layoutDirection),
                        bottom = maxOf(shellPadding.calculateBottomPadding(), imeBottom),
                    )
                CategoryScreen(
                    items = categoryItems,
                    editingCategoryId = editingCategoryId,
                    pendingDeleteItem = pendingDeleteItem,
                    contentPadding = contentPadding,
                    onStartEditing = ::startEditing,
                    onCancelEditing = { editingCategoryId = null },
                    onSubmitEditing = ::onCategoryRename,
                    onDeleteRequest = ::onItemDelete,
                    onDeleteConfirm = ::confirmCategoryDeletion,
                    onDeleteDismiss = { pendingDeleteItem = null },
                    onMove = ::moveCategory,
                    onDragFinished = ::onCategoriesDragFinished,
                    modifier = Modifier.nestedScroll(scrollConnection),
                )
            }
        }
        presenter.getCategories()
    }

    override fun onDestroyView(view: View) {
        snack?.dismiss()
        view.clearFocus()
        confirmDelete()
        snack = null
        super.onDestroyView(view)
    }

    override fun onDestroy() {
        presenter.onDestroy()
        super.onDestroy()
    }

    override fun handleBack(): Boolean {
        if (editingCategoryId != null) {
            editingCategoryId = null
            view?.clearFocus()
            return true
        }
        view?.clearFocus()
        confirmDelete()
        return super.handleBack()
    }

    fun setCategories(categories: List<CategoryItem>) {
        categoryItems = categories
        editingCategoryId = null
    }

    private fun startEditing(item: CategoryItem) {
        editingCategoryId = item.category.id
    }

    fun onCategoryRename(
        item: CategoryItem,
        newName: String,
    ): Boolean {
        if (newName.isBlank()) {
            activity?.toast(R.string.category_cannot_be_blank)
            return false
        }
        val category = item.category
        val success =
            if (category.order == CREATE_CATEGORY_ORDER) {
                presenter.createCategory(newName)
            } else {
                presenter.renameCategory(category, newName)
            }
        if (success) {
            editingCategoryId = null
        }
        return success
    }

    override fun onCategoryRename(
        position: Int,
        newName: String,
    ): Boolean {
        val item = categoryItems.getOrNull(position) ?: return false
        return onCategoryRename(item, newName)
    }

    override fun onItemReleased(position: Int) {
        onCategoriesDragFinished()
    }

    override fun onItemDelete(position: Int) {
        categoryItems.getOrNull(position)?.let { onItemDelete(it) }
    }

    private fun onItemDelete(item: CategoryItem) {
        pendingDeleteItem = item
    }

    private fun confirmCategoryDeletion() {
        val item = pendingDeleteItem ?: return
        pendingDeleteItem = null
        deleteCategory(item)
    }

    private fun deleteCategory(item: CategoryItem) {
        confirmDelete()
        val index = categoryItems.indexOfFirst { it.category.id == item.category.id }
        if (index < 0) return
        val currentItem = categoryItems[index]
        deletedItem = currentItem
        deletedIndex = index
        editingCategoryId = null
        categoryItems = categoryItems.toMutableList().apply { removeAt(index) }
        snack =
            view?.snack(R.string.category_deleted, Snackbar.LENGTH_INDEFINITE) {
                var undoing = false
                setAction(R.string.undo) {
                    restoreDeletedItem()
                    undoing = true
                }
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!undoing) confirmDelete()
                        }
                    },
                )
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    private fun restoreDeletedItem() {
        val item = deletedItem ?: return
        val index = deletedIndex.coerceIn(0, categoryItems.size)
        deletedItem = null
        deletedIndex = -1
        categoryItems = categoryItems.toMutableList().apply { add(index, item) }
    }

    private fun moveCategory(
        fromPosition: Int,
        toPosition: Int,
    ) {
        if (fromPosition == toPosition) return
        if (fromPosition !in categoryItems.indices || toPosition !in categoryItems.indices) return
        categoryItems =
            categoryItems.toMutableList().apply {
                val item = removeAt(fromPosition)
                add(toPosition, item)
            }
    }

    private fun onCategoriesDragFinished() {
        presenter.reorderCategories(categoryItems.map { it.category })
    }

    fun confirmDelete() {
        val item =
            deletedItem ?: run {
                snack = null
                return
            }
        deletedItem = null
        deletedIndex = -1
        snack = null
        presenter.deleteCategory(item.category)
    }

    fun onCategoryExistsError() {
        activity?.toast(R.string.category_with_name_exists)
    }
}
