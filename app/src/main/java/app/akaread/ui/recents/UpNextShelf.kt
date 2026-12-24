package app.akaread.ui.recents

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.core.components.MangaCover
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols

@Composable
fun UpNextShelf(
    entries: List<UpNextEntry>,
    onEntryClick: (UpNextEntry) -> Unit,
    onSeriesClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) return
    val listState = rememberLazyListState()
    val snapFlingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.up_next_shelf_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .heightIn(min = 20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 8.dp, vertical = 1.dp),
            ) {
                Text(
                    text = entries.size.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LazyRow(
            state = listState,
            flingBehavior = snapFlingBehavior,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(entries, key = { "upnext-${it.seriesId}-${it.chapterId}" }) { entry ->
                UpNextCard(
                    entry = entry,
                    onClick = { onEntryClick(entry) },
                    onSeriesClick = { onSeriesClick(entry.seriesId) },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UpNextCard(
    entry: UpNextEntry,
    onClick: () -> Unit,
    onSeriesClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(18.dp)
    val badgeBg =
        when (entry.reason) {
            UpNextReason.MID_CHAPTER_RESUME -> MaterialTheme.colorScheme.primaryContainer
            UpNextReason.FRESH_DROP -> MaterialTheme.colorScheme.secondaryContainer
            UpNextReason.ACTIVE_BINGE -> MaterialTheme.colorScheme.tertiaryContainer
            UpNextReason.HIATUS_RETURN -> MaterialTheme.colorScheme.surfaceContainerHighest
        }
    val badgeFg =
        when (entry.reason) {
            UpNextReason.MID_CHAPTER_RESUME -> MaterialTheme.colorScheme.onPrimaryContainer
            UpNextReason.FRESH_DROP -> MaterialTheme.colorScheme.onSecondaryContainer
            UpNextReason.ACTIVE_BINGE -> MaterialTheme.colorScheme.onTertiaryContainer
            UpNextReason.HIATUS_RETURN -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val reasonLabel =
        when (entry.reason) {
            UpNextReason.MID_CHAPTER_RESUME -> stringResource(R.string.up_next_reason_resume)
            UpNextReason.FRESH_DROP -> stringResource(R.string.up_next_reason_fresh_drop)
            UpNextReason.ACTIVE_BINGE -> stringResource(R.string.up_next_reason_binge)
            UpNextReason.HIATUS_RETURN -> stringResource(R.string.up_next_reason_hiatus_return)
        }

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
        modifier =
            Modifier
                .width(256.dp)
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onSeriesClick,
                ),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MangaCover(
                model = entry.coverModel,
                contentDescription = entry.seriesTitle,
                modifier =
                    Modifier
                        .size(width = 56.dp, height = 80.dp)
                        .clip(RoundedCornerShape(12.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeBg)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = reasonLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = badgeFg,
                            maxLines = 1,
                        )
                    }
                    if (entry.unreadCount > 1) {
                        Text(
                            text = "+${entry.unreadCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                Text(
                    text = entry.seriesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatUpNextChapterSubtitle(entry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(0.dp))
            }
        }
    }
}

private val chapterNumberFormat =
    DecimalFormat("#.##", DecimalFormatSymbols().apply { decimalSeparator = '.' })

internal fun formatUpNextChapterSubtitle(entry: UpNextEntry): String {
    val chapterLabel =
        if (entry.chapterNumber >= 0f) {
            "Ch. ${chapterNumberFormat.format(entry.chapterNumber)}"
        } else {
            entry.chapterName.ifBlank { "Chapter" }
        }
    return if (entry.reason == UpNextReason.MID_CHAPTER_RESUME && entry.lastPageRead > 0) {
        val currentPage = entry.lastPageRead + 1
        if (entry.pagesLeft > 0) {
            val totalPages = entry.lastPageRead + entry.pagesLeft
            "$chapterLabel · p. $currentPage/$totalPages"
        } else {
            "$chapterLabel · p. $currentPage"
        }
    } else {
        chapterLabel
    }
}
