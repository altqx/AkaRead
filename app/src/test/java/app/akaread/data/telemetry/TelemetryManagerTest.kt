package app.akaread.data.telemetry

import app.akaread.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryManagerTest {
    @Test
    fun initializeEnablesCrashlyticsAndAnalyticsIncludingDebugBuilds() {
        val backend = FakeTelemetryBackend(availableInitially = true)

        TelemetryManager.initialize(
            backend = backend,
            crashReportsEnabled = true,
            analyticsEnabled = true,
        )

        assertEquals(listOf(true), backend.crashlyticsCollectionCalls)
        assertEquals(listOf(true), backend.analyticsCollectionCalls)
        assertEquals(0, backend.deleteUnsentReportsCalls)
        assertEquals(BuildConfig.VERSION_NAME, backend.stringKeys["version_name"])
        assertEquals(BuildConfig.COMMIT_SHA, backend.stringKeys["commit_sha"])
        assertEquals(BuildConfig.BUILD_TYPE, backend.stringKeys["build_type"])
        assertEquals(BuildConfig.BETA, backend.boolKeys["is_beta"])
    }

    @Test
    fun initializeSyncsDisabledFlagsWhenFirebaseIsAlreadyInitialized() {
        val backend = FakeTelemetryBackend(availableInitially = true)

        TelemetryManager.initialize(
            backend = backend,
            crashReportsEnabled = false,
            analyticsEnabled = false,
        )

        assertEquals(0, backend.ensureInitializedCalls)
        assertEquals(listOf(false), backend.crashlyticsCollectionCalls)
        assertEquals(listOf(false), backend.analyticsCollectionCalls)
        assertEquals(1, backend.deleteUnsentReportsCalls)
        assertTrue(backend.stringKeys.isEmpty())
        assertTrue(backend.boolKeys.isEmpty())
    }

    @Test
    fun initializeSkipsUnavailableBackendWhenGoogleServicesMissing() {
        val backend = FakeTelemetryBackend(availableInitially = false, canInitialize = false)

        TelemetryManager.initialize(
            backend = backend,
            crashReportsEnabled = true,
            analyticsEnabled = true,
        )

        assertEquals(1, backend.ensureInitializedCalls)
        assertTrue(backend.crashlyticsCollectionCalls.isEmpty())
        assertTrue(backend.analyticsCollectionCalls.isEmpty())
    }

    @Test
    fun runtimeToggleInitializesAndUpdatesCrashReportsAndAnalyticsIndependently() {
        val backend = FakeTelemetryBackend(availableInitially = false, canInitialize = true)

        TelemetryManager.initialize(
            backend = backend,
            crashReportsEnabled = false,
            analyticsEnabled = false,
        )
        assertFalse(backend.isAvailable())
        assertEquals(0, backend.ensureInitializedCalls)

        TelemetryManager.setCrashReportsEnabled(backend, enabled = true)
        assertTrue(backend.isAvailable())
        assertEquals(listOf(true), backend.crashlyticsCollectionCalls)
        assertEquals(BuildConfig.VERSION_NAME, backend.stringKeys["version_name"])
        assertTrue(backend.analyticsCollectionCalls.isEmpty())

        TelemetryManager.setAnalyticsEnabled(backend, enabled = true)
        assertEquals(listOf(true), backend.analyticsCollectionCalls)

        TelemetryManager.setCrashReportsEnabled(backend, enabled = false)
        assertEquals(listOf(true, false), backend.crashlyticsCollectionCalls)
        assertEquals(1, backend.deleteUnsentReportsCalls)
    }

    private class FakeTelemetryBackend(
        availableInitially: Boolean,
        private val canInitialize: Boolean = true,
    ) : TelemetryManager.Backend {
        private var available = availableInitially
        var ensureInitializedCalls = 0
        var deleteUnsentReportsCalls = 0
        val crashlyticsCollectionCalls = mutableListOf<Boolean>()
        val analyticsCollectionCalls = mutableListOf<Boolean>()
        val stringKeys = mutableMapOf<String, String>()
        val boolKeys = mutableMapOf<String, Boolean>()

        override fun isAvailable(): Boolean = available

        override fun ensureInitialized(): Boolean {
            ensureInitializedCalls++
            if (available) return true
            if (!canInitialize) return false
            available = true
            return true
        }

        override fun setCrashlyticsCollectionEnabled(enabled: Boolean) {
            crashlyticsCollectionCalls += enabled
        }

        override fun deleteUnsentCrashReports() {
            deleteUnsentReportsCalls++
        }

        override fun setCrashlyticsCustomKey(
            key: String,
            value: String,
        ) {
            stringKeys[key] = value
        }

        override fun setCrashlyticsCustomKey(
            key: String,
            value: Boolean,
        ) {
            boolKeys[key] = value
        }

        override fun setAnalyticsCollectionEnabled(enabled: Boolean) {
            analyticsCollectionCalls += enabled
        }
    }
}
