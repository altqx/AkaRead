package eu.kanade.tachiyomi.ui.recents.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.data.download.DownloadQueueSort
import eu.kanade.tachiyomi.presentation.recents.DownloadUiState
import eu.kanade.tachiyomi.presentation.recents.RecentChapterUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsScreen
import eu.kanade.tachiyomi.presentation.recents.RecentsSectionUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsUiState
import eu.kanade.tachiyomi.presentation.recents.RecentsViewTab
import eu.kanade.tachiyomi.ui.recents.UpdatesFilterState

@Composable
fun RecentsComposeHost(
    state: RecentsUiState,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    nestedScrollConnection: NestedScrollConnection? = null,
    scrollToTopToken: Int,
    activeDownloadMenuKey: String? = null,
    onDismissDownloadMenu: () -> Unit = {},
    onStartDownloadNow: (RecentChapterUiState) -> Unit = {},
    onDeleteDownload: (RecentChapterUiState) -> Unit = {},
    onItemClick: (RecentChapterUiState) -> Unit,
    onItemLongClick: (RecentChapterUiState) -> Unit,
    onCoverClick: (RecentChapterUiState) -> Unit,
    onDownloadClick: (RecentChapterUiState) -> Unit,
    onRemoveHistoryClick: (RecentChapterUiState) -> Unit,
    onToggleExtraChapters: (RecentChapterUiState) -> Unit,
    onSubChapterClick: (RecentChapterUiState) -> Unit,
    onSubChapterLongClick: (RecentChapterUiState) -> Unit,
    onSectionFooterClick: (RecentsSectionUiState) -> Unit,
    onTabSelected: (RecentsViewTab) -> Unit,
    onRefresh: () -> Unit,
    onDismissDownloadsSheet: () -> Unit,
    onPauseDownloads: () -> Unit,
    onResumeDownloads: () -> Unit,
    onCancelDownload: (DownloadUiState) -> Unit,
    onDownloadItemClick: (DownloadUiState) -> Unit = {},
    onLoadMore: () -> Unit,
    onSwipeMarkRead: ((RecentChapterUiState) -> Unit)? = null,
    onClearQueueClick: (() -> Unit)? = null,
    onForceBypassClick: (() -> Unit)? = null,
    forceBypassEnabled: Boolean = false,
    onMoveDownloadToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveDownloadToBottom: ((DownloadUiState) -> Unit)? = null,
    onMoveSeriesToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveSeriesToBottom: ((DownloadUiState) -> Unit)? = null,
    onCancelSeries: ((DownloadUiState) -> Unit)? = null,
    onReorderDownloads: ((List<Long>) -> Unit)? = null,
    onSortDownloads: ((DownloadQueueSort) -> Unit)? = null,
    onDismissUpcomingSheet: () -> Unit = {},
    onUpcomingMangaClick: (Long) -> Unit = {},
    onUpdatesFilterClick: () -> Unit = {},
    onDismissUpdatesFilterSheet: () -> Unit = {},
    onUpdatesFilterChange: (UpdatesFilterState) -> Unit = {},
    onResetUpdatesFilters: () -> Unit = {},
) {
    val listState = rememberLazyListState()

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) to info.totalItemsCount
        }.collect { (index, count) ->
            if (count > 0 && index >= count - 6) {
                onLoadMore()
            }
        }
    }

    LaunchedEffect(scrollToTopToken) {
        if (scrollToTopToken > 0 && listState.layoutInfo.totalItemsCount > 0) {
            listState.animateScrollToItem(0)
        }
    }

    RecentsScreen(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        nestedScrollConnection = nestedScrollConnection,
        activeDownloadMenuKey = activeDownloadMenuKey,
        onDismissDownloadMenu = onDismissDownloadMenu,
        onStartDownloadNow = onStartDownloadNow,
        onDeleteDownload = onDeleteDownload,
        onItemClick = onItemClick,
        onItemLongClick = onItemLongClick,
        onCoverClick = onCoverClick,
        onDownloadClick = onDownloadClick,
        onRemoveHistoryClick = onRemoveHistoryClick,
        onToggleExtraChapters = onToggleExtraChapters,
        onSubChapterClick = onSubChapterClick,
        onSubChapterLongClick = onSubChapterLongClick,
        onSectionFooterClick = onSectionFooterClick,
        onTabSelected = onTabSelected,
        onRefresh = onRefresh,
        onDismissDownloadsSheet = onDismissDownloadsSheet,
        onPauseDownloads = onPauseDownloads,
        onResumeDownloads = onResumeDownloads,
        onCancelDownload = onCancelDownload,
        onDownloadItemClick = onDownloadItemClick,
        showTabs = false,
        listState = listState,
        onSwipeMarkRead = onSwipeMarkRead,
        onClearQueueClick = onClearQueueClick,
        onForceBypassClick = onForceBypassClick,
        forceBypassEnabled = forceBypassEnabled,
        onMoveDownloadToTop = onMoveDownloadToTop,
        onMoveDownloadToBottom = onMoveDownloadToBottom,
        onMoveSeriesToTop = onMoveSeriesToTop,
        onMoveSeriesToBottom = onMoveSeriesToBottom,
        onCancelSeries = onCancelSeries,
        onReorderDownloads = onReorderDownloads,
        onSortDownloads = onSortDownloads,
        onDismissUpcomingSheet = onDismissUpcomingSheet,
        onUpcomingMangaClick = onUpcomingMangaClick,
        onUpdatesFilterClick = onUpdatesFilterClick,
        onDismissUpdatesFilterSheet = onDismissUpdatesFilterSheet,
        onUpdatesFilterChange = onUpdatesFilterChange,
        onResetUpdatesFilters = onResetUpdatesFilters,
    )
}
