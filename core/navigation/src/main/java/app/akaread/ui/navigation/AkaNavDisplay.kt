package app.akaread.ui.navigation

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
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
    enableTransitions: Boolean = false,
) {
    val scopedEntry: @Composable (AkaNavKey) -> Unit = { key ->
        val animatedScope = LocalNavAnimatedContentScope.current
        CompositionLocalProvider(
            LocalSharedAnimatedVisibilityScope provides animatedScope,
        ) {
            entryContent(key, onPop)
        }
    }

    val seriesListMeta = ListDetailSceneStrategy.listPane(sceneKey = AdaptivePanePolicy.SCENE_KEY_SERIES)
    val seriesDetailMeta = ListDetailSceneStrategy.detailPane(sceneKey = AdaptivePanePolicy.SCENE_KEY_SERIES)
    val settingsListMeta = ListDetailSceneStrategy.listPane(sceneKey = AdaptivePanePolicy.SCENE_KEY_SETTINGS)
    val settingsDetailMeta = ListDetailSceneStrategy.detailPane(sceneKey = AdaptivePanePolicy.SCENE_KEY_SETTINGS)
    val statsListMeta = ListDetailSceneStrategy.listPane(sceneKey = AdaptivePanePolicy.SCENE_KEY_STATS)
    val statsDetailMeta = ListDetailSceneStrategy.detailPane(sceneKey = AdaptivePanePolicy.SCENE_KEY_STATS)

    val provider =
        entryProvider<AkaNavKey> {
            entry<AkaNavKey.Library>(metadata = seriesListMeta) { scopedEntry(AkaNavKey.Library) }
            entry<AkaNavKey.Recents>(metadata = seriesListMeta) { key -> scopedEntry(key) }
            entry<AkaNavKey.Browse>(metadata = seriesListMeta) { scopedEntry(AkaNavKey.Browse) }
            entry<AkaNavKey.GlobalSearch>(metadata = seriesListMeta) { key -> scopedEntry(key) }
            entry<AkaNavKey.SourceBrowse>(metadata = seriesListMeta) { key -> scopedEntry(key) }
            entry<AkaNavKey.MangaDetails>(metadata = seriesDetailMeta) { key -> scopedEntry(key) }
            entry<AkaNavKey.FilteredLibrary>(metadata = seriesListMeta) { key -> scopedEntry(key) }
            entry<AkaNavKey.SettingsMain>(metadata = settingsListMeta) { scopedEntry(AkaNavKey.SettingsMain) }
            entry<AkaNavKey.SettingsGeneral>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsGeneral) }
            entry<AkaNavKey.SettingsAppearance>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsAppearance) }
            entry<AkaNavKey.SettingsLibrary>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsLibrary) }
            entry<AkaNavKey.SettingsReader>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsReader) }
            entry<AkaNavKey.SettingsDownloads>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsDownloads) }
            entry<AkaNavKey.SettingsBrowse>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsBrowse) }
            entry<AkaNavKey.SettingsTracking>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsTracking) }
            entry<AkaNavKey.SettingsBackup>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsBackup) }
            entry<AkaNavKey.SettingsSecurity>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsSecurity) }
            entry<AkaNavKey.SettingsAdvanced>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsAdvanced) }
            entry<AkaNavKey.SettingsSources>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsSources) }
            entry<AkaNavKey.SettingsSearch>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsSearch) }
            entry<AkaNavKey.SettingsExtensionFilter>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.SettingsExtensionFilter) }
            entry<AkaNavKey.About>(metadata = settingsDetailMeta) { scopedEntry(AkaNavKey.About) }
            entry<AkaNavKey.Stats>(metadata = statsListMeta) { scopedEntry(AkaNavKey.Stats) }
            entry<AkaNavKey.StatsDetails>(metadata = statsDetailMeta) { scopedEntry(AkaNavKey.StatsDetails) }
            entry<AkaNavKey.Categories> { scopedEntry(AkaNavKey.Categories) }
            entry<AkaNavKey.ClearDatabase> { scopedEntry(AkaNavKey.ClearDatabase) }
            entry<AkaNavKey.DebugInfo> { scopedEntry(AkaNavKey.DebugInfo) }
            entry<AkaNavKey.WorkerInfo> { scopedEntry(AkaNavKey.WorkerInfo) }
            entry<AkaNavKey.BackupSchema> { scopedEntry(AkaNavKey.BackupSchema) }
            entry<AkaNavKey.ExtensionDetails>(metadata = seriesDetailMeta) { key -> scopedEntry(key) }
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
        transitionSpec = {
            if (enableTransitions) {
                (fadeIn() + slideInHorizontally { it / 12 }) togetherWith (fadeOut() + scaleOut(targetScale = 0.96f))
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        popTransitionSpec = {
            if (enableTransitions) {
                (fadeIn() + scaleIn(initialScale = 0.96f)) togetherWith (fadeOut() + slideOutHorizontally { it / 12 })
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
        predictivePopTransitionSpec = { swipeEdge ->
            if (enableTransitions) {
                akaPredictivePopTransform(swipeEdge)
            } else {
                EnterTransition.None togetherWith ExitTransition.None
            }
        },
    )
}

fun akaPredictivePopTransform(swipeEdge: Int): ContentTransform {
    val direction = if (swipeEdge == PredictiveBackGeometry.EDGE_RIGHT) -1 else 1
    return (fadeIn() + scaleIn(initialScale = 0.96f) + slideInHorizontally { -direction * (it / 20) }) togetherWith
        (fadeOut() + scaleOut(targetScale = 0.90f) + slideOutHorizontally { direction * (it / 12) })
}
