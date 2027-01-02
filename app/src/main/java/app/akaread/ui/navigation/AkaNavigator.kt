package app.akaread.ui.navigation

import android.os.Bundle
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import app.akaread.di.AppGraph
import app.akaread.ui.category.CategoryController
import app.akaread.ui.extension.ExtensionFilterController
import app.akaread.ui.extension.details.ExtensionDetailsController
import app.akaread.ui.library.FilteredLibraryController
import app.akaread.ui.library.LibraryController
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.migration.MigrationController
import app.akaread.ui.migration.SearchController
import app.akaread.ui.migration.manga.design.PreMigrationController
import app.akaread.ui.migration.manga.process.MigrationListController
import app.akaread.ui.migration.manga.process.MigrationProcedureConfig
import app.akaread.ui.more.AboutController
import app.akaread.ui.more.stats.StatsController
import app.akaread.ui.more.stats.details.StatsDetailsController
import app.akaread.ui.onboarding.OnboardingController
import app.akaread.ui.recents.RecentsController
import app.akaread.ui.recents.RecentsViewType
import app.akaread.ui.setting.SettingsAdvancedController
import app.akaread.ui.setting.SettingsAppearanceController
import app.akaread.ui.setting.SettingsBackupController
import app.akaread.ui.setting.SettingsBrowseController
import app.akaread.ui.setting.SettingsDownloadController
import app.akaread.ui.setting.SettingsGeneralController
import app.akaread.ui.setting.SettingsLibraryController
import app.akaread.ui.setting.SettingsMainController
import app.akaread.ui.setting.SettingsReaderController
import app.akaread.ui.setting.SettingsSecurityController
import app.akaread.ui.setting.SettingsSourcesController
import app.akaread.ui.setting.SettingsTrackingController
import app.akaread.ui.setting.database.ClearDatabaseController
import app.akaread.ui.setting.debug.BackupSchemaController
import app.akaread.ui.setting.debug.DebugController
import app.akaread.ui.setting.debug.WorkerInfoController
import app.akaread.ui.setting.search.SettingsSearchController
import app.akaread.ui.source.BrowseController
import app.akaread.ui.source.browse.BrowseSourceController
import app.akaread.ui.source.browse.repos.RepoController
import app.akaread.ui.source.globalsearch.GlobalSearchController
import com.bluelinelabs.conductor.Controller

private const val EXTENSION_DETAILS_SOURCE_ID_KEY = "source_id"
private const val EXTENSION_DETAILS_PKG_NAME_KEY = "pkg_name"
private const val PRE_MIGRATION_MANGA_IDS_KEY = "manga_ids"

@Stable
class AkaNavigator(
    initialRoot: AkaNavKey = AkaNavKey.Library,
) {
    val backStack: SnapshotStateList<AkaNavKey> = mutableStateListOf(initialRoot)

    val current: AkaNavKey
        get() = backStack.last()

    fun syncFromKeys(keys: List<AkaNavKey>) {
        val target = keys.ifEmpty { listOf(AkaNavKey.Library) }
        if (backStack.size == target.size && backStack.indices.all { backStack[it] == target[it] }) {
            return
        }
        var commonPrefix = 0
        val minSize = minOf(backStack.size, target.size)
        while (commonPrefix < minSize && backStack[commonPrefix] == target[commonPrefix]) {
            commonPrefix++
        }
        while (backStack.size > commonPrefix) {
            backStack.removeAt(backStack.lastIndex)
        }
        for (i in commonPrefix until target.size) {
            backStack.add(target[i])
        }
    }

    fun push(key: AkaNavKey) {
        backStack.add(key)
    }

    fun replaceRoot(key: AkaNavKey) {
        if (backStack.size == 1 && backStack[0] == key) {
            return
        }
        backStack.clear()
        backStack.add(key)
    }

    fun pop(): Boolean {
        if (backStack.size <= 1) {
            return false
        }
        backStack.removeAt(backStack.lastIndex)
        return true
    }
}

