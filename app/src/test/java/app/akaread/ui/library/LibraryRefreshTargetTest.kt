package app.akaread.ui.library

import app.akaread.data.database.models.Category
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryRefreshTargetTest {
    @Test
    fun fallsBackToFullLibraryForSingleCategoryOrMissingCurrentCategory() {
        val single = category(id = 0, name = "Default")
        val catA = category(id = 1, name = "Reading")
        val catB = category(id = 2, name = "Plan to Read")
        val dynamicA = category(id = 10, name = "Ongoing", dynamic = true)
        val dynamicB = category(id = 11, name = "Completed", dynamic = true)

        assertEquals(
            LibraryRefreshTarget.FullLibrary,
            resolveLibraryRefreshTarget(
                showAllCategories = false,
                groupType = LibraryGroup.BY_DEFAULT,
                currentCategoryId = -1,
                categories = listOf(single),
                allCategories = listOf(single),
            ),
        )
        assertEquals(
            LibraryRefreshTarget.FullLibrary,
            resolveLibraryRefreshTarget(
                showAllCategories = false,
                groupType = LibraryGroup.UNGROUPED,
                currentCategoryId = -1,
                categories = listOf(single),
                allCategories = listOf(single),
            ),
        )
        assertEquals(
            LibraryRefreshTarget.FullLibrary,
            resolveLibraryRefreshTarget(
                showAllCategories = true,
                groupType = LibraryGroup.BY_DEFAULT,
                currentCategoryId = 1,
                categories = listOf(catA, catB),
                allCategories = listOf(catA, catB),
            ),
        )
        assertEquals(
            LibraryRefreshTarget.FullLibrary,
            resolveLibraryRefreshTarget(
                showAllCategories = false,
                groupType = LibraryGroup.BY_DEFAULT,
                currentCategoryId = 999,
                categories = listOf(catA, catB),
                allCategories = listOf(catA, catB),
            ),
        )
        assertEquals(
            LibraryRefreshTarget.DefaultCategory(catB),
            resolveLibraryRefreshTarget(
                showAllCategories = false,
                groupType = LibraryGroup.BY_DEFAULT,
                currentCategoryId = 2,
                categories = listOf(catA, catB),
                allCategories = listOf(catA, catB),
            ),
        )
        assertEquals(
            LibraryRefreshTarget.GroupedCategory(dynamicA),
            resolveLibraryRefreshTarget(
                showAllCategories = false,
                groupType = LibraryGroup.BY_STATUS,
                currentCategoryId = 10,
                categories = listOf(dynamicA, dynamicB),
                allCategories = listOf(catA, catB),
            ),
        )
        assertEquals(
            LibraryRefreshTarget.FullLibrary,
            resolveLibraryRefreshTarget(
                showAllCategories = false,
                groupType = LibraryGroup.BY_STATUS,
                currentCategoryId = -1,
                categories = listOf(dynamicA, dynamicB),
                allCategories = listOf(catA, catB),
            ),
        )
    }

    private fun category(
        id: Int,
        name: String,
        dynamic: Boolean = false,
    ): Category =
        Category.create(name).apply {
            this.id = id
            this.isDynamic = dynamic
        }
}
