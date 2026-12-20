package eu.kanade.tachiyomi.ui.setting

import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.google.firebase.Firebase
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.data.preference.PreferenceValues
import eu.kanade.tachiyomi.data.preference.asImmediateFlowIn
import eu.kanade.tachiyomi.ui.security.SecureActivityDelegate
import eu.kanade.tachiyomi.ui.setting.compose.ComposeSettingsController
import eu.kanade.tachiyomi.ui.setting.compose.collectAsState
import eu.kanade.tachiyomi.ui.setting.compose.securitysettings.SecuritySettingsScreen
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.isAuthenticationSupported
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.startAuthentication
import eu.kanade.tachiyomi.util.system.toast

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
        val crashReportPref = remember { flowPrefs.getBoolean("acra.enable", true) }
        val analyticsPref = remember { flowPrefs.getBoolean("enable_analytics", true) }

        val useBiometrics by preferences.useBiometrics().collectAsState()
        val lockAfter by preferences.lockAfter().collectAsState()
        val hideNotificationContent by hideNotificationContentPref.collectAsState()
        val secureScreenMode by preferences.secureScreen().collectAsState()
        val crashReportEnabled by crashReportPref.collectAsState()
        val analyticsEnabled by analyticsPref.collectAsState()
        val authenticationSupported = remember(context) { context.isAuthenticationSupported() }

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
                try {
                    Firebase.crashlytics.setCrashlyticsCollectionEnabled(enabled)
                } catch (_: Exception) {
                }
            },
            analyticsEnabled = analyticsEnabled,
            onAnalyticsChange = { enabled ->
                analyticsPref.set(enabled)
                try {
                    Firebase.analytics.setAnalyticsCollectionEnabled(enabled)
                } catch (_: Exception) {
                }
            },
            contentPadding = contentPaddingValues(),
        )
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

            preferenceCategory {
                titleRes = R.string.pref_firebase

                switchPreference {
                    key = "acra.enable"
                    titleRes = R.string.send_crash_report
                    summaryRes = R.string.helps_fix_bugs
                    defaultValue = true
                    onChange {
                        try {
                            Firebase.crashlytics.setCrashlyticsCollectionEnabled(it as Boolean)
                        } catch (_: Exception) {
                        }
                        true
                    }
                }

                switchPreference {
                    key = "enable_analytics"
                    titleRes = R.string.enable_analytics
                    summaryRes = R.string.enable_analytics_summary
                    defaultValue = true
                    onChange {
                        try {
                            Firebase.analytics.setAnalyticsCollectionEnabled(it as Boolean)
                        } catch (_: Exception) {
                        }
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
