package app.akaread.presentation.browse

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

fun LazyListState.scrollOffsetFromTopPx(): Int =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset else Int.MAX_VALUE

fun LazyGridState.scrollOffsetFromTopPx(): Int =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset else Int.MAX_VALUE

fun LazyStaggeredGridState.scrollOffsetFromTopPx(): Int =
    if (firstVisibleItemIndex == 0) firstVisibleItemScrollOffset else Int.MAX_VALUE

fun ScrollState.scrollOffsetFromTopPx(): Int = value

fun computeNextAppBarProgress(
    currentProgress: Float,
    deltaPx: Float,
    appBarRangePx: Float,
    twoStage: Boolean,
    scrollOffsetFromTopPx: Int,
): Float {
    val safeRangePx = appBarRangePx.coerceAtLeast(1f)
    val rawNext = currentProgress + deltaPx / safeRangePx
    if (twoStage && deltaPx < 0f) {
        val morphRangePx = (safeRangePx * 0.5f).coerceAtLeast(1f)
        val minForPosition =
            if (scrollOffsetFromTopPx >= morphRangePx) {
                0.5f
            } else {
                (scrollOffsetFromTopPx.coerceAtLeast(0) / morphRangePx) * 0.5f
            }
        val floor = minOf(currentProgress.coerceIn(0f, 1f), minForPosition)
        return rawNext.coerceIn(floor, 1f)
    }
    return rawNext.coerceIn(0f, 1f)
}

fun computeFlingTargetAppBarProgress(
    currentProgress: Float,
    appBarRangePx: Float,
    twoStage: Boolean,
    scrollOffsetFromTopPx: Int,
): Float {
    val clamped = currentProgress.coerceIn(0f, 1f)
    if (!twoStage) {
        return if (clamped >= 0.5f) 1f else 0f
    }
    val morphRangePx = (appBarRangePx.coerceAtLeast(1f) * 0.5f).coerceAtLeast(1f)
    return when {
        scrollOffsetFromTopPx <= 0 -> 0f
        scrollOffsetFromTopPx < morphRangePx ->
            when {
                clamped < 0.25f -> 0f
                clamped < 0.75f -> 0.5f
                else -> 1f
            }
        else -> if (clamped < 0.75f) 0.5f else 1f
    }
}

@Composable
fun rememberShellScrollConnection(
    getAppBarProgress: () -> Float,
    setAppBarProgress: (Float) -> Unit,
    getBottomBarProgress: () -> Float,
    setBottomBarProgress: (Float) -> Unit,
    appBarRangePxProvider: (() -> Float)? = null,
    twoStageAppBarProvider: (() -> Boolean)? = null,
    scrollOffsetFromTopPx: (() -> Int)? = null,
): NestedScrollConnection {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val defaultAppBarRangePx = with(density) { 112.dp.toPx() }
    val bottomBarRangePx = with(density) { 80.dp.toPx() }
    val currentGetAppBar = rememberUpdatedState(getAppBarProgress)
    val currentSetAppBar = rememberUpdatedState(setAppBarProgress)
    val currentGetBottomBar = rememberUpdatedState(getBottomBarProgress)
    val currentSetBottomBar = rememberUpdatedState(setBottomBarProgress)
    val currentRangeProvider = rememberUpdatedState(appBarRangePxProvider)
    val currentTwoStageProvider = rememberUpdatedState(twoStageAppBarProvider)
    val currentScrollOffsetFromTop = rememberUpdatedState(scrollOffsetFromTopPx)

    return remember(defaultAppBarRangePx, bottomBarRangePx, scope) {
        object : NestedScrollConnection {
            private var snapJob: Job? = null

            private fun resolveAppBarRangePx(): Float {
                val measured = currentRangeProvider.value?.invoke() ?: 0f
                return if (measured > 1f) measured else defaultAppBarRangePx
            }

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y != 0f) {
                    snapJob?.cancel()
                    snapJob = null
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    snapJob?.cancel()
                    snapJob = null
                    val delta = -consumed.y
                    val appBarRangePx = resolveAppBarRangePx()
                    val twoStage = currentTwoStageProvider.value?.invoke() == true
                    val topOffsetPx = currentScrollOffsetFromTop.value?.invoke() ?: 0
                    val nextAppBar =
                        computeNextAppBarProgress(
                            currentProgress = currentGetAppBar.value(),
                            deltaPx = delta,
                            appBarRangePx = appBarRangePx,
                            twoStage = twoStage,
                            scrollOffsetFromTopPx = topOffsetPx,
                        )
                    val nextBottomBar = (currentGetBottomBar.value() + delta / bottomBarRangePx).coerceIn(0f, 1f)
                    currentSetAppBar.value(nextAppBar)
                    currentSetBottomBar.value(nextBottomBar)
                } else if (available.y > 0f) {
                    val atTop = currentScrollOffsetFromTop.value?.invoke()?.let { it <= 0 } ?: true
                    if (atTop) {
                        snapJob?.cancel()
                        snapJob = null
                        val appBarRangePx = resolveAppBarRangePx()
                        val nextAppBar = (currentGetAppBar.value() - available.y / appBarRangePx).coerceIn(0f, 1f)
                        val nextBottomBar = (currentGetBottomBar.value() - available.y / bottomBarRangePx).coerceIn(0f, 1f)
                        currentSetAppBar.value(nextAppBar)
                        currentSetBottomBar.value(nextBottomBar)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                val startAppBar = currentGetAppBar.value().coerceIn(0f, 1f)
                val startBottomBar = currentGetBottomBar.value().coerceIn(0f, 1f)
                val twoStage = currentTwoStageProvider.value?.invoke() == true
                val appBarRangePx = resolveAppBarRangePx()
                val topOffsetPx = currentScrollOffsetFromTop.value?.invoke() ?: 0
                val targetAppBar =
                    computeFlingTargetAppBarProgress(
                        currentProgress = startAppBar,
                        appBarRangePx = appBarRangePx,
                        twoStage = twoStage,
                        scrollOffsetFromTopPx = topOffsetPx,
                    )
                val snapAppBar = kotlin.math.abs(startAppBar - targetAppBar) > 0.01f
                val targetBottomBar = if (topOffsetPx <= 0) 0f else if (startBottomBar >= 0.5f) 1f else 0f
                val snapBottomBar = kotlin.math.abs(startBottomBar - targetBottomBar) > 0.01f
                if (!snapAppBar && !snapBottomBar) return Velocity.Zero

                snapJob?.cancel()
                snapJob =
                    scope.launch {
                        if (snapAppBar) {
                            launch {
                                animate(
                                    initialValue = startAppBar,
                                    targetValue = targetAppBar,
                                    animationSpec = tween(durationMillis = 180),
                                ) { value, _ ->
                                    currentSetAppBar.value(value)
                                }
                            }
                        }
                        if (snapBottomBar) {
                            launch {
                                animate(
                                    initialValue = startBottomBar,
                                    targetValue = targetBottomBar,
                                    animationSpec = tween(durationMillis = 180),
                                ) { value, _ ->
                                    currentSetBottomBar.value(value)
                                }
                            }
                        }
                    }
                return Velocity.Zero
            }
        }
    }
}
