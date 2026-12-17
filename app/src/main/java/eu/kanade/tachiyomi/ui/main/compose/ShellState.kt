package eu.kanade.tachiyomi.ui.main.compose

import android.graphics.drawable.Drawable
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

data class ShellMenuItem(
    val id: Int,
    val title: String?,
    val icon: Drawable?,
    val enabled: Boolean = true,
    val hasSubMenu: Boolean = false,
)

@Stable
class MainShellState {
    var title by mutableStateOf("")
    var searchTitleText by mutableStateOf<String?>(null)
    var stackSize by mutableIntStateOf(1)
    var appBarVisible by mutableStateOf(true)
    var appBarSolid by mutableStateOf(false)
    var useLargeToolbar by mutableStateOf(true)
    var floatingSearch by mutableStateOf(false)
    var smallToolbar by mutableStateOf(false)
    var hasSearch by mutableStateOf(false)
    var compactSearchMode by mutableStateOf(false)
    var searchActive by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var searchHint by mutableStateOf("")
    var incognitoVisible by mutableStateOf(false)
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
    var browseBadge by mutableIntStateOf(0)
    var recentsBadge by mutableIntStateOf(0)
    var menuItems by mutableStateOf<List<ShellMenuItem>>(emptyList())
    var filterButtonVisible by mutableStateOf(false)
    var appBarScrollProgress by mutableFloatStateOf(0f)
    var bottomBarHiddenProgress by mutableFloatStateOf(0f)

    val snackbarHostState = SnackbarHostState()
}
