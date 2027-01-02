package app.akaread.ui.setting

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import app.akaread.R
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.data.cache.ChapterCache
import app.akaread.data.cache.CoverCache
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.download.DownloadManager
import app.akaread.data.download.DownloadProvider
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.library.LibraryUpdateJob.Target
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.extension.ShizukuInstaller
import app.akaread.extension.abi.WebViewPackageSpoofGate
import app.akaread.extension.util.ExtensionInstaller
import app.akaread.extension.util.TrustExtension
import app.akaread.network.CustomHostsStateHolder
import app.akaread.network.FlareSolverr
import app.akaread.network.PREF_DOH_360
import app.akaread.network.PREF_DOH_ADGUARD
import app.akaread.network.PREF_DOH_ALIDNS
import app.akaread.network.PREF_DOH_CLOUDFLARE
import app.akaread.network.PREF_DOH_CONTROLD
import app.akaread.network.PREF_DOH_CUSTOM
import app.akaread.network.PREF_DOH_DNSPOD
import app.akaread.network.PREF_DOH_GOOGLE
import app.akaread.network.PREF_DOH_NJALLA
import app.akaread.network.PREF_DOH_QUAD101
import app.akaread.network.PREF_DOH_QUAD9
import app.akaread.network.PREF_DOH_SHECAN
import app.akaread.network.SourceUrlOverrideRegistry
import app.akaread.network.adblock.WebViewAdBlockEngine
import app.akaread.network.dns.CustomHostsParser
import app.akaread.network.proxy.ProxyCredentialStore
import app.akaread.network.proxy.ProxyCredentials
import app.akaread.network.proxy.ProxyEndpoint
import app.akaread.network.proxy.ProxyRuleResolver
import app.akaread.network.proxy.WebViewProxyBridge
import eu.kanade.tachiyomi.network.NetworkHelper
import app.akaread.source.SourceManager
import app.akaread.ui.main.MainActivity
import app.akaread.ui.onboarding.OnboardingController
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.advancedsettings.AdvancedSettingsScreen
import app.akaread.ui.setting.compose.advancedsettings.NetworkPowerToolsSettingsCallbacks
import app.akaread.ui.setting.compose.advancedsettings.NetworkPowerToolsSettingsState
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.database.ClearDatabaseController
import app.akaread.ui.setting.debug.DebugController
import app.akaread.util.CrashLogUtil
import app.akaread.util.system.disableItems
import app.akaread.util.system.hasMiuiPackageInstaller
import app.akaread.util.system.isPackageInstalled
import app.akaread.util.system.launchIO
import app.akaread.util.system.localeContext
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.setDefaultSettings
import app.akaread.util.system.toast
import app.akaread.util.system.withUIContext
import app.akaread.util.view.openInBrowser
import app.akaread.util.view.withFadeTransaction
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Headers
import rikka.sui.Sui
import timber.log.Timber
import java.io.File

