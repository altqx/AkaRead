package app.akaread

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.webkit.WebView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.work.Configuration
import app.akaread.extension.abi.ExtensionAbiRuntime
import app.akaread.appwidget.AkaReadWidgetManager
import app.akaread.crash.CrashActivity
import app.akaread.crash.ExtensionSafeMode
import app.akaread.crash.GlobalExceptionHandler
import app.akaread.data.image.coil.CoilSetup
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.preference.asImmediateFlow
import app.akaread.data.qs.QuickSettingsTileSync
import app.akaread.data.telemetry.TelemetryManager
import app.akaread.di.AkaReadAppGraph
import app.akaread.di.AppGraph
import app.akaread.ui.library.LibraryController
import app.akaread.ui.library.LibraryPresenter
import app.akaread.ui.recents.RecentsController
import app.akaread.ui.recents.RecentsPresenter
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.source.BrowseController
import app.akaread.ui.source.SourcePresenter
import app.akaread.util.manga.MangaCoverMetadata
import app.akaread.util.system.AuthenticatorUtil
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.WebViewUtil
import app.akaread.util.system.launchIO
import app.akaread.util.system.localeContext
import app.akaread.util.system.notification
import app.akaread.util.system.registerCurrentActivityTracker
import dev.mihon.injekt.patchInjekt
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.conscrypt.Conscrypt
import timber.log.Timber
import uy.kohesive.injekt.Injekt
import java.security.Security

