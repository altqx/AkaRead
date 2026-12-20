package eu.kanade.tachiyomi.ui.library.compose

import android.content.Context
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.presentation.library.CategoryUi
import eu.kanade.tachiyomi.presentation.library.LibraryBadgeConfig
import eu.kanade.tachiyomi.presentation.library.LibraryDisplayMode
import eu.kanade.tachiyomi.presentation.library.LibraryHopperGravity
import eu.kanade.tachiyomi.presentation.library.LibrarySelectionState
import eu.kanade.tachiyomi.presentation.library.LibraryUiState
import eu.kanade.tachiyomi.presentation.library.MangaDownloadState
import eu.kanade.tachiyomi.presentation.library.MangaItemUi
import eu.kanade.tachiyomi.ui.library.LibraryGridColumns
import eu.kanade.tachiyomi.ui.library.LibraryItem
import eu.kanade.tachiyomi.ui.library.LibraryPresenter
import eu.kanade.tachiyomi.ui.library.LibrarySort
import eu.kanade.tachiyomi.ui.library.LibrarySourceIconCache
import eu.kanade.tachiyomi.ui.library.search.QueryNode
import eu.kanade.tachiyomi.ui.library.search.matches
import eu.kanade.tachiyomi.util.isLocal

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
    showCategoryRefresh: Boolean = true,
    isIndexingDownloads: Boolean = false,
): LibraryUiState {
    val categories = presenter.categories
    val queryNode = query.takeIf { it.isNotBlank() }?.let { QueryNode.from(it) }
    val showSourceBadge = preferences.sourceBadge().get()
    val showDownloadBadge = preferences.downloadBadge().get()
    val showLocalBadge = preferences.localBadge().get()

    val resolvedByCategory =
        categories.map { category ->
            val catId = category.id ?: Int.MIN_VALUE
            presenter
                .getItemsForCategory(catId)
                .distinctBy { it.manga.id }
        }

    val itemsByCategory =
        resolvedByCategory.map { items ->
            items
                .filter { queryNode == null || queryNode.matches(it) }
                .mapNotNull { item ->
                    item.toUi(
                        context = context,
                        showSourceBadge = showSourceBadge,
                        showDownloadBadge = showDownloadBadge,
                        showLocalBadge = showLocalBadge,
                        sourceIconCache = sourceIconCache,
                    )
                }
        }

    val categoryUis =
        categories.mapIndexed { index, category ->
            val catId = category.id ?: Int.MIN_VALUE
            val items = resolvedByCategory[index]
            val visibleItems = itemsByCategory[index]
            val sortMode = category.sortingMode()
            val sortArrowDown =
                when (sortMode) {
                    null, LibrarySort.DragAndDrop, LibrarySort.Random -> null
                    else -> if (sortMode.hasInvertedSort) !category.isAscending() else category.isAscending()
                }
            CategoryUi(
                id = category.id,
                name = category.name,
                total = maxOf(presenter.getItemCountInCategories(catId), items.size),
                unread = items.sumOf { it.manga.unread },
                isHidden = category.isHidden,
                sortLabel = context.getString(category.sortRes()),
                sortArrowDown = sortArrowDown,
                isRandomSort = sortMode == LibrarySort.Random,
                isDynamic = category.isDynamic,
                isAlone = category.isAlone,
                isRefreshing = LibraryUpdateJob.categoryInQueue(category.id),
                isSelected =
                    selectionActive &&
                        visibleItems.isNotEmpty() &&
                        visibleItems.all { it.id in selectedIds },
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
        portraitColumns = preferences.portraitColumns().get(),
        landscapeColumns = preferences.landscapeColumns().get(),
        uniformGrid = uniformGrid,
        useStaggeredGrid =
            preferences.useStaggeredGrid().get() && !uniformGrid && displayMode != LibraryDisplayMode.LIST,
        outlineOnCovers = preferences.outlineOnCovers().get(),
        showCategoryNumberOfItems = preferences.categoryNumberOfItems().get(),
        useCategoryTabs = preferences.libraryCategoryTabs().get(),
        showCategoryHeaders = categories.size > 1 || categories.any { !it.isAlone || it.isDynamic },
        showCategoryRefresh = showCategoryRefresh,
        badgeConfig =
            LibraryBadgeConfig(
                unreadBadgeType = preferences.unreadBadgeType().get(),
                showDownloadBadge = showDownloadBadge,
                showLocalBadge = showLocalBadge,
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
        isIndexingDownloads = isIndexingDownloads,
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
    showDownloadBadge: Boolean,
    showLocalBadge: Boolean,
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

    val resolvedDownloadCount =
        LibraryGridColumns.resolveDownloadBadgeCount(
            isLocal = manga.isLocal(),
            downloadCount = downloadCount,
            showDownloadBadge = showDownloadBadge,
            showLocalBadge = showLocalBadge,
        )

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
        downloadCount = resolvedDownloadCount,
        downloadState =
            if (downloadCount > 0) {
                MangaDownloadState.DOWNLOADED
            } else {
                MangaDownloadState.NOT_DOWNLOADED
            },
    )
}
