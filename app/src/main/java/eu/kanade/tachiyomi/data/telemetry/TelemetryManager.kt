package eu.kanade.tachiyomi.data.telemetry

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics
import eu.kanade.tachiyomi.BuildConfig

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
        if (!isAvailable(context)) return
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
        if (!isAvailable(context)) return
        Firebase.crashlytics.setCrashlyticsCollectionEnabled(enabled && !BuildConfig.DEBUG)
    }

    fun setAnalyticsEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        if (!isAvailable(context)) return
        Firebase.analytics.setAnalyticsCollectionEnabled(enabled && !BuildConfig.DEBUG)
    }

    private fun isAvailable(context: Context): Boolean =
        FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }
}
