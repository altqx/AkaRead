package eu.kanade.tachiyomi.ui.main.compose

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

enum class AppBarMode { EXPANDED, COMPACT, SEARCH_ONLY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandedAppBar(
    mode: AppBarMode,
    title: String,
    subtitle: String? = null,
    showTabs: Boolean = false,
    tabs: List<String> = emptyList(),
    selectedTabIndex: Int = 0,
    onTabSelected: (Int) -> Unit = {},
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    searchActive: Boolean = false,
    onSearchExpand: () -> Unit = {},
    onSearchCollapse: () -> Unit = {},
    onSearchLongPress: () -> Unit = {},
    onNavigationClick: (() -> Unit)? = null,
    navigationIcon: ImageVector? = null,
    scrollProgress: Float = 0f,
    useLargeToolbar: Boolean = true,
    incognitoVisible: Boolean = false,
    searchHint: String = "",
    blurState: HazeState? = null,
    trailingActions: @Composable RowScope.() -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val effectiveMode =
        when {
            mode == AppBarMode.SEARCH_ONLY -> AppBarMode.SEARCH_ONLY
            mode == AppBarMode.COMPACT || !useLargeToolbar -> AppBarMode.COMPACT
            else -> AppBarMode.EXPANDED
        }
    val progress by animateFloatAsState(scrollProgress.coerceIn(0f, 1f), label = "appBarCollapse")
    val haptic = LocalHapticFeedback.current

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .blurBarBackground(blurState, MaterialTheme.colorScheme.surface.copy(alpha = 0.60f)),
    ) {
        when (effectiveMode) {
            AppBarMode.SEARCH_ONLY -> {
                SearchFieldRow(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    hint = searchHint,
                    onNavigationClick = onNavigationClick,
                    navigationIcon = navigationIcon,
                    onCollapse = onSearchCollapse,
                    trailingActions = trailingActions,
                    blurState = blurState,
                )
            }
            AppBarMode.COMPACT -> {
                TopAppBar(
                    title = {
                        AppBarTitle(title, subtitle, incognitoVisible, titleAlpha = 1f)
                    },
                    navigationIcon = {
                        NavIconButton(onNavigationClick, navigationIcon)
                    },
                    actions = trailingActions,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
            }
            AppBarMode.EXPANDED -> {
                TopAppBar(
                    title = {
                        AppBarTitle(title, subtitle, incognitoVisible, titleAlpha = progress)
                    },
                    navigationIcon = {
                        NavIconButton(onNavigationClick, navigationIcon)
                    },
                    actions = trailingActions,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                )
                if (useLargeToolbar) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height((88f * (1f - progress)).dp)
                                .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (!subtitle.isNullOrBlank() && progress < 0.5f) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (searchActive) {
                    SearchFieldRow(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        hint = searchHint,
                        onNavigationClick = onNavigationClick,
                        navigationIcon = navigationIcon,
                        onCollapse = onSearchCollapse,
                        trailingActions = {},
                        blurState = blurState,
                    )
                } else {
                    SearchPill(
                        query = searchQuery,
                        hint = searchHint,
                        incognitoVisible = incognitoVisible,
                        blurState = blurState,
                        onClick = onSearchExpand,
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSearchLongPress()
                        },
                    )
                }
            }
        }
        if (effectiveMode != AppBarMode.SEARCH_ONLY && showTabs && tabs.isNotEmpty()) {
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex),
                containerColor = Color.Transparent,
            ) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = index == selectedTabIndex,
                        onClick = { onTabSelected(index) },
                        text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppBarTitle(
    title: String,
    subtitle: String?,
    incognitoVisible: Boolean,
    titleAlpha: Float,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = titleAlpha),
            modifier = Modifier.weight(1f, fill = false),
        )
        if (incognitoVisible) {
            Icon(
                Icons.Filled.VisibilityOff,
                contentDescription = null,
                modifier = Modifier.padding(start = 8.dp).size(18.dp),
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = titleAlpha),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun NavIconButton(
    onClick: (() -> Unit)?,
    icon: ImageVector?,
) {
    if (onClick != null) {
        IconButton(onClick = onClick) {
            Icon(icon ?: Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
        }
    }
}

@Composable
private fun SearchPill(
    query: String,
    hint: String,
    incognitoVisible: Boolean,
    blurState: HazeState?,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color =
            if (blurState != null) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.surfaceContainer
            },
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(24.dp))
                .blurBarBackground(blurState, MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f))
                .combinedClickable(onClick = onClick, onLongClick = onLongPress),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            Icon(Icons.Filled.Search, contentDescription = null)
            Text(
                text = query.ifEmpty { hint },
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (query.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            if (incognitoVisible) {
                Icon(Icons.Filled.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchFieldRow(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    onNavigationClick: (() -> Unit)?,
    navigationIcon: ImageVector?,
    onCollapse: () -> Unit,
    trailingActions: @Composable RowScope.() -> Unit,
    blurState: HazeState? = null,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        NavIconButton(onNavigationClick, navigationIcon)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color =
                if (blurState != null) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
            modifier =
                Modifier
                    .weight(1f)
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .blurBarBackground(blurState, MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)),
        ) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(hint, maxLines = 1) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = onCollapse) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.focusRequester(focusRequester),
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
            )
        }
        trailingActions()
        Spacer(Modifier.size(4.dp))
    }
}

@Preview(name = "Expanded + search pill")
@Composable
private fun ExpandedAppBarPreview() {
    MaterialTheme {
        Surface {
            ExpandedAppBar(
                mode = AppBarMode.EXPANDED,
                title = "Library",
                subtitle = "12 manga",
                showTabs = true,
                tabs = listOf("All", "Reading", "Completed"),
                selectedTabIndex = 0,
                searchQuery = "",
                searchHint = "Search manga",
                incognitoVisible = true,
                onSearchLongPress = {},
                trailingActions = {},
            )
        }
    }
}

@Preview(name = "Compact")
@Composable
private fun ExpandedAppBarCompactPreview() {
    MaterialTheme {
        Surface {
            ExpandedAppBar(
                mode = AppBarMode.COMPACT,
                title = "Manga details",
                onNavigationClick = {},
                trailingActions = {},
            )
        }
    }
}
