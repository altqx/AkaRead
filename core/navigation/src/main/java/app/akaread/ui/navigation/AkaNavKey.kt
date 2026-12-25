package app.akaread.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Navigation destinations for every screen hosted inside the Compose navigation graph.
 * Activities (Reader, WebView, OAuth) and imperative dialogs remain outside this key hierarchy.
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
        val useLatest: Boolean = false,
    ) : AkaNavKey

    @Serializable
    data class MangaDetails(
        val mangaId: Long,
        val fromCatalogue: Boolean = false,
        val coverOrigin: String? = null,
    ) : AkaNavKey

    @Serializable
    data class FilteredLibrary(
        val title: String,
        val queryText: String? = null,
        val filterStatus: List<Long> = emptyList(),
        val filterSources: List<Long> = emptyList(),
        val filterMangaType: List<Long> = emptyList(),
        val filterLanguages: List<String> = emptyList(),
        val filterCategories: List<Long> = emptyList(),
        val filterTags: List<String> = emptyList(),
        val filterTracked: Boolean = false,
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
        val mangaIds: List<Long>,
    ) : AkaNavKey

    @Serializable
    data class MigrationList(
        val mangaIds: List<Long>,
        val extraSearchParams: String? = null,
    ) : AkaNavKey

    @Serializable
    data class MigrationMangaSearch(
        val mangaId: Long,
        val sourceIds: List<Long> = emptyList(),
    ) : AkaNavKey

    @Serializable
    data object Onboarding : AkaNavKey
}
