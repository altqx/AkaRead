package eu.kanade.tachiyomi.ui.main.compose

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import eu.kanade.tachiyomi.R

enum class MainTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    Library(R.string.library, Icons.Filled.LibraryBooks),
    Recents(R.string.recents, Icons.Filled.History),
    Browse(R.string.browse, Icons.Filled.Explore),
}

enum class MainRecentsItem(
    val mainValue: Int,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    Summary(0, R.string.grouped, Icons.Filled.Folder),
    Ungrouped(1, R.string.all, Icons.Filled.List),
    History(2, R.string.history, Icons.Filled.History),
    Updates(3, R.string.updates, Icons.Filled.Refresh),
    ;

    companion object {
        fun fromMainValue(value: Int?) = entries.firstOrNull { it.mainValue == value } ?: Summary
    }
}

@Composable
fun MainBottomBar(
    selected: MainTab,
    badges: Map<MainTab, Int> = emptyMap(),
    onSelect: (MainTab) -> Unit,
    onLongPress: (MainTab) -> Unit = {},
    visible: Boolean = true,
    blurState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = modifier,
    ) {
        NavigationBar(
            containerColor =
                if (blurState != null) {
                    Color.Transparent
                } else {
                    NavigationBarDefaults.containerColor
                },
            modifier =
                Modifier.blurBarBackground(
                    blurState,
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.60f),
                ),
        ) {
            MainTab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = selected == tab,
                    onClick = {},
                    icon = {
                        BadgedBox(
                            badge = {
                                val count = badges[tab] ?: 0
                                if (count > 0) {
                                    Badge { Text(count.toString()) }
                                }
                            },
                        ) {
                            Icon(tab.icon, contentDescription = stringResource(tab.labelRes))
                        }
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    modifier =
                        Modifier.combinedClickable(
                            onClick = { onSelect(tab) },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLongPress(tab)
                            },
                        ),
                )
            }
        }
    }
}

@Composable
fun MainSideRail(
    expanded: Boolean,
    selected: MainTab,
    recentsItem: MainRecentsItem?,
    badges: Map<MainTab, Int> = emptyMap(),
    onSelect: (MainTab) -> Unit,
    onRecentsSubSelect: (MainRecentsItem) -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onToggleExpanded: () -> Unit = {},
    onLongPress: (MainTab) -> Unit = {},
    blurState: HazeState? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val longPress: (MainTab) -> Unit = { tab ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onLongPress(tab)
    }
    if (!expanded) {
        NavigationRail(
            containerColor =
                if (blurState != null) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            modifier =
                modifier.blurBarBackground(
                    blurState,
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.60f),
                ),
            header = {
                IconButton(onClick = onToggleExpanded) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = null)
                }
            },
        ) {
            MainTab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = selected == tab,
                    onClick = {},
                    icon = {
                        BadgedBox(
                            badge = {
                                val count = badges[tab] ?: 0
                                if (count > 0) {
                                    Badge { Text(count.toString()) }
                                }
                            },
                        ) {
                            Icon(tab.icon, contentDescription = stringResource(tab.labelRes))
                        }
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    alwaysShowLabel = false,
                    modifier =
                        Modifier.combinedClickable(
                            onClick = { onSelect(tab) },
                            onLongClick = { longPress(tab) },
                        ),
                )
            }
        }
    } else {
        Column(
            modifier =
                modifier
                    .width(264.dp)
                    .fillMaxHeight()
                    .background(
                        if (blurState != null) {
                            Color.Transparent
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                    ).blurBarBackground(
                        blurState,
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.60f),
                    ).padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleExpanded) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = null)
                }
            }
            SideRow(
                icon = MainTab.Library.icon,
                label = stringResource(MainTab.Library.labelRes),
                selected = selected == MainTab.Library,
                badge = badges[MainTab.Library] ?: 0,
                onClick = { onSelect(MainTab.Library) },
                onLongClick = { longPress(MainTab.Library) },
            )
            Text(
                text = stringResource(R.string.recents),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            MainRecentsItem.entries.forEach { item ->
                SideRow(
                    icon = item.icon,
                    label = stringResource(item.labelRes),
                    selected = selected == MainTab.Recents && recentsItem == item,
                    badge = 0,
                    onClick = { onRecentsSubSelect(item) },
                    onLongClick = { longPress(MainTab.Recents) },
                )
            }
            SideRow(
                icon = MainTab.Browse.icon,
                label = stringResource(MainTab.Browse.labelRes),
                selected = selected == MainTab.Browse,
                badge = badges[MainTab.Browse] ?: 0,
                onClick = { onSelect(MainTab.Browse) },
                onLongClick = { longPress(MainTab.Browse) },
            )
            Spacer(Modifier.weight(1f))
            SideRow(
                icon = Icons.Filled.Settings,
                label = stringResource(R.string.settings),
                selected = false,
                badge = 0,
                onClick = onSettingsClick,
                onLongClick = {},
            )
        }
    }
}

@Composable
private fun SideRow(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    badge: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val contentColor =
        if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            BadgedBox(
                badge = {
                    if (badge > 0) {
                        Badge { Text(badge.toString()) }
                    }
                },
            ) {
                Icon(icon, contentDescription = label, tint = contentColor)
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

@Preview(name = "Bottom bar")
@Composable
private fun MainBottomBarPreview() {
    MaterialTheme {
        Surface {
            MainBottomBar(
                selected = MainTab.Library,
                badges = mapOf(MainTab.Browse to 3, MainTab.Recents to 12),
                onSelect = {},
                onLongPress = {},
            )
        }
    }
}

@Preview(name = "Side rail expanded")
@Composable
private fun MainSideRailPreview() {
    MaterialTheme {
        Surface {
            MainSideRail(
                expanded = true,
                selected = MainTab.Recents,
                recentsItem = MainRecentsItem.History,
                badges = mapOf(MainTab.Browse to 2),
                onSelect = {},
                onRecentsSubSelect = {},
                onLongPress = {},
            )
        }
    }
}
