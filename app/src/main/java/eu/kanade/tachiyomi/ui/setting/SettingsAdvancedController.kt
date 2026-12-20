package eu.kanade.tachiyomi.ui.setting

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
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.cache.ChapterCache
import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.database.DatabaseHelper
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob
import eu.kanade.tachiyomi.data.library.LibraryUpdateJob.Target
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.data.preference.asImmediateFlowIn
import eu.kanade.tachiyomi.extension.ShizukuInstaller
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.extension.util.TrustExtension
import eu.kanade.tachiyomi.network.FlareSolverr
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.PREF_DOH_360
import eu.kanade.tachiyomi.network.PREF_DOH_ADGUARD
import eu.kanade.tachiyomi.network.PREF_DOH_ALIDNS
import eu.kanade.tachiyomi.network.PREF_DOH_CLOUDFLARE
import eu.kanade.tachiyomi.network.PREF_DOH_CONTROLD
import eu.kanade.tachiyomi.network.PREF_DOH_DNSPOD
import eu.kanade.tachiyomi.network.PREF_DOH_GOOGLE
import eu.kanade.tachiyomi.network.PREF_DOH_MULLVAD
import eu.kanade.tachiyomi.network.PREF_DOH_NJALLA
import eu.kanade.tachiyomi.network.PREF_DOH_QUAD101
import eu.kanade.tachiyomi.network.PREF_DOH_QUAD9
import eu.kanade.tachiyomi.network.PREF_DOH_SHECAN
import eu.kanade.tachiyomi.source.SourceManager
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.ui.onboarding.OnboardingController
import eu.kanade.tachiyomi.ui.setting.compose.ComposeSettingsController
import eu.kanade.tachiyomi.ui.setting.compose.advancedsettings.AdvancedSettingsScreen
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import eu.kanade.tachiyomi.ui.setting.database.ClearDatabaseController
import eu.kanade.tachiyomi.ui.setting.debug.DebugController
import eu.kanade.tachiyomi.util.CrashLogUtil
import eu.kanade.tachiyomi.util.system.disableItems
import eu.kanade.tachiyomi.util.system.hasMiuiPackageInstaller
import eu.kanade.tachiyomi.util.system.isPackageInstalled
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.localeContext
import eu.kanade.tachiyomi.util.system.materialAlertDialog
import eu.kanade.tachiyomi.util.system.setDefaultSettings
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.withUIContext
import eu.kanade.tachiyomi.util.view.openInBrowser
import eu.kanade.tachiyomi.util.view.withFadeTransaction
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import okhttp3.Headers
import rikka.sui.Sui
import timber.log.Timber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import java.io.File

class SettingsAdvancedController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.advanced

    private val network: NetworkHelper by injectLazy()

    private val chapterCache: ChapterCache by injectLazy()

    private val db: DatabaseHelper by injectLazy()

    private val coverCache: CoverCache by injectLazy()

    private val downloadManager: DownloadManager by injectLazy()

    val trustExtension: TrustExtension by injectLazy()

    private var chapterCacheSizeState by mutableStateOf<String?>(null)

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
        val initialChapterCacheSize = remember { chapterCache.readableSize }
        val chapterCacheSize = chapterCacheSizeState ?: initialChapterCacheSize
        val cleanCoversSize = remember { coverCache.getChapterCacheSize() }
        val nonLibraryCoversSize = remember { coverCache.getOnlineCoverCacheSize() }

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
                }
            },
            nonLibraryCoversSize = nonLibraryCoversSize,
            onClearNonLibraryCoversClick = {
                context.toast(R.string.starting_cleanup)
                (activity as? AppCompatActivity)?.lifecycleScope?.launchIO {
                    coverCache.deleteAllCachedCovers()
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
            onDohProviderChange = { value ->
                dohProviderPref.set(value)
                context.toast(R.string.requires_app_restart)
            },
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
                LibraryUpdateJob.startNow(context, target = Target.DETAILS)
            },
            onRefreshTrackingMetadataClick = {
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
                            coverCache.getChapterCacheSize(),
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
                            R.string.mullvad,
                            R.string.control_d,
                            R.string.njalla,
                            R.string.shecan,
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
                            PREF_DOH_MULLVAD,
                            PREF_DOH_CONTROLD,
                            PREF_DOH_NJALLA,
                            PREF_DOH_SHECAN,
                        )

                    defaultValue = -1
                    onChange {
                        activity?.toast(R.string.requires_app_restart)
                        true
                    }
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
            startActivity(intent)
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
        activity?.toast(R.string.starting_cleanup)
        job =
            GlobalScope.launch(Dispatchers.IO, CoroutineStart.DEFAULT) {
                val mangaList = db.getMangas().executeAsBlocking()
                val sourceManager: SourceManager = Injekt.get()
                val downloadProvider = DownloadProvider(activity!!)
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
                launchUI {
                    val activity = activity ?: return@launchUI
                    val cleanupString =
                        if (foldersCleared == 0) {
                            activity.getString(R.string.no_folders_to_cleanup)
                        } else {
                            resources!!.getQuantityString(
                                R.plurals.cleanup_done,
                                foldersCleared,
                                foldersCleared,
                            )
                        }
                    activity.toast(cleanupString, Toast.LENGTH_LONG)
                }
            }
    }

    private fun clearChapterCache() {
        if (activity == null) return
        viewScope.launchIO {
            try {
                val deletedFiles = chapterCache.clear()
                withUIContext {
                    activity?.toast(
                        resources?.getQuantityString(
                            R.plurals.cache_cleared,
                            deletedFiles,
                            deletedFiles,
                        ),
                    )
                    chapterCacheSizeState = chapterCache.readableSize
                    preferenceScreen?.findPreference<androidx.preference.Preference>(CLEAR_CACHE_KEY)?.summary =
                        resources?.getString(R.string.used_, chapterCache.readableSize)
                }
            } catch (_: Exception) {
                withUIContext {
                    activity?.toast(R.string.cache_delete_error)
                }
            }
        }
    }

    private fun clearWebViewData() {
        if (activity == null) return
        try {
            val webview = WebView(activity!!)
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

        private var job: Job? = null
    }
}
