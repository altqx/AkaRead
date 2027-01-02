package app.akaread.ui.source

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import com.bluelinelabs.conductor.Controller
import app.akaread.presentation.browse.rememberShellScrollConnection
import app.akaread.presentation.browse.scrollOffsetFromTopPx
import app.akaread.ui.main.compose.MainShellState
import app.akaread.ui.main.compose.recordAppBarScrollProgress
import app.akaread.ui.main.compose.recordBottomBarHiddenProgress

@Composable
internal fun Controller.rememberControllerShellScrollConnection(
    shellState: MainShellState?,
    listState: LazyListState,
): NestedScrollConnection =
    rememberShellScrollConnection(
        getAppBarProgress = { shellState?.appBarScrollProgress ?: 0f },
        setAppBarProgress = ::recordAppBarScrollProgress,
        getBottomBarProgress = { shellState?.bottomBarHiddenProgress ?: 0f },
        setBottomBarProgress = ::recordBottomBarHiddenProgress,
        appBarRangePxProvider = { shellState?.actualAppBarHeightPx?.toFloat() ?: 0f },
        twoStageAppBarProvider = { shellState?.hasMorphingHeader == true },
        scrollOffsetFromTopPx = { listState.scrollOffsetFromTopPx() },
    )
