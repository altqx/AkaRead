package eu.kanade.tachiyomi.ui.category.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.presentation.core.components.HostWindowBlurEffect
import eu.kanade.tachiyomi.ui.category.CategoryItem
import eu.kanade.tachiyomi.ui.category.CategoryPresenter.Companion.CREATE_CATEGORY_ORDER
import java.util.Locale
import kotlin.math.roundToInt

private val categoryRowHeight = 56.dp

@Composable
fun CategoryScreen(
    items: List<CategoryItem>,
    editingCategoryId: Int?,
    pendingDeleteItem: CategoryItem?,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onStartEditing: (CategoryItem) -> Unit,
    onCancelEditing: () -> Unit = {},
    onSubmitEditing: (CategoryItem, String) -> Boolean,
    onDeleteRequest: (CategoryItem) -> Unit,
    onDeleteConfirm: () -> Unit,
    onDeleteDismiss: () -> Unit,
    onMove: (fromPosition: Int, toPosition: Int) -> Unit,
    onDragFinished: () -> Unit,
    onScrollProgressChanged: (appBarProgress: Float, bottomBarProgress: Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var draggingId by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var suppressNextClick by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val itemHeightPx = with(density) { categoryRowHeight.toPx() }
    val dragElevationPx = with(density) { 8.dp.toPx() }

    val listState = rememberLazyListState()
    val appBarScrollDistancePx = with(density) { 80.dp.toPx() }
    val bottomBarScrollDistancePx = with(density) { 72.dp.toPx() }
    var appBarScrollOffsetPx by remember { mutableFloatStateOf(0f) }
    var bottomBarScrollOffsetPx by remember { mutableFloatStateOf(0f) }
    val currentOnScrollProgressChanged by rememberUpdatedState(onScrollProgressChanged)

    val nestedScrollConnection =
        remember(appBarScrollDistancePx, bottomBarScrollDistancePx) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    val dy = -consumed.y
                    if (dy != 0f) {
                        appBarScrollOffsetPx = (appBarScrollOffsetPx + dy).coerceIn(0f, appBarScrollDistancePx)
                        bottomBarScrollOffsetPx = (bottomBarScrollOffsetPx + dy).coerceIn(0f, bottomBarScrollDistancePx)
                        currentOnScrollProgressChanged(
                            appBarScrollOffsetPx / appBarScrollDistancePx,
                            bottomBarScrollOffsetPx / bottomBarScrollDistancePx,
                        )
                    }
                    return Offset.Zero
                }
            }
        }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
            .collect { atTop ->
                if (atTop && (appBarScrollOffsetPx != 0f || bottomBarScrollOffsetPx != 0f)) {
                    appBarScrollOffsetPx = 0f
                    bottomBarScrollOffsetPx = 0f
                    currentOnScrollProgressChanged(0f, 0f)
                }
            }
    }

    val updatedItems by rememberUpdatedState(items)

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection),
            contentPadding = contentPadding,
        ) {
            items(items, key = { it.category.id ?: Int.MIN_VALUE }) { item ->
                val isCreate = item.category.order == CREATE_CATEGORY_ORDER
                val isEditing = editingCategoryId != null && item.category.id == editingCategoryId
                val isDraggable = !isCreate && !isEditing
                val isDragged = isDraggable && draggingId == item.category.id && item.category.id != null
                val dragY = if (isDragged) dragOffsetY else 0f

                val startDrag: () -> Unit = {
                    if (isDraggable) {
                        draggingId = item.category.id
                        dragOffsetY = 0f
                    }
                }
                val endDrag: () -> Unit = {
                    if (draggingId == item.category.id) {
                        draggingId = null
                        dragOffsetY = 0f
                        suppressNextClick = true
                        onDragFinished()
                    }
                }
                val cancelDrag: () -> Unit = {
                    if (draggingId == item.category.id) {
                        draggingId = null
                        dragOffsetY = 0f
                        suppressNextClick = true
                    }
                }
                val stepDrag: (Float) -> Unit = { deltaY ->
                    if (draggingId == item.category.id) {
                        dragOffsetY += deltaY
                        val currentItems = updatedItems
                        val currentIndex =
                            currentItems.indexOfFirst { it.category.id == item.category.id }
                        if (currentIndex >= 0 && itemHeightPx > 0f) {
                            val targetIndex =
                                (currentIndex + (dragOffsetY / itemHeightPx).roundToInt())
                                    .coerceIn(1, currentItems.lastIndex)
                            if (targetIndex != currentIndex) {
                                onMove(currentIndex, targetIndex)
                                dragOffsetY -= (targetIndex - currentIndex) * itemHeightPx
                            }
                        }
                    }
                }

                var rowModifier =
                    Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationY = dragY
                            shadowElevation = if (isDragged) dragElevationPx else 0f
                        }.pointerInput(item.category.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.any { it.changedToDown() }) {
                                        suppressNextClick = false
                                    }
                                }
                            }
                        }
                if (isDraggable) {
                    rowModifier =
                        rowModifier.pointerInput(item.category.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { startDrag() },
                                onDragEnd = endDrag,
                                onDragCancel = cancelDrag,
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    stepDrag(dragAmount.y)
                                },
                            )
                        }
                }
                val dragHandleModifier =
                    if (isDraggable) {
                        Modifier.pointerInput(item.category.id) {
                            detectDragGestures(
                                onDragStart = { startDrag() },
                                onDragEnd = endDrag,
                                onDragCancel = cancelDrag,
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    stepDrag(dragAmount.y)
                                },
                            )
                        }
                    } else {
                        Modifier
                    }

                CategoryRow(
                    item = item,
                    isEditing = isEditing,
                    isDragged = isDragged,
                    modifier = rowModifier,
                    dragHandleModifier = dragHandleModifier,
                    onClick = {
                        if (suppressNextClick) {
                            suppressNextClick = false
                        } else {
                            onStartEditing(item)
                        }
                    },
                    onCancelEditing = onCancelEditing,
                    onSubmit = { onSubmitEditing(item, it) },
                    onDeleteRequest = { onDeleteRequest(item) },
                )
            }
        }
    }
    if (pendingDeleteItem != null) {
        HostWindowBlurEffect()
        AlertDialog(
            onDismissRequest = onDeleteDismiss,
            title = { Text(text = stringResource(R.string.confirm_category_deletion)) },
            text = { Text(text = stringResource(R.string.confirm_category_deletion_message)) },
            confirmButton = {
                TextButton(onClick = onDeleteConfirm) {
                    Text(text = stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = onDeleteDismiss) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun CategoryRow(
    item: CategoryItem,
    isEditing: Boolean,
    isDragged: Boolean,
    modifier: Modifier = Modifier,
    dragHandleModifier: Modifier = Modifier,
    onClick: () -> Unit,
    onCancelEditing: () -> Unit,
    onSubmit: (String) -> Boolean,
    onDeleteRequest: () -> Unit,
) {
    val isCreate = item.category.order == CREATE_CATEGORY_ORDER
    val title =
        remember(item.category.id, item.category.name) {
            item.category.name.replaceFirstChar { it.titlecase(Locale.getDefault()) }
        }
    var editValue by remember(item.category.id, isEditing) {
        mutableStateOf(
            TextFieldValue(
                text = if (isCreate) "" else title,
                selection = TextRange(0, if (isCreate) 0 else title.length),
            ),
        )
    }
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(isEditing) {
        if (isEditing) {
            focusRequester.requestFocus()
        }
    }
    val submit: () -> Unit = {
        if (onSubmit(editValue.text)) {
            keyboardController?.hide()
        }
    }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(categoryRowHeight)
                .background(
                    if (isDragged) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                ).clickable(enabled = !isEditing, onClick = onClick)
                .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .width(54.dp)
                    .fillMaxHeight()
                    .then(dragHandleModifier),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isEditing && !isCreate -> {
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onDeleteRequest()
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete_24dp),
                            contentDescription = stringResource(R.string.delete),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                isCreate -> {
                    Icon(
                        painter = painterResource(R.drawable.ic_add_24dp),
                        contentDescription = stringResource(R.string.create_new_category),
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                else -> {
                    Icon(
                        painter = painterResource(R.drawable.ic_drag_handle_24dp),
                        contentDescription = stringResource(R.string.drag_handle),
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        if (!isCreate) {
            Icon(
                painter = painterResource(R.drawable.ic_label_outline_24dp),
                contentDescription = null,
                modifier =
                    Modifier
                        .padding(end = 6.dp)
                        .size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (isEditing) {
            BasicTextField(
                value = editValue,
                onValueChange = { editValue = it },
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                singleLine = true,
                textStyle =
                    MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { innerTextField ->
                    Box {
                        if (editValue.text.isEmpty()) {
                            Text(
                                text = if (isCreate) title else stringResource(R.string.category),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        innerTextField()
                    }
                },
            )
        } else {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (isCreate) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (isEditing) {
            IconButton(
                onClick = {
                    keyboardController?.hide()
                    onCancelEditing()
                },
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cancel),
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = submit) {
                Icon(
                    painter = painterResource(R.drawable.ic_check_24dp),
                    contentDescription = stringResource(R.string.save),
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        } else if (!isCreate) {
            IconButton(onClick = onClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_edit_24dp),
                    contentDescription = stringResource(R.string.edit),
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
