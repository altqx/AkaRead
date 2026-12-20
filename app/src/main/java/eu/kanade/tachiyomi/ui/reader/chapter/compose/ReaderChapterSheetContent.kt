package eu.kanade.tachiyomi.ui.reader.chapter.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.reader.chapter.ReaderChapterItem
import eu.kanade.tachiyomi.util.chapter.ChapterUtil
import eu.kanade.tachiyomi.util.chapter.ChapterUtil.Companion.preferredChapterName

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReaderChapterSheetContent(
    chapters: List<ReaderChapterItem>,
    listState: LazyListState,
    loadingChapterId: Long,
    onChapterClick: (ReaderChapterItem, Int) -> Unit,
    onChapterLongClick: (ReaderChapterItem) -> Unit,
    onBookmarkClick: (ReaderChapterItem) -> Unit,
    modifier: Modifier = Modifier,
    currentItemFocusRequester: FocusRequester? = null,
    contentPadding: PaddingValues = WindowInsets.navigationBars.asPaddingValues(),
) {
    LazyColumn(
        state = listState,
        contentPadding = contentPadding,
        modifier = modifier.fillMaxSize(),
    ) {
        itemsIndexed(
            items = chapters,
            key = { index, item -> item.chapter.id ?: "$index-${item.chapter.url}" },
        ) { index, item ->
            ReaderChapterListItem(
                item = item,
                isLoading = loadingChapterId == item.chapter.id,
                onClick = { onChapterClick(item, index) },
                onLongClick = { onChapterLongClick(item) },
                onBookmarkClick = { onBookmarkClick(item) },
                focusRequester =
                    if (item.isCurrent) {
                        currentItemFocusRequester
                    } else {
                        null
                    },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderChapterListItem(
    item: ReaderChapterItem,
    isLoading: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val context = LocalContext.current
    val chapterColor = Color(ChapterUtil.chapterColor(context, item.chapter))
    val bookmarkColor = Color(ChapterUtil.bookmarkColor(context, item.chapter))
    val title = item.preferredChapterName(context, item.manga, item.preferences)
    val statuses = mutableListOf<String>()
    ChapterUtil.relativeDate(item.chapter)?.let { statuses.add(it) }
    item.scanlator?.takeIf { it.isNotBlank() }?.let { statuses.add(it) }
    val subtitle = statuses.joinToString(" • ")
    val fontWeight = if (item.isCurrent) FontWeight.Bold else FontWeight.Normal
    val fontStyle = if (item.isCurrent) FontStyle.Italic else FontStyle.Normal

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .then(
                    if (focusRequester != null) {
                        Modifier.focusRequester(focusRequester).focusable()
                    } else {
                        Modifier
                    },
                ).combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = fontWeight,
                fontStyle = fontStyle,
                color = chapterColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    color = chapterColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier =
                Modifier
                    .padding(end = 4.dp)
                    .size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(
                    onClick = onBookmarkClick,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter =
                            painterResource(
                                if (item.bookmark) {
                                    R.drawable.ic_bookmark_24dp
                                } else {
                                    R.drawable.ic_bookmark_border_24dp
                                },
                            ),
                        contentDescription =
                            stringResource(
                                if (item.bookmark) {
                                    R.string.bookmarked
                                } else {
                                    R.string.not_bookmarked
                                },
                            ),
                        tint = bookmarkColor,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}
