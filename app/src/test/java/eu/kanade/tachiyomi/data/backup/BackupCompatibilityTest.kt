package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import eu.kanade.tachiyomi.data.database.models.TrackImpl
import eu.kanade.tachiyomi.data.preference.Preference
import eu.kanade.tachiyomi.data.preference.PreferenceKeys
import eu.kanade.tachiyomi.data.track.TrackPreferences
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCompatibilityTest {
    @Test
    fun defaultBackupIncludesRepositoriesAndExcludesPrivatePreferences() {
        assertEquals(0, BackupConst.BACKUP_ALL and BackupConst.BACKUP_PRIVATE_PREFS)
        assertEquals(BackupConst.BACKUP_EXTENSION_REPOS, BackupConst.BACKUP_ALL and BackupConst.BACKUP_EXTENSION_REPOS)
        assertTrue(Preference.isPrivate(TrackPreferences.trackUsername(1)))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.flareSolverrUrl))
        assertFalse(BackupConst.isAppPreference(PreferenceKeys.useFlareSolverr))
        assertTrue(BackupConst.isAppPreference(PreferenceKeys.dohProvider))
    }

    @Test
    fun preservesMetadataAndPrivateTrackingWithoutALibraryId() {
        val track =
            TrackImpl().apply {
                title = "Amber"
                media_id = 4_000_000_000L
                private = true
                score = 8f
            }
        val original =
            BackupManga(
                source = 9123L,
                url = "/amber",
                tracking = listOf(BackupTracking.copyFrom(track)),
                excludedScanlators = listOf("Group A"),
                memo = """{"key":"value"}""",
            )
        val restored = ProtoBuf.decodeFromByteArray<BackupManga>(ProtoBuf.encodeToByteArray(original))

        assertEquals(original, restored)
        val entry = restored.tracking.single().getTrackingImpl()
        assertTrue(entry.private)
        assertEquals(track.media_id, entry.media_id)
        assertEquals(8f, entry.score)
        assertEquals(0L, entry.library_id)
    }
}
