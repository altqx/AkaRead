package app.akaread.ui.extension

/**
 * Item that contains the group header.
 *
 * @param name The header name.
 * @param size The number of items in the group.
 */
data class ExtensionGroupItem(
    val name: String,
    val size: Int,
    var canUpdate: Boolean? = null,
    var installedSorting: Int? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other is ExtensionGroupItem) {
            return name == other.name
        }
        return false
    }

    override fun hashCode(): Int = name.hashCode()
}
