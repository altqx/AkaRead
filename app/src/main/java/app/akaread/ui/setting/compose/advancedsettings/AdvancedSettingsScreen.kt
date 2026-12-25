package app.akaread.ui.setting.compose.advancedsettings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.data.preference.PreferenceKeys
import app.akaread.extension.util.ExtensionInstaller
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
import app.akaread.network.proxy.ProxyCredentials
import app.akaread.network.proxy.ProxyEndpoint
import app.akaread.ui.webview.compose.CookieInspectorDialog
import app.akaread.ui.webview.compose.candidateCookieUrls
import app.akaread.ui.webview.compose.primaryCookieUrl
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.presentation.core.components.HostWindowBlurEffect
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConfirmDestructiveDialog
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.PreferenceValuePill
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.TextPreferenceRow
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect

data class NetworkPowerToolsSettingsState(
    val dohCustomUrl: String,
    val dohCustomBootstrapIps: String,
    val enableEch: Boolean,
    val customDnsHosts: String,
    val customDnsHostsCount: Int,
    val globalProxyEndpoint: ProxyEndpoint,
    val globalProxyCredentials: ProxyCredentials?,
    val proxyBypassHosts: String,
    val showCloudflareChallenges: Boolean,
    val webViewAdBlockEnabled: Boolean,
    val webViewAdBlockListUrls: String,
    val webViewAdBlockRuleCount: Int,
    val onlineSources: List<HttpSource>,
)

class NetworkPowerToolsSettingsCallbacks(
    val onDohConfigSave: (providerId: Int, customUrl: String, bootstrapIps: String) -> Unit,
    val onEnableEchChange: (Boolean) -> Unit,
    val onCustomDnsHostsSave: (String) -> Unit,
    val onGlobalProxySave: (ProxyEndpoint, ProxyCredentials?, String) -> Boolean,
    val onShowCloudflareChallengesChange: (Boolean) -> Unit,
    val onWebViewAdBlockEnabledChange: (Boolean) -> Unit,
    val onWebViewAdBlockListUrlsChange: (String) -> Boolean,
    val onUpdateAdBlockListsClick: () -> Unit,
    val sourceEffectiveUrl: (HttpSource) -> String?,
)

