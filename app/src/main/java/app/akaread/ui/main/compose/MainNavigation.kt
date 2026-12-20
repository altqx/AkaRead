package app.akaread.ui.main.compose

import android.content.res.ColorStateList
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.chrisbanes.haze.HazeState
import app.akaread.R
import kotlinx.coroutines.withTimeoutOrNull

enum class MainTab(
    @StringRes val labelRes: Int,
    @DrawableRes val selectorDrawableRes: Int,
) {
    Library(R.string.library, R.drawable.ic_library_selector_24dp),
    Recents(R.string.recents, R.drawable.ic_recents_selector_24dp),
    Browse(R.string.browse, R.drawable.ic_browse_selector_24dp),
}

private class NavTabIconState(
    var selected: Boolean,
    var tintArgb: Int,
)

@Composable
private fun AnimatedNavTabIcon(
    @DrawableRes drawableRes: Int,
    selected: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val tintArgb = tint.toArgb()
    AndroidView(
        factory = { context ->
            ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                this.contentDescription = contentDescription
                setImageDrawable(AppCompatResources.getDrawable(context, drawableRes)?.mutate())
                imageTintList = ColorStateList.valueOf(tintArgb)
                setImageState(
                    intArrayOf(if (selected) android.R.attr.state_checked else -android.R.attr.state_checked),
                    true,
                )
                drawable?.jumpToCurrentState()
                tag = NavTabIconState(selected, tintArgb)
            }
        },
        update = { imageView ->
            if (imageView.contentDescription != contentDescription) {
                imageView.contentDescription = contentDescription
            }
            val iconState = imageView.tag as? NavTabIconState
            if (iconState == null || iconState.tintArgb != tintArgb) {
                imageView.imageTintList = ColorStateList.valueOf(tintArgb)
                if (iconState != null) iconState.tintArgb = tintArgb
            }
            if (iconState == null || iconState.selected != selected) {
                imageView.setImageState(
                    intArrayOf(if (selected) android.R.attr.state_checked else -android.R.attr.state_checked),
                    true,
                )
                if (iconState != null) iconState.selected = selected
            }
            if (iconState == null) {
                imageView.tag = NavTabIconState(selected, tintArgb)
            }
        },
        modifier = modifier.size(24.dp),
    )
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

private fun formatBadgeCount(count: Int): String = if (count > 99) "99+" else count.toString()

/**
 * Observes a long-press without interfering with Material3's built-in [NavigationBarItem] /
 * [NavigationRailItem] tap handling or ripple. Only consumes the pointer up when a long-press
 * actually triggers.
 */
private fun Modifier.onNavLongPress(
    key: Any,
    onLongPress: () -> Unit,
): Modifier =
    this
        .semantics {
            onLongClick {
                onLongPress()
                true
            }
        }.pointerInput(key) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val upBeforeTimeout =
                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        waitForUpOrCancellation(pass = PointerEventPass.Initial)
                    }
                if (upBeforeTimeout == null) {
                    onLongPress()
                    // Consume the trailing release so NavigationBarItem doesn't also fire onClick.
                    val upAfterLongPress = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                    upAfterLongPress?.consume()
                }
            }
        }

@Composable
private fun TabBadge(
    count: Int,
    muted: Boolean = false,
) {
    if (count > 0) {
        Badge(
            containerColor =
                if (muted) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
            contentColor =
                if (muted) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onError
                },
        ) {
            Text(formatBadgeCount(count))
        }
    }
}

@Composable
fun MainBottomBar(
    selected: MainTab,
    badges: Map<MainTab, Int> = emptyMap(),
    recentsBadgeMuted: Boolean = false,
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
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier.blurBarBackground(
                    blurState,
                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                ),
        ) {
            MainTab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = selected == tab,
                    onClick = { onSelect(tab) },
                    icon = {
                        BadgedBox(
                            badge = {
                                TabBadge(
                                    count = badges[tab] ?: 0,
                                    muted = tab == MainTab.Recents && recentsBadgeMuted,
                                )
                            },
                        ) {
                            AnimatedNavTabIcon(
                                drawableRes = tab.selectorDrawableRes,
                                selected = selected == tab,
                                contentDescription = stringResource(tab.labelRes),
                            )
                        }
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    modifier =
                        Modifier.onNavLongPress(tab) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLongPress(tab)
                        },
                )
            }
        }
    }
}