fun controllerToNavKey(controller: Controller): AkaNavKey? =
    when (controller) {
        is FilteredLibraryController ->
            AkaNavKey.FilteredLibrary(
                title = controller.getTitle().orEmpty(),
                queryText = controller.queryText,
                filterStatus = controller.filterStatus.map { it.toLong() },
                filterSources = controller.filterSources.toList(),
                filterMangaType = controller.filterMangaType.map { it.toLong() },
                filterLanguages = controller.filterLanguages.toList(),
                filterCategories = controller.filterCategories.map { it.toLong() },
                filterTags = controller.filterTags.toList(),
                filterTracked = controller.filterTracked,
                filterTrackingScore = controller.filterTrackingScore,
                filterStartYear = controller.filterStartYear,
            )
        is LibraryController -> AkaNavKey.Library
        is RecentsController ->
            AkaNavKey.Recents(
                viewType = (controller.launchWithType ?: controller.getViewType()).mainValue,
            )
        is BrowseController -> AkaNavKey.Browse
        is SearchController ->
            AkaNavKey.MigrationMangaSearch(
                mangaId = controller.args.getLong(SearchController.OLD_MANGA),
                sourceIds = controller.args.getLongArray(SearchController.SOURCES)?.toList().orEmpty(),
            )
        is GlobalSearchController ->
            AkaNavKey.GlobalSearch(
                query = controller.presenter.query.takeIf { it.isNotEmpty() },
            )
        is BrowseSourceController ->
            AkaNavKey.SourceBrowse(
                sourceId = controller.args.getLong(BrowseSourceController.SOURCE_ID_KEY),
                query = controller.args.getString(BrowseSourceController.SEARCH_QUERY_KEY),
                useLatest = controller.args.getBoolean(BrowseSourceController.USE_LATEST_KEY),
            )
        is MangaDetailsController ->
            AkaNavKey.MangaDetails(
                mangaId = controller.args.getLong(MangaDetailsController.MANGA_EXTRA),
                fromCatalogue = controller.fromCatalogue,
            )
        is SettingsMainController -> AkaNavKey.SettingsMain
        is SettingsGeneralController -> AkaNavKey.SettingsGeneral
        is SettingsAppearanceController -> AkaNavKey.SettingsAppearance
        is SettingsLibraryController -> AkaNavKey.SettingsLibrary
        is SettingsReaderController -> AkaNavKey.SettingsReader
        is SettingsDownloadController -> AkaNavKey.SettingsDownloads
        is SettingsBrowseController -> AkaNavKey.SettingsBrowse
        is SettingsTrackingController -> AkaNavKey.SettingsTracking
        is SettingsBackupController -> AkaNavKey.SettingsBackup
        is SettingsSecurityController -> AkaNavKey.SettingsSecurity
        is SettingsAdvancedController -> AkaNavKey.SettingsAdvanced
        is SettingsSourcesController -> AkaNavKey.SettingsSources
        is SettingsSearchController -> AkaNavKey.SettingsSearch
        is ExtensionFilterController -> AkaNavKey.SettingsExtensionFilter
        is AboutController -> AkaNavKey.About
        is StatsController -> AkaNavKey.Stats
        is StatsDetailsController -> AkaNavKey.StatsDetails
        is CategoryController -> AkaNavKey.Categories
        is ClearDatabaseController -> AkaNavKey.ClearDatabase
        is DebugController -> AkaNavKey.DebugInfo
        is WorkerInfoController -> AkaNavKey.WorkerInfo
        is BackupSchemaController -> AkaNavKey.BackupSchema
        is ExtensionDetailsController ->
            AkaNavKey.ExtensionDetails(
                sourceId = controller.args.getLong(EXTENSION_DETAILS_SOURCE_ID_KEY),
                pkgName = controller.args.getString(EXTENSION_DETAILS_PKG_NAME_KEY).orEmpty(),
            )
        is RepoController ->
            AkaNavKey.Repo(
                repoUrl = controller.args.getString(RepoController.REPO_URL).orEmpty(),
            )
        is MigrationController -> AkaNavKey.MigrationSources
        is PreMigrationController ->
            AkaNavKey.PreMigration(
                mangaIds = controller.args.getLongArray(PRE_MIGRATION_MANGA_IDS_KEY)?.toList().orEmpty(),
            )
        is MigrationListController ->
            AkaNavKey.MigrationList(
                mangaIds = controller.config?.mangaIds.orEmpty(),
                extraSearchParams = controller.config?.extraSearchParams,
            )
        is OnboardingController -> AkaNavKey.Onboarding
        else -> null
    }

