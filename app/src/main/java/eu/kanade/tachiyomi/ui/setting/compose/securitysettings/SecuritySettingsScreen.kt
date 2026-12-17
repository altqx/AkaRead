package eu.kanade.tachiyomi.ui.setting.compose.securitysettings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferenceValues
import eu.kanade.tachiyomi.ui.setting.compose.CategoryHeader
import eu.kanade.tachiyomi.ui.setting.compose.ListPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.SwitchPreferenceRow
import eu.kanade.tachiyomi.ui.setting.compose.rememberScrollToKeyEffect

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
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    var showLockAfterDialog by remember { mutableStateOf(false) }
    var showSecureScreenDialog by remember { mutableStateOf(false) }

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
    val secureScreenOptions = mutableListOf<Pair<PreferenceValues.SecureScreenMode, String>>()
    for (mode in PreferenceValues.SecureScreenMode.entries) {
        secureScreenOptions.add(mode to stringResource(mode.titleResId))
    }

    val listState = rememberLazyListState()
    val keyToIndex =
        remember(isAuthenticationSupported, useBiometrics) {
            buildMap {
                var index = 0
                if (isAuthenticationSupported) {
                    put("use_biometrics", index++)
                    if (useBiometrics) {
                        put("lock_after", index++)
                    }
                }
                put("hide_notification_content", index++)
                put("secure_screen_v2", index++)
                put("secure_screen_summary", index++)
                put("pref_firebase", index++)
                put("acra.enable", index++)
                put("enable_analytics", index++)
                put("firebase_summary", index++)
            }
        }
    val highlightedKey = rememberScrollToKeyEffect(listState, keyToIndex)
    val highlightedBackground = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        if (isAuthenticationSupported) {
            item(key = "use_biometrics") {
                SwitchPreferenceRow(
                    modifier = if (highlightedKey == "use_biometrics") Modifier.background(highlightedBackground) else Modifier,
                    title = stringResource(R.string.lock_with_biometrics),
                    checked = useBiometrics,
                    onCheckedChange = onUseBiometricsChange,
                )
            }
            if (useBiometrics) {
                item(key = "lock_after") {
                    ListPreferenceRow(
                        modifier = if (highlightedKey == "lock_after") Modifier.background(highlightedBackground) else Modifier,
                        title = stringResource(R.string.lock_when_idle),
                        summary = lockAfterOptions.firstOrNull { it.first == lockAfter }?.second,
                        onClick = { showLockAfterDialog = true },
                    )
                }
            }
        }
        item(key = "hide_notification_content") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "hide_notification_content") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.hide_notification_content),
                checked = hideNotificationContent,
                onCheckedChange = onHideNotificationContentChange,
            )
        }
        item(key = "secure_screen_v2") {
            ListPreferenceRow(
                modifier = if (highlightedKey == "secure_screen_v2") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.secure_screen),
                summary = secureScreenOptions.firstOrNull { it.first == secureScreenMode }?.second,
                onClick = { showSecureScreenDialog = true },
            )
        }
        item(key = "secure_screen_summary") {
            SecurityInfoRow(summary = stringResource(R.string.secure_screen_summary))
        }
        item(key = "pref_firebase") {
            CategoryHeader(
                modifier = if (highlightedKey == "pref_firebase") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.pref_firebase),
            )
        }
        item(key = "acra.enable") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "acra.enable") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.send_crash_report),
                summary = stringResource(R.string.helps_fix_bugs),
                checked = crashReportEnabled,
                onCheckedChange = onCrashReportChange,
            )
        }
        item(key = "enable_analytics") {
            SwitchPreferenceRow(
                modifier = if (highlightedKey == "enable_analytics") Modifier.background(highlightedBackground) else Modifier,
                title = stringResource(R.string.enable_analytics),
                summary = stringResource(R.string.enable_analytics_summary),
                checked = analyticsEnabled,
                onCheckedChange = onAnalyticsChange,
            )
        }
        item(key = "firebase_summary") {
            SecurityInfoRow(summary = stringResource(R.string.firebase_summary))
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
    if (showSecureScreenDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.secure_screen),
            options = secureScreenOptions,
            selectedValue = secureScreenMode,
            onDismiss = { showSecureScreenDialog = false },
            onSelect = { value ->
                onSecureScreenModeChange(value)
                showSecureScreenDialog = false
            },
        )
    }
}

@Composable
private fun SecurityInfoRow(summary: String) {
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
private fun <T> SingleChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(value) }
                                .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = value == selectedValue,
                            onClick = { onSelect(value) },
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
