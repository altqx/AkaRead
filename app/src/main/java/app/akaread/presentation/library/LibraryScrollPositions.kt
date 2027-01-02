package app.akaread.presentation.library

internal data class LibraryScrollKey(
    val groupType: Int,
    val categoryId: Int?,
    val displayMode: LibraryDisplayMode,
    val staggered: Boolean,
    val searchQuery: String?,
)

internal data class LibraryScrollPosition(
    val itemIndex: Int = 0,
    val itemOffset: Int = 0,
)

class LibraryScrollPositions {
    private val positions = mutableMapOf<LibraryScrollKey, LibraryScrollPosition>()

    internal operator fun get(key: LibraryScrollKey): LibraryScrollPosition = positions[key] ?: LibraryScrollPosition()

    internal operator fun set(
        key: LibraryScrollKey,
        position: LibraryScrollPosition,
    ) {
        positions[key] = position
    }
}
