package app.akaread.ui.setting.compose.securitysettings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.akaread.R
import app.akaread.data.preference.PreferenceValues
import app.akaread.ui.setting.compose.ClickPreferenceRow
import app.akaread.ui.setting.compose.ConnectedTogglePreferenceRow
import app.akaread.ui.setting.compose.InfoBannerCard
import app.akaread.ui.setting.compose.ListPreferenceRow
import app.akaread.ui.setting.compose.MainSwitchCard
import app.akaread.ui.setting.compose.SegmentedPreferenceGroup
import app.akaread.ui.setting.compose.SingleChoiceDialog
import app.akaread.ui.setting.compose.SwitchPreferenceRow
import app.akaread.ui.setting.compose.rememberScrollToKeyEffect

@Composable
fun SecuritySettingsScreen(
    isAuthenticationSupported: Boolean,
    useBiometrics: Boolean,
    onUseBiometricsChange: (Boolean) -> Unit,
    lockAfter: Int,
    onLockAfterChange: (Int) -> Unit,
    hideNotificationContent: Boolean,
    onHideNotificationContentChange: (Boolean) -> Unit,
    secureScreenMode: PreferenceValues.SecureScreenMode,
    onSecureScreenModeChange: (PreferenceValues.SecureScreenMode) -> Unit,
    crashReportEnabled: Boolean,
    onCrashReportChange: (Boolean) -> Unit,
    analyticsEnabled: Boolean,
    onAnalyticsChange: (Boolean) -> Unit,
    onArchivePasswordVaultClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var showLockAfterDialog by remember { mutableStateOf(false) }

    val lockAfterOptions =
        listOf(
            0 to stringResource(R.string.always),
            2 to pluralStringResource(R.plurals.after_minutes, 2, 2),
            5 to pluralStringResource(R.plurals.after_minutes, 5, 5),
            10 to pluralStringResource(R.plurals.after_minutes, 10, 10),
            20 to pluralStringResource(R.plurals.after_minutes, 20, 20),
            30 to pluralStringResource(R.plurals.after_minutes, 30, 30),
            60 to pluralStringResource(R.plurals.after_minutes, 60, 60),
            90 to pluralStringResource(R.plurals.after_minutes, 90, 90),
            120 to pluralStringResource(R.plurals.after_minutes, 120, 120),
            -1 to stringResource(R.string.never),
        )
    val secureScreenOptions =
        PreferenceValues.SecureScreenMode.entries.map { mode ->
            mode to stringResource(mode.titleResId)
        }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(isAuthenticationSupported) {
            buildMap {
                var idx = 0
                if (isAuthenticationSupported) {
                    put("use_biometrics", idx++)
                }
                put("lock_after", idx)
                put("hide_notification_content", idx)
                put("secure_screen_v2", idx)
                put("pref_archive_password_vault", idx++)
                put("secure_screen_summary", idx++)
                put("pref_firebase", idx)
                put("acra.enable", idx)
                put("enable_analytics", idx++)
                put("firebase_summary", idx)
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
        if (isAuthenticationSupported) {
            item(key = "use_biometrics") {
                MainSwitchCard(
                    title = stringResource(R.string.lock_with_biometrics),
                    checked = useBiometrics,
                    onCheckedChange = onUseBiometricsChange,
                    highlighted = highlightedKey == "use_biometrics",
                )
            }
        }

        item(key = "group_security_privacy") {
            SegmentedPreferenceGroup {
                if (isAuthenticationSupported && useBiometrics) {
                    item { shapes ->
                        ListPreferenceRow(
                            title = stringResource(R.string.lock_when_idle),
                            summary = lockAfterOptions.firstOrNull { it.first == lockAfter }?.second,
                            onClick = { showLockAfterDialog = true },
                            shapes = shapes,
                            highlighted = highlightedKey == "lock_after",
                        )
                    }
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.hide_notification_content),
                        checked = hideNotificationContent,
                        onCheckedChange = onHideNotificationContentChange,
                        shapes = shapes,
                        highlighted = highlightedKey == "hide_notification_content",
                    )
                }
                item { shapes ->
                    ConnectedTogglePreferenceRow(
                        title = stringResource(R.string.secure_screen),
                        options = secureScreenOptions,
                        selectedValue = secureScreenMode,
                        onSelect = onSecureScreenModeChange,
                        shapes = shapes,
                        highlighted = highlightedKey == "secure_screen_v2",
                    )
                }
                item { shapes ->
                    ClickPreferenceRow(
                        title = stringResource(R.string.storage_archive_password_vault_title),
                        summary = stringResource(R.string.storage_archive_password_vault_summary),
                        onClick = onArchivePasswordVaultClick,
                        showChevron = true,
                        shapes = shapes,
                        highlighted = highlightedKey == "pref_archive_password_vault",
                    )
                }
            }
        }

        item(key = "secure_screen_summary") {
            InfoBannerCard(text = stringResource(R.string.secure_screen_summary))
        }

        item(key = "group_telemetry") {
            SegmentedPreferenceGroup(
                title = stringResource(R.string.pref_firebase),
                headerHighlighted = highlightedKey == "pref_firebase",
            ) {
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.send_crash_report),
                        summary = stringResource(R.string.helps_fix_bugs),
                        checked = crashReportEnabled,
                        onCheckedChange = onCrashReportChange,
                        shapes = shapes,
                        highlighted = highlightedKey == "acra.enable",
                    )
                }
                item { shapes ->
                    SwitchPreferenceRow(
                        title = stringResource(R.string.enable_analytics),
                        summary = stringResource(R.string.enable_analytics_summary),
                        checked = analyticsEnabled,
                        onCheckedChange = onAnalyticsChange,
                        shapes = shapes,
                        highlighted = highlightedKey == "enable_analytics",
                    )
                }
            }
        }

        item(key = "firebase_summary") {
            InfoBannerCard(text = stringResource(R.string.firebase_summary))
        }
    }

    if (showLockAfterDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.lock_when_idle),
            options = lockAfterOptions,
            selectedValue = lockAfter,
            onDismiss = { showLockAfterDialog = false },
            onSelect = { value ->
                onLockAfterChange(value)
                showLockAfterDialog = false
            },
        )
    }
}
