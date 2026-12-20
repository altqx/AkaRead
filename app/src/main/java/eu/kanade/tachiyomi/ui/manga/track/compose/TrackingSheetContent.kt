package eu.kanade.tachiyomi.ui.manga.track.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.ui.manga.track.TrackItem
import eu.kanade.tachiyomi.ui.manga.track.TrackingBottomSheet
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
    LazyColumn(
        modifier = modifier.fillMaxSize().navigationBarsPadding(),
        contentPadding = PaddingValues(top = 5.dp, bottom = 8.dp),
    ) {
        items(items = items, key = { item -> item.service.id }) { item ->
            TrackRow(
                item = item,
                progressing = item.service.id in progressingServiceIds,
                dateFormat = dateFormat,
                suggestedDateLabel = { type -> suggestedDateLabel(item, type) },
                onLogoClick = { onLogoClick(item) },
                onTitleClick = { onTitleClick(item) },
                onTitleLongClick = { onTitleLongClick(item) },
                onStatusClick = { onStatusClick(item) },
                onChaptersClick = { onChaptersClick(item) },
                onScoreClick = { onScoreClick(item) },
                onStartDateClick = { onStartDateClick(item) },
                onFinishDateClick = { onFinishDateClick(item) },
                onAddPrivatelyClick = { onAddPrivatelyClick(item) },
                onOverflowAction = { action -> onOverflowAction(item, action) },
                onDateEditClick = { type -> onDateEditClick(item, type) },
                onDateUseSuggestedClick = { type -> onDateUseSuggestedClick(item, type) },
                onDateRemoveClick = { type -> onDateRemoveClick(item, type) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    item: TrackItem,
    progressing: Boolean,
    dateFormat: DateFormat,
    suggestedDateLabel: (TrackingBottomSheet.ReadingDate) -> String?,
    onLogoClick: () -> Unit,
    onTitleClick: () -> Unit,
    onTitleLongClick: () -> Unit,
    onStatusClick: () -> Unit,
    onChaptersClick: () -> Unit,
    onScoreClick: () -> Unit,
    onStartDateClick: () -> Unit,
    onFinishDateClick: () -> Unit,
    onAddPrivatelyClick: () -> Unit,
    onOverflowAction: (TrackOverflowAction) -> Unit,
    onDateEditClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onDateUseSuggestedClick: (TrackingBottomSheet.ReadingDate) -> Unit,
    onDateRemoveClick: (TrackingBottomSheet.ReadingDate) -> Unit,
) {
    val track = item.track
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
            ) {
                Box(
                    modifier =
                        Modifier
                            .width(48.dp)
                            .fillMaxHeight()
                            .background(
                                Color(
                                    androidx.core.graphics.ColorUtils
                                        .setAlphaComponent(item.service.getLogoColor(), 255),
                                ),
                            ).clickable { onLogoClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (progressing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp).padding(4.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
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
                Column(modifier = Modifier.weight(1f)) {
                    if (track != null) {
                        TrackTitleRow(
                            item = item,
                            track = track,
                            onTitleClick = onTitleClick,
                            onTitleLongClick = onTitleLongClick,
                            onOverflowAction = onOverflowAction,
                        )
                    } else if (item.service.supportsPrivateTracking) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = onTitleClick,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(start = 16.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.add_tracking),
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Start,
                                )
                            }
                            Box(
                                modifier =
                                    Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .padding(vertical = 16.dp)
                                        .background(
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                                        ),
                            )
                            IconButton(onClick = onAddPrivatelyClick) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_add_tracking_private_24dp),
                                    contentDescription = stringResource(R.string.add_tracking_privately),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    } else {
                        TextButton(
                            onClick = onTitleClick,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(start = 16.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.add_tracking),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Start,
                            )
                        }
                    }
                }
            }
            if (track != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
                TrackSubInfo(
                    item = item,
                    track = track,
                    dateFormat = dateFormat,
                    suggestedDateLabel = suggestedDateLabel,
                    onStatusClick = onStatusClick,
                    onChaptersClick = onChaptersClick,
                    onScoreClick = onScoreClick,
                    onStartDateClick = onStartDateClick,
                    onFinishDateClick = onFinishDateClick,
                    onDateEditClick = onDateEditClick,
                    onDateUseSuggestedClick = onDateUseSuggestedClick,
                    onDateRemoveClick = onDateRemoveClick,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackTitleRow(
    item: TrackItem,
    track: Track,
    onTitleClick: () -> Unit,
    onTitleLongClick: () -> Unit,
    onOverflowAction: (TrackOverflowAction) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val showPrivateBadge = item.service.supportsPrivateTracking && track.private
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .combinedClickable(
                        onClick = onTitleClick,
                        onLongClick = onTitleLongClick,
                    ),
        ) {
            if (showPrivateBadge) {
                Icon(
                    painter = painterResource(R.drawable.ic_public_off_24dp),
                    contentDescription = stringResource(R.string.tracked_privately),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 4.dp)
                            .size(18.dp),
                )
            }
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (showPrivateBadge) 24.dp else 16.dp,
                            top = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp,
                        ),
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert_24dp),
                    contentDescription = stringResource(R.string.track_options),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.open_in_browser)) },
                    onClick = {
                        menuExpanded = false
                        onOverflowAction(TrackOverflowAction.OPEN_IN_BROWSER)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.copy_link)) },
                    onClick = {
                        menuExpanded = false
                        onOverflowAction(TrackOverflowAction.COPY_LINK)
                    },
                )
                if (item.service.supportsPrivateTracking) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (track.private) R.string.track_publicly else R.string.track_privately,
                                ),
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOverflowAction(TrackOverflowAction.TOGGLE_PRIVATE)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.remove)) },
                    onClick = {
                        menuExpanded = false
                        onOverflowAction(TrackOverflowAction.REMOVE)
                    },
                )
            }
        }
    }
}

