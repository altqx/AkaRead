package app.akaread.ui.source.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.pointer.pointerInput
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

private val EXTENSIONS_PEEK_BAR_HEIGHT = 68.dp

@Composable
fun BrowseComposeHost(
    state: SourceListState,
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
    val systemNavBottomDp = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }
    val navSlideRangePx = with(density) { (restingBottomPadding - systemNavBottomDp).coerceAtLeast(0.dp).toPx() }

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
        if (showExtensionsPeekBar) {
            ExtensionsPeekBar(
                selectedTab = selectedSheetTab,
                updateBadgeCount = extensionUpdateBadgeCount,
                bottomBackingHeight = restingBottomPadding,
                navSlideRangePx = navSlideRangePx,
                bottomBarHiddenProgressProvider = bottomBarHiddenProgressProvider,
                onOpenTab = onOpenExtensionsSheet,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun ExtensionsPeekBar(
    selectedTab: Int,
    updateBadgeCount: Int,
    bottomBackingHeight: Dp,
    navSlideRangePx: Float,
    bottomBarHiddenProgressProvider: () -> Float,
    onOpenTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val peekShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val dragThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }
    val currentOnOpen by rememberUpdatedState(onOpenTab)
    val currentSelected by rememberUpdatedState(selectedTab)

    Surface(
        shape = peekShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        modifier =
            modifier
                .fillMaxWidth()
                .height(EXTENSIONS_PEEK_BAR_HEIGHT + bottomBackingHeight)
                .graphicsLayer {
                    translationY = navSlideRangePx * bottomBarHiddenProgressProvider().coerceIn(0f, 1f)
                }.clip(peekShape)
                .drawWithCache {
                    val strokePx = 0.75.dp.toPx()
                    val half = strokePx / 2f
                    val radius = 24.dp.toPx()
                    val diameter = radius * 2f
                    val borderPath =
                        Path().apply {
                            moveTo(half, size.height)
                            lineTo(half, half + radius)
                            arcTo(
                                rect = Rect(half, half, half + diameter, half + diameter),
                                startAngleDegrees = 180f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false,
                            )
                            lineTo(size.width - half - radius, half)
                            arcTo(
                                rect = Rect(size.width - half - diameter, half, size.width - half, half + diameter),
                                startAngleDegrees = 270f,
                                sweepAngleDegrees = 90f,
                                forceMoveTo = false,
                            )
                            lineTo(size.width - half, size.height)
                        }
                    onDrawWithContent {
                        drawContent()
                        drawPath(
                            path = borderPath,
                            color = borderColor,
                            style = Stroke(width = strokePx),
                        )
                    }
                }.pointerInput(dragThresholdPx) {
                    var dragged = 0f
                    var triggered = false
                    detectVerticalDragGestures(
                        onDragStart = {
                            dragged = 0f
                            triggered = false
                        },
                        onVerticalDrag = { change, dragAmount ->
                            if (triggered) return@detectVerticalDragGestures
                            dragged += dragAmount
                            if (dragged < -dragThresholdPx) {
                                triggered = true
                                change.consume()
                                currentOnOpen(currentSelected)
                            }
                        },
                    )
                }.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { currentOnOpen(currentSelected) },
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = bottomBackingHeight),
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
                onTabSelected = { index -> currentOnOpen(index) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }
    }
}
