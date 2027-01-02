package app.akaread.ui.category

import app.akaread.data.database.models.Category

class CategoryItem(
    val category: Category,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is CategoryItem) {
            return category.id == other.category.id
        }
        return false
    }

    override fun hashCode(): Int = category.id!!
}
