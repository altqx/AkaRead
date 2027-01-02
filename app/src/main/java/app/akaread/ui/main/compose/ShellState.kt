package app.akaread.ui.main.compose

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

data class ShellMenuItem(
    val id: Int,
    val title: String?,
    val icon: Drawable?,
    val enabled: Boolean = true,
    val isActionButton: Boolean = true,
    val isCheckable: Boolean = false,
    val isChecked: Boolean = false,
    val hasSubMenu: Boolean = false,
    val subMenuItems: List<ShellMenuItem> = emptyList(),
)

data class RecentsBadgeSpec(
    val count: Int,
    val muted: Boolean,
)

fun resolveRecentsBadge(
    downloadQueueSize: Int,
    hasDownloadQueue: Boolean,
    isDownloading: Boolean,
    unseenUpdatesCount: Int,
): RecentsBadgeSpec =
    when {
        hasDownloadQueue && downloadQueueSize > 0 ->
            RecentsBadgeSpec(count = downloadQueueSize, muted = !isDownloading)
        unseenUpdatesCount > 0 ->
            RecentsBadgeSpec(count = unseenUpdatesCount, muted = false)
        else ->
            RecentsBadgeSpec(count = 0, muted = true)
    }

@Stable
class MainShellState {
    var title by mutableStateOf("")
    var subtitle by mutableStateOf<String?>(null)
    var searchTitleText by mutableStateOf<String?>(null)
    var stackSize by mutableIntStateOf(1)
    var isSearchActivity by mutableStateOf(false)
    var appBarVisible by mutableStateOf(true)
    var appBarSolid by mutableStateOf(true)
    var appBarContainerColor by mutableStateOf<Color?>(null)
    var toolbarTitleAlpha by mutableStateOf<Float?>(null)
    var useLargeToolbar by mutableStateOf(true)
    var floatingSearch by mutableStateOf(false)
    var smallToolbar by mutableStateOf(false)
    var hasSearch by mutableStateOf(false)
    var compactSearchMode by mutableStateOf(false)
    var searchActive by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var searchHint by mutableStateOf("")
    var searchShowAllCategoriesVisible by mutableStateOf(false)
    var searchShowAllCategoriesChecked by mutableStateOf(false)
    var onSearchShowAllCategoriesClick by mutableStateOf<(() -> Unit)?>(null)
    var incognitoVisible by mutableStateOf(false)
    var safeModeActive by mutableStateOf(false)
    var onExitSafeModeClick by mutableStateOf<(() -> Unit)?>(null)
    var statusBarTransparent by mutableStateOf(false)
    var actionModeActive by mutableStateOf(false)
    var actionModeTitle by mutableStateOf<String?>(null)
    var actionModeItems by mutableStateOf<List<ShellMenuItem>>(emptyList())
    var tabs by mutableStateOf<List<String>>(emptyList())
    var selectedTabIndex by mutableIntStateOf(0)
    var showTabs by mutableStateOf(false)
    var selectedMainTab by mutableStateOf(MainTab.Library)
    var recentsItem by mutableStateOf<MainRecentsItem?>(null)
    var bottomNavVisible by mutableStateOf(true)
    var isTablet by mutableStateOf(false)
    var sideRailExpanded by mutableStateOf(false)
    var sideNavIconAlignment by mutableIntStateOf(0)
    var showSideRailToggle by mutableStateOf(true)
    var browseBadge by mutableIntStateOf(0)
    var recentsBadge by mutableIntStateOf(0)
    var recentsBadgeIsDownloading by mutableStateOf(false)
    var recentsBadgeMuted by mutableStateOf(true)
    var menuItems by mutableStateOf<List<ShellMenuItem>>(emptyList())
    var filterButtonVisible by mutableStateOf(false)
    var appBarScrollProgress by mutableFloatStateOf(0f)
    var bottomBarHiddenProgress by mutableFloatStateOf(0f)
    var hasMorphingHeader by mutableStateOf(false)
    var predictiveBackProgress by mutableFloatStateOf(0f)
    var predictiveBackEdge by mutableIntStateOf(0)
    var predictiveBackTouchY by mutableFloatStateOf(0f)
    var predictiveBackPeekBitmap by mutableStateOf<Bitmap?>(null)
    var sheetBackdropAlpha by mutableFloatStateOf(0f)
    var sheetBackdropAnimate by mutableStateOf(true)
    var onSheetBackdropClick by mutableStateOf<(() -> Unit)?>(null)
    var sheetOverlayContent by mutableStateOf<(@Composable () -> Unit)?>(null)
    private var sheetOverlayOwner: Any? = null
    var bulkActionBarOverlay: (@Composable (HazeState?) -> Unit)? by mutableStateOf(null)
        private set
    private var bulkActionBarOwner: Any? = null
    var bottomPeekOverlay: (@Composable (HazeState?) -> Unit)? by mutableStateOf(null)
        private set
    private var bottomPeekOwner: Any? = null
    var bottomPeekHeightPx by mutableIntStateOf(0)
    var blurSourceRefreshTick by mutableLongStateOf(0L)
        internal set

