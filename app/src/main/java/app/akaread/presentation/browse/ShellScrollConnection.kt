package app.akaread.presentation.browse

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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

@Composable
fun rememberShellScrollConnection(
    getAppBarProgress: () -> Float,
    setAppBarProgress: (Float) -> Unit,
    getBottomBarProgress: () -> Float,
    setBottomBarProgress: (Float) -> Unit,
    appBarRangePxProvider: (() -> Float)? = null,
    twoStageAppBarProvider: (() -> Boolean)? = null,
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
                    val nextAppBar = (currentGetAppBar.value() + delta / appBarRangePx).coerceIn(0f, 1f)
                    val nextBottomBar = (currentGetBottomBar.value() + delta / bottomBarRangePx).coerceIn(0f, 1f)
                    currentSetAppBar.value(nextAppBar)
                    currentSetBottomBar.value(nextBottomBar)
                } else if (available.y > 0f) {
                    snapJob?.cancel()
                    snapJob = null
                    currentSetAppBar.value(0f)
                    currentSetBottomBar.value(0f)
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
                val targetAppBar =
                    if (twoStage) {
                        when {
                            startAppBar < 0.25f -> 0f
                            startAppBar < 0.75f -> 0.5f
                            else -> 1f
                        }
                    } else {
                        if (startAppBar >= 0.5f) 1f else 0f
                    }
                val snapAppBar = kotlin.math.abs(startAppBar - targetAppBar) > 0.01f
                val snapBottomBar = startBottomBar in 0.01f..0.99f
                if (!snapAppBar && !snapBottomBar) return Velocity.Zero

                val targetBottomBar = if (startBottomBar >= 0.5f) 1f else 0f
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
