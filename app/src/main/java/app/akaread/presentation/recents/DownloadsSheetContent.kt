package app.akaread.presentation.recents

import android.content.res.Configuration
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.download.DownloadQueueSort
import app.akaread.data.download.DownloadSourceGroup
import app.akaread.data.download.groupDownloadsBySource
import app.akaread.data.download.reorderItemWithinSource
import app.akaread.data.download.reorderSourceSections
import app.akaread.presentation.core.components.IndexingDownloadsBanner
import app.akaread.presentation.manga.ChapterDownloadUiState
import app.akaread.util.compose.AppComposeTheme
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import sh.calvin.reorderable.rememberScroller

@Composable
fun DownloadsSheetContent(
    downloads: List<DownloadUiState>,
    modifier: Modifier = Modifier,
    isPaused: Boolean = false,
    onPauseClick: () -> Unit = {},
    onResumeClick: () -> Unit = {},
    onCancelDownload: (DownloadUiState) -> Unit = {},
    onCancelSeries: ((DownloadUiState) -> Unit)? = null,
    onDownloadClick: (DownloadUiState) -> Unit = {},
    emptyText: String? = null,
    onClearQueueClick: (() -> Unit)? = null,
    onForceBypassClick: (() -> Unit)? = null,
    forceBypassEnabled: Boolean = false,
    onMoveToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveToBottom: ((DownloadUiState) -> Unit)? = null,
    onMoveSeriesToTop: ((DownloadUiState) -> Unit)? = null,
    onMoveSeriesToBottom: ((DownloadUiState) -> Unit)? = null,
    onReorder: ((List<Long>) -> Unit)? = null,
    onSort: ((DownloadQueueSort) -> Unit)? = null,
    isIndexingDownloads: Boolean = false,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var headerMenuExpanded by remember { mutableStateOf(false) }
    val showSortButton = onSort != null && downloads.isNotEmpty()
    val showClearQueue = onClearQueueClick != null && downloads.isNotEmpty()
    val showHeaderMenu = showClearQueue || onForceBypassClick != null

    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.download_queue),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (downloads.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier
                                .heightIn(min = 24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = downloads.size.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (downloads.isNotEmpty()) {
                FilledTonalButton(
                    onClick = if (isPaused) onResumeClick else onPauseClick,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    colors =
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor =
                                if (isPaused) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.secondaryContainer
                                },
                            contentColor =
                                if (isPaused) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                        ),
                    modifier = Modifier.height(38.dp),
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (isPaused) R.string.resume else R.string.pause),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }

            if (showSortButton) {
                Box {
                    FilledTonalIconButton(
                        onClick = { sortMenuExpanded = true },
                        shape = CircleShape,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.sort),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DownloadQueueSortMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        onSelectSort = { sort ->
                            sortMenuExpanded = false
                            onSort?.invoke(sort)
                        },
                    )
                }
            }

            if (showHeaderMenu) {
                Box {
                    FilledTonalIconButton(
                        onClick = { headerMenuExpanded = true },
                        shape = CircleShape,
                        colors =
                            IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.options),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = headerMenuExpanded,
                        onDismissRequest = { headerMenuExpanded = false },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (onForceBypassClick != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.toggle_force_bypass_cloudflare)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Cloud,
                                        contentDescription = null,
                                        tint =
                                            if (forceBypassEnabled) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                    )
                                },
                                trailingIcon =
                                    if (forceBypassEnabled) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                onClick = {
                                    headerMenuExpanded = false
                                    onForceBypassClick()
                                },
                            )
                        }
                        if (showClearQueue && onClearQueueClick != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.cancel_all),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    headerMenuExpanded = false
                                    onClearQueueClick()
                                },
                            )
                        }
                    }
                }
            }
        }

        IndexingDownloadsBanner(visible = isIndexingDownloads)

        if (downloads.isEmpty()) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(28.dp),
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = emptyText ?: stringResource(R.string.nothing_is_downloading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            DownloadQueueSectionList(
                downloads = downloads,
                onCancelDownload = onCancelDownload,
                onCancelSeries = onCancelSeries,
                onDownloadClick = onDownloadClick,
                onMoveToTop = onMoveToTop,
                onMoveToBottom = onMoveToBottom,
                onMoveSeriesToTop = onMoveSeriesToTop,
                onMoveSeriesToBottom = onMoveSeriesToBottom,
                onReorder = onReorder,
            )
        }
    }
}

