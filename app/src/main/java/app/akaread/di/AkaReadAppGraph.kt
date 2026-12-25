package app.akaread.di

import android.app.Application
import android.content.Context
import app.akaread.App
import app.akaread.core.common.AppDispatchers
import app.akaread.core.common.Clock
import app.akaread.core.common.SystemClock
import app.akaread.core.database.AkaReadDatabase
import app.akaread.core.database.AkaReadDatabaseFactory
import app.akaread.core.database.dao.CategoryDao
import app.akaread.core.database.dao.ChapterDao
import app.akaread.core.database.dao.DownloadIndexDao
import app.akaread.core.database.dao.HistoryDao
import app.akaread.core.database.dao.MangaDao
import app.akaread.core.database.dao.PageBookmarkDao
import app.akaread.core.database.dao.ReadingSessionDao
import app.akaread.core.database.dao.StubSourceDao
import app.akaread.core.database.dao.TrackDao
import app.akaread.core.database.repository.CategoryRepository
import app.akaread.core.database.repository.ChapterRepository
import app.akaread.core.database.repository.DownloadIndexRepository
import app.akaread.core.database.repository.HistoryRepository
import app.akaread.core.database.repository.MangaRepository
import app.akaread.core.database.repository.PageBookmarkRepository
import app.akaread.core.database.repository.ReadingSessionRepository
import app.akaread.core.database.repository.StubSourceRepository
import app.akaread.core.database.repository.TrackRepository
import app.akaread.core.preferences.BackupPreferences
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.core.preferences.SecurityPreferences
import app.akaread.core.preferences.StoragePreferences
import app.akaread.core.preferences.UpdatePreferences
import app.akaread.data.analytics.ReadingAnalyticsEngine
import app.akaread.data.bookmark.PageBookmarkBackupCodec
import app.akaread.data.bookmark.PageBookmarkManager
import app.akaread.data.cache.ChapterCache
import app.akaread.data.cache.CoverCache
import app.akaread.data.calibre.CalibreDiscoveryClient
import app.akaread.data.community.ChapterDiscussionService
import app.akaread.data.community.FranchiseRelationCache
import app.akaread.data.community.FranchiseRelationGraph
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.download.DownloadFallbackResolver
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.OfflineLibraryRepository
import app.akaread.data.export.SeriesExporter
import app.akaread.util.storage.archive.ArchivePasswordVault
import app.akaread.data.library.CustomMangaManager
import app.akaread.data.library.UpdateErrorTriageStore
import app.akaread.data.merged.MergedSeriesManager
import app.akaread.data.merged.MergedSource
import app.akaread.data.ocr.OwOcrHttpBackend
import app.akaread.data.ocr.SrsVocabBuilder
import app.akaread.data.ocr.YomitanDictionaryStore
import app.akaread.data.preference.AndroidPreferenceStore
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.readinglist.ReadingListManager
import app.akaread.data.storage.LocalSourceFileSystem
import app.akaread.data.storage.StorageManager
import app.akaread.data.sync.GoogleDrivePkceSyncService
import app.akaread.data.sync.KoSyncClient
import app.akaread.data.sync.SyncYomiV2Client
import app.akaread.data.sync.WebDavSyncService
import app.akaread.data.track.TrackManager
import app.akaread.data.track.TrackPreferences
import app.akaread.extension.ExtensionManager
import app.akaread.extension.util.TrustExtension
import app.akaread.network.AppNetworkFactory
import app.akaread.network.CustomHostsStateHolder
import app.akaread.network.SourceUrlOverrideRegistry
import app.akaread.network.adblock.WebViewAdBlockEngine
import app.akaread.network.cookie.CookieStoreManager
import app.akaread.network.interceptor.CloudflareChallengeQueue
import app.akaread.network.proxy.LocalProxyRelay
import app.akaread.network.proxy.ProxyCredentialStore
import app.akaread.network.proxy.ProxyRuleResolver
import app.akaread.network.proxy.WebViewProxyBridge
import app.akaread.source.SourceManager
import app.akaread.source.selfhosted.SelfHostedServerStore
import app.akaread.source.selfhosted.WebDavArchiveLruCache
import app.akaread.source.selfhosted.WebDavRemoteLibraryProvider
import app.akaread.ui.eink.EpdWaveformController
import app.akaread.ui.eink.FrontlightController
import app.akaread.ui.eink.PaginatedLibraryController
import app.akaread.ui.library.smart.CategoryAutoMoveEngine
import app.akaread.ui.library.smart.CategorySubFolderManager
import app.akaread.ui.library.smart.SmartCategoryManager
import app.akaread.ui.reader.cast.ReaderCastCoordinator
import app.akaread.ui.source.feeds.SavedSearchFeedManager
import app.akaread.util.chapter.ChapterFilter
import app.akaread.util.chapter.ScanlatorPriorityStore
import app.akaread.util.manga.MangaShortcutManager
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf

