package app.akaread.core.preferences

import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import dev.zacsweers.metro.Inject

@Inject
class BackupPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun backupInterval(): Preference<Int> = preferenceStore.getInt(KEY_BACKUP_INTERVAL, 0)

    fun numberOfBackups(): Preference<Int> = preferenceStore.getInt(KEY_NUMBER_OF_BACKUPS, 2)

    fun backupFlags(): Preference<Int> = preferenceStore.getInt(KEY_BACKUP_FLAGS, DEFAULT_BACKUP_FLAGS)

    companion object {
        const val KEY_BACKUP_INTERVAL = "backup_interval"
        const val KEY_NUMBER_OF_BACKUPS = "backup_slots"
        const val KEY_BACKUP_FLAGS = "backup_flags"
        const val DEFAULT_BACKUP_FLAGS = 0x57F
    }
}
