package app.akaread.ui.base

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.presentation.core.components.SheetCardDivider
import app.akaread.presentation.core.components.SheetCardGroup
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetHeader
import app.akaread.widget.ComposeBottomSheetDialog
import kotlin.math.roundToInt

class MaterialMenuSheet(
    activity: Activity,
    private val items: List<MenuSheetItem>,
    title: String? = null,
    selectedId: Int? = null,
    maxHeight: Int? = null,
    showDivider: Boolean = false,
    subtitle: String? = null,
    onMenuItemClicked: (MaterialMenuSheet, Int) -> Boolean,
) : ComposeBottomSheetDialog(activity as ComponentActivity) {
    private var selectedIds by mutableStateOf(
        if (selectedId != null && items.any { it.id == selectedId }) setOf(selectedId) else emptySet(),
    )
    private var endDrawables by mutableStateOf(
        items.associate { it.id to it.endDrawableRes },
    )

    init {
        val cleanSubtitle = subtitle?.trim()?.takeIf { it.isNotEmpty() }

        setContent {
            MaterialMenuSheetContent(
                items = items,
                title = title,
                subtitle = cleanSubtitle,
                showDivider = showDivider,
                initialSelectedId = selectedId,
                selectedIds = selectedIds,
                endDrawables = endDrawables,
                maxHeightPx = maxHeight,
                onItemClick = { id ->
                    if (onMenuItemClicked(this@MaterialMenuSheet, id)) {
                        dismiss()
                    }
                },
            )
        }
    }

    fun setDrawable(
        id: Int,
        @DrawableRes drawableRes: Int,
        clearAll: Boolean = true,
    ) {
        val target = items.find { it.id == id }
        if (clearAll) {
            items.forEach { it.endDrawableRes = 0 }
            selectedIds = if (target != null) setOf(id) else emptySet()
            endDrawables = if (target != null) mapOf(id to drawableRes) else emptyMap()
        } else if (target != null) {
            selectedIds = selectedIds + id
            endDrawables = endDrawables + (id to drawableRes)
        }
        target?.endDrawableRes = drawableRes
    }

    data class MenuSheetItem(
        val id: Int,
        @DrawableRes val drawable: Int = 0,
        @StringRes val textRes: Int = 0,
        val text: String? = null,
        var endDrawableRes: Int = 0,
    )
}

@Composable
private fun MaterialMenuSheetContent(
    items: List<MaterialMenuSheet.MenuSheetItem>,
    title: String?,
    subtitle: String?,
    showDivider: Boolean,
    initialSelectedId: Int?,
    selectedIds: Set<Int>,
    endDrawables: Map<Int, Int>,
    maxHeightPx: Int?,
    onItemClick: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val screenMaxHeight = (LocalConfiguration.current.screenHeightDp - 140).dp
    val listMaxHeight =
        maxHeightPx
            ?.let { with(density) { it.toDp() }.coerceAtMost(screenMaxHeight) }
            ?: screenMaxHeight
    val useColumn = items.size <= 32
    val listState = rememberLazyListState()
    val scrollState = rememberScrollState()
    val targetIndex =
        remember(initialSelectedId, items) {
            if (initialSelectedId == null) {
                -1
            } else {
                val index = items.indexOfFirst { it.id == initialSelectedId }
                if (index > 2) index - 2 else -1
            }
        }
    var targetOffsetPx by remember(initialSelectedId, items.size) { mutableStateOf<Int?>(null) }
    var scrolledToInitial by remember(initialSelectedId, items.size) { mutableStateOf(false) }

    LaunchedEffect(useColumn, targetIndex, targetOffsetPx) {
        if (targetIndex < 0 || scrolledToInitial) return@LaunchedEffect
        if (useColumn) {
            val offset = targetOffsetPx ?: return@LaunchedEffect
            scrollState.scrollTo(offset)
            scrolledToInitial = true
        } else {
            listState.scrollToItem(targetIndex)
            scrolledToInitial = true
        }
    }

    val hasHeader = title != null || subtitle != null

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
    ) {
        SheetDragHandle()

        if (hasHeader) {
            if (title != null) {
                SheetHeader(title = title, subtitle = subtitle)
            } else if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            if (showDivider) {
                SheetCardDivider(modifier = Modifier.padding(vertical = 4.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
        } else {
            Spacer(modifier = Modifier.height(6.dp))
        }

        SheetCardGroup(modifier = Modifier.heightIn(max = listMaxHeight)) {
            if (useColumn) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(vertical = 6.dp),
                ) {
                    items.forEachIndexed { index, item ->
                        MaterialMenuSheetItemEntry(
                            items = items,
                            index = index,
                            item = item,
                            selectedIds = selectedIds,
                            endDrawables = endDrawables,
                            onItemClick = onItemClick,
                            modifier =
                                if (index == targetIndex) {
                                    Modifier.onGloballyPositioned { coordinates ->
                                        targetOffsetPx = coordinates.positionInParent().y.roundToInt()
                                    }
                                } else {
                                    Modifier
                                },
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                ) {
                    itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                        MaterialMenuSheetItemEntry(
                            items = items,
                            index = index,
                            item = item,
                            selectedIds = selectedIds,
                            endDrawables = endDrawables,
                            onItemClick = onItemClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialMenuSheetItemEntry(
    items: List<MaterialMenuSheet.MenuSheetItem>,
    index: Int,
    item: MaterialMenuSheet.MenuSheetItem,
    selectedIds: Set<Int>,
    endDrawables: Map<Int, Int>,
    onItemClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSelected = item.id in selectedIds
    val prevSelected = index > 0 && items[index - 1].id in selectedIds
    if (index > 0 && !isSelected && !prevSelected) {
        SheetCardDivider()
    }
    MaterialMenuRow(
        item = item,
        isSelected = isSelected,
        endDrawableRes = endDrawables[item.id] ?: item.endDrawableRes,
        onClick = { onItemClick(item.id) },
        modifier = modifier,
    )
}

@Composable
private fun MaterialMenuRow(
    item: MaterialMenuSheet.MenuSheetItem,
    isSelected: Boolean,
    @DrawableRes endDrawableRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = item.text ?: if (item.textRes != 0) stringResource(item.textRes) else ""
    val rowBg =
        if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            androidx.compose.ui.graphics.Color.Transparent
        }
    val contentColor =
        if (isSelected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(rowBg)
                .semantics { selected = isSelected }
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        if (item.drawable != 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                        ),
            ) {
                Icon(
                    painter = painterResource(item.drawable),
                    contentDescription = null,
                    tint =
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (endDrawableRes != 0) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = painterResource(endDrawableRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        } else if (isSelected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
