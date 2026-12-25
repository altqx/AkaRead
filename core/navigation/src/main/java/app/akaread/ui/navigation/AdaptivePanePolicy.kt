package app.akaread.ui.navigation

object AdaptivePanePolicy {
    const val SETTINGS_TWO_PANE_MIN_WIDTH_DP = 600
    const val SERIES_TWO_PANE_MIN_WIDTH_DP = 840
    const val SCENE_KEY_SERIES = "series"
    const val SCENE_KEY_SETTINGS = "settings"
    const val SCENE_KEY_STATS = "stats"

    fun shouldUseSettingsTwoPane(
        windowWidthDp: Int,
        hasVerticalSeparatingHinge: Boolean = false,
    ): Boolean = windowWidthDp >= SETTINGS_TWO_PANE_MIN_WIDTH_DP || hasVerticalSeparatingHinge

    fun shouldUseSeriesTwoPane(
        windowWidthDp: Int,
        hasVerticalSeparatingHinge: Boolean = false,
    ): Boolean = windowWidthDp >= SERIES_TWO_PANE_MIN_WIDTH_DP || hasVerticalSeparatingHinge

    fun sceneGroupFor(key: AkaNavKey): String? =
        when (key) {
            AkaNavKey.Library,
            is AkaNavKey.FilteredLibrary,
            is AkaNavKey.Recents,
            AkaNavKey.Browse,
            is AkaNavKey.SourceBrowse,
            is AkaNavKey.GlobalSearch,
            is AkaNavKey.MangaDetails,
            is AkaNavKey.ExtensionDetails,
            -> SCENE_KEY_SERIES

            AkaNavKey.SettingsMain,
            AkaNavKey.SettingsGeneral,
            AkaNavKey.SettingsAppearance,
            AkaNavKey.SettingsLibrary,
            AkaNavKey.SettingsReader,
            AkaNavKey.SettingsDownloads,
            AkaNavKey.SettingsBrowse,
            AkaNavKey.SettingsTracking,
            AkaNavKey.SettingsBackup,
            AkaNavKey.SettingsSecurity,
            AkaNavKey.SettingsAdvanced,
            AkaNavKey.SettingsSources,
            AkaNavKey.SettingsSearch,
            AkaNavKey.SettingsExtensionFilter,
            AkaNavKey.About,
            -> SCENE_KEY_SETTINGS

            AkaNavKey.Stats,
            AkaNavKey.StatsDetails,
            -> SCENE_KEY_STATS

            else -> null
        }

    fun isListPaneKey(key: AkaNavKey): Boolean =
        when (key) {
            AkaNavKey.Library,
            is AkaNavKey.FilteredLibrary,
            is AkaNavKey.Recents,
            AkaNavKey.Browse,
            is AkaNavKey.SourceBrowse,
            is AkaNavKey.GlobalSearch,
            AkaNavKey.SettingsMain,
            AkaNavKey.Stats,
            -> true
            else -> false
        }

    fun isDetailPaneKey(key: AkaNavKey): Boolean = sceneGroupFor(key) != null && !isListPaneKey(key)
}
