package eu.kanade.tachiyomi.ui.main.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import eu.kanade.tachiyomi.R

enum class AppBarMode { EXPANDED, COMPACT, SEARCH_ONLY }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandedAppBar(
    mode: AppBarMode,
    title: String,
    subtitle: String? = null,
    showSearchBar: Boolean = false,
    showFilterButton: Boolean = false,
    onFilterClick: () -> Unit = {},
    onFilterButtonBoundsBottomPx: (Int) -> Unit = {},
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
    toolbarTitleAlphaOverride: Float? = null,
    containerColorOverride: Color? = null,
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
    val progress by animateFloatAsState(
        targetValue = scrollProgress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "appBarCollapse",
    )
    val haptic = LocalHapticFeedback.current

    val defaultSurfaceColor =
        lerp(
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.surfaceContainer,
            progress,
        )
    val animatedContainerColor by animateColorAsState(
        targetValue = containerColorOverride ?: defaultSurfaceColor,
        label = "appBarContainerColor",
    )

    val containerModifier =
        if (blurState != null && containerColorOverride == null) {
            Modifier.blurBarBackground(blurState, animatedContainerColor.copy(alpha = 0.72f))
        } else {
            Modifier.background(animatedContainerColor)
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .then(containerModifier),
    ) {
        when (effectiveMode) {
            AppBarMode.SEARCH_ONLY -> {
                if (searchActive) {
                    SearchFieldRow(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        hint = searchHint,
                        onNavigationClick = onSearchCollapse,
                        navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClearOrCollapse = {
                            if (searchQuery.isNotEmpty()) {
                                onSearchQueryChange("")
                            } else {
                                onSearchCollapse()
                            }
                        },
                        showFilterButton = showFilterButton,
                        onFilterClick = onFilterClick,
                        onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                        trailingActions = trailingActions,
                        blurActive = blurState != null,
                    )
                } else {
                    SearchPillRow(
                        query = searchQuery,
                        hint = searchHint.ifEmpty { title },
                        incognitoVisible = incognitoVisible,
                        navigationIcon = navigationIcon,
                        onNavigationClick = onNavigationClick,
                        showFilterButton = showFilterButton,
                        onFilterClick = onFilterClick,
                        onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                        trailingActions = trailingActions,
                        blurActive = blurState != null,
                        onClick = onSearchExpand,
                        onLongPress = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSearchLongPress()
                        },
                    )
                }
            }

            AppBarMode.COMPACT -> {
                if (searchActive) {
                    SearchFieldRow(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        hint = searchHint,
                        onNavigationClick = onSearchCollapse,
                        navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClearOrCollapse = {
                            if (searchQuery.isNotEmpty()) {
                                onSearchQueryChange("")
                            } else {
                                onSearchCollapse()
                            }
                        },
                        showFilterButton = showFilterButton,
                        onFilterClick = onFilterClick,
                        onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                        trailingActions = trailingActions,
                        blurActive = blurState != null,
                    )
                } else {
                    val titleAlpha = (toolbarTitleAlphaOverride ?: 1f).coerceIn(0f, 1f)
                    TopAppBar(
                        title = {
                            AppBarTitle(title, subtitle, incognitoVisible, titleAlpha = titleAlpha)
                        },
                        navigationIcon = {
                            NavIconButton(onNavigationClick, navigationIcon)
                        },
                        actions = trailingActions,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    )
                }
            }

            AppBarMode.EXPANDED -> {
                if (searchActive) {
                    SearchFieldRow(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        hint = searchHint,
                        onNavigationClick = onSearchCollapse,
                        navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClearOrCollapse = {
                            if (searchQuery.isNotEmpty()) {
                                onSearchQueryChange("")
                            } else {
                                onSearchCollapse()
                            }
                        },
                        showFilterButton = showFilterButton,
                        onFilterClick = onFilterClick,
                        onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                        trailingActions = trailingActions,
                        blurActive = blurState != null,
                    )
                } else {
                    val collapsedTitleAlpha = ((progress - 0.35f) / 0.65f).coerceIn(0f, 1f)
                    val bigTitleAlpha = (1f - progress * 1.6f).coerceIn(0f, 1f)
                    val bigTitleHeight = (80f * (1f - progress)).dp

                    TopAppBar(
                        title = {
                            AppBarTitle(
                                title = title,
                                subtitle = subtitle,
                                incognitoVisible = incognitoVisible,
                                titleAlpha = collapsedTitleAlpha,
                            )
                        },
                        navigationIcon = {
                            NavIconButton(onNavigationClick, navigationIcon)
                        },
                        actions = trailingActions,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    )
                    if (bigTitleHeight > 0.5.dp) {
                        Column(
                            verticalArrangement = Arrangement.Bottom,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(bigTitleHeight)
                                    .clipToBounds()
                                    .alpha(bigTitleAlpha)
                                    .padding(horizontal = 20.dp)
                                    .padding(bottom = 12.dp),
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!subtitle.isNullOrBlank()) {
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
                    if (showSearchBar) {
                        SearchPillRow(
                            query = searchQuery,
                            hint = searchHint,
                            incognitoVisible = incognitoVisible,
                            navigationIcon = null,
                            onNavigationClick = null,
                            showFilterButton = showFilterButton,
                            onFilterClick = onFilterClick,
                            onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                            trailingActions = {},
                            blurActive = blurState != null,
                            onClick = onSearchExpand,
                            onLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSearchLongPress()
                            },
                        )
                    }
                }
            }
        }
        if (effectiveMode != AppBarMode.SEARCH_ONLY && !searchActive && showTabs && tabs.isNotEmpty()) {
            val safeIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)
            if (tabs.size <= 4) {
                PrimaryTabRow(
                    selectedTabIndex = safeIndex,
                    containerColor = Color.Transparent,
                ) {
                    tabs.forEachIndexed { index, label ->
                        Tab(
                            selected = index == safeIndex,
                            onClick = { onTabSelected(index) },
                            text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            } else {
                PrimaryScrollableTabRow(
                    selectedTabIndex = safeIndex,
                    containerColor = Color.Transparent,
                    edgePadding = 16.dp,
                ) {
                    tabs.forEachIndexed { index, label ->
                        Tab(
                            selected = index == safeIndex,
                            onClick = { onTabSelected(index) },
                            text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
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
        if (incognitoVisible && titleAlpha > 0.01f) {
            Icon(
                Icons.Filled.VisibilityOff,
                contentDescription = stringResource(R.string.incognito_mode),
                tint = LocalContentColor.current.copy(alpha = titleAlpha),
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
        val resolvedIcon = icon ?: Icons.AutoMirrored.Filled.ArrowBack
        val description =
            if (resolvedIcon == Icons.Filled.Search) {
                stringResource(R.string.search)
            } else {
                stringResource(R.string.back)
            }
        IconButton(onClick = onClick) {
            Icon(resolvedIcon, contentDescription = description)
        }
    }
}

@Composable
private fun SearchPillRow(
    query: String,
    hint: String,
    incognitoVisible: Boolean,
    navigationIcon: ImageVector?,
    onNavigationClick: (() -> Unit)?,
    showFilterButton: Boolean,
    onFilterClick: () -> Unit,
    onFilterButtonBoundsBottomPx: (Int) -> Unit,
    trailingActions: @Composable RowScope.() -> Unit,
    blurActive: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val pillColor =
        if (blurActive) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier =
                Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = if (onNavigationClick != null) 4.dp else 16.dp, end = 8.dp),
            ) {
                if (onNavigationClick != null) {
                    NavIconButton(onNavigationClick, navigationIcon)
                } else {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
                    Icon(
                        Icons.Filled.VisibilityOff,
                        contentDescription = stringResource(R.string.incognito_mode),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 6.dp).size(18.dp),
                    )
                }
                trailingActions()
            }
        }
        if (showFilterButton) {
            Spacer(Modifier.width(8.dp))
            InlineFilterButton(
                containerColor = pillColor,
                onClick = onFilterClick,
                onBoundsBottomPx = onFilterButtonBoundsBottomPx,
            )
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
    onClearOrCollapse: () -> Unit,
    showFilterButton: Boolean,
    onFilterClick: () -> Unit,
    onFilterButtonBoundsBottomPx: (Int) -> Unit,
    trailingActions: @Composable RowScope.() -> Unit,
    blurActive: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    val pillColor =
        if (blurActive) {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NavIconButton(onNavigationClick, navigationIcon)
                TextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = {
                        Text(
                            text = hint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = onClearOrCollapse) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                )
                trailingActions()
            }
        }
        if (showFilterButton) {
            Spacer(Modifier.width(8.dp))
            InlineFilterButton(
                containerColor = pillColor,
                onClick = onFilterClick,
                onBoundsBottomPx = onFilterButtonBoundsBottomPx,
            )
        }
    }
}

@Composable
private fun InlineFilterButton(
    containerColor: Color,
    onClick: () -> Unit,
    onBoundsBottomPx: (Int) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier =
            Modifier
                .size(52.dp)
                .onGloballyPositioned { coords ->
                    onBoundsBottomPx(coords.boundsInWindow().bottom.toInt())
                },
    ) {
        Box(contentAlignment = Alignment.Center) {
            IconButton(onClick = onClick) {
                Icon(
                    painterResource(R.drawable.ic_filter_alt_24dp),
                    contentDescription = stringResource(R.string.filter),
                )
            }
        }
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
                showSearchBar = true,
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
