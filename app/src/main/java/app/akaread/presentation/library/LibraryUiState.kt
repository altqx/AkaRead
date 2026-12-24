package app.akaread.presentation.library

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.akaread.R

enum class LibraryDisplayMode(
    @StringRes val labelRes: Int,
    val prefValue: Int,
) {
    LIST(R.string.list, 0),
    COMPACT_GRID(R.string.compact_grid, 1),
    COMFORTABLE_GRID(R.string.comfortable_grid, 2),
    COVER_ONLY_GRID(R.string.cover_only_grid, 3),
    ;

    val isGrid: Boolean get() = this != LIST

    companion object {
        fun fromPref(value: Int): LibraryDisplayMode = entries.firstOrNull { it.prefValue == value } ?: COMFORTABLE_GRID
    }
}

enum class LibraryHopperGravity {
    START,
    END,
    ;

    companion object {
        fun fromPref(value: Int): LibraryHopperGravity =
            when (value) {
                2 -> START
                else -> END
            }
    }
}

enum class MangaDownloadState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
}

enum class LibrarySelectionAction(
    @StringRes val labelRes: Int,
) {
    DOWNLOAD_UNREAD(R.string.download_unread),
    MARK_READ(R.string.mark_as_read),
    MARK_UNREAD(R.string.mark_as_unread),
    MOVE_TO_CATEGORY(R.string.move_to_categories),
    EDIT(R.string.edit),
    REMOVE(R.string.remove),
}

@Immutable
data class LibraryBadgeConfig(
    val unreadBadgeType: Int = 2,
    val showDownloadBadge: Boolean = false,
    val showLocalBadge: Boolean = true,
    val showLanguageBadge: Boolean = false,
    val showSourceBadge: Boolean = false,
)

@Immutable
data class CategoryUi(
    val id: Int?,
    val name: String,
    val total: Int = 0,
    val unread: Int = 0,
    val isHidden: Boolean = false,
    val isIncognito: Boolean = false,
    val isBiometricLocked: Boolean = false,
    val sortLabel: String? = null,
    val sortArrowDown: Boolean? = null,
    val isRandomSort: Boolean = false,
    val isDynamic: Boolean = false,
    val isAlone: Boolean = false,
    val isRefreshing: Boolean = false,
    val isSelected: Boolean = false,
)

@Immutable
data class MangaItemUi(
    val id: Long,
    val title: String,
    val subtitle: String? = null,
    val coverModel: Any? = null,
    val sourceIconModel: Any? = null,
    val languageLabel: String? = null,
    val unreadCount: Int = 0,
    val totalChapters: Int? = null,
    val showTotalBadge: Boolean = false,
    val downloadCount: Int? = null,
    val downloadState: MangaDownloadState = MangaDownloadState.NOT_DOWNLOADED,
)

@Immutable
data class LibrarySelectionState(
    val isActive: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
)

@Immutable
data class LibraryUiState(
    val categories: List<CategoryUi> = emptyList(),
    val itemsByCategory: List<List<MangaItemUi>> = emptyList(),
    val selectedCategoryIndex: Int = 0,
    val displayMode: LibraryDisplayMode = LibraryDisplayMode.COMFORTABLE_GRID,
    val selectionMode: LibrarySelectionState = LibrarySelectionState(),
    val selectionActions: List<LibrarySelectionAction> =
        listOf(
            LibrarySelectionAction.DOWNLOAD_UNREAD,
            LibrarySelectionAction.MARK_READ,
            LibrarySelectionAction.MARK_UNREAD,
            LibrarySelectionAction.MOVE_TO_CATEGORY,
            LibrarySelectionAction.EDIT,
            LibrarySelectionAction.REMOVE,
        ),
    val gridSize: Float = 1f,
    val portraitColumns: Int = 0,
    val landscapeColumns: Int = 0,
    val uniformGrid: Boolean = true,
    val useStaggeredGrid: Boolean = false,
    val outlineOnCovers: Boolean = true,
    val showCategoryNumberOfItems: Boolean = false,
    val useCategoryTabs: Boolean = false,
    val showCategoryHeaders: Boolean = true,
    val showCategoryRefresh: Boolean = true,
    val badgeConfig: LibraryBadgeConfig = LibraryBadgeConfig(),
    val hideStartReadingButton: Boolean = false,
    val hideHopper: Boolean = false,
    val autohideHopper: Boolean = true,
    val hopperGravity: LibraryHopperGravity = LibraryHopperGravity.END,
    val hopperVisible: Boolean = true,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isIndexingDownloads: Boolean = false,
    val errorMessage: String? = null,
    val hasActiveFilters: Boolean = false,
    val refreshEnabled: Boolean = true,
    val globalSearchQuery: String? = null,
    val scrollToTopToken: Int = 0,
) {
    val selectedCategory: CategoryUi?
        get() = categories.getOrNull(selectedCategoryIndex.coerceAtLeast(0))

    fun itemsFor(index: Int): List<MangaItemUi> = itemsByCategory.getOrNull(index).orEmpty()

    val hasAnyItems: Boolean
        get() = itemsByCategory.any { it.isNotEmpty() }
}
