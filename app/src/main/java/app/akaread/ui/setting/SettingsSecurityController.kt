package app.akaread.ui.setting

import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import app.akaread.R
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferenceValues
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.data.telemetry.TelemetryManager
import app.akaread.di.AppGraph
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.setting.compose.ComposeSettingsController
import app.akaread.ui.setting.compose.collectAsState
import app.akaread.ui.setting.compose.securitysettings.ArchivePasswordVaultDialog
import app.akaread.ui.setting.compose.securitysettings.SecuritySettingsScreen
import app.akaread.util.system.AuthenticatorUtil
import app.akaread.util.system.AuthenticatorUtil.isAuthenticationSupported
import app.akaread.util.system.AuthenticatorUtil.startAuthentication
import app.akaread.util.system.toast

class SettingsSecurityController : ComposeSettingsController() {
    override val settingsTitleRes: Int = R.string.security

    @Composable
    override fun ComposeContent() {
        val context = LocalContext.current
        val flowPrefs =
            remember {
                FlowSharedPreferences(PreferenceManager.getDefaultSharedPreferences(context))
            }
        val hideNotificationContentPref =
            remember { flowPrefs.getBoolean(PreferenceKeys.hideNotificationContent, false) }
        val crashReportPref = remember { flowPrefs.getBoolean(TelemetryManager.PREF_CRASH_REPORTS, true) }
        val analyticsPref = remember { flowPrefs.getBoolean(TelemetryManager.PREF_ANALYTICS, true) }

        val useBiometrics by preferences.useBiometrics().collectAsState()
        val lockAfter by preferences.lockAfter().collectAsState()
        val hideNotificationContent by hideNotificationContentPref.collectAsState()
        val secureScreenMode by preferences.secureScreen().collectAsState()
        val crashReportEnabled by crashReportPref.collectAsState()
        val analyticsEnabled by analyticsPref.collectAsState()
        val authenticationSupported = remember(context) { context.isAuthenticationSupported() }
        var showArchiveVaultDialog by remember { mutableStateOf(false) }

        SecuritySettingsScreen(
            isAuthenticationSupported = authenticationSupported,
            useBiometrics = useBiometrics,
            onUseBiometricsChange = ::onUseBiometricsChange,
            lockAfter = lockAfter,
            onLockAfterChange = ::onLockAfterChange,
            hideNotificationContent = hideNotificationContent,
            onHideNotificationContentChange = { hideNotificationContentPref.set(it) },
            secureScreenMode = secureScreenMode,
            onSecureScreenModeChange = { mode ->
                preferences.secureScreen().set(mode)
                SecureActivityDelegate.setSecure(activity)
            },
            crashReportEnabled = crashReportEnabled,
            onCrashReportChange = { enabled ->
                crashReportPref.set(enabled)
                TelemetryManager.setCrashReportsEnabled(context, enabled)
            },
            analyticsEnabled = analyticsEnabled,
            onAnalyticsChange = { enabled ->
                analyticsPref.set(enabled)
                TelemetryManager.setAnalyticsEnabled(context, enabled)
            },
            onArchivePasswordVaultClick = {
                if (useBiometrics && authenticationSupported) {
                    authenticateAndApply(R.string.storage_archive_password_vault_title) {
                        showArchiveVaultDialog = true
                    }
                } else {
                    showArchiveVaultDialog = true
                }
            },
            contentPadding = contentPaddingValues(),
        )

        if (showArchiveVaultDialog) {
            ArchivePasswordVaultDialog(
                vault = AppGraph.get().archivePasswordVault,
                onDismiss = { showArchiveVaultDialog = false },
            )
        }
    }

    // Settings search indexes via setupPreferenceScreen; the Compose UI path never calls it.
    override fun setupPreferenceScreen(screen: PreferenceScreen) =
        screen.apply {
            titleRes = R.string.security

            if (context.isAuthenticationSupported()) {
                switchPreference {
                    key = PreferenceKeys.useBiometrics
                    titleRes = R.string.lock_with_biometrics
                    defaultValue = false

                    requireAuthentication(
                        activity as? FragmentActivity,
                        context.getString(R.string.lock_with_biometrics),
                        confirmationRequired = false,
                    )
                }
                intListPreference(activity) {
                    key = PreferenceKeys.lockAfter
                    titleRes = R.string.lock_when_idle
                    val values = listOf(0, 2, 5, 10, 20, 30, 60, 90, 120, -1)
                    entries =
                        values.mapNotNull {
                            when (it) {
                                0 -> context.getString(R.string.always)
                                -1 -> context.getString(R.string.never)
                                else ->
                                    resources?.getQuantityString(
                                        R.plurals.after_minutes,
                                        it,
                                        it,
                                    )
                            }
                        }
                    entryValues = values
                    defaultValue = 0

                    preferences.useBiometrics().asImmediateFlowIn(viewScope) { isVisible = it }
                }
            }

            switchPreference {
                key = PreferenceKeys.hideNotificationContent
                titleRes = R.string.hide_notification_content
                defaultValue = false
            }

            listPreference(activity) {
                bindTo(preferences.secureScreen())
                titleRes = R.string.secure_screen
                entriesRes =
                    PreferenceValues.SecureScreenMode.entries
                        .map { it.titleResId }
                        .toTypedArray()
                entryValues = PreferenceValues.SecureScreenMode.entries.map { it.name }

                onChange {
                    it as String
                    SecureActivityDelegate.setSecure(activity)
                    true
                }
            }

            infoPreference(R.string.secure_screen_summary)

            preference {
                key = "pref_archive_password_vault"
                titleRes = R.string.storage_archive_password_vault_title
                summaryRes = R.string.storage_archive_password_vault_summary
            }

            preferenceCategory {
                titleRes = R.string.pref_firebase

                switchPreference {
                    key = TelemetryManager.PREF_CRASH_REPORTS
                    titleRes = R.string.send_crash_report
                    summaryRes = R.string.helps_fix_bugs
                    defaultValue = true
                    onChange {
                        TelemetryManager.setCrashReportsEnabled(context, it as Boolean)
                        true
                    }
                }

                switchPreference {
                    key = TelemetryManager.PREF_ANALYTICS
                    titleRes = R.string.enable_analytics
                    summaryRes = R.string.enable_analytics_summary
                    defaultValue = true
                    onChange {
                        TelemetryManager.setAnalyticsEnabled(context, it as Boolean)
                        true
                    }
                }

                infoPreference(R.string.firebase_summary)
            }
        }

    private fun onUseBiometricsChange(newValue: Boolean) {
        authenticateAndApply(R.string.lock_with_biometrics) {
            preferences.useBiometrics().set(newValue)
        }
    }

    private fun onLockAfterChange(newValue: Int) {
        authenticateAndApply(R.string.lock_when_idle) {
            preferences.lockAfter().set(newValue)
        }
    }

    private fun authenticateAndApply(
        titleRes: Int,
        onSuccess: () -> Unit,
    ) {
        val fragmentActivity = activity as? FragmentActivity
        val context = activity ?: applicationContext
        if (fragmentActivity != null && context != null && context.isAuthenticationSupported()) {
            fragmentActivity.startAuthentication(
                fragmentActivity.getString(titleRes),
                null,
                false,
                callback =
                    object : AuthenticatorUtil.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            super.onAuthenticationSucceeded(result)
                            onSuccess()
                        }

                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            super.onAuthenticationError(errorCode, errString)
                            fragmentActivity.toast(errString.toString())
                        }
                    },
            )
        } else {
            onSuccess()
        }
    }
}