fun navKeyToController(key: AkaNavKey): Controller =
    when (key) {
        AkaNavKey.Library -> LibraryController()
        is AkaNavKey.Recents ->
            RecentsController(
                launchWithType = if (key.viewType == 0) null else RecentsViewType.valueOf(key.viewType),
            )
        AkaNavKey.Browse -> BrowseController()
        is AkaNavKey.GlobalSearch -> GlobalSearchController(initialQuery = key.query)
        is AkaNavKey.SourceBrowse ->
            BrowseSourceController(
                Bundle().apply {
                    putLong(BrowseSourceController.SOURCE_ID_KEY, key.sourceId)
                    if (key.query != null) {
                        putString(BrowseSourceController.SEARCH_QUERY_KEY, key.query)
                    }
                    putBoolean(BrowseSourceController.USE_LATEST_KEY, key.useLatest)
                },
            )
        is AkaNavKey.MangaDetails ->
            MangaDetailsController(
                manga = AppGraph.get().databaseHelper.getManga(key.mangaId).executeAsBlocking(),
                fromCatalogue = key.fromCatalogue,
            )
        is AkaNavKey.FilteredLibrary ->
            FilteredLibraryController(
                title = key.title,
                queryText = key.queryText,
                filterStatus = key.filterStatus.map { it.toInt() }.toTypedArray(),
                filterSources = key.filterSources.toTypedArray(),
                filterMangaType = key.filterMangaType.map { it.toInt() }.toTypedArray(),
                filterLanguages = key.filterLanguages.toTypedArray(),
                filterCategories = key.filterCategories.map { it.toInt() }.toTypedArray(),
                filterTags = key.filterTags.toTypedArray(),
                filterTracked = key.filterTracked,
                filterTrackingScore = key.filterTrackingScore,
                filterStartYear = key.filterStartYear,
            )
        AkaNavKey.SettingsMain -> SettingsMainController()
        AkaNavKey.SettingsGeneral -> SettingsGeneralController()
        AkaNavKey.SettingsAppearance -> SettingsAppearanceController()
        AkaNavKey.SettingsLibrary -> SettingsLibraryController()
        AkaNavKey.SettingsReader -> SettingsReaderController()
        AkaNavKey.SettingsDownloads -> SettingsDownloadController()
        AkaNavKey.SettingsBrowse -> SettingsBrowseController()
        AkaNavKey.SettingsTracking -> SettingsTrackingController()
        AkaNavKey.SettingsBackup -> SettingsBackupController()
        AkaNavKey.SettingsSecurity -> SettingsSecurityController()
        AkaNavKey.SettingsAdvanced -> SettingsAdvancedController()
        AkaNavKey.SettingsSources -> SettingsSourcesController()
        AkaNavKey.SettingsSearch -> SettingsSearchController()
        AkaNavKey.SettingsExtensionFilter -> ExtensionFilterController()
        AkaNavKey.About -> AboutController()
        AkaNavKey.Stats -> StatsController()
        AkaNavKey.StatsDetails -> StatsDetailsController()
        AkaNavKey.Categories -> CategoryController()
        AkaNavKey.ClearDatabase -> ClearDatabaseController()
        AkaNavKey.DebugInfo -> DebugController()
        AkaNavKey.WorkerInfo -> WorkerInfoController()
        AkaNavKey.BackupSchema -> BackupSchemaController()
        is AkaNavKey.ExtensionDetails ->
            ExtensionDetailsController(
                Bundle().apply {
                    putLong(EXTENSION_DETAILS_SOURCE_ID_KEY, key.sourceId)
                    putString(EXTENSION_DETAILS_PKG_NAME_KEY, key.pkgName)
                },
            )
        is AkaNavKey.Repo -> RepoController(repoUrl = key.repoUrl)
        AkaNavKey.MigrationSources -> MigrationController()
        is AkaNavKey.PreMigration -> PreMigrationController.create(key.mangaIds)
        is AkaNavKey.MigrationList ->
            MigrationListController.create(
                MigrationProcedureConfig(
                    mangaIds = key.mangaIds,
                    extraSearchParams = key.extraSearchParams,
                ),
            )
        is AkaNavKey.MigrationMangaSearch ->
            SearchController(
                mangaId = key.mangaId,
                sources = key.sourceIds.toLongArray(),
            )
        AkaNavKey.Onboarding -> OnboardingController()
    }