@Composable
private fun DownloadQueueSortMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onSelectSort: (DownloadQueueSort) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(
            text = stringResource(R.string.by_upload_date),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.newest)) },
            onClick = { onSelectSort(DownloadQueueSort.UploadDateNewest) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.oldest)) },
            onClick = { onSelectSort(DownloadQueueSort.UploadDateOldest) },
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        )
        Text(
            text = stringResource(R.string.by_chapter_number),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.ascending)) },
            onClick = { onSelectSort(DownloadQueueSort.ChapterNumberAscending) },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.descending)) },
            onClick = { onSelectSort(DownloadQueueSort.ChapterNumberDescending) },
        )
    }
}

@Composable
private fun DownloadQueueSectionList(
    downloads: List<DownloadUiState>,
    onCancelDownload: (DownloadUiState) -> Unit,
    onCancelSeries: ((DownloadUiState) -> Unit)?,
    onDownloadClick: (DownloadUiState) -> Unit,
    onMoveToTop: ((DownloadUiState) -> Unit)?,
    onMoveToBottom: ((DownloadUiState) -> Unit)?,
    onMoveSeriesToTop: ((DownloadUiState) -> Unit)?,
    onMoveSeriesToBottom: ((DownloadUiState) -> Unit)?,
    onReorder: ((List<Long>) -> Unit)?,
) {
    val haptic = LocalHapticFeedback.current
    val lazyListState = rememberLazyListState()
    val listContentPadding = remember { PaddingValues(bottom = 16.dp) }
    val sourceGroups =
        remember(downloads) {
            groupDownloadsBySource(
                items = downloads,
                sourceId = { it.sourceId },
                sourceName = { it.sourceName },
            )
        }
    val sectionsState = remember { sourceGroups.toMutableStateList() }
    var isSectionDragging by remember { mutableStateOf(false) }
    var draggingSectionId by remember { mutableStateOf<Long?>(null) }
    var lastDraggedKey by remember { mutableStateOf<String?>(null) }
    val listCoordinates = remember { CoordinatesHolder() }
    val draggingSection by rememberUpdatedState(sectionsState.find { it.sourceId == draggingSectionId })
    val sectionScrollState =
        remember(lazyListState) {
            LimitedScrollableState(lazyListState) { pixels ->
                draggingSection?.let { lazyListState.limitScrollToSection(it, pixels) } ?: pixels
            }
        }
    val reorderableState =
        rememberReorderableLazyListState(
            lazyListState = lazyListState,
            scrollThresholdPadding = listContentPadding,
            scroller =
                rememberScroller(
                    scrollableState = sectionScrollState,
                    pixelAmountProvider = { lazyListState.layoutInfo.viewportSize.height * 0.05f },
                ),
        ) { from, to ->
            val fromKey = from.key as String
            val toKey = to.key as String
            val updated =
                when {
                    fromKey.startsWith(SECTION_KEY) && toKey.startsWith(SECTION_KEY) -> {
                        val fromId = fromKey.removePrefix(SECTION_KEY).toLongOrNull() ?: return@rememberReorderableLazyListState
                        val toId = toKey.removePrefix(SECTION_KEY).toLongOrNull() ?: return@rememberReorderableLazyListState
                        reorderSourceSections(sectionsState, fromId, toId)
                    }
                    fromKey.startsWith(DOWNLOAD_KEY) && toKey.startsWith(DOWNLOAD_KEY) -> {
                        val fromId = fromKey.removePrefix(DOWNLOAD_KEY).toLongOrNull() ?: return@rememberReorderableLazyListState
                        val toId = toKey.removePrefix(DOWNLOAD_KEY).toLongOrNull() ?: return@rememberReorderableLazyListState
                        reorderItemWithinSource(sectionsState, fromId, toId) { it.id }
                    }
                    else -> return@rememberReorderableLazyListState
                }
            if (updated !== sectionsState) {
                sectionsState.clear()
                sectionsState.addAll(updated)
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }

    LaunchedEffect(sourceGroups) {
        if (!reorderableState.isAnyItemDragging) {
            sectionsState.clear()
            sectionsState.addAll(sourceGroups)
        }
    }

    val currentOnReorder by rememberUpdatedState(onReorder)
    val onDragStopped: () -> Unit = {
        isSectionDragging = false
        draggingSectionId = null
        currentOnReorder?.invoke(sectionsState.flatMap { section -> section.items.map { it.id } })
    }
    val dragEnabled = onReorder != null
    val canDragSections = dragEnabled && sectionsState.size > 1

    LazyColumn(
        state = lazyListState,
        contentPadding = listContentPadding,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .onGloballyPositioned { listCoordinates.value = it },
    ) {
        sectionsState.forEach { section ->
            val lastDownloadKey = section.items.lastOrNull()?.itemKey
            item(key = section.sectionKey) {
                ReorderableItem(
                    state = reorderableState,
                    key = section.sectionKey,
                    enabled = canDragSections && draggingSectionId == null,
                ) { isDragging ->
                    DownloadSourceHeader(
                        section = section,
                        isDragging = isDragging,
                        showDragHandle = canDragSections,
                        onDragStarted = {
                            isSectionDragging = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = onDragStopped,
                    )
                }
            }
            if (!isSectionDragging) {
                val canDragItems = dragEnabled && section.items.size > 1
                itemsIndexed(
                    items = section.items,
                    key = { _, item -> item.itemKey },
                ) { index, download ->
                    val itemKey = download.itemKey
                    ReorderableItem(
                        state = reorderableState,
                        key = itemKey,
                        enabled = canDragItems && (draggingSectionId == null || draggingSectionId == section.sourceId),
                    ) { isDragging ->
                        val clampModifier =
                            if ((isDragging || itemKey == lastDraggedKey) && lastDownloadKey != null) {
                                Modifier.keepInSection(
                                    lazyListState = lazyListState,
                                    listCoordinates = listCoordinates,
                                    sectionKey = section.sectionKey,
                                    lastDownloadKey = lastDownloadKey,
                                )
                            } else {
                                Modifier
                            }
                        DownloadRow(
                            download = download,
                            isDragging = isDragging,
                            showDragHandle = canDragItems,
                            canMoveToTop = index > 0,
                            canMoveToBottom = index < section.items.lastIndex,
                            onDragStarted = {
                                draggingSectionId = section.sourceId
                                lastDraggedKey = itemKey
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDragStopped = onDragStopped,
                            onClick = { onDownloadClick(download) },
                            onCancelClick = { onCancelDownload(download) },
                            onCancelSeries = onCancelSeries?.let { handler -> { handler(download) } },
                            onMoveToTop = onMoveToTop?.let { handler -> { handler(download) } },
                            onMoveToBottom = onMoveToBottom?.let { handler -> { handler(download) } },
                            onMoveSeriesToTop = onMoveSeriesToTop?.let { handler -> { handler(download) } },
                            onMoveSeriesToBottom = onMoveSeriesToBottom?.let { handler -> { handler(download) } },
                            modifier = clampModifier,
                        )
                    }
                }
            }
        }
    }
}

private const val SECTION_KEY = "section-"
private const val DOWNLOAD_KEY = "download-"
private val DownloadSourceGroup<DownloadUiState>.sectionKey get() = "$SECTION_KEY$sourceId"
private val DownloadUiState.itemKey get() = "$DOWNLOAD_KEY$id"

private class CoordinatesHolder {
    var value: LayoutCoordinates? = null
}

private class LimitedScrollableState(
    private val lazyListState: LazyListState,
    private val limit: (Float) -> Float,
) : ScrollableState by lazyListState {
    override suspend fun scroll(
        scrollPriority: MutatePriority,
        block: suspend ScrollScope.() -> Unit,
    ) {
        lazyListState.scroll(scrollPriority) {
            val scope = this
            object : ScrollScope {
                override fun scrollBy(pixels: Float) = scope.scrollBy(limit(pixels))
            }.block()
        }
    }
}

private fun LazyListState.limitScrollToSection(
    section: DownloadSourceGroup<DownloadUiState>,
    pixels: Float,
): Float {
    val items = layoutInfo.visibleItemsInfo
    return if (pixels > 0) {
        val lastKey = section.items.lastOrNull()?.itemKey ?: return pixels
        val last = items.firstOrNull { it.key == lastKey } ?: return pixels
        val contentEnd = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
        pixels.coerceAtMost((last.offset + last.size - contentEnd).coerceAtLeast(0).toFloat())
    } else {
        val header = items.firstOrNull { it.key == section.sectionKey } ?: return pixels
        pixels.coerceAtLeast(header.offset.coerceAtMost(0).toFloat())
    }
}

@Composable
private fun Modifier.keepInSection(
    lazyListState: LazyListState,
    listCoordinates: CoordinatesHolder,
    sectionKey: String,
    lastDownloadKey: String,
): Modifier {
    var correction by remember { mutableFloatStateOf(0f) }
    return this
        .onGloballyPositioned { coordinates ->
            val list = listCoordinates.value?.takeIf { it.isAttached } ?: return@onGloballyPositioned
            val top = list.localPositionOf(coordinates, Offset.Zero).y
            val layoutInfo = lazyListState.layoutInfo
            val itemStart = layoutInfo.beforeContentPadding
            val header = layoutInfo.visibleItemsInfo.firstOrNull { it.key == sectionKey }
            val last = layoutInfo.visibleItemsInfo.firstOrNull { it.key == lastDownloadKey }
            val minTop = header?.let { (itemStart + it.offset + it.size).toFloat() } ?: Float.NEGATIVE_INFINITY
            val maxTop =
                last?.let { (itemStart + it.offset + it.size - coordinates.size.height).toFloat() }
                    ?: Float.POSITIVE_INFINITY
            correction = top.coerceIn(minTop, maxOf(minTop, maxTop)) - top
        }.graphicsLayer { translationY = correction }
}

@Composable
private fun ReorderableCollectionItemScope.DownloadSourceHeader(
    section: DownloadSourceGroup<DownloadUiState>,
    isDragging: Boolean,
    showDragHandle: Boolean,
    onDragStarted: () -> Unit,
    onDragStopped: () -> Unit,
) {
    val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp, label = "sectionElevation")
    val displayName = section.sourceName.ifBlank { stringResource(R.string.unknown) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
        shadowElevation = elevation,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .heightIn(min = 20.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    text = section.items.size.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (showDragHandle) {
                DragHandle(
                    onDragStarted = onDragStarted,
                    onDragStopped = onDragStopped,
                    modifier = Modifier.padding(6.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReorderableCollectionItemScope.DownloadRow(
    download: DownloadUiState,
    isDragging: Boolean,
    showDragHandle: Boolean,
    canMoveToTop: Boolean,
    canMoveToBottom: Boolean,
    onDragStarted: () -> Unit,
    onDragStopped: () -> Unit,
    onClick: () -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
    onCancelSeries: (() -> Unit)? = null,
    onMoveToTop: (() -> Unit)? = null,
    onMoveToBottom: (() -> Unit)? = null,
    onMoveSeriesToTop: (() -> Unit)? = null,
    onMoveSeriesToBottom: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isError = download.status == ChapterDownloadUiState.Error
    val isDownloading = download.status == ChapterDownloadUiState.Downloading
    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp, label = "rowElevation")
    val showMoveToTop = onMoveToTop != null && canMoveToTop
    val showMoveToBottom = onMoveToBottom != null && canMoveToBottom
    val showAnyMoveAction =
        showMoveToTop || showMoveToBottom || onMoveSeriesToTop != null || onMoveSeriesToBottom != null

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color =
                if (isDragging) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            shadowElevation = elevation,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = { menuExpanded = true },
                    ),
        ) {
            Row(
                modifier =
                    Modifier.padding(
                        start = if (showDragHandle) 4.dp else 12.dp,
                        end = 4.dp,
                        top = 10.dp,
                        bottom = 10.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showDragHandle) {
                    DragHandle(
                        onDragStarted = onDragStarted,
                        onDragStopped = onDragStopped,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier
                            .size(width = 42.dp, height = 58.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isError -> MaterialTheme.colorScheme.errorContainer
                                    isDownloading -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            ),
                ) {
                    Icon(
                        imageVector =
                            when {
                                isError -> Icons.Rounded.ErrorOutline
                                isDownloading -> Icons.Rounded.Downloading
                                else -> Icons.Rounded.Schedule
                            },
                        contentDescription = null,
                        tint =
                            when {
                                isError -> MaterialTheme.colorScheme.onErrorContainer
                                isDownloading -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        modifier = Modifier.size(22.dp),
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(end = 4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = download.mangaTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (!download.progressText.isNullOrBlank()) {
                            Text(
                                text = download.progressText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                    Text(
                        text = download.chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isError) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = stringResource(R.string.download_error),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    } else if (download.progress != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { download.progress.coerceIn(0f, 1f) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    } else {
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.options),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        if (showMoveToTop) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_to_top)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToTop?.invoke()
                                },
                            )
                        }
                        if (onMoveSeriesToTop != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_series_to_top)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.VerticalAlignTop,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMoveSeriesToTop.invoke()
                                },
                            )
                        }
                        if (showMoveToBottom) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_to_bottom)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMoveToBottom?.invoke()
                                },
                            )
                        }
                        if (onMoveSeriesToBottom != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.move_series_to_bottom)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.VerticalAlignBottom,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMoveSeriesToBottom.invoke()
                                },
                            )
                        }
                        if (showAnyMoveAction) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            )
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.cancel),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onCancelClick()
                            },
                        )
                        if (onCancelSeries != null) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.cancel_all_for_series),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteSweep,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onCancelSeries.invoke()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.DragHandle(
    onDragStarted: () -> Unit,
    onDragStopped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Icon(
        imageVector = Icons.Rounded.DragHandle,
        contentDescription = stringResource(R.string.drag_handle),
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
        modifier =
            Modifier
                .draggableHandle(
                    onDragStarted = { onDragStarted() },
                    onDragStopped = onDragStopped,
                ).then(modifier)
                .size(20.dp),
    )
}

