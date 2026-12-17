package eu.kanade.tachiyomi.ui.manga.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.presentation.manga.ChapterUiState
import eu.kanade.tachiyomi.presentation.manga.MangaDetailsScreen
import eu.kanade.tachiyomi.presentation.manga.MangaDetailsUiState

@Composable
fun MangaDetailsComposeHost(
    state: MangaDetailsUiState,
    listState: LazyListState,
    topPaddingPx: Int,
    bottomPaddingPx: Int,
    hingeStartPaddingPx: Int,
    backgroundArgb: Int?,
    onChapterClick: (ChapterUiState) -> Unit,
    onChapterDownloadClick: (ChapterUiState) -> Unit,
    onChapterLongClick: (ChapterUiState) -> Unit,
    onCoverClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onFavoriteLongClick: () -> Unit,
    onTrackClick: () -> Unit,
    onShareClick: () -> Unit,
    onEditClick: () -> Unit,
    onWebViewClick: () -> Unit,
    onStartReadingClick: () -> Unit,
    onChapterFilterClick: () -> Unit,
    onToggleDescription: () -> Unit,
    onTagClick: (String) -> Unit,
    onRefresh: () -> Unit,
    onScroll: (scrollOffsetPx: Float, collapsedProgress: Float, isColored: Boolean) -> Unit,
    onChapterSwipeMarkRead: ((ChapterUiState) -> Unit)? = null,
    onChapterSwipeBookmark: ((ChapterUiState) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val twentyDpPx = with(density) { 20.dp.toPx() }

    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val progress =
                if (index > 0) {
                    1f
                } else {
                    (offset - twentyDpPx).coerceIn(0f, 255f) / 255f
                }
            onScroll(offset.toFloat(), progress, index > 0 || offset > 0)
        }
    }

    val background = backgroundArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.background
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(background)
                .padding(
                    start = with(density) { hingeStartPaddingPx.toDp() },
                    top = with(density) { topPaddingPx.toDp() },
                    bottom = with(density) { bottomPaddingPx.toDp() },
                ),
    ) {
        MangaDetailsScreen(
            state = state,
            modifier = Modifier.fillMaxSize(),
            onChapterClick = onChapterClick,
            onChapterDownloadClick = onChapterDownloadClick,
            onChapterLongClick = onChapterLongClick,
            onCoverClick = onCoverClick,
            onFavoriteClick = onFavoriteClick,
            onFavoriteLongClick = onFavoriteLongClick,
            onTrackClick = onTrackClick,
            onShareClick = onShareClick,
            onEditClick = onEditClick,
            onWebViewClick = onWebViewClick,
            onStartReadingClick = onStartReadingClick,
            onChapterFilterClick = onChapterFilterClick,
            onToggleDescription = onToggleDescription,
            onTagClick = onTagClick,
            onRefresh = onRefresh,
            listState = listState,
            onChapterSwipeMarkRead = onChapterSwipeMarkRead,
            onChapterSwipeBookmark = onChapterSwipeBookmark,
        )
    }
}
