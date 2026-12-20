package eu.kanade.tachiyomi.ui.setting.compose.advancedsettings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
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
import eu.kanade.tachiyomi.presentation.core.components.HostWindowBlurEffect
import eu.kanade.tachiyomi.ui.main.compose.rememberBlurBarsEnabled
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ClickPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SingleChoiceDialog
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.TextPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect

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
    onDohProviderChange: (Int) -> Unit,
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
            PREF_DOH_MULLVAD to stringResource(R.string.mullvad),
            PREF_DOH_CONTROLD to stringResource(R.string.control_d),
            PREF_DOH_NJALLA to stringResource(R.string.njalla),
            PREF_DOH_SHECAN to stringResource(R.string.shecan),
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
        remember(showBatteryOptimization, showExtensionInstallerInfo, verboseLogging) {
            buildMap {
                var index = 0
                put("dump_crash_logs", index++)
                put(PreferenceKeys.verboseLogging, index++)
                if (verboseLogging) {
                    put(PreferenceKeys.redactSensitiveHeaders, index++)
                }
                put("debug_info", index++)
                put("onboarding_guide", index++)
                put("label_background_activity", index++)
                if (showBatteryOptimization) {
                    put("disable_batt_opt", index++)
                }
                put("pref_dont_kill_my_app", index++)
                put("data_management", index++)
                put("pref_clear_cache_key", index++)
                put(PreferenceKeys.autoClearChapterCache, index++)
                put("force_download_cache_refresh", index++)
                put("clean_cached_covers", index++)
                put("clear_cached_not_library", index++)
                put("clean_downloaded_chapters", index++)
                put(PreferenceKeys.disallowNonAsciiFilenames, index++)
                put(PreferenceKeys.enableChapterNameHash, index++)
                put("pref_clear_webview_data", index++)
                put("clear_database", index++)
                put("reset_viewer_flags", index++)
                put("network", index++)
                put("clear_cookies", index++)
                put("doh_provider", index++)
                put("default_user_agent", index++)
                put("pref_force_bypass_cloudflare", index++)
                put("__PRIVATE_use_flaresolverr", index++)
                put("__PRIVATE_flaresolverr_url", index++)
                put("extensions", index++)
                put("extension_installer", index++)
                if (showExtensionInstallerInfo) {
                    put("ext_installer_summary", index++)
                }
                put("ext_revoke_trust", index++)
                put("library", index++)
                put("refresh_lib_meta", index++)
                put("refresh_teacking_meta", index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "dump_crash_logs") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "dump_crash_logs") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.dump_crash_logs),
                summary = stringResource(R.string.saves_error_logs),
                onClick = onDumpCrashLogsClick,
            )
        }
        item(key = PreferenceKeys.verboseLogging) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.verboseLogging) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_verbose_logging),
                summary = stringResource(R.string.pref_verbose_logging_summary),
                checked = verboseLogging,
                onCheckedChange = onVerboseLoggingChange,
            )
        }
        if (verboseLogging) {
            item(key = PreferenceKeys.redactSensitiveHeaders) {
                SwitchPreferenceRow(
                    modifier =
                        if (highlightedKey == PreferenceKeys.redactSensitiveHeaders) {
                            Modifier.background(highlightedBackground)
                        } else {
                            Modifier
                        },
                    title = stringResource(R.string.pref_redact_sensitive_headers),
                    summary = stringResource(R.string.pref_redact_sensitive_headers_summary),
                    checked = redactSensitiveHeaders,
                    onCheckedChange = onRedactSensitiveHeadersChange,
                )
            }
        }
        item(key = "debug_info") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "debug_info") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_debug_info),
                onClick = onDebugInfoClick,
            )
        }
        item(key = "onboarding_guide") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "onboarding_guide") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_onboarding_guide),
                summary = stringResource(R.string.pref_onboarding_guide_summary),
                onClick = onOnboardingGuideClick,
            )
        }
        item(key = "label_background_activity") {
            CategoryHeader(
                modifier = if (highlightedKey == "label_background_activity") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.label_background_activity),
            )
        }
        if (showBatteryOptimization) {
            item(key = "disable_batt_opt") {
                ClickPreferenceRow(
                    modifier = if (highlightedKey == "disable_batt_opt") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.disable_battery_optimization),
                    summary = stringResource(R.string.disable_if_issues_with_updating),
                    onClick = onDisableBatteryOptimizationClick,
                )
            }
        }
        item(key = "pref_dont_kill_my_app") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_dont_kill_my_app") Modifier.background(highlightedBackground) else Modifier,
                title = "Don't kill my app!",
                summary = stringResource(R.string.about_dont_kill_my_app),
                onClick = onDontKillMyAppClick,
            )
        }
        item(key = "data_management") {
            CategoryHeader(
                modifier = if (highlightedKey == "data_management") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.data_management),
            )
        }
        item(key = "pref_clear_cache_key") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_clear_cache_key") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.clear_chapter_cache),
                summary = stringResource(R.string.used_, chapterCacheSize),
                onClick = onClearChapterCacheClick,
            )
        }
        item(key = PreferenceKeys.autoClearChapterCache) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.autoClearChapterCache) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_auto_clear_chapter_cache),
                checked = autoClearChapterCache,
                onCheckedChange = onAutoClearChapterCacheChange,
            )
        }
        item(key = "force_download_cache_refresh") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "force_download_cache_refresh") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.force_download_cache_refresh),
                summary = stringResource(R.string.force_download_cache_refresh_summary),
                onClick = onForceDownloadCacheRefreshClick,
            )
        }
        item(key = "clean_cached_covers") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "clean_cached_covers") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.clean_up_cached_covers),
                summary = stringResource(R.string.delete_old_covers_in_library_used_, cleanCoversSize),
                onClick = onCleanCachedCoversClick,
            )
        }
        item(key = "clear_cached_not_library") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "clear_cached_not_library") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.clear_cached_covers_non_library),
                summary = stringResource(R.string.delete_all_covers__not_in_library_used_, nonLibraryCoversSize),
                onClick = onClearNonLibraryCoversClick,
            )
        }
        item(key = "clean_downloaded_chapters") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "clean_downloaded_chapters") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.clean_up_downloaded_chapters),
                summary = stringResource(R.string.delete_unused_chapters),
                onClick = onCleanDownloadedChaptersClick,
            )
        }
        item(key = PreferenceKeys.disallowNonAsciiFilenames) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.disallowNonAsciiFilenames) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_disallow_non_ascii_filenames),
                summary = stringResource(R.string.pref_disallow_non_ascii_filenames_details),
                checked = disallowNonAsciiFilenames,
                onCheckedChange = onDisallowNonAsciiFilenamesChange,
            )
        }
        item(key = PreferenceKeys.enableChapterNameHash) {
            SwitchPreferenceRow(
                modifier =
                    if (highlightedKey == PreferenceKeys.enableChapterNameHash) {
                        Modifier.background(highlightedBackground)
                    } else {
                        Modifier
                    },
                title = stringResource(R.string.pref_enable_chapter_name_hash),
                summary = stringResource(R.string.pref_enable_chapter_name_hash_details),
                checked = enableChapterNameHash,
                onCheckedChange = onEnableChapterNameHashChange,
            )
        }
        item(key = "pref_clear_webview_data") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "pref_clear_webview_data") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_clear_webview_data),
                onClick = onClearWebViewDataClick,
            )
        }
        item(key = "clear_database") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "clear_database") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.clear_database),
                summary = stringResource(R.string.clear_database_summary),
                onClick = onClearDatabaseClick,
            )
        }
        item(key = "reset_viewer_flags") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "reset_viewer_flags") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_reset_viewer_flags),
                summary = stringResource(R.string.pref_reset_viewer_flags_summary),
                onClick = { showResetViewerFlagsDialog = true },
            )
        }
        item(key = "network") {
            CategoryHeader(
                modifier = if (highlightedKey == "network") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.network),
            )
        }
        item(key = "clear_cookies") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "clear_cookies") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.clear_cookies),
                onClick = onClearCookiesClick,
            )
        }
        item(key = "doh_provider") {
            ListPreferenceRow(
                modifier = if (highlightedKey == "doh_provider") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.doh),
                summary = dohOptions.firstOrNull { it.first == dohProvider }?.second,
                onClick = { showDohDialog = true },
            )
        }
        item(key = "default_user_agent") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "default_user_agent") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.user_agent_string),
                value = userAgent,
                onClick = { showUserAgentDialog = true },
            )
        }
        item(key = "pref_force_bypass_cloudflare") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "pref_force_bypass_cloudflare") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.force_bypass_cloudflare),
                summary = stringResource(R.string.force_bypass_cloudflare_summary),
                checked = forceBypassCloudflare,
                onCheckedChange = onForceBypassCloudflareChange,
            )
        }
        item(key = "__PRIVATE_use_flaresolverr") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "__PRIVATE_use_flaresolverr") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.use_flaresolverr),
                summary = stringResource(R.string.use_flaresolverr_summary),
                checked = useFlareSolverr,
                onCheckedChange = { enabled ->
                    if (!onUseFlareSolverrChange(enabled)) {
                        showFlareSolverrUrlDialog = true
                    }
                },
            )
        }
        item(key = "__PRIVATE_flaresolverr_url") {
            TextPreferenceRow(
                modifier = if (highlightedKey == "__PRIVATE_flaresolverr_url") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.flaresolverr_url),
                value = flareSolverrUrl,
                onClick = { showFlareSolverrUrlDialog = true },
            )
        }
        item(key = "extensions") {
            CategoryHeader(
                modifier = if (highlightedKey == "extensions") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.extensions),
            )
        }
        item(key = "extension_installer") {
            ListPreferenceRow(
                modifier = if (highlightedKey == "extension_installer") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.ext_installer_pref),
                summary = extensionInstallerOptions.firstOrNull { it.first == extensionInstaller }?.second,
                onClick = { showExtensionInstallerDialog = true },
            )
        }
        if (showExtensionInstallerInfo) {
            item(key = "ext_installer_summary") {
                AdvancedInfoRow(summary = stringResource(R.string.ext_installer_summary))
            }
        }
        item(key = "ext_revoke_trust") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "ext_revoke_trust") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.ext_revoke_trust),
                onClick = onRevokeTrustClick,
            )
        }
        item(key = "library") {
            CategoryHeader(
                modifier = if (highlightedKey == "library") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.library),
            )
        }
        item(key = "refresh_lib_meta") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "refresh_lib_meta") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.refresh_library_metadata),
                summary = stringResource(R.string.updates_covers_genres_desc),
                onClick = onRefreshLibraryMetadataClick,
            )
        }
        item(key = "refresh_teacking_meta") {
            ClickPreferenceRow(
                modifier = if (highlightedKey == "refresh_teacking_meta") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.refresh_tracking_metadata),
                summary = stringResource(R.string.updates_tracking_details),
                onClick = onRefreshTrackingMetadataClick,
            )
        }
    }

    if (showDohDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.doh),
            options = dohOptions,
            selectedValue = dohProvider,
            onDismiss = { showDohDialog = false },
            onSelect = { value ->
                onDohProviderChange(value)
                showDohDialog = false
            },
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
        HostWindowBlurEffect()
        val blurEnabled = rememberBlurBarsEnabled()
        AlertDialog(
            onDismissRequest = { showResetViewerFlagsDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor =
                if (blurEnabled) {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            title = {
                Text(
                    text = stringResource(R.string.pref_reset_viewer_flags),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.pref_reset_viewer_flags_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetViewerFlagsDialog = false
                        onResetViewerFlagsClick()
                    },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text(stringResource(R.string.reset))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetViewerFlagsDialog = false },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun AdvancedInfoRow(summary: String) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_info_outline_24dp),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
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
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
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
                    shape = RoundedCornerShape(14.dp),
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
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text(stringResource(R.string.reset))
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
                Button(
                    onClick = {
                        if (onConfirm(text)) {
                            onDismiss()
                        }
                    },
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        },
    )
}
