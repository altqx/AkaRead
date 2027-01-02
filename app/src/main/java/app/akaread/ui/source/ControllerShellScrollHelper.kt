package app.akaread.ui.source

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import com.bluelinelabs.conductor.Controller
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.ui.main.compose.MainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress
import app.akaread.util.view.isControllerVisible

@Composable
internal fun Controller.rememberControllerShellScrollConnection(
    shellState: MainShellState?,
    listState: LazyListState,
): NestedScrollConnection {
    LaunchedEffect(listState) {
        repeat(2) { withFrameNanos { } }
        if (isControllerVisible && listState.scrollOffsetFromTopPx() <= 0) {
            recordAppBarScrollProgress(0f)
            recordBottomBarHiddenProgress(0f)
        }
    }
    return rememberShellScrollConnection(
        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
        setAppBarProgress = ::recordAppBarScrollProgress,
        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
        setBottomBarProgress = ::recordBottomBarHiddenProgress,
        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
        scrollOffsetFromTopPx = { listState.scrollOffsetFromTopPx() },
    )
}