@DependencyGraph(AppScope::class)
interface AkaReadAppGraph {
    val application: Application
    val context: Context
    val dispatchers: AppDispatchers
    val clock: Clock
    val json: Json
    val protoBuf: ProtoBuf
    val preferenceStore: PreferenceStore
    val networkPreferences: NetworkPreferences
    val securityPreferences: SecurityPreferences
    val storagePreferences: StoragePreferences
    val backupPreferences: BackupPreferences
    val updatePreferences: UpdatePreferences
    val trackPreferences: TrackPreferences
    val preferencesHelper: PreferencesHelper
    val database: AkaReadDatabase
    val mangaDao: MangaDao
    val chapterDao: ChapterDao
    val trackDao: TrackDao
    val categoryDao: CategoryDao
    val historyDao: HistoryDao
    val stubSourceDao: StubSourceDao
    val readingSessionDao: ReadingSessionDao
    val pageBookmarkDao: PageBookmarkDao
    val downloadIndexDao: DownloadIndexDao
    val mangaRepository: MangaRepository
    val chapterRepository: ChapterRepository
    val trackRepository: TrackRepository
    val categoryRepository: CategoryRepository
    val historyRepository: HistoryRepository
    val stubSourceRepository: StubSourceRepository
    val readingSessionRepository: ReadingSessionRepository
    val readingAnalyticsEngine: ReadingAnalyticsEngine
    val pageBookmarkRepository: PageBookmarkRepository
    val pageBookmarkManager: PageBookmarkManager
    val downloadIndexRepository: DownloadIndexRepository
    val databaseHelper: DatabaseHelper
    val storageManager: StorageManager
    val localSourceFileSystem: LocalSourceFileSystem
    val archivePasswordVault: ArchivePasswordVault
    val chapterCache: ChapterCache
    val coverCache: CoverCache
    val customHostsStateHolder: CustomHostsStateHolder
    val sourceUrlOverrideRegistry: SourceUrlOverrideRegistry
    val proxyCredentialStore: ProxyCredentialStore
    val proxyRuleResolver: ProxyRuleResolver
    val localProxyRelay: LocalProxyRelay
    val webViewProxyBridge: WebViewProxyBridge
    val cloudflareChallengeQueue: CloudflareChallengeQueue
    val webViewAdBlockEngine: WebViewAdBlockEngine
    val cookieStoreManager: CookieStoreManager
    val networkFactory: AppNetworkFactory
    val networkHelper: NetworkHelper
    val javaScriptEngine: JavaScriptEngine
    val trustExtension: TrustExtension
    val extensionManager: ExtensionManager
    val sourceManager: SourceManager
    val downloadManager: DownloadManager
    val offlineLibraryRepository: OfflineLibraryRepository
    val seriesExporter: SeriesExporter
    val customMangaManager: CustomMangaManager
    val trackManager: TrackManager
    val chapterFilter: ChapterFilter
    val mangaShortcutManager: MangaShortcutManager
    val smartCategoryManager: SmartCategoryManager
    val categorySubFolderManager: CategorySubFolderManager
    val categoryAutoMoveEngine: CategoryAutoMoveEngine
    val chapterDiscussionService: ChapterDiscussionService
    val franchiseRelationGraph: FranchiseRelationGraph
    val savedSearchFeedManager: SavedSearchFeedManager
    val updateErrorTriageStore: UpdateErrorTriageStore
    val syncYomiV2Client: SyncYomiV2Client
    val webDavSyncService: WebDavSyncService
    val googleDrivePkceSyncService: GoogleDrivePkceSyncService
    val koSyncClient: KoSyncClient
    val mergedSeriesManager: MergedSeriesManager
    val mergedSource: MergedSource
    val scanlatorPriorityStore: ScanlatorPriorityStore
    val downloadFallbackResolver: DownloadFallbackResolver
    val readingListManager: ReadingListManager
    val selfHostedServerStore: SelfHostedServerStore
    val webDavRemoteLibraryProvider: WebDavRemoteLibraryProvider
    val epdWaveformController: EpdWaveformController
    val frontlightController: FrontlightController
    val paginatedLibraryController: PaginatedLibraryController
    val yomitanDictionaryStore: YomitanDictionaryStore
    val srsVocabBuilder: SrsVocabBuilder
    val owOcrHttpBackend: OwOcrHttpBackend
    val calibreDiscoveryClient: CalibreDiscoveryClient
    val readerCastCoordinator: ReaderCastCoordinator

