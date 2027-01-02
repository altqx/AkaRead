package app.akaread.ui.source.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.presentation.browse.BrowseSourceUi
import app.akaread.presentation.browse.SourceLanguageSectionUi
import app.akaread.presentation.browse.SourceListScreen
import app.akaread.presentation.browse.SourceListState
import app.akaread.presentation.core.components.ExpressiveSegmentedTabRow
import app.akaread.presentation.core.components.ExpressiveTabItem
import app.akaread.presentation.core.components.SheetDragHandle
import app.akaread.ui.main.compose.MainShellState
import app.akaread.ui.recents.compose.BottomPeekBarSurface
import dev.chrisbanes.haze.HazeState

private val EXTENSIONS_PEEK_BAR_HEIGHT = 68.dp

@Composable
fun BrowseComposeHost(
    state: SourceListState,
    shellState: MainShellState? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    restingBottomPadding: Dp = 0.dp,
    bottomBarHiddenProgressProvider: () -> Float = { 0f },
    showExtensionsPeekBar: Boolean = true,
    selectedSheetTab: Int = 0,
    extensionUpdateBadgeCount: Int = 0,
    onOpenExtensionsSheet: (tabIndex: Int) -> Unit = {},
    nestedScrollConnection: NestedScrollConnection? = null,
    listState: LazyListState = rememberLazyListState(),
    onSourceClick: (BrowseSourceUi) -> Unit,
    onPinClick: (BrowseSourceUi) -> Unit,
    onLatestClick: (BrowseSourceUi) -> Unit,
    onLanguageClick: (SourceLanguageSectionUi) -> Unit,
    onLongPress: (BrowseSourceUi) -> Unit = {},
    onSwipeHide: ((BrowseSourceUi) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val navSlideRangePx = with(density) { restingBottomPadding.coerceAtLeast(0.dp).toPx() }
    val peekOwner = remember { Any() }
    val selectedTabState = rememberUpdatedState(selectedSheetTab)
    val badgeCountState = rememberUpdatedState(extensionUpdateBadgeCount)
    val onOpenState = rememberUpdatedState(onOpenExtensionsSheet)

    val peekOverlayContent: @Composable (HazeState?) -> Unit =
        remember(peekOwner) {
            { shellBlurState ->
                ExtensionsPeekBar(
                    selectedTab = selectedTabState.value,
                    updateBadgeCount = badgeCountState.value,
                    onOpenTab = onOpenState.value,
                    blurState = shellBlurState,
                )
            }
        }

    LaunchedEffect(shellState, showExtensionsPeekBar) {
        val shell = shellState ?: return@LaunchedEffect
        if (showExtensionsPeekBar) {
            shell.setBottomPeekOverlay(peekOwner, peekOverlayContent)
        } else {
            shell.clearBottomPeekOverlay(peekOwner)
        }
    }

    DisposableEffect(shellState) {
        onDispose {
            shellState?.clearBottomPeekOverlay(peekOwner)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SourceListScreen(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            nestedScrollConnection = nestedScrollConnection,
            listState = listState,
            onSourceClick = onSourceClick,
            onPinClick = onPinClick,
            onLatestClick = onLatestClick,
            onLanguageClick = onLanguageClick,
            onLongPress = onLongPress,
            onSwipeHide = onSwipeHide,
        )
        if (shellState == null && showExtensionsPeekBar) {
            ExtensionsPeekBar(
                selectedTab = selectedSheetTab,
                updateBadgeCount = extensionUpdateBadgeCount,
                onOpenTab = onOpenExtensionsSheet,
                blurState = null,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = restingBottomPadding)
                        .graphicsLayer {
                            translationY = navSlideRangePx * bottomBarHiddenProgressProvider().coerceIn(0f, 1f)
                        },
            )
        }
    }
}

@Composable
private fun ExtensionsPeekBar(
    selectedTab: Int,
    updateBadgeCount: Int,
    onOpenTab: (Int) -> Unit,
    blurState: HazeState?,
    modifier: Modifier = Modifier,
) {
    BottomPeekBarSurface(
        height = EXTENSIONS_PEEK_BAR_HEIGHT,
        blurState = blurState,
        onOpen = { onOpenTab(selectedTab) },
        modifier = modifier,
        showClickIndication = false,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SheetDragHandle()
            ExpressiveSegmentedTabRow(
                tabs =
                    listOf(
                        ExpressiveTabItem(
                            label = stringResource(R.string.extensions),
                            badgeCount = updateBadgeCount,
                        ),
                        ExpressiveTabItem(
                            label = stringResource(R.string.migration),
                        ),
                    ),
                selectedIndex = selectedTab.coerceIn(0, 1),
                onTabSelected = onOpenTab,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
    }
}
