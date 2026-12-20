package app.akaread.ui.main.compose

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.rememberHazeState
import app.akaread.R
import app.akaread.ui.main.MainActivity
import app.akaread.ui.navigation.AkaNavDisplay
import app.akaread.ui.navigation.AkaNavKey
import kotlinx.coroutines.flow.collectLatest

@OptIn(ExperimentalHazeApi::class)
@Composable
fun MainShellHost(
    activity: MainActivity,
    state: MainShellState,
    containerHost: View,
    navBackStack: List<AkaNavKey> = activity.navigator.backStack,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, activity) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            activity.syncShellFromShim()
            activity.observeShellSyncRequests().collectLatest {
                withFrameNanos { }
                activity.syncShellFromShim()
            }
        }
    }

    LaunchedEffect(state.selectedMainTab) {
        state.appBarScrollProgress = 0f
        state.bottomBarHiddenProgress = 0f
    }

    val effectiveMode =
        when {
            state.actionModeActive -> AppBarMode.COMPACT
            state.searchActive && !(state.useLargeToolbar && !state.smallToolbar) -> AppBarMode.SEARCH_ONLY
            state.floatingSearch && state.smallToolbar -> AppBarMode.SEARCH_ONLY
            state.floatingSearch && !state.useLargeToolbar -> AppBarMode.SEARCH_ONLY
            !state.useLargeToolbar || state.smallToolbar -> AppBarMode.COMPACT
            else -> AppBarMode.EXPANDED
        }

    val onRoot = state.stackSize <= 1 && !state.isSearchActivity
    val navClick: (() -> Unit)? =
        when {
            state.searchActive -> ({ activity.collapseSearchFromShell() })
            !onRoot -> ({ activity.handleAppBarNavigationClick() })
            effectiveMode == AppBarMode.SEARCH_ONLY -> ({ activity.expandSearchNow() })
            else -> null
        }
    val navIcon: ImageVector? =
        when {
            state.searchActive -> Icons.AutoMirrored.Filled.ArrowBack
            !onRoot -> Icons.AutoMirrored.Filled.ArrowBack
            effectiveMode == AppBarMode.SEARCH_ONLY -> Icons.Filled.Search
            else -> null
        }

    val badges =
        remember(state.browseBadge, state.recentsBadge) {
            buildMap<MainTab, Int> {
                if (state.browseBadge > 0) put(MainTab.Browse, state.browseBadge)
                if (state.recentsBadge > 0) put(MainTab.Recents, state.recentsBadge)
            }
        }

    val density = LocalDensity.current
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val statusTopDp = with(density) { statusBarTopPx.toDp() }
    val showSearchBar = state.floatingSearch

    val topRowDp = 56.dp
    val searchRowDp = 58.dp
    val tabsDp =
        if (state.showTabs && state.tabs.isNotEmpty()) {
            if (state.tabs.size <= 4) 56.dp else 48.dp
        } else {
            0.dp
        }
    val restingBarDp =
        when {
            state.actionModeActive -> 64.dp
            !state.appBarVisible -> 0.dp
            state.searchActive -> 68.dp
            effectiveMode == AppBarMode.SEARCH_ONLY -> searchRowDp
            effectiveMode == AppBarMode.COMPACT -> topRowDp + tabsDp
            else -> topRowDp + (if (showSearchBar) searchRowDp else 0.dp) + tabsDp
        }
    val restingBarPx = with(density) { restingBarDp.roundToPx() }
    SideEffect {
        if (state.statusBarHeightPx != statusBarTopPx) state.statusBarHeightPx = statusBarTopPx
        if (state.navBarHeightPx != navBarBottomPx) state.navBarHeightPx = navBarBottomPx
        if (state.restingAppBarHeightPx != restingBarPx) state.restingAppBarHeightPx = restingBarPx
    }

    val blurBarsEnabled = rememberBlurBarsEnabled()
    val hazeState = rememberHazeState()
    val blurState = if (blurBarsEnabled) hazeState else null

    val horizontalSystemInsets =
        WindowInsets.systemBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal)

    CompositionLocalProvider(
        LocalBlurBarsEnabled provides blurBarsEnabled,
        LocalHazeState provides blurState,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            val mainContentPane: @Composable (Modifier) -> Unit = { paneModifier ->
                Box(paneModifier.windowInsetsPadding(horizontalSystemInsets)) {
                    AkaNavDisplay(
                        backStack = navBackStack,
                        onPop = { activity.handleNavBack() },
                        entryContent = { key, _ ->
                            SideEffect {
                                if (state.currentNavKey != key) {
                                    state.currentNavKey = key
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )

                    AndroidView(
                        factory = {
                            (containerHost.parent as? ViewGroup)?.removeView(containerHost)
                            containerHost
                        },
                        modifier = Modifier.fillMaxSize().blurBarSource(blurState),
                    )

                    if (state.actionModeActive) {
                        Surface(
                            color =
                                if (blurState != null) {
                                    Color.Transparent
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .blurBarBackground(
                                        blurState,
                                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                                    ),
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                if (statusTopDp > 0.dp) {
                                    Spacer(Modifier.fillMaxWidth().height(statusTopDp))
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .height(64.dp)
                                            .padding(horizontal = 4.dp)
                                            .onSizeChanged { state.actualAppBarHeightPx = it.height },
                                ) {
                                    IconButton(onClick = { activity.finishShellActionMode() }) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.close),
                                        )
                                    }
                                    Text(
                                        text = state.actionModeTitle.orEmpty(),
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    ShellMenuActions(
                                        items = state.actionModeItems,
                                        maxInline = 4,
                                        onDispatch = { activity.dispatchShellActionModeItem(it) },
                                    )
                                }
                            }
                        }
                    } else if (state.appBarVisible) {
                        val surfaceColor = MaterialTheme.colorScheme.surface
                        val surfaceContainerColor = MaterialTheme.colorScheme.surfaceContainer
                        val hairlineBaseColor = MaterialTheme.colorScheme.outlineVariant
                        val containerOverride =
                            state.appBarContainerColor
                                ?: if (state.statusBarTransparent && !state.appBarSolid) Color.Transparent else null
                        val isImmersiveBar = state.appBarContainerColor != null
                        val canCollapseAppBar = !isImmersiveBar && !state.searchActive
                        val topRowPx = with(density) { topRowDp.toPx() }
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth(),
                        ) {
                            if (statusTopDp > 0.dp) {
                                val transparentStatus =
                                    state.statusBarTransparent && !state.appBarSolid && state.appBarContainerColor == null
                                val blurStatusBar = blurState != null && !transparentStatus && state.appBarContainerColor == null
                                val overrideColor = state.appBarContainerColor
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .height(statusTopDp),
                                ) {
                                    when {
                                        transparentStatus -> Unit
                                        overrideColor != null -> {
                                            if (overrideColor.alpha > 0.01f) {
                                                val fillModifier =
                                                    if (blurState != null) {
                                                        Modifier.blurBarBackground(
                                                            blurState,
                                                            overrideColor.copy(alpha = 0.72f),
                                                        )
                                                    } else {
                                                        Modifier.background(overrideColor.copy(alpha = 1f))
                                                    }
                                                Box(
                                                    modifier =
                                                        Modifier
                                                            .fillMaxSize()
                                                            .graphicsLayer { alpha = overrideColor.alpha }
                                                            .then(fillModifier),
                                                )
                                            }
                                        }
                                        blurStatusBar -> {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .fillMaxSize()
                                                        .blurBarBackground(blurState, surfaceColor.copy(alpha = 0.72f))
                                                        .drawBehind {
                                                            val p = state.appBarScrollProgress.coerceIn(0f, 1f)
                                                            if (p > 0.01f) {
                                                                drawRect(surfaceContainerColor.copy(alpha = 0.22f * p))
                                                            }
                                                            if (canCollapseAppBar && !state.isTablet && p > 0.85f) {
                                                                val edgeAlpha = ((p - 0.85f) / 0.15f).coerceIn(0f, 1f)
                                                                val strokePx = 0.5.dp.toPx()
                                                                drawLine(
                                                                    color = hairlineBaseColor.copy(alpha = 0.35f * edgeAlpha),
                                                                    start = Offset(0f, size.height - strokePx / 2f),
                                                                    end = Offset(size.width, size.height - strokePx / 2f),
                                                                    strokeWidth = strokePx,
                                                                )
                                                            }
                                                        },
                                            )
                                        }
                                        else -> {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .fillMaxSize()
                                                        .drawBehind {
                                                            val p = state.appBarScrollProgress.coerceIn(0f, 1f)
                                                            drawRect(lerp(surfaceColor, surfaceContainerColor, p))
                                                            if (canCollapseAppBar && !state.isTablet && p > 0.85f) {
                                                                val edgeAlpha = ((p - 0.85f) / 0.15f).coerceIn(0f, 1f)
                                                                val strokePx = 0.5.dp.toPx()
                                                                drawLine(
                                                                    color = hairlineBaseColor.copy(alpha = 0.35f * edgeAlpha),
                                                                    start = Offset(0f, size.height - strokePx / 2f),
                                                                    end = Offset(size.width, size.height - strokePx / 2f),
                                                                    strokeWidth = strokePx,
                                                                )
                                                            }
                                                        },
                                            )
                                        }
                                    }
                                }
                            }
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clipToBounds()
                                        .onSizeChanged { state.actualAppBarHeightPx = it.height },
                            ) {
                                ExpandedAppBar(
                                    mode = effectiveMode,
                                    title = state.title.ifEmpty { state.searchTitleText.orEmpty() },
                                    subtitle = null,
                                    showSearchBar = showSearchBar,
                                    showFilterButton = state.filterButtonVisible && !state.actionModeActive,
                                    onFilterClick = { activity.onShellFilterClick() },
                                    onFilterButtonBoundsBottomPx = { state.filterButtonAnchorBottomPx = it },
                                    showTabs = state.showTabs,
                                    tabs = state.tabs,
                                    selectedTabIndex = state.selectedTabIndex,
                                    onTabSelected = { activity.onShellTabSelected(it) },
                                    searchQuery = state.searchQuery,
                                    onSearchQueryChange = { activity.onShellSearchQueryChange(it) },
                                    searchActive = state.searchActive,
                                    onSearchExpand = { activity.expandSearchNow() },
                                    onSearchCollapse = { activity.collapseSearchFromShell() },
                                    onSearchLongPress = { activity.onShellSearchLongPress() },
                                    onNavigationClick = navClick,
                                    navigationIcon = navIcon,
                                    scrollProgressProvider = { state.appBarScrollProgress },
                                    titleAlphaProvider = { state.toolbarTitleAlpha ?: 1f },
                                    containerColorOverride = containerOverride,
                                    useLargeToolbar = state.useLargeToolbar,
                                    incognitoVisible = state.incognitoVisible,
                                    searchHint = state.searchHint.ifEmpty { state.searchTitleText.orEmpty() },
                                    blurState = blurState,
                                    modifier =
                                        Modifier.graphicsLayer {
                                            if (!canCollapseAppBar) {
                                                translationY = 0f
                                                return@graphicsLayer
                                            }
                                            val p = state.appBarScrollProgress.coerceIn(0f, 1f)
                                            val collapsePx =
                                                if (state.isTablet) {
                                                    if (effectiveMode == AppBarMode.EXPANDED && showSearchBar) topRowPx else 0f
                                                } else {
                                                    size.height
                                                }
                                            translationY = -collapsePx * p
                                        },
                                    trailingActions = {
                                        if (effectiveMode == AppBarMode.COMPACT && state.hasSearch && !state.searchActive) {
                                            IconButton(onClick = { activity.expandSearchNow() }) {
                                                Icon(
                                                    Icons.Filled.Search,
                                                    contentDescription = stringResource(R.string.search),
                                                )
                                            }
                                        }
                                        ShellMenuActions(
                                            items = state.menuItems,
                                            maxInline = if (effectiveMode == AppBarMode.SEARCH_ONLY) 2 else 3,
                                            onDispatch = { activity.dispatchShellMenuItem(it) },
                                        )
                                    },
                                )
                            }
                        }
                    }

                    if (!state.isTablet) {
                        MainBottomBar(
                            selected = state.selectedMainTab,
                            badges = badges,
                            recentsBadgeMuted = state.recentsBadgeMuted,
                            onSelect = { activity.onMainTabSelected(it) },
                            onLongPress = { activity.onMainTabLongPress(it) },
                            visible = state.bottomNavVisible,
                            blurState = blurState,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .onSizeChanged { state.bottomBarHeightPx = it.height }
                                    .graphicsLayer {
                                        translationY = size.height * state.bottomBarHiddenProgress
                                    },
                        )
                    }

                    val restingBottomBarVisiblePx =
                        if (!state.isTablet && state.bottomNavVisible) {
                            val barPx = state.bottomBarHeightPx.takeIf { it > 0 } ?: with(density) { 80.dp.roundToPx() }
                            (barPx - navBarBottomPx).coerceAtLeast(0)
                        } else {
                            0
                        }
                    val restingBottomBarVisibleDp = with(density) { restingBottomBarVisiblePx.toDp() }

                    SnackbarHost(
                        hostState = state.snackbarHostState,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .imePadding()
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 8.dp,
                                    bottom = restingBottomBarVisibleDp + 12.dp,
                                ).graphicsLayer {
                                    translationY =
                                        if (restingBottomBarVisiblePx > 0) {
                                            restingBottomBarVisiblePx * state.bottomBarHiddenProgress
                                        } else {
                                            0f
                                        }
                                },
                    ) { data ->
                        val snackbarShape = RoundedCornerShape(16.dp)
                        Snackbar(
                            snackbarData = data,
                            shape = snackbarShape,
                            containerColor =
                                if (blurState != null) {
                                    Color.Transparent
                                } else {
                                    MaterialTheme.colorScheme.inverseSurface
                                },
                            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                            actionColor = MaterialTheme.colorScheme.inversePrimary,
                            modifier =
                                Modifier
                                    .clip(snackbarShape)
                                    .blurBarBackground(
                                        blurState,
                                        MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.82f),
                                        blurRadius = 18.dp,
                                    ),
                        )
                    }
                }
            }

            if (state.isTablet) {
                Row(Modifier.fillMaxSize()) {
                    if (state.bottomNavVisible) {
                        MainSideRail(
                            expanded = state.sideRailExpanded,
                            showToggle = state.showSideRailToggle,
                            selected = state.selectedMainTab,
                            recentsItem = state.recentsItem,
                            badges = badges,
                            recentsBadgeMuted = state.recentsBadgeMuted,
                            onSelect = { activity.onMainTabSelected(it) },
                            onRecentsSubSelect = { activity.onMainRecentsSubSelected(it) },
                            onSettingsClick = { activity.showSettings() },
                            onToggleExpanded = { activity.onSideRailToggle() },
                            onLongPress = { activity.onMainTabLongPress(it) },
                            blurState = blurState,
                        )
                    }
                    mainContentPane(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                mainContentPane(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun RowScope.ShellMenuActions(
    items: List<ShellMenuItem>,
    maxInline: Int,
    onDispatch: (Int) -> Unit,
) {
    if (items.isEmpty()) return

    val (inlineItems, overflowItems) =
        remember(items, maxInline) {
            val inlineCandidates = items.filter { it.isActionButton && it.icon != null }
            val explicitOverflow = items.filter { !it.isActionButton || it.icon == null }
            val inlineLimit = if (explicitOverflow.isNotEmpty()) (maxInline - 1).coerceAtLeast(1) else maxInline
            inlineCandidates.take(inlineLimit) to (inlineCandidates.drop(inlineLimit) + explicitOverflow)
        }

    inlineItems.forEach { item ->
        if (item.hasSubMenu && item.subMenuItems.isNotEmpty()) {
            var subExpanded by remember(item.id) { mutableStateOf(false) }
            Box {
                ShellMenuIconButton(item) { subExpanded = true }
                ShellSubMenuDropdown(
                    expanded = subExpanded,
                    items = item.subMenuItems,
                    onDismiss = { subExpanded = false },
                    onDispatch = { id ->
                        subExpanded = false
                        onDispatch(id)
                    },
                )
            }
        } else {
            ShellMenuIconButton(item) { onDispatch(item.id) }
        }
    }

    if (overflowItems.isNotEmpty()) {
        var overflowExpanded by remember { mutableStateOf(false) }
        var activeSubMenu by remember { mutableStateOf<ShellMenuItem?>(null) }

        Box {
            IconButton(onClick = {
                activeSubMenu = null
                overflowExpanded = true
            }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more),
                )
            }
            DropdownMenu(
                expanded = overflowExpanded,
                onDismissRequest = {
                    overflowExpanded = false
                    activeSubMenu = null
                },
            ) {
                val sub = activeSubMenu
                if (sub != null) {
                    DropdownMenuItem(
                        text = { Text(sub.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                            )
                        },
                        onClick = { activeSubMenu = null },
                    )
                    sub.subMenuItems.forEach { child ->
                        DropdownMenuItem(
                            text = { Text(child.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            enabled = child.enabled,
                            trailingIcon =
                                if (child.isCheckable && child.isChecked) {
                                    { Icon(Icons.Filled.Check, contentDescription = null) }
                                } else {
                                    null
                                },
                            onClick = {
                                overflowExpanded = false
                                activeSubMenu = null
                                onDispatch(child.id)
                            },
                        )
                    }
                } else {
                    overflowItems.forEach { item ->
                        DropdownMenuItem(
                            text = { Text(item.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            enabled = item.enabled,
                            trailingIcon =
                                when {
                                    item.hasSubMenu && item.subMenuItems.isNotEmpty() -> {
                                        { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) }
                                    }
                                    item.isCheckable && item.isChecked -> {
                                        { Icon(Icons.Filled.Check, contentDescription = null) }
                                    }
                                    else -> null
                                },
                            onClick = {
                                if (item.hasSubMenu && item.subMenuItems.isNotEmpty()) {
                                    activeSubMenu = item
                                } else {
                                    overflowExpanded = false
                                    onDispatch(item.id)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShellSubMenuDropdown(
    expanded: Boolean,
    items: List<ShellMenuItem>,
    onDismiss: () -> Unit,
    onDispatch: (Int) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        items.forEach { child ->
            DropdownMenuItem(
                text = { Text(child.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                enabled = child.enabled,
                trailingIcon =
                    if (child.isCheckable && child.isChecked) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                onClick = { onDispatch(child.id) },
            )
        }
    }
}

@Composable
private fun ShellMenuIconButton(
    item: ShellMenuItem,
    onClick: () -> Unit,
) {
    val iconPx = with(LocalDensity.current) { 24.dp.roundToPx() }
    val bitmap =
        remember(item.icon, iconPx) {
            item.icon?.let { icon ->
                runCatching { icon.toBitmap(iconPx, iconPx) }.getOrNull()
            }
        }
    IconButton(onClick = onClick, enabled = item.enabled) {
        if (bitmap != null) {
            Icon(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = item.title,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}
