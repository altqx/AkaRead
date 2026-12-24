package app.akaread.data.telemetry

import android.content.Context
import app.akaread.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.analytics
import com.google.firebase.crashlytics.crashlytics

/**
 * Configures Firebase Crashlytics and Analytics collection safely across builds
 * that may omit `google-services.json`.
 */
object TelemetryManager {
    const val PREF_CRASH_REPORTS = "acra.enable"
    const val PREF_ANALYTICS = "enable_analytics"

    internal interface Backend {
        fun isAvailable(): Boolean

        fun ensureInitialized(): Boolean

        fun setCrashlyticsCollectionEnabled(enabled: Boolean)

        fun deleteUnsentCrashReports()

        fun setCrashlyticsCustomKey(
            key: String,
            value: String,
        )

        fun setCrashlyticsCustomKey(
            key: String,
            value: Boolean,
        )

        fun setAnalyticsCollectionEnabled(enabled: Boolean)
    }

    fun initialize(
        context: Context,
        crashReportsEnabled: Boolean,
        analyticsEnabled: Boolean,
    ) {
        initialize(
            backend = FirebaseBackend(context.applicationContext),
            crashReportsEnabled = crashReportsEnabled,
            analyticsEnabled = analyticsEnabled,
        )
    }

    fun setCrashReportsEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        setCrashReportsEnabled(FirebaseBackend(context.applicationContext), enabled)
    }

    fun setAnalyticsEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        setAnalyticsEnabled(FirebaseBackend(context.applicationContext), enabled)
    }

    internal fun initialize(
        backend: Backend,
        crashReportsEnabled: Boolean,
        analyticsEnabled: Boolean,
    ) {
        val ready =
            if (crashReportsEnabled || analyticsEnabled) {
                backend.ensureInitialized()
            } else {
                backend.isAvailable()
            }
        if (!ready) return

        applyCrashReportsState(backend, crashReportsEnabled)
        backend.setAnalyticsCollectionEnabled(analyticsEnabled)
    }

    internal fun setCrashReportsEnabled(
        backend: Backend,
        enabled: Boolean,
    ) {
        if (enabled && !backend.ensureInitialized()) return
        if (!backend.isAvailable()) return
        applyCrashReportsState(backend, enabled)
    }

    internal fun setAnalyticsEnabled(
        backend: Backend,
        enabled: Boolean,
    ) {
        if (enabled && !backend.ensureInitialized()) return
        if (!backend.isAvailable()) return
        backend.setAnalyticsCollectionEnabled(enabled)
    }

    private fun applyCrashReportsState(
        backend: Backend,
        enabled: Boolean,
    ) {
        backend.setCrashlyticsCollectionEnabled(enabled)
        if (enabled) {
            backend.setCrashlyticsCustomKey("version_name", BuildConfig.VERSION_NAME)
            backend.setCrashlyticsCustomKey("commit_sha", BuildConfig.COMMIT_SHA)
            backend.setCrashlyticsCustomKey("is_beta", BuildConfig.BETA)
            backend.setCrashlyticsCustomKey("build_type", BuildConfig.BUILD_TYPE)
        } else {
            backend.deleteUnsentCrashReports()
        }
    }

    private class FirebaseBackend(
        private val appContext: Context,
    ) : Backend {
        override fun isAvailable(): Boolean =
            FirebaseApp.getApps(appContext).any { it.name == FirebaseApp.DEFAULT_APP_NAME }

        override fun ensureInitialized(): Boolean {
            if (isAvailable()) return true
            return try {
                FirebaseApp.initializeApp(appContext) != null
            } catch (_: Exception) {
                false
            }
        }

        override fun setCrashlyticsCollectionEnabled(enabled: Boolean) {
            Firebase.crashlytics.setCrashlyticsCollectionEnabled(enabled)
        }

        override fun deleteUnsentCrashReports() {
            Firebase.crashlytics.deleteUnsentReports()
        }

        override fun setCrashlyticsCustomKey(
            key: String,
            value: String,
        ) {
            Firebase.crashlytics.setCustomKey(key, value)
        }

        override fun setCrashlyticsCustomKey(
            key: String,
            value: Boolean,
        ) {
            Firebase.crashlytics.setCustomKey(key, value)
        }

        override fun setAnalyticsCollectionEnabled(enabled: Boolean) {
            Firebase.analytics.setAnalyticsCollectionEnabled(enabled)
        }
    }
}
