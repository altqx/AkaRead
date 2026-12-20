package eu.kanade.tachiyomi.ui.category.addtolibrary

import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.database.models.Category
import eu.kanade.tachiyomi.data.database.models.Manga
import eu.kanade.tachiyomi.data.database.models.MangaCategory
import eu.kanade.tachiyomi.databinding.SetCategoriesSheetBinding
import eu.kanade.tachiyomi.ui.category.ManageCategoryDialog
import eu.kanade.tachiyomi.ui.category.addtolibrary.compose.CategorySelection
import eu.kanade.tachiyomi.ui.category.addtolibrary.compose.SetCategoriesSheetContent
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.view.checkHeightThen
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.widget.StickyFooterBottomSheetDialog
import eu.kanade.tachiyomi.widget.TriStateCheckBox
import uy.kohesive.injekt.injectLazy
import java.util.Date
import java.util.Locale

class SetCategoriesSheet(
    private val activity: Activity,
    private val listManga: List<Manga>,
    var categories: MutableList<Category>,
    var preselected: Array<TriStateCheckBox.State>,
    private val addingToLibrary: Boolean,
    val onMangaAdded: (() -> Unit) = { },
) : StickyFooterBottomSheetDialog<SetCategoriesSheetBinding>(activity) {
    constructor(
        activity: Activity,
        manga: Manga,
        categories: MutableList<Category>,
        preselected: Array<Int>,
        addingToLibrary: Boolean,
        onMangaAdded: () -> Unit,
    ) : this(
        activity,
        listOf(manga),
        categories,
        categories
            .map {
                if (it.id in preselected) {
                    TriStateCheckBox.State.CHECKED
                } else {
                    TriStateCheckBox.State.UNCHECKED
                }
            }.toTypedArray(),
        addingToLibrary,
        onMangaAdded,
    )

    private val db: DatabaseHelper by injectLazy()

    private val preCheckedCategories =
        categories.mapIndexedNotNull { index, category ->
            category.takeIf { preselected[index] == TriStateCheckBox.State.CHECKED }
        }
    private val preIndeterminateCategories =
        categories.mapIndexedNotNull { index, category ->
            category.takeIf { preselected[index] == TriStateCheckBox.State.IGNORE }
        }
    private val selectedCategories = preIndeterminateCategories + preCheckedCategories

    private val preselectedById: Map<Int?, TriStateCheckBox.State> =
        categories
            .mapIndexed { index, category ->
                category.id to preselected.getOrElse(index) { TriStateCheckBox.State.UNCHECKED }
            }.toMap()

    private var selections by mutableStateOf(
        categories.mapIndexed { index, category ->
            CategorySelection(
                category = category,
                state = preselected[index],
                skipInversed = preselected[index] != TriStateCheckBox.State.IGNORE,
            )
        },
    )

    private val listScrollState = ScrollState(0)

    private val selectedItems: List<Category>
        get() = selections.filter { it.state != TriStateCheckBox.State.UNCHECKED }.map { it.category }

    private val checkedItems: List<Category>
        get() = selections.filter { it.state == TriStateCheckBox.State.CHECKED }.map { it.category }

    private val indeterminateItems: List<Category>
        get() = selections.filter { it.state == TriStateCheckBox.State.IGNORE }.map { it.category }

    private val uncheckedItems: List<Category>
        get() = selections.filter { it.state == TriStateCheckBox.State.UNCHECKED }.map { it.category }

    override fun createBinding(inflater: LayoutInflater) = SetCategoriesSheetBinding.inflate(inflater)

    override val stickyFooterView: View
        get() = binding.buttonLayout

    init {
        binding.toolbarTitle.text =
            context.getString(
                if (addingToLibrary) R.string.add_x_to else R.string.move_x_to,
                if (listManga.size == 1) {
                    listManga.first().seriesType(context)
                } else {
                    context.getString(R.string.selection).lowercase(Locale.ROOT)
                },
            )

        binding.titleLayout.checkHeightThen {
            binding.categoryRecyclerView.updateLayoutParams<ConstraintLayout.LayoutParams> {
                val fullHeight = activity.window.decorView.height
                val insetTop = (activity as? MainActivity)?.cachedSystemInsets?.top ?: 0
                matchConstraintMaxHeight =
                    fullHeight - insetTop -
                    binding.titleLayout.height - binding.buttonLayout.height - 45.dpToPx
            }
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
        binding.categoryRecyclerView.addView(composeView)
        composeView.setContent {
            AppComposeTheme {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    SetCategoriesSheetContent(
                        selections = selections,
                        scrollState = listScrollState,
                        firstSelectedIndex =
                            selections
                                .indexOfFirst {
                                    it.state != TriStateCheckBox.State.UNCHECKED
                                }.coerceAtLeast(0),
                        onStateChange = { category, state -> onSelectionStateChange(category, state) },
                    )
                }
            }
        }
        setCategoriesButtons()
    }

    private fun onSelectionStateChange(
        category: Category,
        state: TriStateCheckBox.State,
    ) {
        selections =
            selections.map { selection ->
                if (selection.category == category) {
                    selection.copy(state = state)
                } else {
                    selection
                }
            }
        setCategoriesButtons()
    }

    private fun setCategoriesButtons() {
        val addingMore =
            checkedItems.isNotEmpty() &&
                selectedCategories.isNotEmpty() &&
                selectedItems.containsAll(selectedCategories) &&
                checkedItems.size > preCheckedCategories.size
        val nothingChanged =
            selections
                .map { it.state }
                .toTypedArray()
                .contentEquals(preselected)
        val removing =
            selectedItems.isNotEmpty() &&
                (
                    (
                        selectedCategories.containsAll(indeterminateItems) &&
                            preIndeterminateCategories.size > indeterminateItems.size
                    ) ||
                        (
                            preCheckedCategories.containsAll(checkedItems) &&
                                preCheckedCategories.size > checkedItems.size
                        )
                ) &&
                preCheckedCategories.size >= checkedItems.size &&
                preIndeterminateCategories.size >= indeterminateItems.size

        val items =
            when {
                addingToLibrary -> checkedItems
                addingMore -> checkedItems.subtract(preCheckedCategories.toSet())
                removing -> selectedCategories.subtract(selectedItems.toSet())
                nothingChanged -> selectedItems
                else -> checkedItems
            }
        binding.addToCategoriesButton.text =
            context.getString(
                when {
                    addingToLibrary || (addingMore && !nothingChanged) -> R.string.add_to_
                    removing -> R.string.remove_from_
                    nothingChanged -> R.string.keep_in_
                    else -> R.string.move_to_
                },
                when (items.size) {
                    0 -> context.getString(R.string.default_category).lowercase(Locale.ROOT)
                    1 -> items.firstOrNull()?.name ?: ""
                    else ->
                        context.resources.getQuantityString(
                            R.plurals.category_plural,
                            items.size,
                            items.size,
                        )
                },
            )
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
        val headerHeight = (activity as? MainActivity)?.toolbarHeight ?: 0
        binding.buttonLayout.updatePaddingRelative(
            bottom = (activity as? MainActivity)?.cachedSystemInsets?.bottom ?: 0,
        )

        binding.buttonLayout.updateLayoutParams<ConstraintLayout.LayoutParams> {
            height = headerHeight + binding.buttonLayout.paddingBottom
        }

        binding.cancelButton.setOnClickListener { dismiss() }
        binding.newCategoryButton.setOnClickListener {
            ManageCategoryDialog(null) {
                categories = db.getCategories().executeAsBlocking()
                val map = selections.associate { it.category.id to it.state }
                selections =
                    categories.map { category ->
                        CategorySelection(
                            category = category,
                            skipInversed =
                                (preselectedById[category.id] ?: TriStateCheckBox.State.UNCHECKED) != TriStateCheckBox.State.IGNORE,
                            state = map[category.id] ?: TriStateCheckBox.State.CHECKED,
                        )
                    }
                setCategoriesButtons()
            }.show(activity)
        }

        binding.addToCategoriesButton.setOnClickListener {
            addMangaToCategories()
            dismiss()
        }
    }

    private fun addMangaToCategories() {
        if (listManga.size == 1 && !listManga.first().favorite) {
            val manga = listManga.first()
            manga.favorite = !manga.favorite

            manga.date_added = Date().time

            db.insertManga(manga).executeAsBlocking()
        }

        val addCategories = checkedItems
        val removeCategories = uncheckedItems
        val mangaCategories =
            listManga
                .map { manga ->
                    val categories =
                        db
                            .getCategoriesForManga(manga)
                            .executeAsBlocking()
                            .subtract(removeCategories.toSet())
                            .plus(addCategories)
                            .distinct()
                    categories.map { MangaCategory.create(manga, it) }
                }.flatten()
        if (addCategories.isNotEmpty() || listManga.size == 1) {
            Category.lastCategoriesAddedTo =
                addCategories.mapNotNull { it.id }.toSet().ifEmpty { setOf(0) }
        }
        db.setMangaCategories(mangaCategories, listManga)
        onMangaAdded()
    }
}
