package eu.kanade.tachiyomi.presentation.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

@Composable
fun rememberShellScrollConnection(
    getAppBarProgress: () -> Float,
    setAppBarProgress: (Float) -> Unit,
    getBottomBarProgress: () -> Float,
    setBottomBarProgress: (Float) -> Unit,
): NestedScrollConnection {
    val density = LocalDensity.current
    val appBarRangePx = with(density) { 96.dp.toPx() }
    val bottomBarRangePx = with(density) { 80.dp.toPx() }
    val currentGetAppBar = rememberUpdatedState(getAppBarProgress)
    val currentSetAppBar = rememberUpdatedState(setAppBarProgress)
    val currentGetBottomBar = rememberUpdatedState(getBottomBarProgress)
    val currentSetBottomBar = rememberUpdatedState(setBottomBarProgress)

    return remember(appBarRangePx, bottomBarRangePx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (consumed.y != 0f) {
                    val delta = -consumed.y
                    val nextAppBar = (currentGetAppBar.value() + delta / appBarRangePx).coerceIn(0f, 1f)
                    val nextBottomBar = (currentGetBottomBar.value() + delta / bottomBarRangePx).coerceIn(0f, 1f)
                    currentSetAppBar.value(nextAppBar)
                    currentSetBottomBar.value(nextBottomBar)
                } else if (available.y > 0f) {
                    currentSetAppBar.value(0f)
                    currentSetBottomBar.value(0f)
                }
                return Offset.Zero
            }
        }
    }
}
