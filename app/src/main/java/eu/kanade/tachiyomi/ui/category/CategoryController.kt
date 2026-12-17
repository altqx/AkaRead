package eu.kanade.tachiyomi.ui.category

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.base.SmallToolbarInterface
import eu.kanade.tachiyomi.ui.base.controller.BaseController
import eu.kanade.tachiyomi.ui.category.CategoryPresenter.Companion.CREATE_CATEGORY_ORDER
import eu.kanade.tachiyomi.ui.category.compose.CategoryScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.more.stats.compose.ComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.createComposeViewBinding
import eu.kanade.tachiyomi.ui.more.stats.compose.setOwnersFrom
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.view.activityBinding
import eu.kanade.tachiyomi.util.view.fullAppBarHeight
import eu.kanade.tachiyomi.util.view.requestApplyInsetsWhenAttached
import eu.kanade.tachiyomi.util.view.snack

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
    private var topPaddingPx by mutableIntStateOf(0)
    private var bottomPaddingPx by mutableIntStateOf(0)

    private val presenter = CategoryPresenter(this)

    override fun getTitle(): String? = resources?.getString(R.string.edit_categories)

    override fun createBinding(inflater: LayoutInflater) = createComposeViewBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        activity?.let { binding.setOwnersFrom(it) }
        setupWindowInsets()
        binding.composeView.setContent {
            val density = LocalDensity.current
            AppComposeTheme {
                CategoryScreen(
                    items = categoryItems,
                    editingCategoryId = editingCategoryId,
                    pendingDeleteItem = pendingDeleteItem,
                    topPadding = with(density) { topPaddingPx.toDp() },
                    bottomPadding = with(density) { bottomPaddingPx.toDp() },
                    onStartEditing = ::startEditing,
                    onSubmitEditing = ::onCategoryRename,
                    onDeleteRequest = ::onItemDelete,
                    onDeleteConfirm = ::confirmCategoryDeletion,
                    onDeleteDismiss = { pendingDeleteItem = null },
                    onMove = ::moveCategory,
                    onDragFinished = ::onCategoriesDragFinished,
                )
            }
        }
        presenter.getCategories()
    }

    private fun setupWindowInsets() {
        val composeView = binding.composeView
        ViewCompat.setOnApplyWindowInsetsListener(composeView) { _, insets ->
            val systemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topPaddingPx = systemInsets.top + (fullAppBarHeight ?: 0)
            bottomPaddingPx =
                insets
                    .getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
                    .bottom
            insets
        }
        composeView.requestApplyInsetsWhenAttached()
        activityBinding?.appBar?.doOnLayout { composeView.requestApplyInsets() }
    }

    override fun onDestroyView(view: View) {
        snack?.dismiss()
        view.clearFocus()
        confirmDelete()
        snack = null
        super.onDestroyView(view)
    }

    override fun handleBack(): Boolean {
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
