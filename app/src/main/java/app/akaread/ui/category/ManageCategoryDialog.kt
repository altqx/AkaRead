package app.akaread.ui.category

import android.app.Activity
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.akaread.di.fromAppGraph
import com.fredporciuncula.flow.preferences.Preference
import app.akaread.R
import app.akaread.data.database.models.Category
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.ui.base.controller.compose.ComposeDialogController
import app.akaread.ui.category.compose.ManageCategoryDialogContent
import app.akaread.ui.library.LibrarySort
import app.akaread.ui.library.smart.isBiometricLocked
import app.akaread.ui.library.smart.isIncognito
import app.akaread.ui.library.smart.setBiometricLocked
import app.akaread.ui.library.smart.setIncognito
import app.akaread.util.view.withFadeTransaction
import app.akaread.widget.TriStateCheckBox

class ManageCategoryDialog(
    bundle: Bundle? = null,
) : ComposeDialogController(bundle) {
    constructor(category: Category?, updateLibrary: ((Int?) -> Unit)) : this() {
        this.updateLibrary = updateLibrary
        this.category = category
    }

    private var updateLibrary: ((Int?) -> Unit)? = null
    private var category: Category? = null

    private val preferences by fromAppGraph { it.preferencesHelper }
    private val db by fromAppGraph { it.databaseHelper }

    fun show(activity: Activity) {
        showStandaloneDialog(activity)
    }

    @Composable
    override fun DialogContent() {
        val context = LocalContext.current
        val downloadInitial = remember { downloadNewInitial() }
        val includeInitial = remember { includeGlobalInitial() }
        val privacyVisible = (category?.id ?: 1) > 0
        ManageCategoryDialogContent(
            titleRes = if (category == null) R.string.new_category else R.string.manage_category,
            initialName = category?.name ?: "",
            nameHint = category?.name ?: context.getString(R.string.category),
            nameVisible = !(((category?.id ?: 0) <= 0) && category != null),
            downloadNewVisible = downloadInitial.visible,
            initialDownloadNewState = downloadInitial.state,
            includeGlobalVisible = includeInitial.visible,
            initialIncludeGlobalState = includeInitial.state,
            privacyVisible = privacyVisible,
            initialIncognito = category?.isIncognito ?: false,
            initialBiometricLocked = category?.isBiometricLocked ?: false,
            showEditCategories = category != null && router != null,
            onEditCategoriesClick = {
                val navRouter = router ?: return@ManageCategoryDialogContent
                navRouter.popCurrentController()
                navRouter.pushController(CategoryController().withFadeTransaction())
            },
            onDismiss = { dismissShowingDialog() },
            onSave = { name, downloadState, includeState, incognito, biometricLocked ->
                saveCategory(
                    nameText = name,
                    downloadState = downloadState,
                    downloadVisible = downloadInitial.visible,
                    includeState = includeState,
                    includeVisible = includeInitial.visible,
                    incognito = incognito,
                    biometricLocked = biometricLocked,
                    privacyVisible = privacyVisible,
                )
            },
        )
    }

    private fun saveCategory(
        nameText: String,
        downloadState: TriStateCheckBox.State,
        downloadVisible: Boolean,
        includeState: TriStateCheckBox.State,
        includeVisible: Boolean,
        incognito: Boolean,
        biometricLocked: Boolean,
        privacyVisible: Boolean,
    ): Int? {
        val categoryExists = categoryExists(nameText)
        val editedCategory = category ?: Category.create(nameText)
        val previousFlags = editedCategory.flags
        if (privacyVisible) {
            editedCategory.setIncognito(incognito)
            editedCategory.setBiometricLocked(biometricLocked)
        }
        val flagsChanged = editedCategory.flags != previousFlags
        if (editedCategory.id != 0) {
            if (nameText.isNotBlank() &&
                !categoryExists &&
                (!nameText.equals(category?.name ?: "", ignoreCase = false) || flagsChanged)
            ) {
                editedCategory.name = nameText
                if (category == null) {
                    val categories = db.getCategories().executeAsBlocking()
                    editedCategory.order = (categories.maxOfOrNull { it.order } ?: 0) + 1
                    editedCategory.mangaSort = LibrarySort.Title.categoryValue
                    val dbCategory = db.insertCategory(editedCategory).executeAsBlocking()
                    editedCategory.id = dbCategory.insertedId()?.toInt()
                    category = editedCategory
                } else {
                    db.insertCategory(editedCategory).executeAsBlocking()
                }
            } else if (categoryExists) {
                return R.string.category_with_name_exists
            } else if (nameText.isBlank()) {
                return R.string.category_cannot_be_blank
            }
        }
        when (
            updatePref(
                preferences.downloadNewChaptersInCategories(),
                preferences.excludeCategoriesInDownloadNew(),
                downloadState,
                downloadVisible,
            )
        ) {
            true -> preferences.downloadNewChapters().set(true)
            false -> preferences.downloadNewChapters().set(false)
            else -> {}
        }
        if (preferences.libraryUpdateInterval().get() > 0 &&
            updatePref(
                preferences.libraryUpdateCategories(),
                preferences.libraryUpdateCategoriesExclude(),
                includeState,
                includeVisible,
            ) == false
        ) {
            preferences.libraryUpdateInterval().set(0)
            LibraryUpdateJob.setupTask(preferences.context, 0)
        }
        updateLibrary?.invoke(editedCategory.id)
        return null
    }

    private fun categoryExists(name: String): Boolean =
        db.getCategories().executeAsBlocking().any {
            it.name.equals(name, true) && category?.id != it.id
        }

    private fun downloadNewInitial(): TriStateInitial {
        val initial =
            initialTriState(
                preferences.downloadNewChaptersInCategories(),
                preferences.excludeCategoriesInDownloadNew(),
                shouldShow = true,
            )
        val downloadNew = preferences.downloadNewChapters().get()
        var visible = initial.visible
        var state = initial.state
        if (downloadNew && preferences.downloadNewChaptersInCategories().get().isEmpty()) {
            visible = false
        } else if (!downloadNew) {
            visible = true
        }
        if (!downloadNew) {
            state = TriStateCheckBox.State.CHECKED
        }
        return TriStateInitial(visible, state)
    }

    private fun includeGlobalInitial(): TriStateInitial =
        initialTriState(
            preferences.libraryUpdateCategories(),
            preferences.libraryUpdateCategoriesExclude(),
            shouldShow = preferences.libraryUpdateInterval().get() > 0,
        )

    private fun initialTriState(
        categories: Preference<Set<String>>,
        excludeCategories: Preference<Set<String>>,
        shouldShow: Boolean,
    ): TriStateInitial {
        val updateCategories = categories.get()
        val excludeUpdateCategories = excludeCategories.get()
        val visible = (updateCategories.isNotEmpty() || excludeUpdateCategories.isNotEmpty()) && shouldShow
        val state =
            if (shouldShow) {
                when {
                    updateCategories.any { category?.id == it.toIntOrNull() } -> TriStateCheckBox.State.CHECKED
                    excludeUpdateCategories.any { category?.id == it.toIntOrNull() } -> TriStateCheckBox.State.IGNORE
                    else -> TriStateCheckBox.State.UNCHECKED
                }
            } else {
                TriStateCheckBox.State.UNCHECKED
            }
        return TriStateInitial(visible, state)
    }

    private fun updatePref(
        categories: Preference<Set<String>>,
        excludeCategories: Preference<Set<String>>,
        state: TriStateCheckBox.State,
        visible: Boolean,
    ): Boolean? {
        val categoryId = category?.id ?: return null
        if (!visible) return null
        val updateCategories = categories.get().toMutableSet()
        val excludeUpdateCategories = excludeCategories.get().toMutableSet()
        when (state) {
            TriStateCheckBox.State.CHECKED -> {
                updateCategories.add(categoryId.toString())
                excludeUpdateCategories.remove(categoryId.toString())
            }
            TriStateCheckBox.State.IGNORE -> {
                updateCategories.remove(categoryId.toString())
                excludeUpdateCategories.add(categoryId.toString())
            }
            TriStateCheckBox.State.UNCHECKED -> {
                updateCategories.remove(categoryId.toString())
                excludeUpdateCategories.remove(categoryId.toString())
            }
        }
        categories.set(updateCategories)
        excludeCategories.set(excludeUpdateCategories)
        return updateCategories.isNotEmpty()
    }

    private data class TriStateInitial(
        val visible: Boolean,
        val state: TriStateCheckBox.State,
    )
}
