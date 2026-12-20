package app.akaread.ui.reader.chapter.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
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
import app.akaread.util.chapter.formatScheduledUnlock
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import eu.kanade.tachiyomi.source.model.SChapter
import java.util.Locale
import kotlin.time.Clock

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
    val now = remember(item.chapter.id, item.chapter.contentAccess) { Clock.System.now() }
    val contentAccess = item.chapter.contentAccess
    val isAccessLocked = contentAccess is SChapter.ContentAccess.Locked
    val isAccessUnlocked = contentAccess is SChapter.ContentAccess.Unlocked
    val scheduledLabel =
        (contentAccess as? SChapter.ContentAccess.Scheduled)
            ?.takeIf { it.unlockAt > now }
            ?.let { formatScheduledUnlock(context, it.unlockAt, now) }
    val languageTag = item.chapter.language?.trim()?.takeIf { it.isNotBlank() }
    val hasNote = !item.chapter.note.isNullOrBlank()
    val thumbnailModel = item.chapterThumbnailModel
    var thumbnailFailed by remember(thumbnailModel) { mutableStateOf(false) }
    val showThumbnail = thumbnailModel != null && !thumbnailFailed
    val thumbnailWidth =
        (42f * item.chapterThumbnailAspectRatio.coerceIn(0.67f, 2.0f)).dp.coerceIn(32.dp, 74.dp)
    val thumbnailAlpha =
        when {
            isCurrent -> 1f
            isRead || isAccessLocked -> 0.54f
            scheduledLabel != null -> 0.65f
            else -> 1f
        }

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
            isRead || isAccessLocked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            scheduledLabel != null -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
            item.bookmark -> accent
            else -> MaterialTheme.colorScheme.onSurface
        }
    val subtitleColor =
        when {
            isRead && !isCurrent -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            isAccessLocked && !isCurrent -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.54f)
            scheduledLabel != null && !isCurrent -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
            else -> MaterialTheme.colorScheme.onSurfaceVariant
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
            modifier =
                Modifier.padding(
                    start = if (showThumbnail) 10.dp else 16.dp,
                    top = if (showThumbnail) 8.dp else 12.dp,
                    bottom = if (showThumbnail) 8.dp else 12.dp,
                    end = 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showThumbnail) {
                val thumbShape = RoundedCornerShape(8.dp)
                AsyncImage(
                    model = thumbnailModel,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onState = { state ->
                        if (state is AsyncImagePainter.State.Error) {
                            thumbnailFailed = true
                        }
                    },
                    modifier =
                        Modifier
                            .size(width = thumbnailWidth, height = 42.dp)
                            .clip(thumbShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 0.5.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                shape = thumbShape,
                            ).alpha(thumbnailAlpha),
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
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
                    if (languageTag != null) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color =
                                MaterialTheme.colorScheme.secondaryContainer.copy(
                                    alpha = if (isRead && !isCurrent) 0.5f else 0.85f,
                                ),
                        ) {
                            Text(
                                text = languageTag.uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                color =
                                    MaterialTheme.colorScheme.onSecondaryContainer.copy(
                                        alpha = if (isRead && !isCurrent) 0.6f else 1f,
                                    ),
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                    if (isAccessUnlocked) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = stringResource(R.string.chapter_unlocked),
                            tint =
                                if (isRead && !isCurrent) {
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.54f)
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                            modifier = Modifier.size(14.dp),
                        )
                    } else if (isAccessLocked) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.chapter_locked),
                            tint = subtitleColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (item.chapter.hasMusic) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = stringResource(R.string.chapter_has_bgm),
                            tint =
                                if ((isRead || isAccessLocked) && !isCurrent) {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.54f)
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    if (hasNote) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = stringResource(R.string.chapter_note),
                            tint = subtitleColor,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (subtitle.isNotEmpty() || isCurrent || scheduledLabel != null) {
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
                            if (subtitle.isNotEmpty() || scheduledLabel != null) {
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
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (scheduledLabel != null) {
                            if (subtitle.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "•",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subtitleColor,
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = scheduledLabel,
                                tint = subtitleColor,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = scheduledLabel,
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
