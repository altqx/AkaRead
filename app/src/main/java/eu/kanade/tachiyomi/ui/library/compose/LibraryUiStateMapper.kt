package eu.kanade.tachiyomi.ui.library.compose

import android.content.Context
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.presentation.library.CategoryUi
import eu.kanade.tachiyomi.presentation.library.LibraryBadgeConfig
import eu.kanade.tachiyomi.presentation.library.LibraryDisplayMode
import eu.kanade.tachiyomi.presentation.library.LibraryHopperGravity
import eu.kanade.tachiyomi.presentation.library.LibrarySelectionState
import eu.kanade.tachiyomi.presentation.library.LibraryUiState
import eu.kanade.tachiyomi.presentation.library.MangaDownloadState
import eu.kanade.tachiyomi.presentation.library.MangaItemUi
import eu.kanade.tachiyomi.ui.library.LibraryItem
import eu.kanade.tachiyomi.ui.library.LibraryPresenter
import eu.kanade.tachiyomi.ui.library.LibrarySort
import eu.kanade.tachiyomi.ui.library.LibrarySourceIconCache
import eu.kanade.tachiyomi.ui.library.search.QueryNode
import eu.kanade.tachiyomi.ui.library.search.matches

fun buildLibraryUiState(
    presenter: LibraryPresenter,
    preferences: PreferencesHelper,
    context: Context,
    query: String,
    selectedIds: Set<Long>,
    selectionActive: Boolean,
    activeCategoryOrder: Int,
    hopperGravityValue: Int,
    hopperVisible: Boolean,
    isLoading: Boolean,
    isRefreshing: Boolean,
    refreshEnabled: Boolean,
    scrollToTopToken: Int,
    showGlobalSearch: Boolean,
    sourceIconCache: LibrarySourceIconCache?,
): LibraryUiState {
    val categories = presenter.categories
    val sections = presenter.sectionedItems
    val queryNode = query.takeIf { it.isNotBlank() }?.let { QueryNode.from(it) }
    val showSourceBadge = preferences.sourceBadge().get()

    val itemsByCategory =
        categories.map { category ->
            val catId = category.id ?: Int.MIN_VALUE
            sections[catId]
                .orEmpty()
                .filter { !it.manga.isBlank() && !it.manga.isHidden() }
                .distinctBy { it.manga.id }
                .filter { queryNode == null || queryNode.matches(it) }
                .mapNotNull { item ->
                    item.toUi(
                        context = context,
                        showSourceBadge = showSourceBadge,
                        sourceIconCache = sourceIconCache,
                    )
                }
        }

    val categoryUis =
        categories.map { category ->
            val catId = category.id ?: Int.MIN_VALUE
            CategoryUi(
                id = category.id,
                name = category.name,
                total = presenter.getItemCountInCategories(catId),
                unread =
                    sections[catId]
                        .orEmpty()
                        .filter { !it.manga.isBlank() && !it.manga.isHidden() }
                        .sumOf { it.manga.unread },
                isHidden = category.isHidden,
            )
        }

    val selectedIndex =
        categories
            .indexOfFirst { it.order == activeCategoryOrder }
            .takeIf { it >= 0 }
            ?: categories
                .indexOfFirst { it.id == presenter.currentCategory }
                .takeIf { it >= 0 }
            ?: 0

    val displayMode = LibraryDisplayMode.fromPref(preferences.libraryLayout().get())
    val uniformGrid = preferences.uniformGrid().get()

    return LibraryUiState(
        categories = categoryUis,
        itemsByCategory = itemsByCategory,
        selectedCategoryIndex = selectedIndex,
        displayMode = displayMode,
        selectionMode =
            LibrarySelectionState(
                isActive = selectionActive,
                selectedIds = selectedIds,
            ),
        gridSize = preferences.gridSize().get(),
        uniformGrid = uniformGrid,
        useStaggeredGrid =
            preferences.useStaggeredGrid().get() && !uniformGrid && displayMode != LibraryDisplayMode.LIST,
        outlineOnCovers = preferences.outlineOnCovers().get(),
        showCategoryNumberOfItems = preferences.categoryNumberOfItems().get(),
        badgeConfig =
            LibraryBadgeConfig(
                unreadBadgeType = preferences.unreadBadgeType().get(),
                showDownloadBadge = preferences.downloadBadge().get(),
                showLanguageBadge = preferences.languageBadge().get(),
                showSourceBadge = showSourceBadge,
            ),
        hideStartReadingButton = preferences.hideStartReadingButton().get(),
        hideHopper = preferences.hideHopper().get(),
        autohideHopper = preferences.autohideHopper().get(),
        hopperGravity = LibraryHopperGravity.fromPref(hopperGravityValue),
        hopperVisible = hopperVisible,
        isLoading = isLoading,
        isRefreshing = isRefreshing,
        errorMessage = null,
        hasActiveFilters = presenter.hasActiveFilters,
        refreshEnabled = refreshEnabled,
        globalSearchQuery = query.takeIf { showGlobalSearch },
        scrollToTopToken = scrollToTopToken,
    )
}

private fun LibraryItem.toUi(
    context: Context,
    showSourceBadge: Boolean,
    sourceIconCache: LibrarySourceIconCache?,
): MangaItemUi? {
    val manga = this.manga
    val mangaId = manga.id ?: return null
    if (manga.isBlank() || manga.isHidden()) return null

    val author = manga.author?.trim()?.takeIf { it.isNotBlank() }
    val artist = manga.artist?.trim()?.takeIf { it.isNotBlank() }
    val subtitle =
        when {
            author == null -> artist
            artist == null || author == artist -> author
            else -> "$author, $artist"
        }

    return MangaItemUi(
        id = mangaId,
        title = manga.title,
        subtitle = subtitle,
        coverModel = manga,
        sourceIconModel =
            if (showSourceBadge) {
                sourceIconCache?.get(context, manga.source)
            } else {
                null
            },
        languageLabel = sourceLanguage,
        unreadCount = manga.unread,
        totalChapters = manga.totalChapters,
        showTotalBadge = header?.category?.sortingMode() == LibrarySort.TotalChapters,
        downloadCount = downloadCount.takeIf { it >= 0 },
        downloadState =
            if (downloadCount > 0) {
                MangaDownloadState.DOWNLOADED
            } else {
                MangaDownloadState.NOT_DOWNLOADED
            },
    )
}