class SettingsAdvancedController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.advanced

    private val network: NetworkHelper by fromAppGraph { it.networkHelper }

    private val networkPreferences: NetworkPreferences by fromAppGraph { it.networkPreferences }

    private val customHostsStateHolder: CustomHostsStateHolder by fromAppGraph { it.customHostsStateHolder }

    private val proxyCredentialStore: ProxyCredentialStore by fromAppGraph { it.proxyCredentialStore }

    private val proxyRuleResolver: ProxyRuleResolver by fromAppGraph { it.proxyRuleResolver }

    private val webViewProxyBridge: WebViewProxyBridge by fromAppGraph { it.webViewProxyBridge }

    private val webViewAdBlockEngine: WebViewAdBlockEngine by fromAppGraph { it.webViewAdBlockEngine }

    private val sourceUrlOverrideRegistry: SourceUrlOverrideRegistry by fromAppGraph { it.sourceUrlOverrideRegistry }

    private val sourceManager: SourceManager by fromAppGraph { it.sourceManager }

    private val chapterCache: ChapterCache by fromAppGraph { it.chapterCache }

    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }

    private val coverCache: CoverCache by fromAppGraph { it.coverCache }

    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    val trustExtension: TrustExtension by fromAppGraph { it.trustExtension }

    private var chapterCacheSizeState by mutableStateOf<String?>(null)

    private var cleanCoversSizeState by mutableStateOf<String?>(null)

    private var nonLibraryCoversSizeState by mutableStateOf<String?>(null)

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current

        LaunchedEffect(Unit) {
            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
        }

        val flowPrefs =
            remember {
                FlowSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context))
            }
        val dohProviderPref = remember { preferences.getInt(PreferenceKeys.dohProvider, -1) }
        val verboseLoggingPref = remember { preferences.verboseLogging() }
        val redactSensitiveHeadersPref = remember { preferences.redactSensitiveHeaders() }
        val autoClearChapterCachePref = remember { preferences.autoClearChapterCache() }
        val disallowNonAsciiFilenamesPref = remember { preferences.disallowNonAsciiFilenames() }
        val enableChapterNameHashPref = remember { preferences.enableChapterNameHash() }
        val userAgentPref = remember { preferences.defaultUserAgent() }
        val forceBypassCloudflarePref =
            remember { flowPrefs.getBoolean(PreferenceKeys.forceBypassCloudflare, false) }
        val useFlareSolverrPref =
            remember { flowPrefs.getBoolean(PreferenceKeys.useFlareSolverr, false) }
        val flareSolverrUrlPref =
            remember { preferences.getStringPref(PreferenceKeys.flareSolverrUrl, "") }
        val extensionInstallerPref = remember { preferences.extensionInstaller() }

        val dohProvider by dohProviderPref.collectAsState()
        var dohCustomUrl by remember { mutableStateOf(networkPreferences.dohCustomUrl().get()) }
        var dohCustomBootstrapIps by remember { mutableStateOf(networkPreferences.dohCustomBootstrapIps().get()) }
        var enableEch by remember { mutableStateOf(networkPreferences.enableEch().get()) }
        var customDnsHosts by remember { mutableStateOf(networkPreferences.customDnsHosts().get()) }
        var globalProxyEndpoint by remember { mutableStateOf(proxyRuleResolver.currentGlobal()) }
        var globalProxyCredentials by remember {
            mutableStateOf(proxyCredentialStore.get(ProxyRuleResolver.GLOBAL_CREDENTIAL_ID))
        }
        var proxyBypassHosts by remember { mutableStateOf(networkPreferences.proxyBypassHosts().get()) }
        var showCloudflareChallenges by remember { mutableStateOf(networkPreferences.showCloudflareChallenges().get()) }
        var webViewAdBlockEnabled by remember { mutableStateOf(networkPreferences.webViewAdBlockEnabled().get()) }
        var webViewAdBlockListUrls by remember { mutableStateOf(networkPreferences.webViewAdBlockListUrls().get()) }
        var webViewAdBlockRuleCount by remember { mutableStateOf(webViewAdBlockEngine.ruleCount) }
        LaunchedEffect(webViewAdBlockEngine) {
            if (!webViewAdBlockEngine.isCachedListsLoaded) {
                withContext(Dispatchers.IO) {
                    webViewAdBlockEngine.ensureCachedListsLoaded()
                }
                webViewAdBlockRuleCount = webViewAdBlockEngine.ruleCount
            }
        }
        val onlineSources = remember { sourceManager.getOnlineSources().sortedBy { it.toString() } }
        val customDnsHostsCount =
            remember(customDnsHosts) {
                val parsed = CustomHostsParser.parse(customDnsHosts).table
                parsed.exact.size + parsed.wildcards.size
            }
        val verboseLogging by verboseLoggingPref.collectAsState()
        val redactSensitiveHeaders by redactSensitiveHeadersPref.collectAsState()
        val autoClearChapterCache by autoClearChapterCachePref.collectAsState()
        val disallowNonAsciiFilenames by disallowNonAsciiFilenamesPref.collectAsState()
        val enableChapterNameHash by enableChapterNameHashPref.collectAsState()
        val userAgent by userAgentPref.collectAsState()
        val forceBypassCloudflare by forceBypassCloudflarePref.collectAsState()
        val useFlareSolverr by useFlareSolverrPref.collectAsState()
        val flareSolverrUrl by flareSolverrUrlPref.collectAsState()
        val extensionInstaller by extensionInstallerPref.collectAsState()
        val hasMiuiPackageInstaller = remember(context) { context.hasMiuiPackageInstaller }
        val effectiveExtensionInstaller =
            if (hasMiuiPackageInstaller && extensionInstaller == ExtensionInstaller.PACKAGE_INSTALLER) {
                ExtensionInstaller.LEGACY
            } else {
                extensionInstaller
            }

        val powerManager =
            remember(context) {
                context.getSystemService(Context.POWER_SERVICE) as? PowerManager?
            }
        LaunchedEffect(Unit) {
            val (chapterSize, coverSize, onlineCoverSize) =
                withContext(Dispatchers.IO) {
                    Triple(
                        chapterCache.readableSize,
                        coverCache.getCoverCacheSize(),
                        coverCache.getOnlineCoverCacheSize(),
                    )
                }
            if (chapterCacheSizeState == null) {
                chapterCacheSizeState = chapterSize
            }
            if (cleanCoversSizeState == null) {
                cleanCoversSizeState = coverSize
            }
            if (nonLibraryCoversSizeState == null) {
                nonLibraryCoversSizeState = onlineCoverSize
            }
        }
        val chapterCacheSize = chapterCacheSizeState ?: ""
        val cleanCoversSize = cleanCoversSizeState ?: ""
        val nonLibraryCoversSize = nonLibraryCoversSizeState ?: ""

        fun onUserAgentChange(input: String): Boolean {
            try {
                Headers.Builder().add("User-Agent", input)
            } catch (_: IllegalArgumentException) {
                context.toast(R.string.error_user_agent_string_invalid)
                return false
            }
            if (input.isBlank()) {
                userAgentPref.delete()
            } else {
                userAgentPref.set(input)
            }
            return true
        }

        fun onFlareSolverrUrlChange(input: String): Boolean {
            val url = input.trim()
            when {
                url.isEmpty() -> useFlareSolverrPref.set(false)
                FlareSolverr.endpoint(url) == null -> {
                    context.toast(R.string.flaresolverr_invalid_url)
                    return false
                }
                flareSolverrUrlPref.get().trim().isEmpty() -> useFlareSolverrPref.set(true)
            }
            if (input.isBlank()) {
                flareSolverrUrlPref.delete()
            } else {
                flareSolverrUrlPref.set(input)
            }
            return true
        }

        fun onUseFlareSolverrChange(enabled: Boolean): Boolean {
            if (enabled && FlareSolverr.endpoint(flareSolverrUrlPref.get()) == null) {
                return false
            }
            useFlareSolverrPref.set(enabled)
            return true
        }

        fun onExtensionInstallerChange(value: Int) {
            if (value == ExtensionInstaller.SHIZUKU) {
                if (!context.isPackageInstalled(ShizukuInstaller.shizukuPkgName) && !Sui.isSui()) {
                    val hostActivity = activity
                    if (hostActivity != null) {
                        hostActivity
                            .materialAlertDialog()
                            .setTitle(R.string.ext_installer_shizuku)
                            .setMessage(R.string.ext_installer_shizuku_unavailable_dialog)
                            .setPositiveButton(R.string.download) { _, _ ->
                                openInBrowser(ShizukuInstaller.downloadLink)
                            }.setNegativeButton(android.R.string.cancel, null)
                            .show()
                    }
                    return
                }
            }
            val resolvedValue =
                if (value == ExtensionInstaller.PACKAGE_INSTALLER && hasMiuiPackageInstaller) {
                    ExtensionInstaller.LEGACY
                } else {
                    value
                }
            extensionInstallerPref.set(resolvedValue)
        }

        AdvancedSettingsScreen(
            onDumpCrashLogsClick = {
                viewScope.launchIO {
                    CrashLogUtil(context.localeContext).dumpLogs()
                }
            },
            verboseLogging = verboseLogging,
            onVerboseLoggingChange = { enabled ->
                verboseLoggingPref.set(enabled)
                context.toast(R.string.requires_app_restart)
            },
            redactSensitiveHeaders = redactSensitiveHeaders,
            onRedactSensitiveHeadersChange = { enabled ->
                redactSensitiveHeadersPref.set(enabled)
                context.toast(R.string.requires_app_restart)
            },
            onDebugInfoClick = {
                hostRouter.pushController(DebugController().withFadeTransaction())
            },
            onOnboardingGuideClick = {
                hostRouter.pushController(OnboardingController().withFadeTransaction())
            },
            showBatteryOptimization = powerManager != null,
            onDisableBatteryOptimizationClick = ::onDisableBatteryOptimizationClick,
            onDontKillMyAppClick = {
                openInBrowser("https://dontkillmyapp.com/")
            },
            chapterCacheSize = chapterCacheSize,
            onClearChapterCacheClick = ::clearChapterCache,
            autoClearChapterCache = autoClearChapterCache,
            onAutoClearChapterCacheChange = { autoClearChapterCachePref.set(it) },
            onForceDownloadCacheRefreshClick = {
                downloadManager.refreshCache()
                context.toast(R.string.finding_downloads)
            },
            cleanCoversSize = cleanCoversSize,
            onCleanCachedCoversClick = {
                context.toast(R.string.starting_cleanup)
                (activity as? AppCompatActivity)?.lifecycleScope?.launchIO {
                    coverCache.deleteOldCovers()
                    val updatedSize = coverCache.getCoverCacheSize()
                    withUIContext {
                        cleanCoversSizeState = updatedSize
                    }
                }
            },
            nonLibraryCoversSize = nonLibraryCoversSize,
            onClearNonLibraryCoversClick = {
                context.toast(R.string.starting_cleanup)
                (activity as? AppCompatActivity)?.lifecycleScope?.launchIO {
                    coverCache.deleteAllCachedCovers()
                    val updatedSize = coverCache.getOnlineCoverCacheSize()
                    withUIContext {
                        nonLibraryCoversSizeState = updatedSize
                    }
                }
            },
            onCleanDownloadedChaptersClick = ::showCleanDownloadsDialog,
            disallowNonAsciiFilenames = disallowNonAsciiFilenames,
            onDisallowNonAsciiFilenamesChange = { disallowNonAsciiFilenamesPref.set(it) },
            enableChapterNameHash = enableChapterNameHash,
            onEnableChapterNameHashChange = { enableChapterNameHashPref.set(it) },
            onClearWebViewDataClick = ::clearWebViewData,
            onClearDatabaseClick = {
                hostRouter.pushController(ClearDatabaseController().withFadeTransaction())
            },
            onResetViewerFlagsClick = ::resetViewerFlags,
            onClearCookiesClick = {
                network.cookieJar.removeAll()
                activity?.toast(R.string.cookies_cleared)
            },
            dohProvider = dohProvider,
            networkPowerTools =
                NetworkPowerToolsSettingsState(
                    dohCustomUrl = dohCustomUrl,
                    dohCustomBootstrapIps = dohCustomBootstrapIps,
                    enableEch = enableEch,
                    customDnsHosts = customDnsHosts,
                    customDnsHostsCount = customDnsHostsCount,
                    globalProxyEndpoint = globalProxyEndpoint,
                    globalProxyCredentials = globalProxyCredentials,
                    proxyBypassHosts = proxyBypassHosts,
                    showCloudflareChallenges = showCloudflareChallenges,
                    webViewAdBlockEnabled = webViewAdBlockEnabled,
                    webViewAdBlockListUrls = webViewAdBlockListUrls,
                    webViewAdBlockRuleCount = webViewAdBlockRuleCount,
                    onlineSources = onlineSources,
                ),
            networkPowerToolsCallbacks =
                NetworkPowerToolsSettingsCallbacks(
                    onDohConfigSave = { providerId, customUrl, bootstrapIps ->
                        dohProviderPref.set(providerId)
                        dohCustomUrl = customUrl
                        dohCustomBootstrapIps = bootstrapIps
                        if (customUrl.isBlank()) {
                            networkPreferences.dohCustomUrl().delete()
                        } else {
                            networkPreferences.dohCustomUrl().set(customUrl)
                        }
                        if (bootstrapIps.isBlank()) {
                            networkPreferences.dohCustomBootstrapIps().delete()
                        } else {
                            networkPreferences.dohCustomBootstrapIps().set(bootstrapIps)
                        }
                        context.toast(R.string.requires_app_restart)
                    },
                    onEnableEchChange = { enabled ->
                        enableEch = enabled
                        networkPreferences.enableEch().set(enabled)
                        context.toast(R.string.requires_app_restart)
                    },
                    onCustomDnsHostsSave = { raw ->
                        customDnsHosts = raw
                        if (raw.isBlank()) {
                            networkPreferences.customDnsHosts().delete()
                        } else {
                            networkPreferences.customDnsHosts().set(raw)
                        }
                        customHostsStateHolder.refresh()
                    },
                    onGlobalProxySave = { endpoint, creds, bypass ->
                        var credStoreOk = true
                        val credId =
                            if (endpoint.isActive && creds != null && creds.isPresent) {
                                if (!proxyCredentialStore.put(ProxyRuleResolver.GLOBAL_CREDENTIAL_ID, creds)) {
                                    context.toast(R.string.net_proxy_keystore_error)
                                    credStoreOk = false
                                    null
                                } else {
                                    ProxyRuleResolver.GLOBAL_CREDENTIAL_ID
                                }
                            } else {
                                proxyCredentialStore.remove(ProxyRuleResolver.GLOBAL_CREDENTIAL_ID)
                                null
                            }
                        if (!credStoreOk) {
                            false
                        } else {
                            val finalEndpoint = endpoint.copy(credentialId = credId)
                            val encoded = proxyRuleResolver.encodeGlobal(finalEndpoint)
                            if (encoded.isEmpty()) {
                                networkPreferences.proxyGlobalConfig().delete()
                            } else {
                                networkPreferences.proxyGlobalConfig().set(encoded)
                            }
                            if (bypass.isBlank()) {
                                networkPreferences.proxyBypassHosts().delete()
                            } else {
                                networkPreferences.proxyBypassHosts().set(bypass)
                            }
                            proxyRuleResolver.updateGlobal(finalEndpoint)
                            proxyRuleResolver.updateBypassHosts(bypass)
                            webViewProxyBridge.syncWithConfig()
                            globalProxyEndpoint = finalEndpoint
                            globalProxyCredentials = creds
                            proxyBypassHosts = bypass
                            true
                        }
                    },
                    onShowCloudflareChallengesChange = { enabled ->
                        showCloudflareChallenges = enabled
                        networkPreferences.showCloudflareChallenges().set(enabled)
                    },
                    onWebViewAdBlockEnabledChange = { enabled ->
                        webViewAdBlockEnabled = enabled
                        networkPreferences.webViewAdBlockEnabled().set(enabled)
                    },
                    onWebViewAdBlockListUrlsChange = { raw ->
                        webViewAdBlockListUrls = raw.trim()
                        if (raw.isBlank()) {
                            networkPreferences.webViewAdBlockListUrls().delete()
                        } else {
                            networkPreferences.webViewAdBlockListUrls().set(raw.trim())
                        }
                        true
                    },
                    onUpdateAdBlockListsClick = {
                        viewScope.launchIO {
                            val updated = webViewAdBlockEngine.updateFilterLists(network.client, networkPreferences.webViewAdBlockListUrls().get())
                            val count = webViewAdBlockEngine.ruleCount
                            withUIContext {
                                webViewAdBlockRuleCount = count
                                context.toast(context.getString(R.string.net_adblock_updated, updated, count))
                            }
                        }
                    },
                    sourceEffectiveUrl = { source -> sourceUrlOverrideRegistry.overrideForSource(source.id) },
                ),
            userAgent = userAgent,
            userAgentDefaultValue = userAgentPref.defaultValue,
            onUserAgentChange = ::onUserAgentChange,
            forceBypassCloudflare = forceBypassCloudflare,
            onForceBypassCloudflareChange = { forceBypassCloudflarePref.set(it) },
            useFlareSolverr = useFlareSolverr,
            onUseFlareSolverrChange = ::onUseFlareSolverrChange,
            flareSolverrUrl = flareSolverrUrl,
            onFlareSolverrUrlChange = ::onFlareSolverrUrlChange,
            extensionInstaller = effectiveExtensionInstaller,
            onExtensionInstallerChange = ::onExtensionInstallerChange,
            hasMiuiPackageInstaller = hasMiuiPackageInstaller,
            showExtensionInstallerInfo =
                (
                    effectiveExtensionInstaller == ExtensionInstaller.SHIZUKU ||
                        effectiveExtensionInstaller == ExtensionInstaller.PRIVATE
                ) &&
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S,
            onRevokeTrustClick = {
                trustExtension.revokeAll()
                activity?.toast(R.string.requires_app_restart)
            },
            onRefreshLibraryMetadataClick = {
                (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                LibraryUpdateJob.startNow(context, target = Target.DETAILS)
            },
            onRefreshTrackingMetadataClick = {
                (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                LibraryUpdateJob.startNow(context, target = Target.TRACKING)
            },
            contentPadding = contentPaddingValues(),
        )
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    @SuppressLint("BatteryLife")
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.advanced

            (activity as? MainActivity)?.showNotificationPermissionPrompt(true)

            preference {
                key = "dump_crash_logs"
                titleRes = R.string.dump_crash_logs
                summaryRes = R.string.saves_error_logs

                onClick {
                    viewScope.launchIO {
                        CrashLogUtil(context.localeContext).dumpLogs()
                    }
                }
            }

            switchPreference {
                bindTo(preferences.verboseLogging())
                titleRes = R.string.pref_verbose_logging
                summaryRes = R.string.pref_verbose_logging_summary
                onChange {
                    activity?.toast(R.string.requires_app_restart)
                    true
                }
            }

            switchPreference {
                bindTo(preferences.redactSensitiveHeaders())
                titleRes = R.string.pref_redact_sensitive_headers
                summaryRes = R.string.pref_redact_sensitive_headers_summary
                onChange {
                    activity?.toast(R.string.requires_app_restart)
                    true
                }
                preferences.verboseLogging().asImmediateFlowIn(viewScope) {
                    isVisible = it
                }
            }

            preference {
                key = "debug_info"
                titleRes = R.string.pref_debug_info

                onClick {
                    hostRouter.pushController(DebugController().withFadeTransaction())
                }
            }

            preference {
                key = "onboarding_guide"
                titleRes = R.string.pref_onboarding_guide
                summaryRes = R.string.pref_onboarding_guide_summary

                onClick {
                    hostRouter.pushController(OnboardingController().withFadeTransaction())
                }
            }

            preferenceCategory {
                titleRes = R.string.label_background_activity
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager?
                if (pm != null) {
                    preference {
                        key = "disable_batt_opt"
                        titleRes = R.string.disable_battery_optimization
                        summaryRes = R.string.disable_if_issues_with_updating

                        onClick { onDisableBatteryOptimizationClick() }
                    }
                }

                preference {
                    key = "pref_dont_kill_my_app"
                    title = "Don't kill my app!"
                    summaryRes = R.string.about_dont_kill_my_app

                    onClick {
                        openInBrowser("https://dontkillmyapp.com/")
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.data_management
                preference {
                    key = CLEAR_CACHE_KEY
                    titleRes = R.string.clear_chapter_cache
                    summary = context.getString(R.string.used_, chapterCache.readableSize)

                    onClick { clearChapterCache() }
                }

                switchPreference {
                    bindTo(preferences.autoClearChapterCache())
                    titleRes = R.string.pref_auto_clear_chapter_cache
                }

                preference {
                    titleRes = R.string.force_download_cache_refresh
                    summaryRes = R.string.force_download_cache_refresh_summary
                    onClick {
                        downloadManager.refreshCache()
                        context.toast(R.string.finding_downloads)
                    }
                }

                preference {
                    key = "clean_cached_covers"
                    titleRes = R.string.clean_up_cached_covers
                    summary =
                        context.getString(
                            R.string.delete_old_covers_in_library_used_,
                            coverCache.getCoverCacheSize(),
                        )

                    onClick {
                        context.toast(R.string.starting_cleanup)
                        (activity as? AppCompatActivity)?.lifecycleScope?.launchIO {
                            coverCache.deleteOldCovers()
                        }
                    }
                }
                preference {
                    key = "clear_cached_not_library"
                    titleRes = R.string.clear_cached_covers_non_library
                    summary =
                        context.getString(
                            R.string.delete_all_covers__not_in_library_used_,
                            coverCache.getOnlineCoverCacheSize(),
                        )

                    onClick {
                        context.toast(R.string.starting_cleanup)
                        (activity as? AppCompatActivity)?.lifecycleScope?.launchIO {
                            coverCache.deleteAllCachedCovers()
                        }
                    }
                }
                preference {
                    key = "clean_downloaded_chapters"
                    titleRes = R.string.clean_up_downloaded_chapters

                    summaryRes = R.string.delete_unused_chapters

                    onClick { showCleanDownloadsDialog() }
                }
                switchPreference {
                    bindTo(preferences.disallowNonAsciiFilenames())
                    titleRes = R.string.pref_disallow_non_ascii_filenames
                    summaryRes = R.string.pref_disallow_non_ascii_filenames_details
                }
                switchPreference {
                    bindTo(preferences.enableChapterNameHash())
                    titleRes = R.string.pref_enable_chapter_name_hash
                    summaryRes = R.string.pref_enable_chapter_name_hash_details
                }
                preference {
                    key = "pref_clear_webview_data"
                    titleRes = R.string.pref_clear_webview_data

                    onClick { clearWebViewData() }
                }
                preference {
                    key = "clear_database"
                    titleRes = R.string.clear_database
                    summaryRes = R.string.clear_database_summary
                    onClick { hostRouter.pushController(ClearDatabaseController().withFadeTransaction()) }
                }
                preference {
                    key = "reset_viewer_flags"
                    titleRes = R.string.pref_reset_viewer_flags
                    summaryRes = R.string.pref_reset_viewer_flags_summary
                    onClick { showResetViewerFlagsDialog() }
                }
            }

            preferenceCategory {
                titleRes = R.string.network
                preference {
                    key = "clear_cookies"
                    titleRes = R.string.clear_cookies

                    onClick {
                        network.cookieJar.removeAll()
                        activity?.toast(R.string.cookies_cleared)
                    }
                }
                intListPreference(activity) {
                    key = PreferenceKeys.dohProvider
                    titleRes = R.string.doh
                    entriesRes =
                        arrayOf(
                            R.string.disabled,
                            R.string.cloudflare,
                            R.string.google,
                            R.string.ad_guard,
                            R.string.quad9,
                            R.string.aliDNS,
                            R.string.dnsPod,
                            R.string.dns_360,
                            R.string.quad_101,
                            R.string.control_d,
                            R.string.njalla,
                            R.string.shecan,
                            R.string.net_doh_custom,
                        )
                    entryValues =
                        listOf(
                            -1,
                            PREF_DOH_CLOUDFLARE,
                            PREF_DOH_GOOGLE,
                            PREF_DOH_ADGUARD,
                            PREF_DOH_QUAD9,
                            PREF_DOH_ALIDNS,
                            PREF_DOH_DNSPOD,
                            PREF_DOH_360,
                            PREF_DOH_QUAD101,
                            PREF_DOH_CONTROLD,
                            PREF_DOH_NJALLA,
                            PREF_DOH_SHECAN,
                            PREF_DOH_CUSTOM,
                        )

                    defaultValue = -1
                    onChange {
                        activity?.toast(R.string.requires_app_restart)
                        true
                    }
                }
                switchPreference {
                    key = NetworkPreferences.KEY_ENABLE_ECH
                    titleRes = R.string.net_ech_title
                    summaryRes = R.string.net_ech_summary
                    defaultValue = true
                }
                preference {
                    key = NetworkPreferences.KEY_PROXY_GLOBAL_CONFIG
                    titleRes = R.string.net_proxy_title
                    summaryRes = R.string.net_proxy_summary_disabled
                }
                preference {
                    key = NetworkPreferences.KEY_CUSTOM_DNS_HOSTS
                    titleRes = R.string.net_custom_hosts_title
                    summaryRes = R.string.net_custom_hosts_summary
                }
                switchPreference {
                    key = NetworkPreferences.KEY_SHOW_CLOUDFLARE_CHALLENGES
                    titleRes = R.string.net_cf_interactive_title
                    summaryRes = R.string.net_cf_interactive_summary
                    defaultValue = true
                }
                switchPreference {
                    key = NetworkPreferences.KEY_WEBVIEW_ADBLOCK_ENABLED
                    titleRes = R.string.net_adblock_title
                    summaryRes = R.string.net_adblock_summary
                    defaultValue = true
                }
                preference {
                    key = NetworkPreferences.KEY_WEBVIEW_ADBLOCK_LIST_URLS
                    titleRes = R.string.net_adblock_lists_title
                }
                preference {
                    key = "net_cookie_inspector"
                    titleRes = R.string.net_cookies_title
                    summaryRes = R.string.net_cookies_summary
                }
                editTextPreference(activity) {
                    bindTo(preferences.defaultUserAgent())
                    titleRes = R.string.user_agent_string

                    onChange {
                        it as String
                        try {
                            Headers.Builder().add("User-Agent", it)
                        } catch (_: IllegalArgumentException) {
                            context.toast(R.string.error_user_agent_string_invalid)
                            return@onChange false
                        }
                        true
                    }
                }
                switchPreference {
                    key = PreferenceKeys.forceBypassCloudflare
                    titleRes = R.string.force_bypass_cloudflare
                    summaryRes = R.string.force_bypass_cloudflare_summary
                    defaultValue = false
                }
                val useFlareSolverr =
                    switchPreference {
                        key = PreferenceKeys.useFlareSolverr
                        titleRes = R.string.use_flaresolverr
                        summaryRes = R.string.use_flaresolverr_summary
                        defaultValue = false
                    }
                val server =
                    editTextPreference(activity) {
                        key = PreferenceKeys.flareSolverrUrl
                        titleRes = R.string.flaresolverr_url
                        dialogSummary = context.getString(R.string.flaresolverr_url_hint)
                        defaultValue = ""

                        onChange { input ->
                            val url = (input as String).trim()
                            when {
                                url.isEmpty() -> useFlareSolverr.isChecked = false
                                FlareSolverr.endpoint(url) == null -> {
                                    context.toast(R.string.flaresolverr_invalid_url)
                                    return@onChange false
                                }
                                preferences.flareSolverrUrl().isEmpty() -> useFlareSolverr.isChecked = true
                            }
                            true
                        }
                    }
                useFlareSolverr.onChange { enabled ->
                    if (enabled == true && FlareSolverr.endpoint(preferences.flareSolverrUrl()) == null) {
                        server.performClick()
                        false
                    } else {
                        true
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.extensions

                intListPreference(activity) {
                    bindTo(preferences.extensionInstaller())
                    titleRes = R.string.ext_installer_pref
                    val installerOptions =
                        buildList {
                            if (!context.hasMiuiPackageInstaller) {
                                add(ExtensionInstaller.PACKAGE_INSTALLER to R.string.default_value)
                            }
                            add(ExtensionInstaller.LEGACY to R.string.ext_installer_legacy)
                            add(ExtensionInstaller.SHIZUKU to R.string.ext_installer_shizuku)
                            add(ExtensionInstaller.PRIVATE to R.string.ext_installer_private)
                        }
                    entriesRes = installerOptions.map { it.second }.toTypedArray()
                    entryValues = installerOptions.map { it.first }

                    onChange {
                        it as Int
                        if (it == ExtensionInstaller.SHIZUKU) {
                            return@onChange if (!context.isPackageInstalled(ShizukuInstaller.shizukuPkgName) && !Sui.isSui()) {
                                context
                                    .materialAlertDialog()
                                    .setTitle(R.string.ext_installer_shizuku)
                                    .setMessage(R.string.ext_installer_shizuku_unavailable_dialog)
                                    .setPositiveButton(R.string.download) { _, _ ->
                                        openInBrowser(ShizukuInstaller.downloadLink)
                                    }.setNegativeButton(android.R.string.cancel, null)
                                    .show()
                                false
                            } else {
                                true
                            }
                        }
                        true
                    }
                }
                infoPreference(R.string.ext_installer_summary).apply {
                    preferences.extensionInstaller().asImmediateFlowIn(viewScope) {
                        isVisible =
                            (
                                it == ExtensionInstaller.SHIZUKU ||
                                    it == ExtensionInstaller.PRIVATE
                            ) &&
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                    }
                }
                preference {
                    titleRes = R.string.ext_revoke_trust

                    onClick {
                        trustExtension.revokeAll()
                        activity?.toast(R.string.requires_app_restart)
                    }
                }
            }

            preferenceCategory {
                titleRes = R.string.library
                preference {
                    key = "refresh_lib_meta"
                    titleRes = R.string.refresh_library_metadata
                    summaryRes = R.string.updates_covers_genres_desc

                    onClick { LibraryUpdateJob.startNow(context, target = Target.DETAILS) }
                }
                preference {
                    key = "refresh_teacking_meta"
                    titleRes = R.string.refresh_tracking_metadata
                    summaryRes = R.string.updates_tracking_details

                    onClick { LibraryUpdateJob.startNow(context, target = Target.TRACKING) }
                }
            }
        }

    private fun onDisableBatteryOptimizationClick() {
        val context = activity ?: applicationContext ?: return
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager? ?: return
        val packageName: String = context.packageName
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            val intent =
                Intent().apply {
                    action = Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
                    data = "package:$packageName".toUri()
                }
            runCatching { startActivity(intent) }.onFailure {
                context.toast(it.message ?: context.getString(R.string.unknown_error))
            }
        } else {
            context.toast(R.string.battery_optimization_disabled)
        }
    }

    private fun showCleanDownloadsDialog() {
        val activity = activity ?: return
        activity
            .materialAlertDialog()
            .setTitle(R.string.clean_up_downloaded_chapters)
            .setMultiChoiceItems(
                R.array.clean_up_downloads,
                booleanArrayOf(true, true, true),
            ) { dialog, position, _ ->
                if (position == 0) {
                    val listView = (dialog as AlertDialog).listView
                    listView.setItemChecked(position, true)
                }
            }.setPositiveButton(android.R.string.ok) { dialog, _ ->
                val listView = (dialog as AlertDialog).listView
                val deleteRead = listView.isItemChecked(1)
                val deleteNonFavorite = listView.isItemChecked(2)
                cleanupDownloads(deleteRead, deleteNonFavorite)
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
            .apply {
                disableItems(arrayOf(activity.getString(R.string.clean_orphaned_downloads)))
            }
    }

    private fun cleanupDownloads(
        removeRead: Boolean,
        removeNonFavorite: Boolean,
    ) {
        if (job?.isActive == true) return
        val appContext = (activity ?: applicationContext)?.applicationContext ?: return
        activity?.toast(R.string.starting_cleanup)
        launchDownloadCleanup(appContext, removeRead, removeNonFavorite)
    }

    private fun clearChapterCache() {
        if (activity == null) return
        viewScope.launchIO {
            try {
                val deletedFiles = chapterCache.clear()
                val updatedSize = chapterCache.readableSize
                withUIContext {
                    activity?.toast(
                        resources?.getQuantityString(
                            R.plurals.cache_cleared,
                            deletedFiles,
                            deletedFiles,
                        ),
                    )
                    chapterCacheSizeState = updatedSize
                    preferenceScreen?.findPreference<androidx.preference.Preference>(CLEAR_CACHE_KEY)?.summary =
                        resources?.getString(R.string.used_, updatedSize)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                withUIContext {
                    activity?.toast(R.string.cache_delete_error)
                }
            }
        }
    }

    private fun clearWebViewData() {
        val hostActivity = activity ?: return
        try {
            val webview = WebViewPackageSpoofGate.withSpoofing { WebView(hostActivity) }
            webview.setDefaultSettings()
            webview.clearCache(true)
            webview.clearFormData()
            webview.clearHistory()
            webview.clearSslPreferences()
            WebStorage.getInstance().deleteAllData()
            activity?.applicationInfo?.dataDir?.let { File("$it/app_webview/").deleteRecursively() }
            activity?.toast(R.string.webview_data_deleted)
        } catch (e: Throwable) {
            Timber.e(e)
            activity?.toast(R.string.cache_delete_error)
        }
    }

    private fun showResetViewerFlagsDialog() {
        val hostActivity = activity ?: return
        hostActivity
            .materialAlertDialog()
            .setTitle(R.string.pref_reset_viewer_flags)
            .setMessage(R.string.pref_reset_viewer_flags_warning)
            .setPositiveButton(R.string.reset) { _, _ ->
                resetViewerFlags()
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun resetViewerFlags() {
        viewScope.launchIO {
            db.resetViewerFlags().executeAsBlocking()
            withUIContext {
                activity?.toast(R.string.pref_reset_viewer_flags_success)
            }
        }
    }

    private companion object {
        const val CLEAR_CACHE_KEY = "pref_clear_cache_key"

        private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var job: Job? = null

        private fun launchDownloadCleanup(
            appContext: Context,
            removeRead: Boolean,
            removeNonFavorite: Boolean,
        ) {
            if (job?.isActive == true) return
            job =
                cleanupScope.launch {
                    val appGraph = AppGraph.get()
                    val db = appGraph.databaseHelper
                    val sourceManager = appGraph.sourceManager
                    val downloadManager = appGraph.downloadManager
                    val mangaList = db.getMangas().executeAsBlocking()
                    val downloadProvider = DownloadProvider(appContext)
                    var foldersCleared = 0
                    val sources = sourceManager.getOnlineSources()

                    for (source in sources) {
                        val mangaFolders = downloadManager.getMangaFolders(source)
                        val sourceManga = mangaList.filter { it.source == source.id }

                        for (mangaFolder in mangaFolders) {
                            val manga = sourceManga.find { downloadProvider.getMangaDirName(it) == mangaFolder.name }
                            if (manga == null) {
                                if (removeNonFavorite) {
                                    foldersCleared += 1 + (mangaFolder.listFiles()?.size ?: 0)
                                    mangaFolder.delete()
                                }
                                continue
                            }
                            val chapterList = db.getChapters(manga).executeAsBlocking()
                            foldersCleared += downloadManager.cleanupChapters(chapterList, manga, source, removeRead, removeNonFavorite)
                        }
                    }
                    withUIContext {
                        val cleanupString =
                            if (foldersCleared == 0) {
                                appContext.getString(R.string.no_folders_to_cleanup)
                            } else {
                                appContext.resources.getQuantityString(
                                    R.plurals.cleanup_done,
                                    foldersCleared,
                                    foldersCleared,
                                )
                            }
                        appContext.toast(cleanupString, Toast.LENGTH_LONG)
                    }
                }
        }
    }
}