@Composable
private fun TrackSubInfo(
    item: TrackItem,
    track: Track,
    dateFormat: DateFormat,
    suggestedDateLabel: (TrackingBottomSheet.ReadingDate) -> String?,
    onStatusClick: () -> Unit,
    onChaptersClick: () -> Unit,
    onScoreClick: () -> Unit,
    onStartDateClick: () -> Unit,
    onFinishDateClick: () -> Unit,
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
    val scoreText =
        if (track.score == 0f) {
            stringResource(R.string.score)
        } else {
            displayScore
        }
    val showStar = track.score == 0f || displayScore.toFloatOrNull() != null

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
        ) {
            TrackInfoCell(
                text = if (status.isEmpty()) stringResource(R.string.unknown_status) else status,
                enabled = status.isNotEmpty(),
                onClick = onStatusClick,
                modifier = Modifier.weight(1f),
            )
            VerticalTrackDivider()
            TrackInfoCell(
                text = chaptersText,
                enabled = true,
                onClick = onChaptersClick,
                modifier = Modifier.weight(1f),
            )
            if (supportsScoring) {
                VerticalTrackDivider()
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable { onScoreClick() }
                            .padding(horizontal = 6.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = scoreText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = trackInfoTextColor(track.score != 0f),
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                        )
                        if (showStar) {
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                painter = painterResource(R.drawable.ic_star_12dp),
                                contentDescription = null,
                                tint = trackInfoTextColor(track.score != 0f),
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                }
            }
        }
        if (item.service.supportsReadingDates) {
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f))
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
            ) {
                TrackDateCell(
                    text =
                        if (track.started_reading_date != 0L) {
                            dateFormat.format(track.started_reading_date)
                        } else {
                            stringResource(R.string.started_reading_date)
                        },
                    enabled = track.started_reading_date != 0L,
                    dateValue = track.started_reading_date,
                    suggestedLabel = suggestedDateLabel(TrackingBottomSheet.ReadingDate.Start),
                    onEditClick = { onDateEditClick(TrackingBottomSheet.ReadingDate.Start) },
                    onUseSuggestedClick = {
                        onDateUseSuggestedClick(TrackingBottomSheet.ReadingDate.Start)
                    },
                    onRemoveClick = { onDateRemoveClick(TrackingBottomSheet.ReadingDate.Start) },
                    modifier = Modifier.weight(1f),
                )
                VerticalTrackDivider()
                TrackDateCell(
                    text =
                        if (track.finished_reading_date != 0L) {
                            dateFormat.format(track.finished_reading_date)
                        } else {
                            stringResource(R.string.finished_reading_date)
                        },
                    enabled = track.finished_reading_date != 0L,
                    dateValue = track.finished_reading_date,
                    suggestedLabel = suggestedDateLabel(TrackingBottomSheet.ReadingDate.Finish),
                    onEditClick = { onDateEditClick(TrackingBottomSheet.ReadingDate.Finish) },
                    onUseSuggestedClick = {
                        onDateUseSuggestedClick(TrackingBottomSheet.ReadingDate.Finish)
                    },
                    onRemoveClick = { onDateRemoveClick(TrackingBottomSheet.ReadingDate.Finish) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun trackInfoTextColor(enabled: Boolean): Color =
    if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }

@Composable
private fun VerticalTrackDivider() {
    Box(
        modifier =
            Modifier
                .width(1.dp)
                .fillMaxHeight()
                .padding(vertical = 10.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f)),
    )
}

@Composable
private fun TrackInfoCell(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .clickable { onClick() }
                .padding(horizontal = 6.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = trackInfoTextColor(enabled),
            maxLines = 2,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TrackDateCell(
    text: String,
    enabled: Boolean,
    dateValue: Long,
    suggestedLabel: String?,
    onEditClick: () -> Unit,
    onUseSuggestedClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = trackInfoTextColor(enabled),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (dateValue <= 0L) {
                            onEditClick()
                        } else {
                            menuExpanded = true
                        }
                    }.padding(16.dp),
        )
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.edit)) },
                onClick = {
                    menuExpanded = false
                    onEditClick()
                },
            )
            if (suggestedLabel != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(R.string.use_suggested_date) + ": " + suggestedLabel,
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onUseSuggestedClick()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove)) },
                onClick = {
                    menuExpanded = false
                    onRemoveClick()
                },
            )
        }
    }
}

