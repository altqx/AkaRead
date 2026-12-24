package app.akaread.ui.library.smart

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.database.models.Category
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.presentation.core.components.SheetHeader

@Composable
fun CategoryTreePickerSheetContent(
    categories: List<Category>,
    unreadChaptersByCategoryId: Map<Int, Int>,
    seriesCountByCategoryId: Map<Int, Int>,
    selectedCategoryId: Int?,
    onSelectCategory: (Category) -> Unit,
    modifier: Modifier = Modifier,
) {
    val roots =
        remember(categories, unreadChaptersByCategoryId, seriesCountByCategoryId) {
            CategoryTreeBuilder.build(
                categories = categories,
                unreadChaptersByCategoryId = unreadChaptersByCategoryId,
                seriesCountByCategoryId = seriesCountByCategoryId,
            )
        }
    var expandedPaths by remember(roots) {
        mutableStateOf(
            buildSet {
                fun collectAll(nodes: List<CategoryTreeNode>) {
                    nodes.forEach { node ->
                        if (node.children.isNotEmpty()) {
                            add(node.fullPath)
                            collectAll(node.children)
                        }
                    }
                }
                collectAll(roots)
            },
        )
    }
    val rows = remember(roots, expandedPaths) { CategoryTreeBuilder.flatten(roots, expandedPaths) }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
    ) {
        SheetDragHandle()
        SheetHeader(title = stringResource(R.string.category_tree_picker_title))
        LazyColumn(
            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
        ) {
            items(rows, key = { it.node.fullPath }) { row ->
                val node = row.node
                val category = node.category
                val isSelected = category != null && category.id == selectedCategoryId
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ).clickable {
                                if (category != null) {
                                    onSelectCategory(category)
                                } else if (row.hasChildren) {
                                    expandedPaths =
                                        if (row.isExpanded) {
                                            expandedPaths - node.fullPath
                                        } else {
                                            expandedPaths + node.fullPath
                                        }
                                }
                            }.padding(
                                start = (12 + row.depth * 18).dp,
                                end = 12.dp,
                                top = 10.dp,
                                bottom = 10.dp,
                            ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (row.hasChildren) {
                        IconButton(
                            onClick = {
                                expandedPaths =
                                    if (row.isExpanded) {
                                        expandedPaths - node.fullPath
                                    } else {
                                        expandedPaths + node.fullPath
                                    }
                            },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector =
                                    if (row.isExpanded) {
                                        Icons.Rounded.ExpandMore
                                    } else {
                                        Icons.Rounded.ChevronRight
                                    },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(24.dp))
                    }
                    if (category == null) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        text = node.segment,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSelected || row.depth == 0) FontWeight.SemiBold else FontWeight.Normal,
                        color =
                            if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (category?.isIncognito == true) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = stringResource(R.string.incognito_mode),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (category?.isBiometricLocked == true) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = stringResource(R.string.lock_with_biometrics),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (node.totalUnreadChapters > 0) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier
                                    .heightIn(min = 22.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = node.totalUnreadChapters.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}
