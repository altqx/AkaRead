package app.akaread.ui.main.compose

import org.junit.Assert.assertEquals
import org.junit.Test

class MainShellStateTest {
    @Test
    fun visibleTopBarBottomFollowsMeasuredHeaderAndCollapse() {
        val state =
            MainShellState().apply {
                statusBarHeightPx = 100
                restingAppBarHeightPx = 300
            }
        assertEquals(400, state.visibleTopBarBottomPx)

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
}
