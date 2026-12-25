package app.akaread.data.backup

import app.akaread.core.preferences.PreferenceBackupMetadata
import app.akaread.core.preferences.StoragePreferences
import app.akaread.data.preference.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Track2BackupExclusionTest {
    @Test
    fun offlineModeAndDownloadIndexMigrationFlagAreExcludedFromBackup() {
        assertEquals("offline_mode", PreferenceKeys.offlineMode)
        assertEquals(PreferenceKeys.offlineMode, StoragePreferences.KEY_OFFLINE_MODE)

        assertTrue(PreferenceBackupMetadata.isDeviceOnly(PreferenceKeys.offlineMode))
        assertTrue(PreferenceBackupMetadata.isExcludedFromBackup(PreferenceKeys.offlineMode, includePrivate = true))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.offlineMode, includePrivate = true))

        assertTrue(BackupConst.isAppState(PreferenceKeys.downloadIndexMigrated))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.downloadIndexMigrated, includePrivate = true))
    }
}
