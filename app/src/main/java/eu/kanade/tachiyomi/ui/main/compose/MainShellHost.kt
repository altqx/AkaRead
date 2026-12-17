package eu.kanade.tachiyomi.ui.main.compose

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.rememberHazeState
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.delay

@OptIn(ExperimentalHazeApi::class)
@Composable
fun MainShellHost(
    activity: MainActivity,
    state: MainShellState,
    containerHost: View,
) {
    LaunchedEffect(Unit) {
        while (true) {
            activity.syncShellFromShim()
            delay(250)
        }
    }

    LaunchedEffect(state.stackSize, state.selectedMainTab) {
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

    val onRoot = state.stackSize <= 1
    val navClick: (() -> Unit)? =
        when {
            !onRoot -> ({ activity.handleAppBarNavigationClick() })
            effectiveMode == AppBarMode.SEARCH_ONLY -> ({ activity.handleAppBarNavigationClick() })
            else -> null
        }
    val navIcon: ImageVector? =
        when {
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
    val statusTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    var appBarHeightPx by remember { mutableIntStateOf(0) }

    val blurBarsEnabled = rememberBlurBarsEnabled()
    val hazeState = rememberHazeState()
    val blurState = if (blurBarsEnabled) hazeState else null

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                (containerHost.parent as? ViewGroup)?.removeView(containerHost)
                containerHost
            },
            modifier = Modifier.fillMaxSize().blurBarSource(blurState),
        )

        if (state.actionModeActive) {
            Column(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                if (statusTop > 0.dp) {
                    Spacer(
                        Modifier
                            .fillMaxWidth()
                            .height(statusTop),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 4.dp),
                ) {
                    IconButton(onClick = { activity.finishShellActionMode() }) {
                        Icon(Icons.Filled.Close, contentDescription = null)
                    }
                    Text(
                        text = state.actionModeTitle.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    state.actionModeItems.forEach { item ->
                        ShellMenuIconButton(item) { activity.dispatchShellActionModeItem(item.id) }
                    }
                }
            }
        } else if (state.appBarVisible) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                if (!state.statusBarTransparent && statusTop > 0.dp) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(statusTop)
                            .background(colorResource(R.color.status_bar)),
                    )
                }
                Box(
                    Modifier
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .then(
                            if (state.appBarSolid && blurState == null) {
                                Modifier.background(MaterialTheme.colorScheme.surface)
                            } else {
                                Modifier
                            },
                        ).onSizeChanged { appBarHeightPx = it.height },
                ) {
                    ExpandedAppBar(
                        mode = effectiveMode,
                        title = state.title.ifEmpty { state.searchTitleText.orEmpty() },
                        subtitle = null,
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
                        scrollProgress = state.appBarScrollProgress,
                        useLargeToolbar = state.useLargeToolbar,
                        incognitoVisible = state.incognitoVisible,
                        searchHint = state.searchHint.ifEmpty { state.searchTitleText.orEmpty() },
                        blurState = blurState,
                        trailingActions = {
                            state.menuItems.forEach { item ->
                                ShellMenuIconButton(item) { activity.dispatchShellMenuItem(item.id) }
                            }
                            if (effectiveMode == AppBarMode.COMPACT && state.hasSearch && !state.searchActive) {
                                IconButton(onClick = { activity.expandSearchNow() }) {
                                    Icon(Icons.Filled.Search, contentDescription = null)
                                }
                            }
                        },
                    )
                }
            }
        }

        if (state.filterButtonVisible && !state.actionModeActive && state.appBarVisible) {
            val appBarHeightDp = with(density) { appBarHeightPx.toDp() }
            val tabsHeight = if (state.showTabs && state.tabs.isNotEmpty()) 48.dp else 0.dp
            val topOffset = (appBarHeightDp - tabsHeight - 60.dp).coerceAtLeast(statusTop + 4.dp)
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topOffset, end = 10.dp),
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                    IconButton(onClick = { activity.onShellFilterClick() }) {
                        Icon(painterResource(R.drawable.ic_filter_alt_24dp), contentDescription = null)
                    }
                }
            }
        }

        if (state.isTablet) {
            if (state.bottomNavVisible) {
                MainSideRail(
                    expanded = state.sideRailExpanded,
                    selected = state.selectedMainTab,
                    recentsItem = state.recentsItem,
                    badges = badges,
                    onSelect = { activity.onMainTabSelected(it) },
                    onRecentsSubSelect = { activity.onMainRecentsSubSelected(it) },
                    onSettingsClick = { activity.showSettings() },
                    onToggleExpanded = { activity.onSideRailToggle() },
                    onLongPress = { activity.onMainTabLongPress(it) },
                    blurState = blurState,
                    modifier =
                        Modifier
                            .align(Alignment.CenterStart)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .navigationBarsPadding(),
                )
            }
        } else {
            MainBottomBar(
                selected = state.selectedMainTab,
                badges = badges,
                onSelect = { activity.onMainTabSelected(it) },
                onLongPress = { activity.onMainTabLongPress(it) },
                visible = state.bottomNavVisible,
                blurState = blurState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .offset(y = (state.bottomBarHiddenProgress * 80f).dp),
            )
        }

        SnackbarHost(
            hostState = state.snackbarHostState,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = if (!state.isTablet && state.bottomNavVisible) 76.dp else 12.dp,
                    ),
        )
    }
}

@Composable
private fun ShellMenuIconButton(
    item: ShellMenuItem,
    onClick: () -> Unit,
) {
    val bitmap =
        remember(item.icon) {
            item.icon?.let { icon ->
                runCatching { icon.toBitmap(64, 64) }.getOrNull()
            }
        }
    IconButton(onClick = onClick, enabled = item.enabled) {
        if (bitmap != null) {
            Icon(bitmap.asImageBitmap(), contentDescription = item.title)
        } else if (!item.title.isNullOrBlank()) {
            Text(item.title.take(1), style = MaterialTheme.typography.labelLarge)
        } else {
            Icon(painterResource(R.drawable.ic_search_24dp), contentDescription = null)
        }
    }
}
