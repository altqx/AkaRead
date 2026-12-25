package app.akaread.data.backup

import app.akaread.core.preferences.PreferenceBackupMetadata
import app.akaread.data.preference.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupSystemPreferencesTest {
    @Test
    fun offlineModeIsDeviceOnlyAndExcludedFromBackup() {
        assertEquals("offline_mode", PreferenceKeys.offlineMode)
        assertTrue(PreferenceBackupMetadata.isDeviceOnly(PreferenceKeys.offlineMode))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(PreferenceKeys.offlineMode, includePrivate = true))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.offlineMode))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.offlineMode, includePrivate = true))
    }

    @Test
    fun customThemeColoredAmoledAndLiveUpdatePrefsAreIncludedInBackup() {
        val portableKeys =
            listOf(
                PreferenceKeys.themeColoredAmoled,
                PreferenceKeys.customThemesJson,
                PreferenceKeys.activeLightCustomThemeId,
                PreferenceKeys.activeDarkCustomThemeId,
                PreferenceKeys.liveUpdateNotifications,
            )
        portableKeys.forEach { key ->
            assertFalse("Expected $key not device-only", PreferenceBackupMetadata.isDeviceOnly(key))
            assertTrue("Expected $key included in backup", BackupConst.shouldBackupAppPreference(key, includePrivate = false))
        }
    }
}
