package app.akaread.ui.main.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class MainShellStateTest {
    @Test
    fun visibleTopBarBottomFollowsMeasuredHeaderAndCollapse() {
        val state =
            MainShellState().apply {
                statusBarHeightPx = 100
                density = 2f
            }
        assertEquals(340, state.visibleTopBarBottomPx)

        state.measuredTopBarHeightPx = 700
        assertEquals(700, state.visibleTopBarBottomPx)

        state.hasMorphingHeader = true
        state.appBarScrollProgress = 0.5f
        assertEquals(700, state.visibleTopBarBottomPx)
        state.appBarScrollProgress = 0.75f
        assertEquals(400, state.visibleTopBarBottomPx)
        state.appBarScrollProgress = 1f
        assertEquals(100, state.visibleTopBarBottomPx)

        state.searchActive = true
        assertEquals(700, state.visibleTopBarBottomPx)

        state.searchActive = false
        state.appBarVisible = false
        assertEquals(100, state.visibleTopBarBottomPx)
    }

    @Test
    fun `resting top padding follows the visible screen's tabs and toolbar immediately`() {
        val state =
            MainShellState().apply {
                density = 2f
                statusBarHeightPx = 100
                floatingSearch = true
            }
        assertEquals(100 + (56 + 64 + 56) * 2, state.restingTopPaddingPx)

        state.showTabs = true
        assertEquals(100 + (56 + 64 + 56) * 2, state.restingTopPaddingPx)
        state.tabs = List(4) { "tab $it" }
        assertEquals(100 + (56 + 64 + 56 + 56) * 2, state.restingTopPaddingPx)

        state.useLargeToolbar = false
        assertEquals(100 + (56 + 56) * 2, state.restingTopPaddingPx)

        state.appBarVisible = false
        assertEquals(100, state.restingTopPaddingPx)
    }
}