    var statusBarHeightPx by mutableIntStateOf(0)
    var actualAppBarHeightPx by mutableIntStateOf(0)
    var measuredTopBarHeightPx by mutableIntStateOf(0)
    var density by mutableFloatStateOf(0f)
    var libraryCategoryTabsHeightPx by mutableIntStateOf(0)
    var bottomBarHeightPx by mutableIntStateOf(0)
    var navBarHeightPx by mutableIntStateOf(0)
    var filterButtonAnchorBottomPx by mutableIntStateOf(0)

    val appBarMode: AppBarMode
        get() =
            when {
                actionModeActive -> AppBarMode.COMPACT
                searchActive && !(useLargeToolbar && !smallToolbar) -> AppBarMode.SEARCH_ONLY
                floatingSearch && smallToolbar -> AppBarMode.SEARCH_ONLY
                floatingSearch && !useLargeToolbar -> AppBarMode.SEARCH_ONLY
                !useLargeToolbar || smallToolbar -> AppBarMode.COMPACT
                else -> AppBarMode.EXPANDED
            }

    private val tabsHeight: Dp
        get() =
            when {
                !showTabs || tabs.isEmpty() -> 0.dp
                tabs.size <= 4 -> 56.dp
                else -> 48.dp
            }

    val restingAppBarHeight: Dp
        get() =
            when {
                actionModeActive -> 64.dp
                !appBarVisible -> 0.dp
                searchActive -> 68.dp
                appBarMode != AppBarMode.EXPANDED -> EXPANDED_TOP_ROW_DP + tabsHeight
                else ->
                    EXPANDED_TOP_ROW_DP + EXPANDED_BIG_TITLE_DP +
                        (if (floatingSearch) EXPANDED_SEARCH_ROW_DP else 0.dp) + tabsHeight
            }

    val restingAppBarHeightPx: Int
        get() = (restingAppBarHeight.value * density).roundToInt()

    val visibleTopBarBottomPx: Int
        get() {
            val expandedBottomPx =
                when {
                    !actionModeActive && !appBarVisible -> statusBarHeightPx
                    measuredTopBarHeightPx > 0 -> measuredTopBarHeightPx
                    else -> statusBarHeightPx + restingAppBarHeightPx
                }
            val canCollapse =
                !actionModeActive && appBarVisible && !searchActive && appBarContainerColor == null && !isTablet
            if (!canCollapse || expandedBottomPx <= statusBarHeightPx) return expandedBottomPx
            val progress = appBarScrollProgress.coerceIn(0f, 1f)
            val hiddenFraction = if (hasMorphingHeader) ((progress - 0.5f) / 0.5f).coerceIn(0f, 1f) else progress
            return statusBarHeightPx + ((expandedBottomPx - statusBarHeightPx) * (1f - hiddenFraction)).roundToInt()
        }

    val restingTopPaddingPx: Int
        get() = statusBarHeightPx + if (appBarVisible) restingAppBarHeightPx else 0

    val restingBottomPaddingPx: Int
        get() = if (!isTablet && bottomNavVisible && bottomBarHeightPx > 0) bottomBarHeightPx else navBarHeightPx

    fun setSheetOverlay(
        owner: Any,
        content: @Composable () -> Unit,
    ) {
        sheetOverlayOwner = owner
        sheetOverlayContent = content
    }

    fun clearSheetOverlay(owner: Any? = null) {
        if (owner == null || sheetOverlayOwner === owner) {
            sheetOverlayOwner = null
            sheetOverlayContent = null
            clearSheetBackdrop()
        }
    }

    fun clearSheetBackdrop() {
        sheetBackdropAlpha = 0f
        sheetBackdropAnimate = true
        onSheetBackdropClick = null
    }

    fun setBulkActionBarOverlay(
        owner: Any,
        content: @Composable (HazeState?) -> Unit,
    ) {
        bulkActionBarOwner = owner
        bulkActionBarOverlay = content
    }

    fun clearBulkActionBarOverlay(owner: Any) {
        if (bulkActionBarOwner === owner) {
            bulkActionBarOwner = null
            bulkActionBarOverlay = null
        }
    }

    fun setBottomPeekOverlay(
        owner: Any,
        content: @Composable (HazeState?) -> Unit,
    ) {
        bottomPeekOwner = owner
        bottomPeekOverlay = content
    }

    fun clearBottomPeekOverlay(owner: Any) {
        if (bottomPeekOwner === owner) {
            bottomPeekOwner = null
            bottomPeekOverlay = null
            bottomPeekHeightPx = 0
        }
    }

    fun requestBlurRefresh() {
        blurSourceRefreshTick++
    }

    val snackbarHostState = SnackbarHostState()
}
