package app.akaread.data.sync

import app.akaread.core.preferences.StoragePreferences
import app.akaread.data.backup.BackupConst
import app.akaread.data.backup.models.BackupPreference
import app.akaread.data.preference.PreferenceKeys

object SyncDeviceSkipList {
    val DEFAULT_DEVICE_ONLY_KEYS: Set<String> =
        setOf(
            PreferenceKeys.gridSize,
            PreferenceKeys.portraitColumns,
            PreferenceKeys.landscapeColumns,
            PreferenceKeys.libraryLayout,
            PreferenceKeys.uniformGrid,
            "use_staggered_grid",
            PreferenceKeys.sideNavMode,
            PreferenceKeys.sideNavIconAlignment,
            PreferenceKeys.sideNavExpanded,
            PreferenceKeys.hideBottomNavOnScroll,
            PreferenceKeys.outlineOnCovers,
            PreferenceKeys.fullscreen,
            PreferenceKeys.keepScreenOn,
            PreferenceKeys.pagerCutoutBehavior,
            PreferenceKeys.customBrightness,
            PreferenceKeys.customBrightnessValue,
            PreferenceKeys.colorFilter,
            PreferenceKeys.colorFilterValue,
            PreferenceKeys.colorFilterMode,
            PreferenceKeys.scheduledColorFilter,
            PreferenceKeys.scheduledColorFilterStart,
            PreferenceKeys.scheduledColorFilterEnd,
            PreferenceKeys.defaultOrientationType,
            PreferenceKeys.imageScaleType,
            PreferenceKeys.zoomStart,
            PreferenceKeys.doublePageSpreadGapDp,
            PreferenceKeys.pageLayout,
            PreferenceKeys.webtoonPageLayout,
            PreferenceKeys.webtoonSidePadding,
            PreferenceKeys.dualPageRotateToFit,
            PreferenceKeys.dualPageRotateToFitInvert,
            PreferenceKeys.dualPageRotateToFitWebtoon,
            PreferenceKeys.dualPageRotateToFitInvertWebtoon,
            PreferenceKeys.readerVerticalSeekbarModes,
            PreferenceKeys.readerVerticalSeekbarDockLeft,
            PreferenceKeys.readerVerticalSeekbarHeightPercent,
            PreferenceKeys.flashOnPageChange,
            PreferenceKeys.flashDurationMillis,
            PreferenceKeys.flashPageInterval,
            PreferenceKeys.flashColor,
            PreferenceKeys.trueEinkMode,
            PreferenceKeys.trueEinkBoldTypography,
            PreferenceKeys.paginatedLibraryMode,
            PreferenceKeys.epdWaveformControl,
            PreferenceKeys.epdPreferRegal,
            PreferenceKeys.epdFullRefreshInterval,
            PreferenceKeys.frontlightEdgeGestures,
            PreferenceKeys.webgpuEinkPreset,
            PreferenceKeys.highQualityRenderer,
            PreferenceKeys.webgpuUpscaler,
            PreferenceKeys.webgpuDownscaler,
            PreferenceKeys.webgpuTransitionAnimation,
            PreferenceKeys.webgpuAnime4k,
            PreferenceKeys.webgpuAutoLevels,
            PreferenceKeys.webgpuAutoLevelsWhiteThreshold,
            PreferenceKeys.webgpuAutoLevelsStrength,
            PreferenceKeys.webgpuColorizationPreset,
            PreferenceKeys.baseStorageDirectory,
            PreferenceKeys.backupDirectory,
            PreferenceKeys.downloadsDirectory,
            StoragePreferences.KEY_BACKUPS_DIRECTORY,
        )

    fun isDeviceSpecific(
        key: String,
        extraExcludedKeys: Set<String> = emptySet(),
    ): Boolean = key in DEFAULT_DEVICE_ONLY_KEYS || key in extraExcludedKeys

    fun shouldSyncPreference(
        key: String,
        includePrivate: Boolean = false,
        extraExcludedKeys: Set<String> = emptySet(),
    ): Boolean =
        BackupConst.shouldBackupAppPreference(key, includePrivate = includePrivate) &&
            !isDeviceSpecific(key, extraExcludedKeys)

    fun filterForSyncExport(
        preferences: List<BackupPreference>,
        includePrivate: Boolean = false,
        extraExcludedKeys: Set<String> = emptySet(),
    ): List<BackupPreference> =
        preferences.filter { shouldSyncPreference(it.key, includePrivate, extraExcludedKeys) }

    fun filterForSyncImport(
        preferences: List<BackupPreference>,
        includePrivate: Boolean = false,
        extraExcludedKeys: Set<String> = emptySet(),
    ): List<BackupPreference> =
        preferences.filter { shouldSyncPreference(it.key, includePrivate, extraExcludedKeys) }
}
