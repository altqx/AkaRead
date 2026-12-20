package app.akaread

import android.app.Application
import androidx.core.content.ContextCompat
import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.AkaReadDatabaseFactory
import app.akaread.core.database.repository.CategoryRepository
import app.akaread.core.database.repository.ChapterRepository
import app.akaread.core.database.repository.HistoryRepository
import app.akaread.core.database.repository.MangaRepository
import app.akaread.core.database.repository.StubSourceRepository
import app.akaread.core.database.repository.TrackRepository
import app.akaread.data.cache.ChapterCache
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.preference.AndroidPreferenceStore
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.storage.LocalSourceFileSystem
import app.akaread.data.storage.StorageManager
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackPreferences
import app.akaread.extension.ExtensionManager
import app.akaread.extension.util.TrustExtension
import eu.kanade.tachiyomi.network.NetworkHelper
import app.akaread.source.SourceManager
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.manga.MangaShortcutManager
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.get

class AppModule(
    val app: Application,
) : InjektModule {
    override fun InjektRegistrar.registerInjectables() {
        addSingletonFactory<PreferenceStore> {
            AndroidPreferenceStore(app)
        }

        addSingletonFactory { PreferencesHelper(app) }

        addSingletonFactory { StorageManager(app, get()) }

        addSingletonFactory { LocalSourceFileSystem(app, get()) }

        addSingletonFactory { TrackPreferences(get()) }

        addSingletonFactory { AkaReadDatabaseFactory.create(app) }

        addSingletonFactory { MangaRepository(get()) }

        addSingletonFactory { ChapterRepository(get()) }

        addSingletonFactory { TrackRepository(get()) }

        addSingletonFactory { CategoryRepository(get()) }

        addSingletonFactory { HistoryRepository(get()) }

        addSingletonFactory { StubSourceRepository(get()) }

        addSingletonFactory { DatabaseHelper(get<AkaReadDatabase>().openHelper) }

        addSingletonFactory { ChapterCache(app) }

        addSingletonFactory { CoverCache(app) }

        addSingletonFactory { SourceManager(app, get()) }
        addSingletonFactory { ExtensionManager(app) }

        addSingletonFactory { DownloadManager(app) }

        addSingletonFactory { CustomMangaManager(app) }

        addSingletonFactory { TrackManager(app) }

        addSingletonFactory<ProtoBuf> {
            ProtoBuf
        }

        addSingletonFactory { ChapterFilter() }

        addSingletonFactory { MangaShortcutManager() }

        addSingletonFactory { TrustExtension(get()) }

        // Asynchronously init expensive components for a faster cold start

        ContextCompat.getMainExecutor(app).execute {
            get<PreferencesHelper>()

            get<NetworkHelper>()

            get<SourceManager>()

            get<DatabaseHelper>()

            get<DownloadManager>()

            get<CustomMangaManager>()
        }
    }
}
