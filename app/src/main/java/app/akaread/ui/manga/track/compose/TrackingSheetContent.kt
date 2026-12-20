package app.akaread.ui.manga.track.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import app.akaread.R
import app.akaread.data.database.models.Track
import app.akaread.data.track.model.TrackSearch
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuDivider
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetHeader
import app.akaread.ui.manga.track.TrackItem
import app.akaread.ui.manga.track.TrackingBottomSheet
import java.text.DateFormat
import java.util.Locale

enum class TrackOverflowAction {
    OPEN_IN_BROWSER,
    COPY_LINK,
    TOGGLE_PRIVATE,
    REMOVE,
}

@Composable
fun TrackingSheetListContent(
    items: List<TrackItem>,
    progressingServiceIds: Set<Int>,
    dateFormat: DateFormat,
    suggestedDateLabel: (TrackItem, TrackingBottomSheet.ReadingDate) -> String?,
    onLogoClick: (TrackItem) -> Unit,
    onTitleClick: (TrackItem) -> Unit,
    onTitleLongClick: (TrackItem) -> Unit,
    onStatusClick: (TrackItem) -> Unit,
    onChaptersClick: (TrackItem) -> Unit,
    onScoreClick: (TrackItem) -> Unit,
    onStartDateClick: (TrackItem) -> Unit,
    onFinishDateClick: (TrackItem) -> Unit,
    onAddPrivatelyClick: (TrackItem) -> Unit,
    onOverflowAction: (TrackItem, TrackOverflowAction) -> Unit,
    onDateEditClick: (TrackItem, TrackingBottomSheet.ReadingDate) -> Unit,
    onDateUseSuggestedClick: (TrackItem, TrackingBottomSheet.ReadingDate) -> Unit,
    onDateRemoveClick: (TrackItem, TrackingBottomSheet.ReadingDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    Column(modifier = modifier.fillMaxSize()) {
        SheetDragHandle()
        SheetHeader(title = stringResource(R.string.tracking))
        if (listState.canScrollBackward) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .navigationBarsPadding(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(items = items, key = { item -> item.service.id }) { item ->
                if (item.track != null) {
                    TrackedServiceCard(
                        item = item,
                        track = item.track,
                        progressing = item.service.id in progressingServiceIds,
                        dateFormat = dateFormat,
                        suggestedDateLabel = { type -> suggestedDateLabel(item, type) },
                        onLogoClick = { onLogoClick(item) },
                        onTitleClick = { onTitleClick(item) },
                        onTitleLongClick = { onTitleLongClick(item) },
                        onStatusClick = { onStatusClick(item) },
                        onChaptersClick = { onChaptersClick(item) },
                        onScoreClick = { onScoreClick(item) },
                        onOverflowAction = { action -> onOverflowAction(item, action) },
                        onDateEditClick = { type -> onDateEditClick(item, type) },
                        onDateUseSuggestedClick = { type -> onDateUseSuggestedClick(item, type) },
                        onDateRemoveClick = { type -> onDateRemoveClick(item, type) },
                    )
                } else {
                    UntrackedServiceRow(
                        item = item,
                        progressing = item.service.id in progressingServiceIds,
                        onLogoClick = { onLogoClick(item) },
                        onAddClick = { onTitleClick(item) },
                        onAddPrivatelyClick = { onAddPrivatelyClick(item) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TrackerLogoBadge(
    item: TrackItem,
    progressing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val logoColor =
        remember(item.service.id) {
            Color(ColorUtils.setAlphaComponent(item.service.getLogoColor(), 255))
        }
    Box(
        modifier =
            modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(logoColor)
                .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (progressing) {
            LoadingIndicator(
                modifier = Modifier.size(32.dp),
                color = Color.White,
            )
        } else {
            Icon(
                painter = painterResource(item.service.getLogo()),
                contentDescription = stringResource(item.service.nameRes()),
                tint = Color.Unspecified,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun UntrackedServiceRow(
    item: TrackItem,
    progressing: Boolean,
    onLogoClick: () -> Unit,
    onAddClick: () -> Unit,
    onAddPrivatelyClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackerLogoBadge(
                item = item,
                progressing = progressing,
                onClick = onLogoClick,
            )
            Text(
                text = stringResource(item.service.nameRes()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.service.supportsPrivateTracking) {
                    FilledTonalIconButton(
                        onClick = onAddPrivatelyClick,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add_tracking_private_24dp),
                            contentDescription = stringResource(R.string.add_tracking_privately),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Text(
                        text = stringResource(R.string.add_tracking),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackedServiceCard(
    item: TrackItem,
    track: Track,
    progressing: Boolean,
    dateFormat: DateFormat,
    suggestedDateLabel: (TrackingBottomSheet.ReadingDate) -> String?,
    onLogoClick: () -> Unit,
    onTitleClick: () -> Unit,
    onTitleLongClick: () -> Unit,
    onStatusClick: () -> Unit,
    onChaptersClick: () -> Unit,
    onScoreClick: () -> Unit,
    onOverflowAction: (TrackOverflowAction) -> Unit,
    onDateEditClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onDateUseSuggestedClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onDateRemoveClick: (TrackingBottomSheet.ReadingDate) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val showPrivateBadge = item.service.supportsPrivateTracking && track.private

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackerLogoBadge(
                    item = item,
                    progressing = progressing,
                    onClick = onLogoClick,
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .combinedClickable(
                                onClick = onTitleClick,
                                onLongClick = onTitleLongClick,
                            ).padding(horizontal = 10.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(item.service.nameRes()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (showPrivateBadge) {
                            Icon(
                                painter = painterResource(R.drawable.ic_public_off_24dp),
                                contentDescription = stringResource(R.string.tracked_privately),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalIconButton(
                        onClick = { onOverflowAction(TrackOverflowAction.OPEN_IN_BROWSER) },
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new_24dp),
                            contentDescription = stringResource(R.string.open_in_browser),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { onOverflowAction(TrackOverflowAction.REMOVE) },
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = stringResource(R.string.remove),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_more_vert_24dp),
                                contentDescription = stringResource(R.string.track_options),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        AkaDropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            AkaDropdownMenuItem(
                                text = stringResource(R.string.open_in_browser),
                                onClick = {
                                    menuExpanded = false
                                    onOverflowAction(TrackOverflowAction.OPEN_IN_BROWSER)
                                },
                            )
                            AkaDropdownMenuItem(
                                text = stringResource(R.string.copy_link),
                                onClick = {
                                    menuExpanded = false
                                    onOverflowAction(TrackOverflowAction.COPY_LINK)
                                },
                            )
                            if (item.service.supportsPrivateTracking) {
                                AkaDropdownMenuItem(
                                    text =
                                        stringResource(
                                            if (track.private) R.string.track_publicly else R.string.track_privately,
                                        ),
                                    onClick = {
                                        menuExpanded = false
                                        onOverflowAction(TrackOverflowAction.TOGGLE_PRIVATE)
                                    },
                                )
                            }
                            AkaDropdownMenuDivider()
                            AkaDropdownMenuItem(
                                text = stringResource(R.string.remove),
                                destructive = true,
                                onClick = {
                                    menuExpanded = false
                                    onOverflowAction(TrackOverflowAction.REMOVE)
                                },
                            )
                        }
                    }
                }
            }
            TrackStatGrid(
                item = item,
                track = track,
                dateFormat = dateFormat,
                suggestedDateLabel = suggestedDateLabel,
                onStatusClick = onStatusClick,
                onChaptersClick = onChaptersClick,
                onScoreClick = onScoreClick,
                onDateEditClick = onDateEditClick,
                onDateUseSuggestedClick = onDateUseSuggestedClick,
                onDateRemoveClick = onDateRemoveClick,
            )
        }
    }
}

@Composable
private fun TrackStatGrid(
    item: TrackItem,
    track: Track,
    dateFormat: DateFormat,
    suggestedDateLabel: (TrackingBottomSheet.ReadingDate) -> String?,
    onStatusClick: () -> Unit,
    onChaptersClick: () -> Unit,
    onScoreClick: () -> Unit,
    onDateEditClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onDateUseSuggestedClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onDateRemoveClick: (TrackingBottomSheet.ReadingDate) -> Unit,
) {
    val status = item.service.getStatus(track.status)
    val chaptersText =
        when {
            track.total_chapters > 0 && track.last_chapter_read.toInt() == track.total_chapters ->
                stringResource(R.string.all_chapters_read)
            track.total_chapters > 0 ->
                stringResource(
                    R.string.chapter_x_of_y,
                    track.last_chapter_read.toInt(),
                    track.total_chapters,
                )
            track.last_chapter_read > 0 ->
                stringResource(R.string.chapter_, track.last_chapter_read.toInt().toString())
            else -> stringResource(R.string.not_started)
        }
    val supportsScoring = item.service.getScoreList().isNotEmpty()
    val displayScore = item.service.displayScore(track)
    val scoreSet = track.score != 0f
    val scoreText = if (scoreSet) displayScore else "—"
    val showStar = scoreSet && displayScore.toFloatOrNull() != null
    val supportsDates = item.service.supportsReadingDates

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TrackStatTile(
                caption = stringResource(R.string.status),
                value = status.ifEmpty { stringResource(R.string.unknown_status) },
                enabled = status.isNotEmpty(),
                onClick = onStatusClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            TrackStatTile(
                caption = stringResource(R.string.chapters),
                value = chaptersText,
                enabled = true,
                onClick = onChaptersClick,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        if (supportsScoring || supportsDates) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (supportsScoring) {
                    TrackScoreTile(
                        caption = stringResource(R.string.score),
                        value = scoreText,
                        enabled = scoreSet,
                        showStar = showStar,
                        onClick = onScoreClick,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (supportsDates) {
                    if (supportsScoring) {
                        TrackCombinedDatesTile(
                            startDate = track.started_reading_date,
                            finishDate = track.finished_reading_date,
                            dateFormat = dateFormat,
                            suggestedStartLabel = suggestedDateLabel(TrackingBottomSheet.ReadingDate.Start),
                            suggestedFinishLabel = suggestedDateLabel(TrackingBottomSheet.ReadingDate.Finish),
                            onEditClick = onDateEditClick,
                            onUseSuggestedClick = onDateUseSuggestedClick,
                            onRemoveClick = onDateRemoveClick,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    } else {
                        TrackSingleDateTile(
                            caption = stringResource(R.string.started_reading_date),
                            dateValue = track.started_reading_date,
                            dateFormat = dateFormat,
                            suggestedLabel = suggestedDateLabel(TrackingBottomSheet.ReadingDate.Start),
                            onEditClick = { onDateEditClick(TrackingBottomSheet.ReadingDate.Start) },
                            onUseSuggestedClick = { onDateUseSuggestedClick(TrackingBottomSheet.ReadingDate.Start) },
                            onRemoveClick = { onDateRemoveClick(TrackingBottomSheet.ReadingDate.Start) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        TrackSingleDateTile(
                            caption = stringResource(R.string.finished_reading_date),
                            dateValue = track.finished_reading_date,
                            dateFormat = dateFormat,
                            suggestedLabel = suggestedDateLabel(TrackingBottomSheet.ReadingDate.Finish),
                            onEditClick = { onDateEditClick(TrackingBottomSheet.ReadingDate.Finish) },
                            onUseSuggestedClick = { onDateUseSuggestedClick(TrackingBottomSheet.ReadingDate.Finish) },
                            onRemoveClick = { onDateRemoveClick(TrackingBottomSheet.ReadingDate.Finish) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackStatTile(
    caption: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onClick,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = trackValueColor(enabled),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TrackScoreTile(
    caption: String,
    value: String,
    enabled: Boolean,
    showStar: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        onClick = onClick,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = trackValueColor(enabled),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (showStar) {
                    Icon(
                        painter = painterResource(R.drawable.ic_star_12dp),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackCombinedDatesTile(
    startDate: Long,
    finishDate: Long,
    dateFormat: DateFormat,
    suggestedStartLabel: String?,
    suggestedFinishLabel: String?,
    onEditClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onUseSuggestedClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onRemoveClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            TrackDateLine(
                caption = stringResource(R.string.started_reading_date),
                dateValue = startDate,
                dateFormat = dateFormat,
                suggestedLabel = suggestedStartLabel,
                onEditClick = { onEditClick(TrackingBottomSheet.ReadingDate.Start) },
                onUseSuggestedClick = { onUseSuggestedClick(TrackingBottomSheet.ReadingDate.Start) },
                onRemoveClick = { onRemoveClick(TrackingBottomSheet.ReadingDate.Start) },
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            )
            TrackDateLine(
                caption = stringResource(R.string.finished_reading_date),
                dateValue = finishDate,
                dateFormat = dateFormat,
                suggestedLabel = suggestedFinishLabel,
                onEditClick = { onEditClick(TrackingBottomSheet.ReadingDate.Finish) },
                onUseSuggestedClick = { onUseSuggestedClick(TrackingBottomSheet.ReadingDate.Finish) },
                onRemoveClick = { onRemoveClick(TrackingBottomSheet.ReadingDate.Finish) },
            )
        }
    }
}

@Composable
private fun TrackDateLine(
    caption: String,
    dateValue: Long,
    dateFormat: DateFormat,
    suggestedLabel: String?,
    onEditClick: () -> Unit,
    onUseSuggestedClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasDate = dateValue > 0L
    val valueText = if (hasDate) dateFormat.format(dateValue) else "—"
    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        if (hasDate) {
                            menuExpanded = true
                        } else {
                            onEditClick()
                        }
                    }.padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = trackValueColor(hasDate),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TrackDateDropdownMenu(
            expanded = menuExpanded,
            suggestedLabel = suggestedLabel,
            onDismiss = { menuExpanded = false },
            onEditClick = onEditClick,
            onUseSuggestedClick = onUseSuggestedClick,
            onRemoveClick = onRemoveClick,
        )
    }
}

@Composable
private fun TrackSingleDateTile(
    caption: String,
    dateValue: Long,
    dateFormat: DateFormat,
    suggestedLabel: String?,
    onEditClick: () -> Unit,
    onUseSuggestedClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasDate = dateValue > 0L
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            onClick = {
                if (hasDate) {
                    menuExpanded = true
                } else {
                    onEditClick()
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (hasDate) dateFormat.format(dateValue) else "—",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = trackValueColor(hasDate),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TrackDateDropdownMenu(
            expanded = menuExpanded,
            suggestedLabel = suggestedLabel,
            onDismiss = { menuExpanded = false },
            onEditClick = onEditClick,
            onUseSuggestedClick = onUseSuggestedClick,
            onRemoveClick = onRemoveClick,
        )
    }
}

@Composable
private fun TrackDateDropdownMenu(
    expanded: Boolean,
    suggestedLabel: String?,
    onDismiss: () -> Unit,
    onEditClick: () -> Unit,
    onUseSuggestedClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    AkaDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        AkaDropdownMenuItem(
            text = stringResource(R.string.edit),
            onClick = {
                onDismiss()
                onEditClick()
            },
        )
        if (suggestedLabel != null) {
            AkaDropdownMenuItem(
                text = stringResource(R.string.use_suggested_date) + ": " + suggestedLabel,
                onClick = {
                    onDismiss()
                    onUseSuggestedClick()
                },
            )
        }
        AkaDropdownMenuDivider()
        AkaDropdownMenuItem(
            text = stringResource(R.string.remove),
            destructive = true,
            onClick = {
                onDismiss()
                onRemoveClick()
            },
        )
    }
}

@Composable
private fun trackValueColor(enabled: Boolean): Color =
    if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    }

@Composable
fun TrackingSearchResultsContent(
    results: List<TrackSearch>,
    supportsPrivateTracking: Boolean,
    selectedTrackingUrl: String?,
    onResultClick: (TrackSearch) -> Unit,
    onResultLongClick: (TrackSearch) -> Unit,
    onLinkClick: (TrackSearch) -> Unit,
    onAddPrivatelyClick: (TrackSearch) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(
            items = results,
            key = { index, result -> "${result.tracking_url}_$index" },
        ) { _, result ->
            TrackSearchResultRow(
                result = result,
                supportsPrivateTracking = supportsPrivateTracking,
                selected = result.tracking_url == selectedTrackingUrl,
                onClick = { onResultClick(result) },
                onLongClick = { onResultLongClick(result) },
                onLinkClick = { onLinkClick(result) },
                onAddPrivatelyClick = { onAddPrivatelyClick(result) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TrackSearchResultRow(
    result: TrackSearch,
    supportsPrivateTracking: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLinkClick: () -> Unit,
    onAddPrivatelyClick: () -> Unit,
) {
    val context = LocalContext.current
    val coverRequest =
        remember(result.cover_url) {
            ImageRequest
                .Builder(context)
                .data(result.cover_url)
                .allowHardware(false)
                .build()
        }

    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color =
            if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        border =
            if (selected) {
                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
            } else {
                null
            },
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(width = 56.dp, height = 80.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    if (result.cover_url.isNotEmpty()) {
                        AsyncImage(
                            model = coverRequest,
                            contentDescription = stringResource(R.string.cover_of_image),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (selected) {
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check_circle_24dp),
                                contentDescription = stringResource(R.string.selection),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = result.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaPills =
                        listOfNotNull(
                            result.publishing_type.takeIf { it.isNotBlank() }?.titlecaseLabel(),
                            result.publishing_status.takeIf { it.isNotBlank() }?.titlecaseLabel(),
                            result.start_date.takeIf { it.isNotBlank() },
                        )
                    if (metaPills.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            metaPills.forEach { label ->
                                SearchResultMetaPill(text = label)
                            }
                        }
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FilledTonalIconButton(
                        onClick = onLinkClick,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new_24dp),
                            contentDescription = stringResource(R.string.open_in_browser),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    if (supportsPrivateTracking) {
                        FilledTonalIconButton(
                            onClick = onAddPrivatelyClick,
                            colors =
                                IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add_tracking_private_24dp),
                                contentDescription = stringResource(R.string.add_tracking_privately),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
            if (result.summary.isNotBlank()) {
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SearchResultMetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

private fun String.titlecaseLabel(): String =
    replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }
