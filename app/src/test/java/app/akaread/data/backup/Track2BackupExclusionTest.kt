package app.akaread.data.backup

import app.akaread.core.preferences.StoragePreferences
import app.akaread.data.preference.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Track2BackupExclusionTest {
    @Test
    fun offlineModeKeyParityAndDownloadIndexMigrationExclusion() {
        assertEquals(PreferenceKeys.offlineMode, StoragePreferences.KEY_OFFLINE_MODE)
        assertTrue(BackupConst.isAppState(PreferenceKeys.downloadIndexMigrated))
        assertFalse(BackupConst.shouldBackupAppPreference(PreferenceKeys.downloadIndexMigrated, includePrivate = true))
    }
}