@Composable
fun MainSideRail(
    expanded: Boolean,
    showToggle: Boolean = true,
    iconAlignment: Int = 0,
    selected: MainTab,
    recentsItem: MainRecentsItem?,
    badges: Map<MainTab, Int> = emptyMap(),
    recentsBadgeMuted: Boolean = false,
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
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier =
                modifier
                    .fillMaxHeight()
                    .blurBarBackground(
                        blurState,
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                    ),
            header = {
                if (showToggle) {
                    IconButton(onClick = onToggleExpanded) {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = stringResource(R.string.navigation),
                        )
                    }
                }
            },
        ) {
            if (iconAlignment == 1 || iconAlignment == 2) {
                Spacer(Modifier.weight(1f))
            }
            MainTab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = selected == tab,
                    onClick = { onSelect(tab) },
                    icon = {
                        BadgedBox(
                            badge = {
                                TabBadge(
                                    count = badges[tab] ?: 0,
                                    muted = tab == MainTab.Recents && recentsBadgeMuted,
                                )
                            },
                        ) {
                            AnimatedNavTabIcon(
                                drawableRes = tab.selectorDrawableRes,
                                selected = selected == tab,
                                contentDescription = stringResource(tab.labelRes),
                            )
                        }
                    },
                    label = { Text(stringResource(tab.labelRes)) },
                    alwaysShowLabel = false,
                    modifier = Modifier.onNavLongPress(tab) { longPress(tab) },
                )
            }
            if (iconAlignment == 0 || iconAlignment == 1) {
                Spacer(Modifier.weight(1f))
            }
            NavigationRailItem(
                selected = false,
                onClick = onSettingsClick,
                icon = {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings))
                },
                label = { Text(stringResource(R.string.settings)) },
                alwaysShowLabel = false,
            )
        }
    } else {
        Surface(
            color =
                if (blurState != null) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier =
                modifier
                    .width(264.dp)
                    .fillMaxHeight()
                    .blurBarBackground(
                        blurState,
                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                    ),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if (showToggle) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = onToggleExpanded) {
                            Icon(
                                Icons.Filled.ChevronLeft,
                                contentDescription = stringResource(R.string.navigation),
                            )
                        }
                    }
                }
                val contentArrangement =
                    when (iconAlignment) {
                        1 -> Arrangement.Center
                        2 -> Arrangement.Bottom
                        else -> Arrangement.Top
                    }
                Column(
                    verticalArrangement = contentArrangement,
                    modifier =
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                ) {
                    SideRow(
                        label = stringResource(MainTab.Library.labelRes),
                        selected = selected == MainTab.Library,
                        badge = badges[MainTab.Library] ?: 0,
                        onClick = { onSelect(MainTab.Library) },
                        onLongClick = { longPress(MainTab.Library) },
                        iconContent = { tint ->
                            AnimatedNavTabIcon(
                                drawableRes = MainTab.Library.selectorDrawableRes,
                                selected = selected == MainTab.Library,
                                contentDescription = stringResource(MainTab.Library.labelRes),
                                tint = tint,
                            )
                        },
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.recents),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TabBadge(
                            count = badges[MainTab.Recents] ?: 0,
                            muted = recentsBadgeMuted,
                        )
                    }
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
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    SideRow(
                        label = stringResource(MainTab.Browse.labelRes),
                        selected = selected == MainTab.Browse,
                        badge = badges[MainTab.Browse] ?: 0,
                        onClick = { onSelect(MainTab.Browse) },
                        onLongClick = { longPress(MainTab.Browse) },
                        iconContent = { tint ->
                            AnimatedNavTabIcon(
                                drawableRes = MainTab.Browse.selectorDrawableRes,
                                selected = selected == MainTab.Browse,
                                contentDescription = stringResource(MainTab.Browse.labelRes),
                                tint = tint,
                            )
                        },
                    )
                }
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
}

@Composable
private fun SideRow(
    label: String,
    selected: Boolean,
    badge: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    icon: ImageVector? = null,
    iconContent: (@Composable (Color) -> Unit)? = null,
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
                badge = { TabBadge(count = badge) },
            ) {
                if (iconContent != null) {
                    iconContent(contentColor)
                } else if (icon != null) {
                    Icon(icon, contentDescription = label, tint = contentColor)
                }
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
                badges = mapOf(MainTab.Browse to 3, MainTab.Recents to 120),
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
                badges = mapOf(MainTab.Browse to 2, MainTab.Recents to 5),
                onSelect = {},
                onRecentsSubSelect = {},
                onLongPress = {},
            )
        }
    }
}