@Preview(name = "DownloadsSheetContent", showBackground = true)
@Composable
private fun DownloadsSheetContentPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DownloadsSheetContent(
                downloads =
                    listOf(
                        DownloadUiState(
                            id = 1,
                            mangaId = 10,
                            sourceId = 100,
                            sourceName = "Example Source",
                            mangaTitle = "Example Series",
                            chapterTitle = "Chapter 12",
                            progress = 0.4f,
                            progressText = "4/10",
                            status = ChapterDownloadUiState.Downloading,
                        ),
                        DownloadUiState(
                            id = 2,
                            mangaId = 10,
                            sourceId = 100,
                            sourceName = "Example Source",
                            mangaTitle = "Example Series",
                            chapterTitle = "Chapter 13",
                            status = ChapterDownloadUiState.Queued,
                        ),
                        DownloadUiState(
                            id = 3,
                            mangaId = 20,
                            sourceId = 200,
                            sourceName = "Another Source",
                            mangaTitle = "Failed Series",
                            chapterTitle = "Chapter 8",
                            status = ChapterDownloadUiState.Error,
                        ),
                    ),
                onClearQueueClick = {},
                onForceBypassClick = {},
                onSort = {},
                onReorder = {},
            )
        }
    }
}

@Preview(name = "DownloadsSheetContent (Night)", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun DownloadsSheetContentNightPreview() {
    AppComposeTheme {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            DownloadsSheetContent(
                downloads =
                    listOf(
                        DownloadUiState(
                            id = 1,
                            mangaId = 10,
                            sourceId = 100,
                            sourceName = "Example Source",
                            mangaTitle = "Example Series",
                            chapterTitle = "Chapter 12",
                            progress = 0.4f,
                            progressText = "4/10",
                            status = ChapterDownloadUiState.Downloading,
                        ),
                        DownloadUiState(
                            id = 2,
                            mangaId = 20,
                            sourceId = 200,
                            sourceName = "Another Source",
                            mangaTitle = "Another Series",
                            chapterTitle = "Chapter 3",
                            status = ChapterDownloadUiState.Queued,
                        ),
                    ),
                isPaused = true,
                onClearQueueClick = {},
                onSort = {},
                onReorder = {},
            )
        }
    }
}
