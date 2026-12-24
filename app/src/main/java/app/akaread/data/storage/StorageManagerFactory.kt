package app.akaread.data.storage

import android.content.Context
import app.akaread.core.preferences.StoragePreferences
import app.akaread.data.preference.PreferencesHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

fun StorageManager(
    context: Context,
    preferences: PreferencesHelper,
    storagePreferences: StoragePreferences? = null,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
): StorageManager {
    val backupsPref = storagePreferences?.backupsDirectory()
    return StorageManager(
        context = context,
        baseStorageDirProvider = { preferences.baseStorageDirectory().get() },
        baseStorageDirChanges = preferences.baseStorageDirectory().asFlow(),
        legacyDownloadsDirProvider = { preferences.downloadsDirectory().get() },
        legacyBackupsDirProvider = { preferences.backupsDirectory().get() },
        scope = scope,
        backupsDirProvider = { backupsPref?.get() ?: preferences.separateBackupsDirectory().get() },
        backupsDirChanges = backupsPref?.changes() ?: preferences.separateBackupsDirectory().asFlow(),
    )
}
