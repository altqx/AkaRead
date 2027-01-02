package app.akaread.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay

@Composable
fun AkaNavDisplay(
    backStack: List<AkaNavKey>,
    onPop: () -> Unit,
    entryContent: @Composable (key: AkaNavKey, pop: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    sceneStrategies: List<SceneStrategy<AkaNavKey>> = emptyList(),
    sharedTransitionScope: SharedTransitionScope? = null,
) {
    val scopedEntry: @Composable (AkaNavKey) -> Unit = { key ->
        val animatedScope = LocalNavAnimatedContentScope.current
        CompositionLocalProvider(
            LocalSharedAnimatedVisibilityScope provides animatedScope,
        ) {
            entryContent(key, onPop)
        }
    }

    val provider =
        entryProvider<AkaNavKey> {
            entry<AkaNavKey.Library> { scopedEntry(AkaNavKey.Library) }
            entry<AkaNavKey.Recents> { key -> scopedEntry(key) }
            entry<AkaNavKey.Browse> { scopedEntry(AkaNavKey.Browse) }
            entry<AkaNavKey.GlobalSearch> { key -> scopedEntry(key) }
            entry<AkaNavKey.SourceBrowse> { key -> scopedEntry(key) }
            entry<AkaNavKey.MangaDetails> { key -> scopedEntry(key) }
            entry<AkaNavKey.FilteredLibrary> { key -> scopedEntry(key) }
            entry<AkaNavKey.SettingsMain> { scopedEntry(AkaNavKey.SettingsMain) }
            entry<AkaNavKey.SettingsGeneral> { scopedEntry(AkaNavKey.SettingsGeneral) }
            entry<AkaNavKey.SettingsAppearance> { scopedEntry(AkaNavKey.SettingsAppearance) }
            entry<AkaNavKey.SettingsLibrary> { scopedEntry(AkaNavKey.SettingsLibrary) }
            entry<AkaNavKey.SettingsReader> { scopedEntry(AkaNavKey.SettingsReader) }
            entry<AkaNavKey.SettingsDownloads> { scopedEntry(AkaNavKey.SettingsDownloads) }
            entry<AkaNavKey.SettingsBrowse> { scopedEntry(AkaNavKey.SettingsBrowse) }
            entry<AkaNavKey.SettingsTracking> { scopedEntry(AkaNavKey.SettingsTracking) }
            entry<AkaNavKey.SettingsBackup> { scopedEntry(AkaNavKey.SettingsBackup) }
            entry<AkaNavKey.SettingsSecurity> { scopedEntry(AkaNavKey.SettingsSecurity) }
            entry<AkaNavKey.SettingsAdvanced> { scopedEntry(AkaNavKey.SettingsAdvanced) }
            entry<AkaNavKey.SettingsSources> { scopedEntry(AkaNavKey.SettingsSources) }
            entry<AkaNavKey.SettingsSearch> { scopedEntry(AkaNavKey.SettingsSearch) }
            entry<AkaNavKey.SettingsExtensionFilter> { scopedEntry(AkaNavKey.SettingsExtensionFilter) }
            entry<AkaNavKey.About> { scopedEntry(AkaNavKey.About) }
            entry<AkaNavKey.Stats> { scopedEntry(AkaNavKey.Stats) }
            entry<AkaNavKey.StatsDetails> { scopedEntry(AkaNavKey.StatsDetails) }
            entry<AkaNavKey.Categories> { scopedEntry(AkaNavKey.Categories) }
            entry<AkaNavKey.ClearDatabase> { scopedEntry(AkaNavKey.ClearDatabase) }
            entry<AkaNavKey.DebugInfo> { scopedEntry(AkaNavKey.DebugInfo) }
            entry<AkaNavKey.WorkerInfo> { scopedEntry(AkaNavKey.WorkerInfo) }
            entry<AkaNavKey.BackupSchema> { scopedEntry(AkaNavKey.BackupSchema) }
            entry<AkaNavKey.ExtensionDetails> { key -> scopedEntry(key) }
            entry<AkaNavKey.Repo> { key -> scopedEntry(key) }
            entry<AkaNavKey.MigrationSources> { scopedEntry(AkaNavKey.MigrationSources) }
            entry<AkaNavKey.PreMigration> { key -> scopedEntry(key) }
            entry<AkaNavKey.MigrationList> { key -> scopedEntry(key) }
            entry<AkaNavKey.MigrationMangaSearch> { key -> scopedEntry(key) }
            entry<AkaNavKey.Onboarding> { scopedEntry(AkaNavKey.Onboarding) }
        }

    NavDisplay(
        backStack = backStack,
        entryProvider = provider,
        onBack = onPop,
        modifier = modifier,
        sceneStrategies = sceneStrategies,
        sharedTransitionScope = sharedTransitionScope,
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
    )
}