@Composable
fun TrackingSearchResultsContent(
    results: List<TrackSearch>,
    supportsPrivateTracking: Boolean,
    selectedTrackingUrl: String?,
    onResultClick: (TrackSearch) -> Unit,
    onLinkClick: (TrackSearch) -> Unit,
    onAddPrivatelyClick: (TrackSearch) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        contentPadding = PaddingValues(vertical = 4.dp),
    ) {
        itemsIndexed(
            items = results,
            key = { index, result -> "${result.tracking_url}_$index" },
        ) { index, result ->
            if (index > 0) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            TrackSearchResultRow(
                result = result,
                supportsPrivateTracking = supportsPrivateTracking,
                selected = result.tracking_url == selectedTrackingUrl,
                onClick = { onResultClick(result) },
                onLinkClick = { onLinkClick(result) },
                onAddPrivatelyClick = { onAddPrivatelyClick(result) },
            )
        }
    }
}

@Composable
private fun TrackSearchResultRow(
    result: TrackSearch,
    supportsPrivateTracking: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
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
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onClick() },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                if (result.cover_url.isNotEmpty()) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = stringResource(R.string.cover_of_image),
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .padding(start = 16.dp, top = 8.dp)
                                .size(width = 75.dp, height = 100.dp)
                                .clip(RoundedCornerShape(5.dp)),
                    )
                } else {
                    Spacer(
                        modifier =
                            Modifier
                                .padding(start = 16.dp, top = 8.dp)
                                .size(width = 75.dp, height = 100.dp),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = 8.dp, top = 8.dp, end = 8.dp),
                ) {
                    Text(
                        text = result.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (result.publishing_type.isNotBlank()) {
                        Row {
                            Text(
                                text = stringResource(R.string.type),
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Text(
                                text = result.publishing_type.titlecaseLabel(),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    if (result.start_date.isNotBlank()) {
                        Row {
                            Text(
                                text = stringResource(R.string.started),
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Text(
                                text = result.start_date,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    if (result.publishing_status.isNotBlank()) {
                        Row {
                            Text(
                                text = stringResource(R.string.status),
                                style = MaterialTheme.typography.titleMedium,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            Text(
                                text = result.publishing_status.titlecaseLabel(),
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
                Column {
                    IconButton(onClick = onLinkClick) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new_24dp),
                            contentDescription = stringResource(R.string.open_in_browser),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (supportsPrivateTracking) {
                        IconButton(onClick = onAddPrivatelyClick) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add_tracking_private_24dp),
                                contentDescription = stringResource(R.string.add_tracking_privately),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            if (result.summary.isNotBlank()) {
                Text(
                    text = result.summary,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 8.dp),
                )
            }
        }
        if (selected) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle_24dp),
                contentDescription = stringResource(R.string.selection),
                tint = MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 20.dp, top = 12.dp)
                        .size(20.dp),
            )
        }
    }
}

private fun String.titlecaseLabel(): String =
    replaceFirstChar {
        if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
    }