    @Provides
    @SingleIn(AppScope::class)
    fun provideContext(application: Application): Context = application

    @Provides
    @SingleIn(AppScope::class)
    fun provideDispatchers(): AppDispatchers = AppDispatchers()

    @Provides
    @SingleIn(AppScope::class)
    fun provideClock(): Clock = SystemClock

    @Provides
    @SingleIn(AppScope::class)
    fun provideJson(): Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    @Provides
    @SingleIn(AppScope::class)
    fun provideProtoBuf(): ProtoBuf = ProtoBuf

    @Provides
    @SingleIn(AppScope::class)
    fun providePreferenceStore(context: Context): PreferenceStore = AndroidPreferenceStore(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideNetworkPreferences(preferenceStore: PreferenceStore): NetworkPreferences = NetworkPreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSecurityPreferences(preferenceStore: PreferenceStore): SecurityPreferences = SecurityPreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideStoragePreferences(preferenceStore: PreferenceStore): StoragePreferences = StoragePreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideBackupPreferences(preferenceStore: PreferenceStore): BackupPreferences = BackupPreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideUpdatePreferences(preferenceStore: PreferenceStore): UpdatePreferences = UpdatePreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTrackPreferences(preferenceStore: PreferenceStore): TrackPreferences = TrackPreferences(preferenceStore)

    @Provides
    @SingleIn(AppScope::class)
    fun providePreferencesHelper(context: Context): PreferencesHelper = PreferencesHelper(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabase(context: Context): AkaReadDatabase = AkaReadDatabaseFactory.create(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMangaDao(database: AkaReadDatabase): MangaDao = database.mangaDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideChapterDao(database: AkaReadDatabase): ChapterDao = database.chapterDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideTrackDao(database: AkaReadDatabase): TrackDao = database.trackDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideCategoryDao(database: AkaReadDatabase): CategoryDao = database.categoryDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideHistoryDao(database: AkaReadDatabase): HistoryDao = database.historyDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideStubSourceDao(database: AkaReadDatabase): StubSourceDao = database.stubSourceDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideReadingSessionDao(database: AkaReadDatabase): ReadingSessionDao = database.readingSessionDao()

    @Provides
    @SingleIn(AppScope::class)
    fun providePageBookmarkDao(database: AkaReadDatabase): PageBookmarkDao = database.pageBookmarkDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideDownloadIndexDao(database: AkaReadDatabase): DownloadIndexDao = database.downloadIndexDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideMangaRepository(database: AkaReadDatabase): MangaRepository = MangaRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideChapterRepository(database: AkaReadDatabase): ChapterRepository = ChapterRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTrackRepository(database: AkaReadDatabase): TrackRepository = TrackRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCategoryRepository(database: AkaReadDatabase): CategoryRepository = CategoryRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideHistoryRepository(database: AkaReadDatabase): HistoryRepository = HistoryRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideStubSourceRepository(database: AkaReadDatabase): StubSourceRepository = StubSourceRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideReadingSessionRepository(database: AkaReadDatabase): ReadingSessionRepository =
        ReadingSessionRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideReadingAnalyticsEngine(): ReadingAnalyticsEngine = ReadingAnalyticsEngine()

    @Provides
    @SingleIn(AppScope::class)
    fun providePageBookmarkRepository(database: AkaReadDatabase): PageBookmarkRepository = PageBookmarkRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDownloadIndexRepository(database: AkaReadDatabase): DownloadIndexRepository = DownloadIndexRepository(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideArchivePasswordVault(context: Context): ArchivePasswordVault = ArchivePasswordVault(context)

    @Provides
    @SingleIn(AppScope::class)
    fun providePageBookmarkManager(
        pageBookmarkRepository: PageBookmarkRepository,
        json: Json,
        clock: Clock,
    ): PageBookmarkManager =
        PageBookmarkManager(
            repository = pageBookmarkRepository,
            codec = PageBookmarkBackupCodec(json),
            clock = clock,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideDatabaseHelper(database: AkaReadDatabase): DatabaseHelper = DatabaseHelper(database)

    @Provides
    @SingleIn(AppScope::class)
    fun provideStorageManager(
        context: Context,
        preferencesHelper: PreferencesHelper,
        storagePreferences: StoragePreferences,
        dispatchers: AppDispatchers,
    ): StorageManager =
        StorageManager(
            context = context,
            preferences = preferencesHelper,
            storagePreferences = storagePreferences,
            scope = CoroutineScope(SupervisorJob() + dispatchers.io),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideLocalSourceFileSystem(
        context: Context,
        storageManager: StorageManager,
    ): LocalSourceFileSystem = LocalSourceFileSystem(context, storageManager)

    @Provides
    @SingleIn(AppScope::class)
    fun provideChapterCache(
        context: Context,
        json: Json,
        preferencesHelper: PreferencesHelper,
        dispatchers: AppDispatchers,
    ): ChapterCache =
        ChapterCache(
            context = context,
            json = json,
            preferences = preferencesHelper,
            scope = CoroutineScope(SupervisorJob() + dispatchers.io),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideCoverCache(context: Context): CoverCache = CoverCache(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCustomHostsStateHolder(networkPreferences: NetworkPreferences): CustomHostsStateHolder =
        CustomHostsStateHolder(networkPreferences)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSourceUrlOverrideRegistry(
        networkPreferences: NetworkPreferences,
        json: Json,
    ): SourceUrlOverrideRegistry =
        SourceUrlOverrideRegistry(json).apply {
            updateOverridesFromJson(networkPreferences.sourceBaseUrlOverrides().get())
        }

    @Provides
    @SingleIn(AppScope::class)
    fun provideProxyCredentialStore(
        networkPreferences: NetworkPreferences,
        json: Json,
    ): ProxyCredentialStore = ProxyCredentialStore(networkPreferences, json = json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideProxyRuleResolver(
        networkPreferences: NetworkPreferences,
        credentialStore: ProxyCredentialStore,
        json: Json,
    ): ProxyRuleResolver =
        ProxyRuleResolver(
            credentialsProvider = credentialStore::get,
            json = json,
        ).apply {
            updateGlobalJson(networkPreferences.proxyGlobalConfig().get())
            updateSourceOverridesJson(networkPreferences.proxySourceOverrides().get())
            updateBypassHosts(networkPreferences.proxyBypassHosts().get())
        }

    @Provides
    @SingleIn(AppScope::class)
    fun provideLocalProxyRelay(
        proxyRuleResolver: ProxyRuleResolver,
        customHostsStateHolder: CustomHostsStateHolder,
    ): LocalProxyRelay =
        LocalProxyRelay(
            routeResolver = proxyRuleResolver::resolveForHost,
            customHostsProvider = customHostsStateHolder::currentTable,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideWebViewProxyBridge(
        proxyRuleResolver: ProxyRuleResolver,
        localProxyRelay: LocalProxyRelay,
    ): WebViewProxyBridge = WebViewProxyBridge(proxyRuleResolver, localProxyRelay)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCloudflareChallengeQueue(networkPreferences: NetworkPreferences): CloudflareChallengeQueue =
        CloudflareChallengeQueue(
            enabledProvider = { networkPreferences.showCloudflareChallenges().get() },
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideWebViewAdBlockEngine(
        context: Context,
        networkPreferences: NetworkPreferences,
    ): WebViewAdBlockEngine =
        WebViewAdBlockEngine(
            enabledProvider = { networkPreferences.webViewAdBlockEnabled().get() },
            pausedHostsProvider = { networkPreferences.webViewAdBlockPausedHosts().get() },
            cacheDir = java.io.File(context.filesDir, "adblock"),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideCookieStoreManager(): CookieStoreManager = CookieStoreManager()

    @Provides
    @SingleIn(AppScope::class)
    fun provideNetworkFactory(
        context: Context,
        preferencesHelper: PreferencesHelper,
        networkPreferences: NetworkPreferences,
        customHostsStateHolder: CustomHostsStateHolder,
        sourceUrlOverrideRegistry: SourceUrlOverrideRegistry,
        proxyRuleResolver: ProxyRuleResolver,
        localProxyRelay: LocalProxyRelay,
        cloudflareChallengeQueue: CloudflareChallengeQueue,
    ): AppNetworkFactory =
        AppNetworkFactory(
            context = context,
            preferences = preferencesHelper,
            networkPreferences = networkPreferences,
            customHostsStateHolder = customHostsStateHolder,
            sourceUrlOverrideRegistry = sourceUrlOverrideRegistry,
            proxyRuleResolver = proxyRuleResolver,
            localProxyRelay = localProxyRelay,
            challengeQueue = cloudflareChallengeQueue,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideNetworkHelper(
        context: Context,
        networkFactory: AppNetworkFactory,
    ): NetworkHelper = NetworkHelper(context, networkFactory)

    @Provides
    @SingleIn(AppScope::class)
    fun provideJavaScriptEngine(context: Context): JavaScriptEngine = JavaScriptEngine(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTrustExtension(preferencesHelper: PreferencesHelper): TrustExtension = TrustExtension(preferencesHelper)

    @Provides
    @SingleIn(AppScope::class)
    fun provideExtensionManager(
        context: Context,
        preferencesHelper: PreferencesHelper,
        trustExtension: TrustExtension,
    ): ExtensionManager = ExtensionManager(context, preferencesHelper, trustExtension)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSourceManager(
        context: Context,
        extensionManager: ExtensionManager,
    ): SourceManager = SourceManager(context, extensionManager)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDownloadManager(context: Context): DownloadManager = DownloadManager(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideOfflineLibraryRepository(
        downloadIndexRepository: DownloadIndexRepository,
        databaseHelper: DatabaseHelper,
        downloadManager: DownloadManager,
    ): OfflineLibraryRepository = OfflineLibraryRepository(downloadIndexRepository, databaseHelper, downloadManager)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSeriesExporter(
        context: Context,
        databaseHelper: DatabaseHelper,
        sourceManager: SourceManager,
        downloadManager: DownloadManager,
        storageManager: StorageManager,
        coverCache: CoverCache,
        preferencesHelper: PreferencesHelper,
        archivePasswordVault: ArchivePasswordVault,
    ): SeriesExporter =
        SeriesExporter(
            context = context,
            db = databaseHelper,
            sourceManager = sourceManager,
            downloadManager = downloadManager,
            storageManager = storageManager,
            coverCache = coverCache,
            preferences = preferencesHelper,
            archivePasswordVault = archivePasswordVault,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideCustomMangaManager(context: Context): CustomMangaManager = CustomMangaManager(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTrackManager(context: Context): TrackManager = TrackManager(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideChapterFilter(
        preferencesHelper: PreferencesHelper,
        downloadManager: DownloadManager,
    ): ChapterFilter = ChapterFilter(preferencesHelper, downloadManager)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMangaShortcutManager(
        preferencesHelper: PreferencesHelper,
        databaseHelper: DatabaseHelper,
        coverCache: CoverCache,
        sourceManager: SourceManager,
    ): MangaShortcutManager = MangaShortcutManager(preferencesHelper, databaseHelper, coverCache, sourceManager)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSmartCategoryManager(
        preferenceStore: PreferenceStore,
        json: Json,
    ): SmartCategoryManager = SmartCategoryManager(preferenceStore, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCategorySubFolderManager(
        preferenceStore: PreferenceStore,
        json: Json,
    ): CategorySubFolderManager = CategorySubFolderManager(preferenceStore, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideCategoryAutoMoveEngine(
        preferenceStore: PreferenceStore,
        json: Json,
    ): CategoryAutoMoveEngine = CategoryAutoMoveEngine(preferenceStore, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideChapterDiscussionService(
        networkHelper: NetworkHelper,
        json: Json,
    ): ChapterDiscussionService = ChapterDiscussionService(networkHelper.client, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideFranchiseRelationGraph(
        context: Context,
        clock: Clock,
        json: Json,
    ): FranchiseRelationGraph =
        FranchiseRelationGraph(
            cache =
                FranchiseRelationCache(
                    clock = clock,
                    cacheDir = java.io.File(context.cacheDir, "franchise_relations"),
                    json = json,
                ),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideSavedSearchFeedManager(
        preferenceStore: PreferenceStore,
        json: Json,
        clock: Clock,
    ): SavedSearchFeedManager = SavedSearchFeedManager(preferenceStore, json, clock)

    @Provides
    @SingleIn(AppScope::class)
    fun provideUpdateErrorTriageStore(
        preferenceStore: PreferenceStore,
        clock: Clock,
        json: Json,
    ): UpdateErrorTriageStore = UpdateErrorTriageStore(preferenceStore, clock, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSyncYomiV2Client(
        networkHelper: NetworkHelper,
        json: Json,
        protoBuf: ProtoBuf,
    ): SyncYomiV2Client = SyncYomiV2Client(networkHelper.client, json, protoBuf)

    @Provides
    @SingleIn(AppScope::class)
    fun provideWebDavSyncService(networkHelper: NetworkHelper): WebDavSyncService =
        WebDavSyncService(networkHelper.client)

    @Provides
    @SingleIn(AppScope::class)
    fun provideGoogleDrivePkceSyncService(
        networkHelper: NetworkHelper,
        json: Json,
    ): GoogleDrivePkceSyncService = GoogleDrivePkceSyncService(networkHelper.client, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideKoSyncClient(
        networkHelper: NetworkHelper,
        json: Json,
    ): KoSyncClient = KoSyncClient(networkHelper.client, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMergedSeriesManager(
        preferenceStore: PreferenceStore,
        json: Json,
    ): MergedSeriesManager = MergedSeriesManager(preferenceStore, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMergedSource(
        sourceManager: SourceManager,
        mergedSeriesManager: MergedSeriesManager,
    ): MergedSource = MergedSource(sourceManager, mergedSeriesManager)

    @Provides
    @SingleIn(AppScope::class)
    fun provideScanlatorPriorityStore(
        preferenceStore: PreferenceStore,
        json: Json,
    ): ScanlatorPriorityStore = ScanlatorPriorityStore(preferenceStore, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideDownloadFallbackResolver(): DownloadFallbackResolver = DownloadFallbackResolver()

    @Provides
    @SingleIn(AppScope::class)
    fun provideReadingListManager(
        preferenceStore: PreferenceStore,
        json: Json,
        clock: Clock,
    ): ReadingListManager = ReadingListManager(preferenceStore, json, clock)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSelfHostedServerStore(
        preferenceStore: PreferenceStore,
        json: Json,
    ): SelfHostedServerStore = SelfHostedServerStore(preferenceStore, json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideWebDavRemoteLibraryProvider(
        context: Context,
        networkHelper: NetworkHelper,
    ): WebDavRemoteLibraryProvider =
        WebDavRemoteLibraryProvider(
            client = networkHelper.client,
            archiveCache = WebDavArchiveLruCache(java.io.File(context.cacheDir, "webdav_archives")),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideEpdWaveformController(preferencesHelper: PreferencesHelper): EpdWaveformController =
        EpdWaveformController(
            preferRegalForPageTurns = preferencesHelper.epdPreferRegal().get(),
            fullRefreshEveryNPages = preferencesHelper.epdFullRefreshInterval().get(),
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideFrontlightController(): FrontlightController = FrontlightController()

    @Provides
    @SingleIn(AppScope::class)
    fun providePaginatedLibraryController(): PaginatedLibraryController = PaginatedLibraryController()

    @Provides
    @SingleIn(AppScope::class)
    fun provideYomitanDictionaryStore(json: Json): YomitanDictionaryStore = YomitanDictionaryStore(json)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSrsVocabBuilder(
        preferenceStore: PreferenceStore,
        json: Json,
        clock: Clock,
    ): SrsVocabBuilder = SrsVocabBuilder(preferenceStore, json, clock)

    @Provides
    @SingleIn(AppScope::class)
    fun provideOwOcrHttpBackend(
        networkHelper: NetworkHelper,
        preferencesHelper: PreferencesHelper,
        json: Json,
    ): OwOcrHttpBackend =
        OwOcrHttpBackend(
            client = networkHelper.client,
            endpointUrlProvider = { preferencesHelper.owOcrEndpointUrl().get() },
            json = json,
        )

    @Provides
    @SingleIn(AppScope::class)
    fun provideCalibreDiscoveryClient(context: Context): CalibreDiscoveryClient = CalibreDiscoveryClient(context)

    @Provides
    @SingleIn(AppScope::class)
    fun provideReaderCastCoordinator(
        context: Context,
        preferencesHelper: PreferencesHelper,
    ): ReaderCastCoordinator = ReaderCastCoordinator(context, preferencesHelper)
    @DependencyGraph.Factory
    fun interface Factory {
        fun create(
            @Provides application: Application,
        ): AkaReadAppGraph
    }
}

val Context.appGraph: AkaReadAppGraph
    get() = (applicationContext as App).appGraph
