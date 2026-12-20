package eu.kanade.tachiyomi.ui.main.compose

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bluelinelabs.conductor.Controller
import eu.kanade.tachiyomi.ui.main.MainActivity

val Controller.mainShellState: MainShellState?
    get() = (activity as? MainActivity)?.shellState

fun Controller.recordAppBarScrollProgress(progress: Float) {
    mainShellState?.appBarScrollProgress = progress.coerceIn(0f, 1f)
}

fun Controller.recordBottomBarHiddenProgress(progress: Float) {
    mainShellState?.bottomBarHiddenProgress = progress.coerceIn(0f, 1f)
}

@Composable
fun rememberShellContentPadding(
    shellState: MainShellState?,
    includeTop: Boolean = true,
    includeBottom: Boolean = true,
    extraTop: Dp = 0.dp,
    extraBottom: Dp = 0.dp,
    extraHorizontal: Dp = 0.dp,
): PaddingValues {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val systemInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()

    val topDp =
        if (!includeTop) {
            extraTop
        } else if (shellState != null && shellState.restingTopPaddingPx > 0) {
            with(density) { shellState.restingTopPaddingPx.toDp() } + extraTop
        } else {
            systemInsets.calculateTopPadding() + extraTop
        }

    val bottomDp =
        if (!includeBottom) {
            extraBottom
        } else if (shellState != null && shellState.restingBottomPaddingPx > 0) {
            with(density) { shellState.restingBottomPaddingPx.toDp() } + extraBottom
        } else {
            systemInsets.calculateBottomPadding() + extraBottom
        }

    // Horizontal system bar & cutout insets are already applied to the content container by MainShellHost.
    val startDp =
        if (shellState != null) {
            extraHorizontal
        } else {
            systemInsets.calculateStartPadding(layoutDirection) + extraHorizontal
        }
    val endDp =
        if (shellState != null) {
            extraHorizontal
        } else {
            systemInsets.calculateEndPadding(layoutDirection) + extraHorizontal
        }

    return PaddingValues(
        start = startDp,
        top = topDp,
        end = endDp,
        bottom = bottomDp,
    )
}
