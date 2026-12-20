package eu.kanade.tachiyomi.ui.migration.manga.design.compose

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.MangaCover
import eu.kanade.tachiyomi.presentation.core.components.SheetSectionLabel
import eu.kanade.tachiyomi.source.icon
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun PreMigrationScreen(
    state: PreMigrationUiState,
    contentPadding: PaddingValues,
    onToggle: (Long) -> Unit,
    onReorderSelected: (List<Long>) -> Unit,
    onMigrateClick: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    onScrollProgress: (Float) -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val collapseRangePx = with(LocalDensity.current) { 80.dp.toPx() }.coerceAtLeast(1f)
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val progress = if (index > 0) 1f else (offset / collapseRangePx).coerceIn(0f, 1f)
            onScrollProgress(progress)
        }
    }

    val selectedSources = remember(state.sources) { state.sources.filter { it.enabled } }
    val availableSources = remember(state.sources) { state.sources.filterNot { it.enabled } }
    val selectedState =
        remember {
            mutableStateListOf<PreMigrationSourceUi>().apply { addAll(selectedSources) }
        }
    val bottomInset = contentPadding.calculateBottomPadding()
    val listContentPadding =
        PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = bottomInset + 88.dp,
        )
    val reorderableState =
        rememberReorderableLazyListState(
            lazyListState = listState,
            scrollThresholdPadding = listContentPadding,
        ) { from, to ->
            val fromId = from.key as? Long ?: return@rememberReorderableLazyListState
            val toId = to.key as? Long ?: return@rememberReorderableLazyListState
            val fromIndex = selectedState.indexOfFirst { it.source.id == fromId }
            val toIndex = selectedState.indexOfFirst { it.source.id == toId }
            if (fromIndex == -1 || toIndex == -1 || fromIndex == toIndex) return@rememberReorderableLazyListState
            selectedState.add(toIndex, selectedState.removeAt(fromIndex))
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    LaunchedEffect(selectedSources) {
        if (!reorderableState.isAnyItemDragging) {
            selectedState.clear()
            selectedState.addAll(selectedSources)
        }
    }
    val currentOnReorderSelected by rememberUpdatedState(onReorderSelected)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = listContentPadding,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (selectedState.isNotEmpty()) {
                    item(key = "header-selected") {
                        SheetSectionLabel(
                            text = stringResource(R.string.migration_selected_sources),
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    val canDrag = selectedState.size > 1
                    itemsIndexed(
                        items = selectedState,
                        key = { _, item -> item.source.id },
                    ) { index, item ->
                        ReorderableItem(
                            state = reorderableState,
                            key = item.source.id,
                            enabled = canDrag,
                        ) { isDragging ->
                            PreMigrationRow(
                                item = item,
                                isDragging = isDragging,
                                showDragHandle = canDrag,
                                dragScope = this@ReorderableItem,
                                onDragStarted = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                },
                                onDragStopped = {
                                    currentOnReorderSelected(selectedState.map { it.source.id })
                                },
                                onClick = { onToggle(item.source.id) },
                            )
                        }
                        if (index < selectedState.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
                if (availableSources.isNotEmpty()) {
                    item(key = "header-available") {
                        SheetSectionLabel(
                            text = stringResource(R.string.migration_available_sources),
                            modifier = Modifier.padding(top = if (selectedState.isNotEmpty()) 16.dp else 8.dp),
                        )
                    }
                    itemsIndexed(
                        items = availableSources,
                        key = { _, item -> "available-${item.source.id}" },
                    ) { index, item ->
                        PreMigrationRow(
                            item = item,
                            isDragging = false,
                            showDragHandle = false,
                            dragScope = null,
                            onDragStarted = {},
                            onDragStopped = {},
                            onClick = { onToggle(item.source.id) },
                        )
                        if (index < availableSources.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
            ExtendedFloatingActionButton(
                onClick = onMigrateClick,
                modifier =
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = bottomInset + 16.dp),
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap_calls_24dp),
                        contentDescription = null,
                    )
                },
                text = { Text(stringResource(R.string.migrate)) },
            )
        }
    }
}

@Composable
private fun PreMigrationRow(
    item: PreMigrationSourceUi,
    isDragging: Boolean,
    showDragHandle: Boolean,
    dragScope: ReorderableCollectionItemScope?,
    onDragStarted: () -> Unit,
    onDragStopped: () -> Unit,
    onClick: () -> Unit,
) {
    val source = item.source
    val iconModel = remember(source.id) { source.icon() }
    val alpha = if (item.enabled) 1f else 0.45f
    val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp, label = "sourceDragElevation")
    val containerColor =
        if (isDragging) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.background
        }

    Surface(
        color = containerColor,
        shadowElevation = elevation,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MangaCover(
                model = iconModel,
                modifier =
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .alpha(alpha),
                contentDescription = null,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (item.enabled) TextDecoration.None else TextDecoration.LineThrough,
                    modifier = Modifier.alpha(alpha),
                )
            }
            if (showDragHandle && dragScope != null) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.drag_handle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    modifier =
                        with(dragScope) {
                            Modifier
                                .draggableHandle(
                                    onDragStarted = { onDragStarted() },
                                    onDragStopped = onDragStopped,
                                )
                        }.padding(horizontal = 8.dp)
                            .size(24.dp),
                )
            }
            Checkbox(checked = item.enabled, onCheckedChange = { onClick() })
        }
    }
}
