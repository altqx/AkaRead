package app.akaread.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay

@Composable
fun AkaNavDisplay(
    backStack: List<AkaNavKey>,
    onPop: () -> Unit,
    entryContent: @Composable (key: AkaNavKey, pop: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val provider =
        entryProvider<AkaNavKey> {
            entry<AkaNavKey.Library> { entryContent(AkaNavKey.Library, onPop) }
            entry<AkaNavKey.Recents> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.Browse> { entryContent(AkaNavKey.Browse, onPop) }
            entry<AkaNavKey.GlobalSearch> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.SourceBrowse> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.MangaDetails> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.FilteredLibrary> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.SettingsMain> { entryContent(AkaNavKey.SettingsMain, onPop) }
            entry<AkaNavKey.SettingsGeneral> { entryContent(AkaNavKey.SettingsGeneral, onPop) }
            entry<AkaNavKey.SettingsAppearance> { entryContent(AkaNavKey.SettingsAppearance, onPop) }
            entry<AkaNavKey.SettingsLibrary> { entryContent(AkaNavKey.SettingsLibrary, onPop) }
            entry<AkaNavKey.SettingsReader> { entryContent(AkaNavKey.SettingsReader, onPop) }
            entry<AkaNavKey.SettingsDownloads> { entryContent(AkaNavKey.SettingsDownloads, onPop) }
            entry<AkaNavKey.SettingsBrowse> { entryContent(AkaNavKey.SettingsBrowse, onPop) }
            entry<AkaNavKey.SettingsTracking> { entryContent(AkaNavKey.SettingsTracking, onPop) }
            entry<AkaNavKey.SettingsBackup> { entryContent(AkaNavKey.SettingsBackup, onPop) }
            entry<AkaNavKey.SettingsSecurity> { entryContent(AkaNavKey.SettingsSecurity, onPop) }
            entry<AkaNavKey.SettingsAdvanced> { entryContent(AkaNavKey.SettingsAdvanced, onPop) }
            entry<AkaNavKey.SettingsSources> { entryContent(AkaNavKey.SettingsSources, onPop) }
            entry<AkaNavKey.SettingsSearch> { entryContent(AkaNavKey.SettingsSearch, onPop) }
            entry<AkaNavKey.SettingsExtensionFilter> { entryContent(AkaNavKey.SettingsExtensionFilter, onPop) }
            entry<AkaNavKey.About> { entryContent(AkaNavKey.About, onPop) }
            entry<AkaNavKey.Stats> { entryContent(AkaNavKey.Stats, onPop) }
            entry<AkaNavKey.StatsDetails> { entryContent(AkaNavKey.StatsDetails, onPop) }
            entry<AkaNavKey.Categories> { entryContent(AkaNavKey.Categories, onPop) }
            entry<AkaNavKey.ClearDatabase> { entryContent(AkaNavKey.ClearDatabase, onPop) }
            entry<AkaNavKey.DebugInfo> { entryContent(AkaNavKey.DebugInfo, onPop) }
            entry<AkaNavKey.WorkerInfo> { entryContent(AkaNavKey.WorkerInfo, onPop) }
            entry<AkaNavKey.BackupSchema> { entryContent(AkaNavKey.BackupSchema, onPop) }
            entry<AkaNavKey.ExtensionDetails> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.Repo> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.MigrationSources> { entryContent(AkaNavKey.MigrationSources, onPop) }
            entry<AkaNavKey.PreMigration> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.MigrationList> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.MigrationMangaSearch> { key -> entryContent(key, onPop) }
            entry<AkaNavKey.Onboarding> { entryContent(AkaNavKey.Onboarding, onPop) }
        }
    NavDisplay(
        backStack = backStack,
        entryProvider = provider,
        onBack = onPop,
        modifier = modifier,
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
    )
}
