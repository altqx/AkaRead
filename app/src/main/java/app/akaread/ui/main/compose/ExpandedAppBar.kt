package app.akaread.ui.main.compose

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.chrisbanes.haze.HazeState
import app.akaread.R
import app.akaread.presentation.core.components.ExpressivePillTabRow
import app.akaread.presentation.core.components.ExpressiveSegmentedTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem
import kotlin.math.roundToInt

enum class AppBarMode { EXPANDED, COMPACT, SEARCH_ONLY }

internal val EXPANDED_TOP_ROW_DP = 56.dp
internal val EXPANDED_BIG_TITLE_DP = 64.dp
internal val EXPANDED_SEARCH_ROW_DP = 56.dp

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
    onSearchSubmit: (String) -> Unit = {},
    searchActive: Boolean = false,
    onSearchExpand: () -> Unit = {},
    onSearchCollapse: () -> Unit = {},
    onSearchLongPress: () -> Unit = {},
    searchShowAllCategoriesVisible: Boolean = false,
    searchShowAllCategoriesChecked: Boolean = false,
    onSearchShowAllCategoriesClick: (() -> Unit)? = null,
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
                .blurBarBackground(blurState, blurTint, maxSourceZIndex = 0f)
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
                        .blurBarBackground(
                            blurState,
                            containerColorOverride.copy(alpha = 0.72f),
                            maxSourceZIndex = 0f,
                        )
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
            AnimatedContent(
                targetState = effectiveMode to searchActive,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.97f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)))
                        .togetherWith(fadeOut(tween(130)))
                        .using(SizeTransform(clip = false) { _, _ -> spring(stiffness = Spring.StiffnessMediumLow) })
                },
                label = "appBarHeaderTransition",
            ) { (currentMode, isSearchOpen) ->
                if (isSearchOpen) {
                    SearchFieldRow(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onSearchSubmit = onSearchSubmit,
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
                        searchShowAllCategoriesVisible = searchShowAllCategoriesVisible,
                        searchShowAllCategoriesChecked = searchShowAllCategoriesChecked,
                        onSearchShowAllCategoriesClick = onSearchShowAllCategoriesClick,
                        showFilterButton = showFilterButton,
                        onFilterClick = onFilterClick,
                        onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                        trailingActions = trailingActions,
                        blurActive = blurState != null,
                    )
                } else {
                    when (currentMode) {
                        AppBarMode.SEARCH_ONLY -> {
                            CompactSearchHeaderRow(
                                query = searchQuery,
                                hint = searchHint.ifEmpty { title },
                                subtitle = subtitle,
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

                        AppBarMode.COMPACT -> {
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

                        AppBarMode.EXPANDED -> {
                            if (showSearchBar) {
                                MorphingSearchHeader(
                                    title = title,
                                    subtitle = subtitle,
                                    query = searchQuery,
                                    hint = searchHint.ifEmpty { title },
                                    incognitoVisible = incognitoVisible,
                                    navigationIcon = navigationIcon,
                                    onNavigationClick = onNavigationClick,
                                    showFilterButton = showFilterButton,
                                    onFilterClick = onFilterClick,
                                    onFilterButtonBoundsBottomPx = onFilterButtonBoundsBottomPx,
                                    scrollProgressProvider = scrollProgressProvider,
                                    titleAlphaProvider = titleAlphaProvider,
                                    trailingActions = trailingActions,
                                    blurActive = blurState != null,
                                    onSearchClick = onSearchExpand,
                                    onSearchLongPress = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSearchLongPress()
                                    },
                                )
                            } else {
                                MorphingTitleHeader(
                                    title = title,
                                    subtitle = subtitle,
                                    incognitoVisible = incognitoVisible,
                                    navigationIcon = navigationIcon,
                                    onNavigationClick = onNavigationClick,
                                    scrollProgressProvider = scrollProgressProvider,
                                    titleAlphaProvider = titleAlphaProvider,
                                    trailingActions = trailingActions,
                                )
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = !searchActive && showTabs && tabs.isNotEmpty(),
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(180)),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(tween(140)),
            ) {
                if (tabs.isNotEmpty()) {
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
}

@Composable
private fun AppBarTitle(
    title: String,
    subtitle: String?,
    incognitoVisible: Boolean,
    titleAlphaProvider: () -> Float,
) {
    Column(
        modifier = Modifier.graphicsLayer { alpha = titleAlphaProvider().coerceIn(0f, 1f) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style =
                    if (subtitle.isNullOrBlank()) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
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
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
private fun CompactSearchHeaderRow(
    query: String,
    hint: String,
    subtitle: String?,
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
    val showLeadingBack = onNavigationClick != null && navigationIcon != Icons.Filled.Search
    val pillShape = RoundedCornerShape(21.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = if (showLeadingBack) 4.dp else 16.dp, end = 4.dp),
    ) {
        if (showLeadingBack) {
            NavIconButton(onNavigationClick, navigationIcon)
        }
        Surface(
            shape = pillShape,
            color = pillColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = pillBorder,
            modifier =
                Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(pillShape)
                    .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Column(
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                ) {
                    Text(
                        text = query.ifEmpty { hint },
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            if (query.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (query.isEmpty() && !subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (incognitoVisible) {
                    Icon(
                        Icons.Filled.VisibilityOff,
                        contentDescription = stringResource(R.string.incognito_mode),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp).size(18.dp),
                    )
                }
            }
        }
        if (showFilterButton) {
            Spacer(Modifier.width(6.dp))
            InlineFilterButton(
                containerColor = pillColor,
                border = pillBorder,
                onClick = onFilterClick,
                onBoundsBottomPx = onFilterButtonBoundsBottomPx,
            )
        }
        Spacer(Modifier.width(4.dp))
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                trailingActions()
            }
        }
    }
}

@Composable
private fun MorphingSearchHeader(
    title: String,
    subtitle: String?,
    query: String,
    hint: String,
    incognitoVisible: Boolean,
    navigationIcon: ImageVector?,
    onNavigationClick: (() -> Unit)?,
    showFilterButton: Boolean,
    onFilterClick: () -> Unit,
    onFilterButtonBoundsBottomPx: (Int) -> Unit,
    scrollProgressProvider: () -> Float,
    titleAlphaProvider: () -> Float,
    trailingActions: @Composable RowScope.() -> Unit,
    blurActive: Boolean,
    onSearchClick: () -> Unit,
    onSearchLongPress: () -> Unit,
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
    val showLeadingBack = onNavigationClick != null && navigationIcon != Icons.Filled.Search
    val pillShape = CircleShape

    Layout(
        modifier = Modifier.fillMaxWidth().clipToBounds(),
        content = {
            Box {
                if (showLeadingBack) {
                    NavIconButton(onNavigationClick, navigationIcon)
                }
            }
            Box {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        trailingActions()
                    }
                }
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = if (subtitle.isNullOrBlank()) 10.dp else 4.dp)
                        .graphicsLayer {
                            val p = scrollProgressProvider().coerceIn(0f, 1f)
                            alpha = (1f - p * 1.9f).coerceIn(0f, 1f) * titleAlphaProvider().coerceIn(0f, 1f)
                            val scale = 1f - 0.06f * p
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        },
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (incognitoVisible) {
                            Icon(
                                Icons.Filled.VisibilityOff,
                                contentDescription = stringResource(R.string.incognito_mode),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 10.dp).size(22.dp),
                            )
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Surface(
                shape = pillShape,
                color = pillColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = pillBorder,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .clip(pillShape)
                        .combinedClickable(onClick = onSearchClick, onLongClick = onSearchLongPress),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = query.ifEmpty { hint },
                        style = MaterialTheme.typography.bodyMedium,
                        color =
                            if (query.isEmpty()) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 8.dp),
                    )
                    if (incognitoVisible) {
                        Icon(
                            Icons.Filled.VisibilityOff,
                            contentDescription = stringResource(R.string.incognito_mode),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier
                                    .padding(start = 6.dp)
                                    .size(18.dp)
                                    .graphicsLayer {
                                        val p = scrollProgressProvider().coerceIn(0f, 1f)
                                        alpha = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
                                    },
                        )
                    }
                }
            }
            Box {
                if (showFilterButton) {
                    InlineFilterButton(
                        containerColor = pillColor,
                        border = pillBorder,
                        onClick = onFilterClick,
                        onBoundsBottomPx = onFilterButtonBoundsBottomPx,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val p = scrollProgressProvider().coerceIn(0f, 1f)
        val totalWidth = constraints.maxWidth
        val topRowPx = EXPANDED_TOP_ROW_DP.roundToPx()
        val bigTitlePx = EXPANDED_BIG_TITLE_DP.roundToPx()
        val searchRowPx = EXPANDED_SEARCH_ROW_DP.roundToPx()
        val expandedHeightPx = topRowPx + bigTitlePx + searchRowPx
        val currentHeightPx = lerp(expandedHeightPx, topRowPx, p)

        val looseTop = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = topRowPx)
        val leadingPlaceable = measurables[0].measure(looseTop)
        val trailingPlaceable = measurables[1].measure(looseTop)
        val bigTitlePlaceable =
            measurables[2].measure(
                constraints.copy(minWidth = 0, maxWidth = totalWidth, minHeight = 0, maxHeight = bigTitlePx),
            )
        val filterPlaceable = measurables[4].measure(constraints.copy(minWidth = 0, minHeight = 0))

        val pad16 = 16.dp.roundToPx()
        val pad8 = 8.dp.roundToPx()
        val pad6 = 6.dp.roundToPx()
        val pad4 = 4.dp.roundToPx()
        val minPillWidth = 48.dp.roundToPx()
        val hasLeading = leadingPlaceable.width > 0
        val hasFilter = filterPlaceable.width > 0

        val startLeft = pad16
        val endLeft = if (hasLeading) pad4 + leadingPlaceable.width else pad16
        val filterReserveExpanded = if (hasFilter) filterPlaceable.width + pad8 else 0
        val filterReserveCompact = if (hasFilter) filterPlaceable.width + pad6 else 0
        val startRight = (totalWidth - pad16 - filterReserveExpanded).coerceAtLeast(startLeft + minPillWidth)
        val endRight =
            (totalWidth - pad4 - trailingPlaceable.width - pad4 - filterReserveCompact)
                .coerceAtLeast(endLeft + minPillWidth)

        val horizRaw = ((p - 0.10f) / 0.50f).coerceIn(0f, 1f)
        val horizP = horizRaw * horizRaw * (3f - 2f * horizRaw)
        val pillLeft = lerp(startLeft, endLeft, horizP)
        val pillRight = lerp(startRight, endRight, horizP)
        val pillWidth = (pillRight - pillLeft).coerceAtLeast(minPillWidth)
        val expandedPillHeight = 48.dp.roundToPx()
        val compactPillHeight = 42.dp.roundToPx()
        val pillHeight = lerp(expandedPillHeight, compactPillHeight, p)
        val startPillTop = topRowPx + bigTitlePx + 2.dp.roundToPx()
        val endPillTop = (topRowPx - compactPillHeight) / 2
        val pillTop = lerp(startPillTop, endPillTop, p)

        val pillPlaceable = measurables[3].measure(Constraints.fixed(pillWidth, pillHeight))

        layout(totalWidth, currentHeightPx) {
            if (hasLeading) {
                leadingPlaceable.placeRelative(
                    x = pad4,
                    y = (topRowPx - leadingPlaceable.height) / 2,
                )
            }
            trailingPlaceable.placeRelative(
                x = totalWidth - pad4 - trailingPlaceable.width,
                y = (topRowPx - trailingPlaceable.height) / 2,
            )
            val bigTitleLift = (22.dp.toPx() * p).roundToInt()
            bigTitlePlaceable.placeRelative(
                x = 0,
                y = topRowPx + (bigTitlePx - bigTitlePlaceable.height) - bigTitleLift,
            )
            pillPlaceable.placeRelative(
                x = pillLeft,
                y = pillTop,
            )
            if (hasFilter) {
                val filterGap = lerp(pad8, pad6, horizP)
                filterPlaceable.placeRelative(
                    x = pillLeft + pillWidth + filterGap,
                    y = pillTop + (pillHeight - filterPlaceable.height) / 2,
                )
            }
        }
    }
}

@Composable
private fun MorphingTitleHeader(
    title: String,
    subtitle: String?,
    incognitoVisible: Boolean,
    navigationIcon: ImageVector?,
    onNavigationClick: (() -> Unit)?,
    scrollProgressProvider: () -> Float,
    titleAlphaProvider: () -> Float,
    trailingActions: @Composable RowScope.() -> Unit,
) {
    Layout(
        modifier = Modifier.fillMaxWidth().clipToBounds(),
        content = {
            Box {
                NavIconButton(onNavigationClick, navigationIcon)
            }
            Box {
                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 40.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        trailingActions()
                    }
                }
            }
            Box(
                modifier =
                    Modifier.graphicsLayer {
                        val p = scrollProgressProvider().coerceIn(0f, 1f)
                        alpha = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f) * titleAlphaProvider().coerceIn(0f, 1f)
                    },
            ) {
                AppBarTitle(
                    title = title,
                    subtitle = subtitle,
                    incognitoVisible = incognitoVisible,
                    titleAlphaProvider = { 1f },
                )
            }
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = if (subtitle.isNullOrBlank()) 10.dp else 4.dp)
                        .graphicsLayer {
                            val p = scrollProgressProvider().coerceIn(0f, 1f)
                            alpha = (1f - p * 1.85f).coerceIn(0f, 1f) * titleAlphaProvider().coerceIn(0f, 1f)
                            val scale = 1f - 0.06f * p
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        },
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (incognitoVisible) {
                            Icon(
                                Icons.Filled.VisibilityOff,
                                contentDescription = stringResource(R.string.incognito_mode),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 10.dp).size(22.dp),
                            )
                        }
                    }
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val p = scrollProgressProvider().coerceIn(0f, 1f)
        val totalWidth = constraints.maxWidth
        val topRowPx = EXPANDED_TOP_ROW_DP.roundToPx()
        val bigTitlePx = EXPANDED_BIG_TITLE_DP.roundToPx()
        val currentHeightPx = lerp(topRowPx + bigTitlePx, topRowPx, p)

        val looseTop = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = topRowPx)
        val leadingPlaceable = measurables[0].measure(looseTop)
        val trailingPlaceable = measurables[1].measure(looseTop)
        val pad16 = 16.dp.roundToPx()
        val pad4 = 4.dp.roundToPx()
        val hasLeading = leadingPlaceable.width > 0
        val titleStart = if (hasLeading) pad4 + leadingPlaceable.width + pad4 else pad16
        val titleEnd = totalWidth - pad4 - trailingPlaceable.width - pad4
        val titleMaxW = (titleEnd - titleStart).coerceAtLeast(0)
        val collapsedTitlePlaceable =
            measurables[2].measure(
                constraints.copy(minWidth = 0, maxWidth = titleMaxW, minHeight = 0, maxHeight = topRowPx),
            )
        val bigTitlePlaceable =
            measurables[3].measure(
                constraints.copy(minWidth = 0, maxWidth = totalWidth, minHeight = 0, maxHeight = bigTitlePx),
            )

        layout(totalWidth, currentHeightPx) {
            if (hasLeading) {
                leadingPlaceable.placeRelative(
                    x = pad4,
                    y = (topRowPx - leadingPlaceable.height) / 2,
                )
            }
            trailingPlaceable.placeRelative(
                x = totalWidth - pad4 - trailingPlaceable.width,
                y = (topRowPx - trailingPlaceable.height) / 2,
            )
            collapsedTitlePlaceable.placeRelative(
                x = titleStart,
                y = (topRowPx - collapsedTitlePlaceable.height) / 2,
            )
            val bigTitleLift = (20.dp.toPx() * p).roundToInt()
            bigTitlePlaceable.placeRelative(
                x = 0,
                y = topRowPx + (bigTitlePx - bigTitlePlaceable.height) - bigTitleLift,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchFieldRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    hint: String,
    onNavigationClick: (() -> Unit)?,
    navigationIcon: ImageVector?,
    onClearOrCollapse: () -> Unit,
    searchShowAllCategoriesVisible: Boolean,
    searchShowAllCategoriesChecked: Boolean,
    onSearchShowAllCategoriesClick: (() -> Unit)?,
    showFilterButton: Boolean,
    onFilterClick: () -> Unit,
    onFilterButtonBoundsBottomPx: (Int) -> Unit,
    trailingActions: @Composable RowScope.() -> Unit,
    blurActive: Boolean,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isRestoredSearch = remember { query.isNotEmpty() }
    LaunchedEffect(Unit) {
        if (!isRestoredSearch) runCatching { focusRequester.requestFocus() }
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(
                            onSearch = {
                                onSearchSubmit(query)
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            },
                        ),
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
                if (searchShowAllCategoriesVisible && onSearchShowAllCategoriesClick != null) {
                    IconButton(
                        onClick = onSearchShowAllCategoriesClick,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            painter =
                                painterResource(
                                    if (searchShowAllCategoriesChecked) {
                                        R.drawable.ic_unfold_less_horizontal_24dp
                                    } else {
                                        R.drawable.ic_unfold_more_horizontal_24dp
                                    },
                                ),
                            contentDescription = stringResource(R.string.show_all_categories),
                            tint =
                                if (searchShowAllCategoriesChecked) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                        )
                    }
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
