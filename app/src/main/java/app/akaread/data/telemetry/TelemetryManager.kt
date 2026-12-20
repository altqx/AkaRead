package app.akaread.data.telemetry

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import app.akaread.BuildConfig

/**
 * Configures Firebase Crashlytics and Analytics collection safely across builds
 * that may omit `google-services.json`.
 */
object TelemetryManager {
    const val PREF_CRASH_REPORTS = "acra.enable"
    const val PREF_ANALYTICS = "enable_analytics"

    fun initialize(
        context: Context,
        crashReportsEnabled: Boolean,
        analyticsEnabled: Boolean,
    ) {
        if (BuildConfig.DEBUG || (!crashReportsEnabled && !analyticsEnabled)) return
        if (!ensureInitialized(context)) return
        setCrashReportsEnabled(context, crashReportsEnabled)
        setAnalyticsEnabled(context, analyticsEnabled)
        with(Firebase.crashlytics) {
            setCustomKey("version_name", BuildConfig.VERSION_NAME)
            setCustomKey("commit_sha", BuildConfig.COMMIT_SHA)
            setCustomKey("is_beta", BuildConfig.BETA)
        }
    }

    fun setCrashReportsEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        if (BuildConfig.DEBUG) return
        if (enabled && !ensureInitialized(context)) return
        if (!isAvailable(context)) return
        Firebase.crashlytics.setCrashlyticsCollectionEnabled(enabled)
    }

    fun setAnalyticsEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        if (BuildConfig.DEBUG) return
        if (enabled && !ensureInitialized(context)) return
        if (!isAvailable(context)) return
        Firebase.analytics.setAnalyticsCollectionEnabled(enabled)
    }

    private fun ensureInitialized(context: Context): Boolean {
        if (isAvailable(context)) return true
        return try {
            FirebaseApp.initializeApp(context.applicationContext) != null
        } catch (_: Exception) {
            false
        }
    }

    private fun isAvailable(context: Context): Boolean =
        FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }
}
