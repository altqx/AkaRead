package app.akaread.ui.main.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import app.akaread.R
import app.akaread.presentation.core.components.ExpressivePillTabRow
import app.akaread.presentation.core.components.ExpressiveSegmentedTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem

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
    scrollProgressProvider: () -> Float = { 0f },
    titleAlphaProvider: () -> Float = { 1f },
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
    val haptic = LocalHapticFeedback.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val surfaceContainerColor = MaterialTheme.colorScheme.surfaceContainer
    val blurTint = remember(surfaceColor) { surfaceColor.copy(alpha = 0.72f) }
    val hairlineBaseColor = MaterialTheme.colorScheme.outlineVariant

    val containerModifier =
        if (blurState != null && containerColorOverride == null) {
            Modifier
                .blurBarBackground(blurState, blurTint)
                .drawBehind {
                    val progress = scrollProgressProvider().coerceIn(0f, 1f)
                    if (progress > 0.01f) {
                        drawRect(color = surfaceContainerColor.copy(alpha = 0.22f * progress))
                        val strokePx = 0.5.dp.toPx()
                        drawLine(
                            color = hairlineBaseColor.copy(alpha = 0.35f * progress),
                            start = Offset(0f, size.height - strokePx / 2f),
                            end = Offset(size.width, size.height - strokePx / 2f),
                            strokeWidth = strokePx,
                        )
                    }
                }
        } else if (containerColorOverride != null) {
            Modifier
        } else {
            Modifier.drawBehind {
                val progress = scrollProgressProvider().coerceIn(0f, 1f)
                drawRect(lerp(surfaceColor, surfaceContainerColor, progress))
                if (progress > 0.01f) {
                    val strokePx = 0.5.dp.toPx()
                    drawLine(
                        color = hairlineBaseColor.copy(alpha = 0.35f * progress),
                        start = Offset(0f, size.height - strokePx / 2f),
                        end = Offset(size.width, size.height - strokePx / 2f),
                        strokeWidth = strokePx,
                    )
                }
            }
        }

    Box(modifier = modifier.fillMaxWidth()) {
        if (containerColorOverride != null && containerColorOverride.alpha > 0.01f) {
            val fillModifier =
                if (blurState != null) {
                    Modifier
                        .blurBarBackground(blurState, containerColorOverride.copy(alpha = 0.72f))
                        .drawBehind {
                            val strokePx = 0.5.dp.toPx()
                            drawLine(
                                color = hairlineBaseColor.copy(alpha = 0.35f),
                                start = Offset(0f, size.height - strokePx / 2f),
                                end = Offset(size.width, size.height - strokePx / 2f),
                                strokeWidth = strokePx,
                            )
                        }
                } else {
                    Modifier.background(containerColorOverride.copy(alpha = 1f))
                }
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = containerColorOverride.alpha }
                        .then(fillModifier),
            )
        }
        Column(
            modifier =
                Modifier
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
                    TopAppBar(
                        expandedHeight = 56.dp,
                        title = {
                            AppBarTitle(title, subtitle, incognitoVisible, titleAlphaProvider = titleAlphaProvider)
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
                    TopAppBar(
                        expandedHeight = 56.dp,
                        title = {
                            AppBarTitle(
                                title = title,
                                subtitle = subtitle,
                                incognitoVisible = incognitoVisible,
                                titleAlphaProvider = titleAlphaProvider,
                            )
                        },
                        navigationIcon = {
                            NavIconButton(onNavigationClick, navigationIcon)
                        },
                        actions = trailingActions,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    )
                    if (showSearchBar) {
                        SearchPillRow(
                            query = searchQuery,
                            hint = searchHint,
                            incognitoVisible = false,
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
            val tabItems = remember(tabs) { tabs.map { ExpressiveTabItem(it) } }
            if (tabs.size <= 4) {
                ExpressiveSegmentedTabRow(
                    tabs = tabItems,
                    selectedIndex = safeIndex,
                    onTabSelected = onTabSelected,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            } else {
                ExpressivePillTabRow(
                    tabs = tabItems,
                    selectedIndex = safeIndex,
                    onTabSelected = onTabSelected,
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
    titleAlphaProvider: () -> Float,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.graphicsLayer { alpha = titleAlphaProvider().coerceIn(0f, 1f) },
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (incognitoVisible) {
            Icon(
                Icons.Filled.VisibilityOff,
                contentDescription = stringResource(R.string.incognito_mode),
                tint = LocalContentColor.current,
                modifier = Modifier.padding(start = 8.dp).size(18.dp),
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    val pillBorder =
        if (blurActive) {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        } else {
            null
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = pillBorder,
            modifier =
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = if (onNavigationClick != null) 4.dp else 14.dp, end = 6.dp),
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
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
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
                border = pillBorder,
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
    val pillBorder =
        if (blurActive) {
            BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        } else {
            null
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = pillBorder,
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
                border = pillBorder,
                onClick = onFilterClick,
                onBoundsBottomPx = onFilterButtonBoundsBottomPx,
            )
        }
    }
}

@Composable
private fun InlineFilterButton(
    containerColor: Color,
    border: BorderStroke?,
    onClick: () -> Unit,
    onBoundsBottomPx: (Int) -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = border,
        modifier =
            Modifier
                .size(48.dp)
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

@Preview(name = "Compact title + search pill")
@Composable
private fun ExpandedAppBarPreview() {
    MaterialTheme {
        Surface {
            ExpandedAppBar(
                mode = AppBarMode.EXPANDED,
                title = "Library",
                showSearchBar = true,
                showFilterButton = true,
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