@Composable
fun AdvancedSettingsScreen(
    onDumpCrashLogsClick: () -> Unit,
    verboseLogging: Boolean,
    onVerboseLoggingChange: (Boolean) -> Unit,
    redactSensitiveHeaders: Boolean,
    onRedactSensitiveHeadersChange: (Boolean) -> Unit,
    onDebugInfoClick: () -> Unit,
    onOnboardingGuideClick: () -> Unit,
    showBatteryOptimization: Boolean,
    onDisableBatteryOptimizationClick: () -> Unit,
    onDontKillMyAppClick: () -> Unit,
    chapterCacheSize: String,
    onClearChapterCacheClick: () -> Unit,
    autoClearChapterCache: Boolean,
    onAutoClearChapterCacheChange: (Boolean) -> Unit,
    onForceDownloadCacheRefreshClick: () -> Unit,
    cleanCoversSize: String,
    onCleanCachedCoversClick: () -> Unit,
    nonLibraryCoversSize: String,
    onClearNonLibraryCoversClick: () -> Unit,
    onCleanDownloadedChaptersClick: () -> Unit,
    disallowNonAsciiFilenames: Boolean,
    onDisallowNonAsciiFilenamesChange: (Boolean) -> Unit,
    enableChapterNameHash: Boolean,
    onEnableChapterNameHashChange: (Boolean) -> Unit,
    onClearWebViewDataClick: () -> Unit,
    onClearDatabaseClick: () -> Unit,
    onResetViewerFlagsClick: () -> Unit,
    onClearCookiesClick: () -> Unit,
    dohProvider: Int,
    networkPowerTools: NetworkPowerToolsSettingsState,
    networkPowerToolsCallbacks: NetworkPowerToolsSettingsCallbacks,
    userAgent: String,
    userAgentDefaultValue: String,
    onUserAgentChange: (String) -> Boolean,
    forceBypassCloudflare: Boolean,
    onForceBypassCloudflareChange: (Boolean) -> Unit,
    useFlareSolverr: Boolean,
    onUseFlareSolverrChange: (Boolean) -> Boolean,
    flareSolverrUrl: String,
    onFlareSolverrUrlChange: (String) -> Boolean,
    extensionInstaller: Int,
    onExtensionInstallerChange: (Int) -> Unit,
    showExtensionInstallerInfo: Boolean,
    onRevokeTrustClick: () -> Unit,
    onRefreshLibraryMetadataClick: () -> Unit,
    onRefreshTrackingMetadataClick: () -> Unit,
    modifier: Modifier = Modifier,
    hasMiuiPackageInstaller: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var showDohDialog by remember { mutableStateOf(false) }
    var showProxyDialog by remember { mutableStateOf(false) }
    var showCustomHostsDialog by remember { mutableStateOf(false) }
    var showAdBlockListsDialog by remember { mutableStateOf(false) }
    var showCookieSourcePicker by remember { mutableStateOf(false) }
    var cookieInspectorSource by remember { mutableStateOf<HttpSource?>(null) }
    var showUserAgentDialog by remember { mutableStateOf(false) }
    var showFlareSolverrUrlDialog by remember { mutableStateOf(false) }
    var showExtensionInstallerDialog by remember { mutableStateOf(false) }
    var showResetViewerFlagsDialog by remember { mutableStateOf(false) }

    val dohOptions =
        listOf(
            -1 to stringResource(R.string.disabled),
            PREF_DOH_CLOUDFLARE to stringResource(R.string.cloudflare),
            PREF_DOH_GOOGLE to stringResource(R.string.google),
            PREF_DOH_ADGUARD to stringResource(R.string.ad_guard),
            PREF_DOH_QUAD9 to stringResource(R.string.quad9),
            PREF_DOH_ALIDNS to stringResource(R.string.aliDNS),
            PREF_DOH_DNSPOD to stringResource(R.string.dnsPod),
            PREF_DOH_360 to stringResource(R.string.dns_360),
            PREF_DOH_QUAD101 to stringResource(R.string.quad_101),
            PREF_DOH_CONTROLD to stringResource(R.string.control_d),
            PREF_DOH_NJALLA to stringResource(R.string.njalla),
            PREF_DOH_SHECAN to stringResource(R.string.shecan),
            PREF_DOH_CUSTOM to stringResource(R.string.net_doh_custom),
        )
    val extensionInstallerOptions =
        buildList {
            if (!hasMiuiPackageInstaller) {
                add(ExtensionInstaller.PACKAGE_INSTALLER to stringResource(R.string.default_value))
            }
            add(ExtensionInstaller.LEGACY to stringResource(R.string.ext_installer_legacy))
            add(ExtensionInstaller.SHIZUKU to stringResource(R.string.ext_installer_shizuku))
            add(ExtensionInstaller.PRIVATE to stringResource(R.string.ext_installer_private))
        }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(showExtensionInstallerInfo) {
            buildMap {
                put("dump_crash_logs", 0)
                put(PreferenceKeys.verboseLogging, 0)
                put(PreferenceKeys.redactSensitiveHeaders, 0)
                put("debug_info", 0)
                put("onboarding_guide", 0)
                put("label_background_activity", 1)
                put("disable_batt_opt", 1)
                put("pref_dont_kill_my_app", 1)
                put("data_management", 2)
                put("pref_clear_cache_key", 2)
                put(PreferenceKeys.autoClearChapterCache, 2)
                put("force_download_cache_refresh", 2)
                put("clean_cached_covers", 2)
                put("clear_cached_not_library", 2)
                put("clean_downloaded_chapters", 2)
                put(PreferenceKeys.disallowNonAsciiFilenames, 2)
                put(PreferenceKeys.enableChapterNameHash, 2)
                put("network", 3)
                put("doh_provider", 3)
                put(NetworkPreferences.KEY_ENABLE_ECH, 3)
                put(NetworkPreferences.KEY_CUSTOM_DNS_HOSTS, 3)
                put(NetworkPreferences.KEY_PROXY_GLOBAL_CONFIG, 3)
                put("default_user_agent", 3)
                put(NetworkPreferences.KEY_SHOW_CLOUDFLARE_CHALLENGES, 3)
                put("pref_force_bypass_cloudflare", 3)
                put("__PRIVATE_use_flaresolverr", 3)
                put("__PRIVATE_flaresolverr_url", 3)
                put(NetworkPreferences.KEY_WEBVIEW_ADBLOCK_ENABLED, 3)
                put(NetworkPreferences.KEY_WEBVIEW_ADBLOCK_LIST_URLS, 3)
                put("net_cookie_inspector", 3)
                put("extensions", 4)
                put("extension_installer", 4)
                var nextIdx = 5
                if (showExtensionInstallerInfo) {
                    put("ext_installer_summary", nextIdx++)
                }
                put("library", nextIdx)
                put("refresh_lib_meta", nextIdx)
                put("refresh_teacking_meta", nextIdx++)
                put("pref_clear_webview_data", nextIdx)
                put("clear_cookies", nextIdx)
                put("ext_revoke_trust", nextIdx)
                put("reset_viewer_flags", nextIdx)
                put("clear_database", nextIdx)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
    ) {
        item(key = "group_diagnostics") {
            SegmentedPreferenceGroup {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.dump_crash_logs),
                        summary = stringResource(R.string.saves_error_logs),
                        onClick = onDumpCrashLogsClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "dump_crash_logs",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_verbose_logging),
                        summary = stringResource(R.string.pref_verbose_logging_summary),
                        checked = verboseLogging,
                        onCheckedChange = onVerboseLoggingChange,
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.verboseLogging,
                    )
                }
                if (verboseLogging) {
                    item { shapes ->
                        SwitchPreferenceRow(
                            title = stringResource(R.string.pref_redact_sensitive_headers),
                            summary = stringResource(R.string.pref_redact_sensitive_headers_summary),
                            checked = redactSensitiveHeaders,
                            onCheckedChange = onRedactSensitiveHeadersChange,
                            shapes = shapes,
                            highlighted = highlightedKey == PreferenceKeys.redactSensitiveHeaders,
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.pref_debug_info),
                        onClick = onDebugInfoClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "debug_info",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.pref_onboarding_guide),
                        summary = stringResource(R.string.pref_onboarding_guide_summary),
                        onClick = onOnboardingGuideClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "onboarding_guide",
                    )
                }
            }
        }

        item(key = "group_background") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.label_background_activity),
                headerHighlighted = highlightedKey == "label_background_activity",
            ) {
                if (showBatteryOptimization) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.disable_battery_optimization),
                            summary = stringResource(R.string.disable_if_issues_with_updating),
                            onClick = onDisableBatteryOptimizationClick,
                            showChevron = true,
                            shapes = shapes,
                            highlighted = highlightedKey == "disable_batt_opt",
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = "Don't kill my app!",
                        summary = stringResource(R.string.about_dont_kill_my_app),
                        onClick = onDontKillMyAppClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_dont_kill_my_app",
                    )
                }
            }
        }

        item(key = "group_data_management") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.data_management),
                headerHighlighted = highlightedKey == "data_management",
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.clear_chapter_cache),
                        summary = stringResource(R.string.used_, chapterCacheSize),
                        onClick = onClearChapterCacheClick,
                        trailingContent = { PreferenceValuePill(text = chapterCacheSize) },
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_clear_cache_key",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_auto_clear_chapter_cache),
                        checked = autoClearChapterCache,
                        onCheckedChange = onAutoClearChapterCacheChange,
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.autoClearChapterCache,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.force_download_cache_refresh),
                        summary = stringResource(R.string.force_download_cache_refresh_summary),
                        onClick = onForceDownloadCacheRefreshClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "force_download_cache_refresh",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.clean_up_cached_covers),
                        summary = stringResource(R.string.delete_old_covers_in_library_used_, cleanCoversSize),
                        onClick = onCleanCachedCoversClick,
                        trailingContent = { PreferenceValuePill(text = cleanCoversSize) },
                        shapes = shapes,
                        highlighted = highlightedKey == "clean_cached_covers",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.clear_cached_covers_non_library),
                        summary = stringResource(R.string.delete_all_covers__not_in_library_used_, nonLibraryCoversSize),
                        onClick = onClearNonLibraryCoversClick,
                        trailingContent = { PreferenceValuePill(text = nonLibraryCoversSize) },
                        shapes = shapes,
                        highlighted = highlightedKey == "clear_cached_not_library",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.clean_up_downloaded_chapters),
                        summary = stringResource(R.string.delete_unused_chapters),
                        onClick = onCleanDownloadedChaptersClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "clean_downloaded_chapters",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_disallow_non_ascii_filenames),
                        summary = stringResource(R.string.pref_disallow_non_ascii_filenames_details),
                        checked = disallowNonAsciiFilenames,
                        onCheckedChange = onDisallowNonAsciiFilenamesChange,
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.disallowNonAsciiFilenames,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.pref_enable_chapter_name_hash),
                        summary = stringResource(R.string.pref_enable_chapter_name_hash_details),
                        checked = enableChapterNameHash,
                        onCheckedChange = onEnableChapterNameHashChange,
                        shapes = shapes,
                        highlighted = highlightedKey == PreferenceKeys.enableChapterNameHash,
                    )
                }
            }
        }

        item(key = "group_network") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.network),
                headerHighlighted = highlightedKey == "network",
            ) {
                item { shapes ->
                    val dohSummary =
                        if (dohProvider == PREF_DOH_CUSTOM && networkPowerTools.dohCustomUrl.isNotBlank()) {
                            "${stringResource(R.string.net_doh_custom)}: ${networkPowerTools.dohCustomUrl}"
                        } else {
                            dohOptions.firstOrNull { it.first == dohProvider }?.second
                        }
                    ListPreferenceRow(
                        title = stringResource(R.string.doh),
                        summary = dohSummary,
                        onClick = { showDohDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "doh_provider",
                    )
                }
                item { shapes ->
                    val echSupported = Build.VERSION.SDK_INT >= 37
                    SwitchPreferenceRow(
                        title = stringResource(R.string.net_ech_title),
                        summary =
                            if (echSupported) {
                                stringResource(R.string.net_ech_summary)
                            } else {
                                stringResource(R.string.net_ech_requires_android_17)
                            },
                        checked = echSupported && networkPowerTools.enableEch,
                        enabled = echSupported,
                        onCheckedChange = networkPowerToolsCallbacks.onEnableEchChange,
                        shapes = shapes,
                        highlighted = highlightedKey == NetworkPreferences.KEY_ENABLE_ECH,
                    )
                }
                item { shapes ->
                    val globalProxy = networkPowerTools.globalProxyEndpoint
                    val proxySummary =
                        if (globalProxy.isActive) {
                            "${globalProxy.type.name} ${globalProxy.host}:${globalProxy.port}"
                        } else {
                            stringResource(R.string.net_proxy_summary_disabled)
                        }
                    ClickPreferenceRow(
                        title = stringResource(R.string.net_proxy_title),
                        summary = proxySummary,
                        onClick = { showProxyDialog = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == NetworkPreferences.KEY_PROXY_GLOBAL_CONFIG,
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.net_custom_hosts_title),
                        summary =
                            if (networkPowerTools.customDnsHostsCount > 0) {
                                stringResource(R.string.net_custom_hosts_configured, networkPowerTools.customDnsHostsCount)
                            } else {
                                stringResource(R.string.net_custom_hosts_summary)
                            },
                        onClick = { showCustomHostsDialog = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == NetworkPreferences.KEY_CUSTOM_DNS_HOSTS,
                    )
                }
                item { shapes ->
                    TextPreferenceRow(
                        title = stringResource(R.string.user_agent_string),
                        value = userAgent,
                        onClick = { showUserAgentDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "default_user_agent",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.net_cf_interactive_title),
                        summary = stringResource(R.string.net_cf_interactive_summary),
                        checked = networkPowerTools.showCloudflareChallenges,
                        onCheckedChange = networkPowerToolsCallbacks.onShowCloudflareChallengesChange,
                        shapes = shapes,
                        highlighted = highlightedKey == NetworkPreferences.KEY_SHOW_CLOUDFLARE_CHALLENGES,
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.force_bypass_cloudflare),
                        summary = stringResource(R.string.force_bypass_cloudflare_summary),
                        checked = forceBypassCloudflare,
                        onCheckedChange = onForceBypassCloudflareChange,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_force_bypass_cloudflare",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.use_flaresolverr),
                        summary = stringResource(R.string.use_flaresolverr_summary),
                        checked = useFlareSolverr,
                        onCheckedChange = { enabled ->
                            if (!onUseFlareSolverrChange(enabled)) {
                                showFlareSolverrUrlDialog = true
                            }
                        },
                        shapes = shapes,
                        highlighted = highlightedKey == "__PRIVATE_use_flaresolverr",
                    )
                }
                item { shapes ->
                    TextPreferenceRow(
                        title = stringResource(R.string.flaresolverr_url),
                        value = flareSolverrUrl,
                        onClick = { showFlareSolverrUrlDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "__PRIVATE_flaresolverr_url",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.net_adblock_title),
                        summary = stringResource(R.string.net_adblock_summary),
                        checked = networkPowerTools.webViewAdBlockEnabled,
                        onCheckedChange = networkPowerToolsCallbacks.onWebViewAdBlockEnabledChange,
                        shapes = shapes,
                        highlighted = highlightedKey == NetworkPreferences.KEY_WEBVIEW_ADBLOCK_ENABLED,
                    )
                }
                if (networkPowerTools.webViewAdBlockEnabled) {
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.net_adblock_lists_title),
                            summary = stringResource(R.string.net_adblock_lists_summary, networkPowerTools.webViewAdBlockRuleCount),
                            onClick = { showAdBlockListsDialog = true },
                            showChevron = true,
                            shapes = shapes,
                            highlighted = highlightedKey == NetworkPreferences.KEY_WEBVIEW_ADBLOCK_LIST_URLS,
                        )
                    }
                    item { shapes ->
                        ClickPreferenceRow(
                            title = stringResource(R.string.net_adblock_update_now),
                            onClick = networkPowerToolsCallbacks.onUpdateAdBlockListsClick,
                            showChevron = true,
                            shapes = shapes,
                        )
                    }
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.net_cookies_title),
                        summary = stringResource(R.string.net_cookies_summary),
                        onClick = { showCookieSourcePicker = true },
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "net_cookie_inspector",
                    )
                }
            }
        }

        item(key = "group_extensions") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.extensions),
                headerHighlighted = highlightedKey == "extensions",
            ) {
                item { shapes ->
                    ListPreferenceRow(
                        title = stringResource(R.string.ext_installer_pref),
                        summary = extensionInstallerOptions.firstOrNull { it.first == extensionInstaller }?.second,
                        onClick = { showExtensionInstallerDialog = true },
                        shapes = shapes,
                        highlighted = highlightedKey == "extension_installer",
                    )
                }
            }
        }

        if (showExtensionInstallerInfo) {
            item(key = "ext_installer_summary") {
                InfoBannerCard(text = stringResource(R.string.ext_installer_summary))
            }
        }

        item(key = "group_library_maintenance") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.library),
                headerHighlighted = highlightedKey == "library",
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.refresh_library_metadata),
                        summary = stringResource(R.string.updates_covers_genres_desc),
                        onClick = onRefreshLibraryMetadataClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "refresh_lib_meta",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.refresh_tracking_metadata),
                        summary = stringResource(R.string.updates_tracking_details),
                        onClick = onRefreshTrackingMetadataClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "refresh_teacking_meta",
                    )
                }
            }
        }

        item(key = "group_danger_zone") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.settings_danger_zone),
                isDanger = true,
            ) {
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.clear_cookies),
                        onClick = onClearCookiesClick,
                        destructive = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "clear_cookies",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.pref_clear_webview_data),
                        onClick = onClearWebViewDataClick,
                        destructive = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_clear_webview_data",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.ext_revoke_trust),
                        onClick = onRevokeTrustClick,
                        destructive = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "ext_revoke_trust",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.pref_reset_viewer_flags),
                        summary = stringResource(R.string.pref_reset_viewer_flags_summary),
                        onClick = { showResetViewerFlagsDialog = true },
                        destructive = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "reset_viewer_flags",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.clear_database),
                        summary = stringResource(R.string.clear_database_summary),
                        onClick = onClearDatabaseClick,
                        destructive = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "clear_database",
                    )
                }
            }
        }
    }

    if (showDohDialog) {
        DohProviderWithCustomDialog(
            options = dohOptions,
            selectedProvider = dohProvider,
            initialCustomUrl = networkPowerTools.dohCustomUrl,
            initialBootstrapIps = networkPowerTools.dohCustomBootstrapIps,
            onDismiss = { showDohDialog = false },
            onSave = { providerId, customUrl, bootstrapIps ->
                networkPowerToolsCallbacks.onDohConfigSave(providerId, customUrl, bootstrapIps)
            },
        )
    }
    if (showProxyDialog) {
        GlobalProxyConfigDialog(
            initialEndpoint = networkPowerTools.globalProxyEndpoint,
            initialCredentials = networkPowerTools.globalProxyCredentials,
            initialBypassHosts = networkPowerTools.proxyBypassHosts,
            onDismiss = { showProxyDialog = false },
            onSave = networkPowerToolsCallbacks.onGlobalProxySave,
        )
    }
    if (showCustomHostsDialog) {
        CustomHostsEditorDialog(
            initialValue = networkPowerTools.customDnsHosts,
            onDismiss = { showCustomHostsDialog = false },
            onSave = networkPowerToolsCallbacks.onCustomDnsHostsSave,
        )
    }
    if (showAdBlockListsDialog) {
        EditTextPreferenceDialog(
            title = stringResource(R.string.net_adblock_lists_title),
            dialogSummary = stringResource(R.string.net_adblock_lists_hint),
            initialValue = networkPowerTools.webViewAdBlockListUrls,
            onDismiss = { showAdBlockListsDialog = false },
            onConfirm = networkPowerToolsCallbacks.onWebViewAdBlockListUrlsChange,
            onReset = { networkPowerToolsCallbacks.onWebViewAdBlockListUrlsChange("") },
        )
    }
    if (showCookieSourcePicker) {
        CookieSourcePickerDialog(
            sources = networkPowerTools.onlineSources,
            onSelectSource = { selected ->
                showCookieSourcePicker = false
                cookieInspectorSource = selected
            },
            onDismiss = { showCookieSourcePicker = false },
        )
    }
    val selectedCookieSource = cookieInspectorSource
    if (selectedCookieSource != null) {
        val effective = networkPowerToolsCallbacks.sourceEffectiveUrl(selectedCookieSource)
        CookieInspectorDialog(
            title = selectedCookieSource.toString(),
            targetUrls =
                candidateCookieUrls(
                    baseUrl = selectedCookieSource.baseUrl,
                    homeUrl = runCatching { selectedCookieSource.getHomeUrl() }.getOrNull(),
                    effectiveUrl = effective,
                ),
            requiredSourceUrl = primaryCookieUrl(effective, selectedCookieSource.baseUrl),
            onDismiss = { cookieInspectorSource = null },
        )
    }
    if (showUserAgentDialog) {
        EditTextPreferenceDialog(
            title = stringResource(R.string.user_agent_string),
            dialogSummary = null,
            initialValue = userAgent,
            onDismiss = { showUserAgentDialog = false },
            onConfirm = onUserAgentChange,
            onReset = { onUserAgentChange(userAgentDefaultValue) },
        )
    }
    if (showFlareSolverrUrlDialog) {
        EditTextPreferenceDialog(
            title = stringResource(R.string.flaresolverr_url),
            dialogSummary = stringResource(R.string.flaresolverr_url_hint),
            initialValue = flareSolverrUrl,
            onDismiss = { showFlareSolverrUrlDialog = false },
            onConfirm = onFlareSolverrUrlChange,
            onReset = { onFlareSolverrUrlChange("") },
        )
    }
    if (showExtensionInstallerDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.ext_installer_pref),
            options = extensionInstallerOptions,
            selectedValue = extensionInstaller,
            onDismiss = { showExtensionInstallerDialog = false },
            onSelect = { value ->
                onExtensionInstallerChange(value)
                showExtensionInstallerDialog = false
            },
        )
    }
    if (showResetViewerFlagsDialog) {
        ConfirmDestructiveDialog(
            title = stringResource(R.string.pref_reset_viewer_flags),
            message = stringResource(R.string.pref_reset_viewer_flags_warning),
            confirmLabel = stringResource(R.string.reset),
            onConfirm = {
                showResetViewerFlagsDialog = false
                onResetViewerFlagsClick()
            },
            onDismiss = { showResetViewerFlagsDialog = false },
        )
    }
}

@Composable
private fun EditTextPreferenceDialog(
    title: String,
    dialogSummary: String?,
    initialValue: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Boolean,
    onReset: () -> Boolean,
) {
    var text by remember { mutableStateOf(initialValue) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    HostWindowBlurEffect()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (dialogSummary != null) {
                    Text(
                        text = dialogSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = false,
                    shape = RoundedCornerShape(16.dp),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                )
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {
                        if (onReset()) {
                            onDismiss()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.reset))
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onDismiss,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(
                    onClick = {
                        if (onConfirm(text)) {
                            onDismiss()
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}
