package app.akaread.ui.setting

object SettingsLayoutPolicy {
    const val MIN_LIST_PANE_WIDTH_DP = 220
    const val MAX_LIST_PANE_WIDTH_DP = 320
    const val LIST_PANE_WIDTH_FRACTION = 0.35f

    fun listPaneWidthDp(screenWidthDp: Int): Int =
        (screenWidthDp * LIST_PANE_WIDTH_FRACTION)
            .toInt()
            .coerceIn(MIN_LIST_PANE_WIDTH_DP, MAX_LIST_PANE_WIDTH_DP)
}
