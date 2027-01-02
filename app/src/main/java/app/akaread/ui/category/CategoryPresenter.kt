package app.akaread.ui.category

import app.akaread.R
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.di.AppGraph
import app.akaread.ui.library.LibrarySort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Presenter of [CategoryController]. Used to manage the categories of the library.
 */
class CategoryPresenter(
    private val controller: CategoryController,
    private val db: DatabaseHelper = AppGraph.get().databaseHelper,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val dbMutex = Mutex()

    fun onDestroy() {
        scope.cancel()
    }

    private var categories: List<Category> = emptyList()

    /**
     * Called when the presenter is created.
     */
    fun getCategories() {
        if (categories.isNotEmpty()) {
            controller.setCategories(categories.map(::CategoryItem))
        }
        val createCategoryItem = newCategory()
        scope.launch {
            dbMutex.withLock {
                val dbCategories =
                    withContext(Dispatchers.IO) {
                        db.getCategories().executeAsBlocking()
                    }
                categories = listOf(createCategoryItem) + dbCategories
                controller.setCategories(categories.map(::CategoryItem))
            }
        }
    }

    private fun newCategory(): Category {
        val default =
            Category.create(controller.view?.context?.getString(R.string.create_new_category) ?: "")
        default.order = CREATE_CATEGORY_ORDER
        default.id = Int.MIN_VALUE
        return default
    }

    /**
     * Creates and adds a new category to the database.
     *
     * @param name The name of the category to create.
     */
    fun createCategory(name: String): Boolean {
        if (categoryExists(name, null)) {
            controller.onCategoryExistsError()
            return false
        }
        if (name.isBlank()) {
            return false
        }

        val createCategoryItem = categories.firstOrNull { it.order == CREATE_CATEGORY_ORDER } ?: newCategory()
        scope.launch {
            withContext(NonCancellable) {
                dbMutex.withLock {
                    val refreshed =
                        withContext(Dispatchers.IO) {
                            val existing = db.getCategories().executeAsBlocking()
                            if (existing.any { it.name.equals(name, true) }) {
                                return@withContext null
                            }
                            existing.forEachIndexed { index, existingCategory ->
                                existingCategory.order = index + 1
                            }
                            if (existing.isNotEmpty()) {
                                db.insertCategories(existing).executeAsBlocking()
                            }
                            val cat =
                                Category.create(name).apply {
                                    order = 0
                                    mangaSort = LibrarySort.Title.categoryValue
                                }
                            db.insertCategory(cat).executeAsBlocking()
                            db.getCategories().executeAsBlocking()
                        }
                    if (refreshed != null) {
                        categories = listOf(createCategoryItem) + refreshed
                        if (scope.isActive) {
                            controller.setCategories(categories.map(::CategoryItem))
                        }
                    } else if (scope.isActive) {
                        controller.onCategoryExistsError()
                    }
                }
            }
        }
        return true
    }

    /**
     * Deletes the given categories from the database.
     *
     * @param category The category to delete.
     */
    fun deleteCategory(category: Category?) {
        val safeCategory = category ?: return
        categories = categories.filterNot { it.id == safeCategory.id }
        controller.setCategories(categories.map(::CategoryItem))
        scope.launch {
            withContext(NonCancellable) {
                dbMutex.withLock {
                    withContext(Dispatchers.IO) {
                        db.deleteCategory(safeCategory).executeAsBlocking()
                    }
                    categories = categories.filterNot { it.id == safeCategory.id }
                }
            }
        }
    }

    /**
     * Reorders the given categories in the database.
     *
     * @param categories The list of categories to reorder.
     */
    fun reorderCategories(categories: List<Category>) {
        val snapshot = categories.toList()
        scope.launch {
            withContext(NonCancellable) {
                dbMutex.withLock {
                    var order = 0
                    val toPersist = mutableListOf<Category>()
                    snapshot.forEach { category ->
                        if (category.order != CREATE_CATEGORY_ORDER) {
                            category.order = order++
                            toPersist += category
                        }
                    }
                    withContext(Dispatchers.IO) {
                        db.insertCategories(toPersist).executeAsBlocking()
                    }
                    val sorted = snapshot.sortedBy { it.order }
                    this@CategoryPresenter.categories = sorted
                    if (scope.isActive) {
                        controller.setCategories(sorted.map(::CategoryItem))
                    }
                }
            }
        }
    }

    /**
     * Renames a category.
     *
     * @param category The category to rename.
     * @param name The new name of the category.
     */
    fun renameCategory(
        category: Category,
        name: String,
    ): Boolean {
        if (categoryExists(name, category.id)) {
            controller.onCategoryExistsError()
            return false
        }
        if (name.isBlank()) {
            return false
        }

        category.name = name
        categories.find { it.id == category.id }?.name = name
        controller.setCategories(categories.map(::CategoryItem))
        val toPersist = category.copyForWrite(name = name)
        scope.launch {
            withContext(NonCancellable) {
                dbMutex.withLock {
                    withContext(Dispatchers.IO) {
                        db.insertCategory(toPersist).executeAsBlocking()
                    }
                    categories.find { it.id == toPersist.id }?.name = name
                }
            }
        }
        return true
    }

    private fun Category.copyForWrite(
        name: String = this.name,
        order: Int = this.order,
    ): Category =
        Category.create(name).also { copy ->
            copy.id = id
            copy.order = order
            copy.flags = flags
            copy.mangaOrder = mangaOrder.toList()
            copy.mangaSort = mangaSort
            copy.isAlone = isAlone
            copy.isHidden = isHidden
            copy.isDynamic = isDynamic
            copy.sourceId = sourceId
            copy.langId = langId
        }

    private fun categoryExists(
        name: String,
        id: Int?,
    ): Boolean = categories.any { it.name.equals(name, true) && id != it.id }

    companion object {
        const val CREATE_CATEGORY_ORDER = -2
    }
}
