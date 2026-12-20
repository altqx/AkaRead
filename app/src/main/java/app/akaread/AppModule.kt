package app.akaread

import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.repository.CategoryRepository
import app.akaread.core.database.repository.ChapterRepository
import app.akaread.core.database.repository.HistoryRepository
import app.akaread.core.database.repository.MangaRepository
import app.akaread.core.database.repository.StubSourceRepository
import app.akaread.core.database.repository.TrackRepository
import app.akaread.core.preferences.BackupPreferences
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.core.preferences.SecurityPreferences
import app.akaread.core.preferences.StoragePreferences
import app.akaread.core.preferences.UpdatePreferences
import app.akaread.data.cache.ChapterCache
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.storage.LocalSourceFileSystem
import app.akaread.data.storage.StorageManager
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackPreferences
import app.akaread.di.AkaReadAppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.extension.util.TrustExtension
import app.akaread.network.AppNetworkFactory
import app.akaread.source.SourceManager
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.manga.MangaShortcutManager
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.addSingletonFactory

class AppModule(
    private val appGraph: AkaReadAppGraph,
) : InjektModule {
    override fun InjektRegistrar.registerInjectables() {
        addSingletonFactory<PreferenceStore> { appGraph.preferenceStore }
        addSingletonFactory<NetworkPreferences> { appGraph.networkPreferences }
        addSingletonFactory<SecurityPreferences> { appGraph.securityPreferences }
        addSingletonFactory<StoragePreferences> { appGraph.storagePreferences }
        addSingletonFactory<BackupPreferences> { appGraph.backupPreferences }
        addSingletonFactory<UpdatePreferences> { appGraph.updatePreferences }
        addSingletonFactory<PreferencesHelper> { appGraph.preferencesHelper }
        addSingletonFactory<StorageManager> { appGraph.storageManager }
        addSingletonFactory<LocalSourceFileSystem> { appGraph.localSourceFileSystem }
        addSingletonFactory<TrackPreferences> { appGraph.trackPreferences }
        addSingletonFactory<AkaReadDatabase> { appGraph.database }
        addSingletonFactory<MangaRepository> { appGraph.mangaRepository }
        addSingletonFactory<ChapterRepository> { appGraph.chapterRepository }
        addSingletonFactory<TrackRepository> { appGraph.trackRepository }
        addSingletonFactory<CategoryRepository> { appGraph.categoryRepository }
        addSingletonFactory<HistoryRepository> { appGraph.historyRepository }
        addSingletonFactory<StubSourceRepository> { appGraph.stubSourceRepository }
        addSingletonFactory<DatabaseHelper> { appGraph.databaseHelper }
        addSingletonFactory<ChapterCache> { appGraph.chapterCache }
        addSingletonFactory<CoverCache> { appGraph.coverCache }
        addSingletonFactory<AppNetworkFactory> { appGraph.networkFactory }
        addSingletonFactory<NetworkHelper> { appGraph.networkHelper }
        addSingletonFactory<JavaScriptEngine> { appGraph.javaScriptEngine }
        addSingletonFactory<SourceManager> { appGraph.sourceManager }
        addSingletonFactory<ExtensionManager> { appGraph.extensionManager }
        addSingletonFactory<DownloadManager> { appGraph.downloadManager }
        addSingletonFactory<CustomMangaManager> { appGraph.customMangaManager }
        addSingletonFactory<TrackManager> { appGraph.trackManager }
        addSingletonFactory<Json> { appGraph.json }
        addSingletonFactory<ProtoBuf> { appGraph.protoBuf }
        addSingletonFactory<ChapterFilter> { appGraph.chapterFilter }
        addSingletonFactory<MangaShortcutManager> { appGraph.mangaShortcutManager }
        addSingletonFactory<TrustExtension> { appGraph.trustExtension }
    }
}
