package app.akaread.core.navigation

import androidx.compose.runtime.Immutable

/**
 * Declarative chrome state published by Navigation 3 screens to drive the host shell bars.
 */
@Immutable
data class ScreenChromeState(
    val topBar: TopBarState = TopBarState(),
    val searchBar: SearchBarState = SearchBarState(),
    val tabBar: TabBarState = TabBarState(),
    val actionMode: ActionModeState = ActionModeState(),
    val bottomNavVisible: Boolean = true,
)

@Immutable
data class TopBarState(
    val visible: Boolean = true,
    val title: String = "",
    val subtitle: String? = null,
    val showNavigationIcon: Boolean = false,
    val useLargeToolbar: Boolean = true,
    val smallToolbar: Boolean = false,
    val transparentStatusBar: Boolean = false,
    val solidContainer: Boolean = false,
    val incognitoVisible: Boolean = false,
)

@Immutable
data class SearchBarState(
    val available: Boolean = false,
    val floating: Boolean = false,
    val active: Boolean = false,
    val query: String = "",
    val hint: String = "",
    val compactMode: Boolean = false,
    val filterButtonVisible: Boolean = false,
)

@Immutable
data class TabBarState(
    val visible: Boolean = false,
    val tabs: List<String> = emptyList(),
    val selectedIndex: Int = 0,
)

@Immutable
data class ActionModeState(
    val active: Boolean = false,
    val title: String? = null,
)
