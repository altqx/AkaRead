package eu.kanade.tachiyomi.ui.setting

object SettingsLayoutPolicy {
    const val TWO_PANE_MIN_WIDTH_DP = 600
    const val MIN_LIST_PANE_WIDTH_DP = 220
    const val MAX_LIST_PANE_WIDTH_DP = 320
    const val LIST_PANE_WIDTH_FRACTION = 0.35f

    fun useTwoPane(screenWidthDp: Int): Boolean = screenWidthDp >= TWO_PANE_MIN_WIDTH_DP

    fun listPaneWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp * LIST_PANE_WIDTH_FRACTION)
            .toInt()
            .coerceIn(MIN_LIST_PANE_WIDTH_DP, MAX_LIST_PANE_WIDTH_DP)
}