open class App :
    Application(),
    Configuration.Provider,
    DefaultLifecycleObserver {
    lateinit var appGraph: AkaReadAppGraph
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    val preferences: PreferencesHelper by lazy { appGraph.preferencesHelper }

    @Volatile
    private var enablePackageNameSpoofing = false

    @SuppressLint("LaunchActivityFromNotification")
    override fun onCreate() {
        super<Application>.onCreate()
        ExtensionSafeMode.markProcessStarted()
        if (BuildConfig.DEBUG) Timber.plant(Timber.DebugTree())
        // TLS 1.3 support for Android 10 and below
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Security.insertProviderAt(Conscrypt.newProvider(), 1)
        }

        // Avoid potential crashes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val process = getProcessName()
            if (packageName != process) WebView.setDataDirectorySuffix(process)
        }

        appGraph = createGraphFactory<AkaReadAppGraph.Factory>().create(this)
        AppGraph.init(appGraph)
        patchInjekt()
        ExtensionAbiRuntime.initialize(
            application = this,
            versionCode = BuildConfig.VERSION_CODE,
            versionName = BuildConfig.VERSION_NAME,
            supportedImageMimeTypes = ImageUtil.ImageType.entries.map { it.mime },
            networkProvider = { appGraph.networkFactory },
            jsonFactory = { appGraph.json },
        )
        // Must follow ExtensionAbiRuntime.initialize so Injekt reuses Metro's NetworkHelper, JavaScriptEngine, and Json.
        Injekt.importModule(AppModule(appGraph))

        if (!BuildConfig.DEBUG && preferences.verboseLogging().get()) {
            Timber.plant(Timber.DebugTree())
        }

        if (isErrorHandlerProcess()) {
            setupNotificationChannels()
            // CrashActivity runs in this process and only needs Injekt (for
            // PreferencesHelper/theming) and notification channels (for CrashLogUtil).
            // Everything below touches WorkManager-backed services (widgets) that aren't
            // initialized outside the main process and would crash this process too. The
            // handler below is skipped on purpose: pointing it at the activity hosted here
            // would have a crashing CrashActivity relaunch itself in a loop.
            return
        }

        setupNotificationChannels()

        val defaultPrefs = PreferenceManager.getDefaultSharedPreferences(this)
        TelemetryManager.initialize(
            this,
            crashReportsEnabled = defaultPrefs.getBoolean(TelemetryManager.PREF_CRASH_REPORTS, true),
            analyticsEnabled = defaultPrefs.getBoolean(TelemetryManager.PREF_ANALYTICS, true),
        )

        GlobalExceptionHandler.initialize(applicationContext, CrashActivity::class.java)

        ProcessLifecycleOwner.get().lifecycleScope.launch(appGraph.dispatchers.io) {
            appGraph.database
            appGraph.databaseHelper
            MangaCoverMetadata.load()
            appGraph.webViewAdBlockEngine.loadCachedLists()
            appGraph.webViewProxyBridge.syncWithConfig()
            delay(1500)
            appGraph.networkHelper
            appGraph.sourceManager
            appGraph.sourceManager.onlineSources
                .onEach { sources ->
                    val baseUrls = LinkedHashMap<Long, String>(sources.size)
                    val hostUrls = LinkedHashMap<Long, List<String>>(sources.size)
                    for (source in sources) {
                        val base = source.baseUrl
                        baseUrls[source.id] = base
                        val home = runCatching { source.getHomeUrl() }.getOrNull().orEmpty()
                        val override = appGraph.sourceUrlOverrideRegistry.overrideForSource(source.id)
                        hostUrls[source.id] =
                            listOfNotNull(base.takeIf { it.isNotBlank() }, home.takeIf { it.isNotBlank() }, override)
                    }
                    appGraph.sourceUrlOverrideRegistry.updateSources(baseUrls)
                    appGraph.proxyRuleResolver.updateSourceHosts(hostUrls)
                }.launchIn(this)
            appGraph.downloadManager
            appGraph.customMangaManager
            LibraryUpdateJob.ensureScheduled(this@App)
        }

        registerCurrentActivityTracker()

        CoilSetup(this)

        ProcessLifecycleOwner.get().lifecycle.addObserver(this)

        preferences
            .nightMode()
            .asImmediateFlow { AppCompatDelegate.setDefaultNightMode(it) }
            .launchIn(ProcessLifecycleOwner.get().lifecycleScope)

        ProcessLifecycleOwner.get().lifecycleScope.launchIO {
            with(AkaReadWidgetManager()) { this@App.init() }
        }

        if (preferences.autoClearChapterCache().get()) {
            ProcessLifecycleOwner.get().lifecycleScope.launch(appGraph.dispatchers.io) {
                try {
                    appGraph.chapterCache.clear()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e)
                }
            }
        }

        // Show notification to disable Incognito Mode when it's enabled
        var wasIncognitoEnabled = false
        preferences
            .incognitoMode()
            .asFlow()
            .onEach { enabled ->
                QuickSettingsTileSync.requestIncognitoUpdate(this@App)
                if (enabled) {
                    wasIncognitoEnabled = true
                    val nContext = localeContext
                    val notification =
                        nContext.notification(Notifications.CHANNEL_INCOGNITO_MODE) {
                            val incogText = nContext.getString(R.string.incognito_mode)
                            setContentTitle(incogText)
                            setContentText(nContext.getString(R.string.turn_off_, incogText))
                            setSmallIcon(R.drawable.ic_incognito_24dp)
                            setOngoing(true)
                            setContentIntent(NotificationReceiver.disableIncognitoPendingBroadcast(this@App))
                        }
                    if (!Notifications.hasNotificationPermission(this)) {
                        return@onEach
                    }
                    Notifications.ensureChannelsCreated(this)
                    NotificationManagerCompat.from(this).notify(Notifications.ID_INCOGNITO_MODE, notification)
                } else {
                    if (wasIncognitoEnabled) {
                        wasIncognitoEnabled = false
                        NotificationManagerCompat.from(this).cancel(Notifications.ID_INCOGNITO_MODE)
                    }
                }
            }.launchIn(ProcessLifecycleOwner.get().lifecycleScope)

        preferences
            .offlineMode()
            .asFlow()
            .onEach {
                QuickSettingsTileSync.requestOfflineModeUpdate(this@App)
            }.launchIn(ProcessLifecycleOwner.get().lifecycleScope)

        LibraryUpdateJob.isRunningFlow
            .onEach {
                QuickSettingsTileSync.requestLibraryUpdateTileUpdate(this@App)
            }.launchIn(ProcessLifecycleOwner.get().lifecycleScope)

        enablePackageNameSpoofing = true
    }

    override fun onPause(owner: LifecycleOwner) {
        if (!AuthenticatorUtil.isAuthenticating && preferences.lockAfter().get() >= 0) {
            SecureActivityDelegate.locked = true
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        LibraryPresenter.onLowMemory()
        RecentsPresenter.onLowMemory()
        SourcePresenter.onLowMemory()
        LibraryController.clearCachedUiState()
        RecentsController.clearCachedUiState()
        BrowseController.clearCachedUiState()
    }

    protected open fun setupNotificationChannels() {
        Notifications.createChannels(this)
    }

    private fun isErrorHandlerProcess(): Boolean {
        val processName =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                getProcessName()
            } else {
                // runningAppProcesses can come back null/empty, which would leave this looking
                // like the main process and run the full init the early return above avoids
                val pid = android.os.Process.myPid()
                val manager = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                manager?.runningAppProcesses?.firstOrNull { it.pid == pid }?.processName
            }
        return processName?.endsWith(":error_handler") == true
    }

    override fun getPackageName(): String {
        if (enablePackageNameSpoofing) {
            try {
                // Override the value passed as X-Requested-With in WebView requests
                val stackTrace = Thread.currentThread().stackTrace
                val limit = minOf(stackTrace.size, 12)
                for (i in 0 until limit) {
                    val trace = stackTrace[i]
                    val className = trace.className
                    if ((
                            className.equals("org.chromium.base.BuildInfo", ignoreCase = true) ||
                                className.equals("org.chromium.base.ApkInfo", ignoreCase = true)
                        ) &&
                        (
                            trace.methodName.equals("getAll", ignoreCase = true) ||
                                trace.methodName.equals("getPackageName", ignoreCase = true) ||
                                trace.methodName == "<init>"
                        )
                    ) {
                        return WebViewUtil.spoofedPackageName(applicationContext)
                    }
                }
            } catch (_: Exception) {
            }
        }

        return super.getPackageName()
    }
}
