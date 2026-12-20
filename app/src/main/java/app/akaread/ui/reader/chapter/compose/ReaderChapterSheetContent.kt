package app.akaread.ui.reader.chapter.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.ui.reader.chapter.ReaderChapterItem
import app.akaread.util.chapter.ChapterUtil
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName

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
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
    ) {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
        )
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(
                items = chapters,
                key = { index, item -> item.chapter.id ?: "$index-${item.chapter.url}" },
            ) { index, item ->
                ReaderChapterListItem(
                    item = item,
                    isFirst = index == 0,
                    isLast = index == chapters.lastIndex,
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderChapterListItem(
    item: ReaderChapterItem,
    isFirst: Boolean,
    isLast: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val isCurrent = item.isCurrent
    val isRead = item.chapter.read
    val title = item.preferredChapterName(context, item.manga, item.preferences)

    val statuses = mutableListOf<String>()
    ChapterUtil.relativeDate(item.chapter, context, item.preferences)?.let { statuses.add(it) }
    val totalPages = item.chapter.pages_left + item.chapter.last_page_read
    if (!isRead && item.chapter.last_page_read > 0 && totalPages > 0) {
        statuses.add(
            context.getString(
                R.string.page_x_of_y,
                item.chapter.last_page_read + 1,
                totalPages,
            ),
        )
    }
    item.scanlator?.takeIf { it.isNotBlank() }?.let { statuses.add(it) }
    val subtitle = statuses.joinToString(" • ")

    val cardShape =
        RoundedCornerShape(
            topStart = if (isFirst) 16.dp else 4.dp,
            topEnd = if (isFirst) 16.dp else 4.dp,
            bottomEnd = if (isLast) 16.dp else 4.dp,
            bottomStart = if (isLast) 16.dp else 4.dp,
        )
    val containerColor =
        when {
            isCurrent -> accent.copy(alpha = 0.14f)
            isDark -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> MaterialTheme.colorScheme.surfaceContainerLowest
        }
    val titleColor =
        when {
            isCurrent -> accent
            isRead -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            item.bookmark -> accent
            else -> MaterialTheme.colorScheme.onSurface
        }
    val subtitleColor =
        if (isRead && !isCurrent) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    val titleWeight =
        when {
            isCurrent -> FontWeight.SemiBold
            isRead -> FontWeight.Normal
            else -> FontWeight.Medium
        }
    val bookmarkColor =
        when {
            item.bookmark && isRead && !isCurrent -> accent.copy(alpha = 0.6f)
            item.bookmark -> accent
            isRead && !isCurrent -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        }

    Surface(
        shape = cardShape,
        color = containerColor,
        modifier =
            Modifier
                .padding(horizontal = 10.dp, vertical = 1.5.dp)
                .fillMaxWidth()
                .clip(cardShape)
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
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = titleWeight,
                            ),
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.chapter.hasMusic) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = stringResource(R.string.background_music),
                            tint = subtitleColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (subtitle.isNotEmpty() || isCurrent) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        if (isCurrent) {
                            Text(
                                text = stringResource(R.string.reading),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = accent,
                                maxLines = 1,
                            )
                            if (subtitle.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subtitleColor,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                        }
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = subtitleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier.size(40.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = accent,
                    )
                } else {
                    IconButton(
                        onClick = onBookmarkClick,
                        modifier = Modifier.size(40.dp),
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
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}
