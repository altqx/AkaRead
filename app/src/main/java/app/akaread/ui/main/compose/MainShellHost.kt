package app.akaread.ui.main.compose

import android.view.View
import android.view.ViewGroup
import androidx.activity.BackEventCompat
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import app.akaread.presentation.core.components.AkaDropdownMenu
import app.akaread.presentation.core.components.AkaDropdownMenuDivider
import app.akaread.presentation.core.components.AkaDropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import app.akaread.ui.navigation.LocalSharedTransitionScope
import app.akaread.ui.navigation.PredictiveBackGeometry
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.pow

@OptIn(ExperimentalHazeApi::class)
@Composable
fun MainShellHost(
    activity: MainActivity,
    state: MainShellState,
    containerHost: View,
    navBackStack: List<AkaNavKey> = activity.navigator.backStack,
    onSearchSubmit: (String) -> Unit = {},
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, activity) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            activity.syncShellFromShim()
            activity.observeShellSyncRequests().conflate().collect {
                withFrameNanos { }
                activity.syncShellFromShim()
            }
        }
    }

    LaunchedEffect(state.selectedMainTab) {
        state.appBarScrollProgress = 0f
        state.bottomBarHiddenProgress = 0f
        state.clearSheetBackdrop()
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

    val topRowDp = EXPANDED_TOP_ROW_DP
    val bigTitleDp = EXPANDED_BIG_TITLE_DP
    val searchRowDp = EXPANDED_SEARCH_ROW_DP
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
            effectiveMode == AppBarMode.SEARCH_ONLY -> topRowDp + tabsDp
            effectiveMode == AppBarMode.COMPACT -> topRowDp + tabsDp
            else -> topRowDp + bigTitleDp + (if (showSearchBar) searchRowDp else 0.dp) + tabsDp
        }
    val isImmersiveBar = state.appBarContainerColor != null
    val canCollapseAppBar = !isImmersiveBar && !state.searchActive
    val hasMorphingHeader = effectiveMode == AppBarMode.EXPANDED && canCollapseAppBar
    val collapseScrollRangeDp =
        when {
            hasMorphingHeader && showSearchBar -> 220.dp
            hasMorphingHeader -> 160.dp
            else -> restingBarDp
        }
    val restingBarPx = with(density) { restingBarDp.roundToPx() }
    val collapseScrollRangePx = with(density) { collapseScrollRangeDp.roundToPx() }
    SideEffect {
        if (state.statusBarHeightPx != statusBarTopPx) state.statusBarHeightPx = statusBarTopPx
        if (state.navBarHeightPx != navBarBottomPx) state.navBarHeightPx = navBarBottomPx
        if (state.restingAppBarHeightPx != restingBarPx) state.restingAppBarHeightPx = restingBarPx
        if (state.actualAppBarHeightPx != collapseScrollRangePx) state.actualAppBarHeightPx = collapseScrollRangePx
        if (state.hasMorphingHeader != hasMorphingHeader) state.hasMorphingHeader = hasMorphingHeader
    }

    val blurBarsEnabled = rememberBlurBarsEnabled()
    val hazeState = rememberHazeState()
    val blurState = if (blurBarsEnabled) hazeState else null

    LaunchedEffect(
        blurState,
        state.selectedMainTab,
        state.stackSize,
        state.appBarVisible,
        state.actionModeActive,
        state.bulkActionBarOverlay != null,
        state.sheetOverlayContent != null,
    ) {
        if (blurState != null) {
            withFrameNanos { }
            state.requestBlurRefresh()
        }
    }

    var isDraggingSnackbar by remember { mutableStateOf(false) }
    val currentSnackbarData = state.snackbarHostState.currentSnackbarData
    LaunchedEffect(currentSnackbarData) {
        isDraggingSnackbar = false
        val data = currentSnackbarData ?: return@LaunchedEffect
        val durationMs =
            when (data.visuals.duration) {
                SnackbarDuration.Short -> 2_000L
                SnackbarDuration.Long -> 3_500L
                SnackbarDuration.Indefinite -> return@LaunchedEffect
            }
        var remainingMs = durationMs
        while (true) {
            if (isDraggingSnackbar) {
                snapshotFlow { isDraggingSnackbar }.first { !it }
                remainingMs = 1_500L
            }
            val cancelledByDrag =
                withTimeoutOrNull(remainingMs) {
                    snapshotFlow { isDraggingSnackbar }.first { it }
                    true
                } ?: false
            if (!cancelledByDrag) {
                data.dismiss()
                return@LaunchedEffect
            }
        }
    }

    val horizontalSystemInsets =
        WindowInsets.systemBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal)
    val animatedBackProgress by animateFloatAsState(
        targetValue = state.predictiveBackProgress.coerceIn(0f, 1f),
        animationSpec =
            if (state.predictiveBackProgress > 0f) {
                snap()
            } else {
                spring(stiffness = Spring.StiffnessMediumLow)
            },
        label = "shellPredictiveBack",
    )

    val headerBackdropAlpha by animateFloatAsState(
        targetValue = state.sheetBackdropAlpha.coerceIn(0f, 1f),
        animationSpec = if (state.sheetBackdropAnimate) tween(200) else snap(),
        label = "headerSheetBackdrop",
    )

    CompositionLocalProvider(
        LocalBlurBarsEnabled provides blurBarsEnabled,
        LocalHazeState provides blurState,
    ) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedTransitionScope = this
            CompositionLocalProvider(
                LocalSharedTransitionScope provides sharedTransitionScope,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val mainContentPane: @Composable (Modifier) -> Unit = { paneModifier ->
                        Box(paneModifier.windowInsetsPadding(horizontalSystemInsets)) {
                            val peekBitmap = state.predictiveBackPeekBitmap
                            if (animatedBackProgress > 0.001f && peekBitmap != null && !peekBitmap.isRecycled) {
                                Box(
                                    modifier =
                                        Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                val transform =
                                                    PredictiveBackGeometry.compute(
                                                        progress = animatedBackProgress,
                                                        swipeEdge = state.predictiveBackEdge,
                                                        touchY = state.predictiveBackTouchY,
                                                        widthPx = size.width,
                                                        heightPx = size.height,
                                                        density = this.density,
                                                    )
                                                scaleX = transform.peekScale
                                                scaleY = transform.peekScale
                                                translationX = transform.peekTranslationXPx
                                            },
                                ) {
                                    Image(
                                        bitmap = peekBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    val scrimAlpha =
                                        PredictiveBackGeometry
                                            .compute(
                                                progress = animatedBackProgress,
                                                swipeEdge = state.predictiveBackEdge,
                                                touchY = state.predictiveBackTouchY,
                                                widthPx = 1f,
                                                heightPx = 1f,
                                                density = 1f,
                                            ).peekScrimAlpha
                                    if (scrimAlpha > 0.001f) {
                                        Box(
                                            modifier =
                                                Modifier
                                                    .fillMaxSize()
                                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha)),
                                        )
                                    }
                                }
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val transform =
                                            PredictiveBackGeometry.compute(
                                                progress = animatedBackProgress,
                                                swipeEdge = state.predictiveBackEdge,
                                                touchY = state.predictiveBackTouchY,
                                                widthPx = size.width,
                                                heightPx = size.height,
                                                density = this.density,
                                            )
                                        if (!transform.active) return@graphicsLayer
                                        scaleX = transform.foregroundScale
                                        scaleY = transform.foregroundScale
                                        translationX = transform.foregroundTranslationXPx
                                        translationY = transform.foregroundTranslationYPx
                                        shape = RoundedCornerShape(transform.foregroundCornerRadiusDp.dp)
                                        clip = true
                                        alpha = transform.foregroundAlpha
                                    },
                            ) {
                                AkaNavDisplay(
                                    backStack = navBackStack,
                                    onPop = { activity.handleNavBack() },
                                    sharedTransitionScope = sharedTransitionScope,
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
                        modifier =
                            if (blurState != null) {
                                Modifier
                                    .fillMaxSize()
                                    .blurBarSource(blurState)
                                    .drawWithContent {
                                        state.blurSourceRefreshTick.also { drawContent() }
                                    }
                            } else {
                                Modifier.fillMaxSize()
                            },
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
                                    .onSizeChanged { state.measuredTopBarHeightPx = it.height }
                                    .blurBarBackground(
                                        blurState,
                                        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.72f),
                                        maxSourceZIndex = 0f,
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
                                            .padding(horizontal = 4.dp),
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
                        val morphProgressProvider: () -> Float = {
                            val p = state.appBarScrollProgress.coerceIn(0f, 1f)
                            if (hasMorphingHeader) (p / 0.5f).coerceIn(0f, 1f) else p
                        }
                        val hideProgressProvider: () -> Float = {
                            val p = state.appBarScrollProgress.coerceIn(0f, 1f)
                            if (!canCollapseAppBar) {
                                0f
                            } else if (hasMorphingHeader) {
                                ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
                            } else {
                                p
                            }
                        }
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .onSizeChanged { state.measuredTopBarHeightPx = it.height },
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
                                                            maxSourceZIndex = 0f,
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
                                                        .blurBarBackground(
                                                            blurState,
                                                            surfaceColor.copy(alpha = 0.72f),
                                                            maxSourceZIndex = 0f,
                                                        )
                                                        .drawBehind {
                                                            val m = morphProgressProvider()
                                                            if (m > 0.01f) {
                                                                drawRect(surfaceContainerColor.copy(alpha = 0.22f * m))
                                                            }
                                                            val h = hideProgressProvider()
                                                            if (canCollapseAppBar && !state.isTablet && h > 0.85f) {
                                                                val edgeAlpha = ((h - 0.85f) / 0.15f).coerceIn(0f, 1f)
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
                                                            val m = morphProgressProvider()
                                                            drawRect(lerp(surfaceColor, surfaceContainerColor, m))
                                                            val h = hideProgressProvider()
                                                            if (canCollapseAppBar && !state.isTablet && h > 0.85f) {
                                                                val edgeAlpha = ((h - 0.85f) / 0.15f).coerceIn(0f, 1f)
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
                                        .clipToBounds(),
                            ) {
                                ExpandedAppBar(
                                    mode = effectiveMode,
                                    title = state.title.ifEmpty { state.searchTitleText.orEmpty() },
                                    subtitle = state.subtitle,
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
                                    onSearchSubmit = onSearchSubmit,
                                    searchActive = state.searchActive,
                                    onSearchExpand = { activity.expandSearchNow() },
                                    onSearchCollapse = { activity.collapseSearchFromShell() },
                                    onSearchLongPress = { activity.onShellSearchLongPress() },
                                    searchShowAllCategoriesVisible = state.searchShowAllCategoriesVisible,
                                    searchShowAllCategoriesChecked = state.searchShowAllCategoriesChecked,
                                    onSearchShowAllCategoriesClick = state.onSearchShowAllCategoriesClick,
                                    onNavigationClick = navClick,
                                    navigationIcon = navIcon,
                                    scrollProgressProvider = morphProgressProvider,
                                    titleAlphaProvider = { state.toolbarTitleAlpha ?: 1f },
                                    containerColorOverride = containerOverride,
                                    useLargeToolbar = state.useLargeToolbar,
                                    incognitoVisible = state.incognitoVisible,
                                    searchHint = state.searchHint.ifEmpty { state.searchTitleText.orEmpty() },
                                    blurState = blurState,
                                    modifier =
                                        Modifier
                                            .slideBlurBarVertically { heightPx ->
                                                if (state.isTablet) 0f else -heightPx * hideProgressProvider()
                                            }.graphicsLayer {
                                                alpha =
                                                    if (state.isTablet) {
                                                        1f
                                                    } else {
                                                        (1f - hideProgressProvider() * 1.15f).coerceIn(0f, 1f)
                                                    }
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
                                            maxInline = 3,
                                            onDispatch = { activity.dispatchShellMenuItem(it) },
                                        )
                                    },
                                )
                            }
                        }
                    }

                    if (headerBackdropAlpha > 0.001f) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .blurBarSource(blurState, zIndex = 2f)
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f * headerBackdropAlpha))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { state.onSheetBackdropClick?.invoke() },
                                    ),
                        )
                    }

                    state.sheetOverlayContent?.let { overlay ->
                        Box(
                            modifier =
                                if (blurState != null) {
                                    Modifier
                                        .fillMaxSize()
                                        .blurBarSource(blurState, zIndex = 3f)
                                        .drawWithContent {
                                            state.blurSourceRefreshTick.also { drawContent() }
                                        }
                                } else {
                                    Modifier.fillMaxSize()
                                },
                        ) {
                            overlay()
                        }
                    }

                    if (!state.isTablet) {
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .slideBlurBarVertically { state.bottomBarHeightPx * state.bottomBarHiddenProgress },
                        ) {
                            if (state.bottomNavVisible) {
                                state.bottomPeekOverlay?.let { peek ->
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .onSizeChanged { state.bottomPeekHeightPx = it.height },
                                    ) {
                                        peek(blurState)
                                    }
                                }
                            }
                            MainBottomBar(
                                selected = state.selectedMainTab,
                                badges = badges,
                                recentsBadgeMuted = state.recentsBadgeMuted,
                                onSelect = { activity.onMainTabSelected(it) },
                                onLongPress = { activity.onMainTabLongPress(it) },
                                visible = state.bottomNavVisible,
                                blurState = blurState,
                                modifier = Modifier.onSizeChanged { state.bottomBarHeightPx = it.height },
                            )
                        }
                    } else if (state.bottomNavVisible) {
                        state.bottomPeekOverlay?.let { peek ->
                            Box(
                                modifier =
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .onSizeChanged { state.bottomPeekHeightPx = it.height },
                            ) {
                                peek(blurState)
                            }
                        }
                    }

                    state.bulkActionBarOverlay?.let { overlay ->
                        Box(modifier = Modifier.fillMaxSize()) {
                            overlay(blurState)
                        }
                    }

                    val restingBottomBarVisiblePx =
                        if (!state.isTablet && state.bottomNavVisible) {
                            val barPx = state.bottomBarHeightPx.takeIf { it > 0 } ?: with(density) { 80.dp.roundToPx() }
                            (barPx - navBarBottomPx).coerceAtLeast(0)
                        } else {
                            0
                        }
                    val activePeekPx =
                        if (state.bottomNavVisible && state.bottomPeekOverlay != null) {
                            state.bottomPeekHeightPx.coerceAtLeast(0)
                        } else {
                            0
                        }
                    val restingBottomBarVisibleDp = with(density) { (restingBottomBarVisiblePx + activePeekPx).toDp() }

                    if (state.safeModeActive) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            shadowElevation = 4.dp,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        bottom = restingBottomBarVisibleDp + 12.dp,
                                    ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.couch_safe_mode_banner_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = { state.onExitSafeModeClick?.invoke() },
                                ) {
                                    Text(text = stringResource(R.string.couch_safe_mode_banner_exit))
                                }
                            }
                        }
                    }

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
                                ).slideBlurBarVertically { restingBottomBarVisiblePx * state.bottomBarHiddenProgress },
                    ) { data ->
                        key(data) {
                            val dismissState = rememberSwipeToDismissBoxState()
                            LaunchedEffect(dismissState) {
                                snapshotFlow {
                                    dismissState.dismissDirection != SwipeToDismissBoxValue.Settled ||
                                        dismissState.targetValue != SwipeToDismissBoxValue.Settled
                                }.collect { dragging ->
                                    isDraggingSnackbar = dragging
                                }
                            }
                            LaunchedEffect(dismissState.currentValue) {
                                if (dismissState.currentValue != SwipeToDismissBoxValue.Settled) {
                                    data.dismiss()
                                }
                            }
                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = true,
                                enableDismissFromEndToStart = true,
                                backgroundContent = {},
                            ) {
                                val snackbarShape = RoundedCornerShape(20.dp)
                                Surface(
                                    shape = snackbarShape,
                                    color =
                                        if (blurState != null) {
                                            Color.Transparent
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                    shadowElevation = if (blurState != null) 0.dp else 6.dp,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer {
                                                val direction = dismissState.dismissDirection
                                                if (direction != SwipeToDismissBoxValue.Settled && size.width > 0f) {
                                                    val dragFraction =
                                                        runCatching { abs(dismissState.requireOffset()) / size.width }
                                                            .getOrElse { dismissState.progress.coerceIn(0f, 1f) }
                                                            .coerceIn(0f, 1f)
                                                    alpha = (1f - dragFraction * 0.85f).coerceIn(0f, 1f)
                                                } else {
                                                    alpha = 1f
                                                }
                                            }.clip(snackbarShape)
                                            .blurBarBackground(
                                                blurState,
                                                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.84f),
                                                blurRadius = 22.dp,
                                            ),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    start = 18.dp,
                                                    end = if (data.visuals.actionLabel != null || data.visuals.withDismissAction) 8.dp else 18.dp,
                                                    top = 10.dp,
                                                    bottom = 10.dp,
                                                ),
                                    ) {
                                        Text(
                                            text = data.visuals.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        data.visuals.actionLabel?.let { label ->
                                            TextButton(
                                                onClick = { data.performAction() },
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                shape = RoundedCornerShape(14.dp),
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                        if (data.visuals.withDismissAction) {
                                            IconButton(
                                                onClick = { data.dismiss() },
                                                modifier = Modifier.size(32.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Close,
                                                    contentDescription = stringResource(R.string.close),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }

            if (state.isTablet) {
                Row(Modifier.fillMaxSize()) {
                    if (state.bottomNavVisible) {
                        MainSideRail(
                            expanded = state.sideRailExpanded,
                            showToggle = state.showSideRailToggle,
                            iconAlignment = state.sideNavIconAlignment,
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
            AkaDropdownMenu(
                expanded = overflowExpanded,
                onDismissRequest = {
                    overflowExpanded = false
                    activeSubMenu = null
                },
            ) {
                val sub = activeSubMenu
                if (sub != null) {
                    AkaDropdownMenuItem(
                        text = sub.title.orEmpty(),
                        leadingIcon = {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = { activeSubMenu = null },
                    )
                    AkaDropdownMenuDivider()
                    sub.subMenuItems.forEach { child ->
                        AkaDropdownMenuItem(
                            text = child.title.orEmpty(),
                            enabled = child.enabled,
                            selected = child.isCheckable && child.isChecked,
                            onClick = {
                                overflowExpanded = false
                                activeSubMenu = null
                                onDispatch(child.id)
                            },
                        )
                    }
                } else {
                    overflowItems.forEach { item ->
                        AkaDropdownMenuItem(
                            text = item.title.orEmpty(),
                            enabled = item.enabled,
                            selected = item.isCheckable && item.isChecked,
                            trailingIcon =
                                if (item.hasSubMenu && item.subMenuItems.isNotEmpty()) {
                                    {
                                        Icon(
                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                } else {
                                    null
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
    AkaDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        items.forEach { child ->
            AkaDropdownMenuItem(
                text = child.title.orEmpty(),
                enabled = child.enabled,
                selected = child.isCheckable && child.isChecked,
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
