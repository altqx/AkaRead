package eu.kanade.tachiyomi.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Every destination that was a Conductor controller under ui/**, plus the tab roots.
 * Not destinations: ReaderActivity/WebView/OAuth activities (intents), DialogControllers
 * (e.g. AboutController.NewUpdateDialogController, stay imperative), Base*/SettingsController
 * bases, and chapters (no ChapterListController; they live inside MangaDetailsController).
 * Params are Long/String/Int only; id lists are comma-joined strings.
 */
@Serializable
sealed interface AkaNavKey : NavKey {
    @Serializable
    data object Library : AkaNavKey

    @Serializable
    data class Recents(
        val viewType: Int = 0,
    ) : AkaNavKey

    @Serializable
    data object Browse : AkaNavKey

    @Serializable
    data class GlobalSearch(
        val query: String? = null,
    ) : AkaNavKey

    @Serializable
    data class SourceBrowse(
        val sourceId: Long,
        val query: String? = null,
        val useLatest: Int = 0,
    ) : AkaNavKey

    @Serializable
    data class MangaDetails(
        val mangaId: Long,
        val fromCatalogue: Int = 0,
    ) : AkaNavKey

    @Serializable
    data class FilteredLibrary(
        val title: String,
        val queryText: String? = null,
        val filterStatus: String = "",
        val filterSources: String = "",
        val filterMangaType: String = "",
        val filterLanguages: String = "",
        val filterCategories: String = "",
        val filterTags: String = "",
        val filterTracked: Int = 0,
        val filterTrackingScore: Int = -1,
        val filterStartYear: Int = 0,
    ) : AkaNavKey

    @Serializable
    data object SettingsMain : AkaNavKey

    @Serializable
    data object SettingsGeneral : AkaNavKey

    @Serializable
    data object SettingsAppearance : AkaNavKey

    @Serializable
    data object SettingsLibrary : AkaNavKey

    @Serializable
    data object SettingsReader : AkaNavKey

    @Serializable
    data object SettingsDownloads : AkaNavKey

    @Serializable
    data object SettingsBrowse : AkaNavKey

    @Serializable
    data object SettingsTracking : AkaNavKey

    @Serializable
    data object SettingsBackup : AkaNavKey

    @Serializable
    data object SettingsSecurity : AkaNavKey

    @Serializable
    data object SettingsAdvanced : AkaNavKey

    @Serializable
    data object SettingsSources : AkaNavKey

    @Serializable
    data object SettingsSearch : AkaNavKey

    @Serializable
    data object SettingsExtensionFilter : AkaNavKey

    @Serializable
    data object About : AkaNavKey

    @Serializable
    data object Stats : AkaNavKey

    @Serializable
    data object StatsDetails : AkaNavKey

    @Serializable
    data object Categories : AkaNavKey

    @Serializable
    data object ClearDatabase : AkaNavKey

    @Serializable
    data object DebugInfo : AkaNavKey

    @Serializable
    data object WorkerInfo : AkaNavKey

    @Serializable
    data object BackupSchema : AkaNavKey

    @Serializable
    data class ExtensionDetails(
        val sourceId: Long,
        val pkgName: String,
    ) : AkaNavKey

    @Serializable
    data class Repo(
        val repoUrl: String,
    ) : AkaNavKey

    @Serializable
    data object MigrationSources : AkaNavKey

    @Serializable
    data class PreMigration(
        val mangaIds: String,
    ) : AkaNavKey

    @Serializable
    data class MigrationList(
        val mangaIds: String,
        val extraSearchParams: String? = null,
    ) : AkaNavKey

    @Serializable
    data class MigrationMangaSearch(
        val mangaId: Long,
        val sourceIds: String = "",
    ) : AkaNavKey
}
