package app.akaread

import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.work.WorkManager
import app.akaread.data.backup.BackupCreatorJob
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.preference.PreferenceKeys
import app.akaread.data.preference.PreferenceStore
import app.akaread.data.preference.PreferencesHelper
import app.akaread.data.updater.AppDownloadInstallJob
import app.akaread.data.updater.AppUpdateJob
import app.akaread.extension.ExtensionUpdateJob
import kotlinx.coroutines.CoroutineScope

object Migrations {
    fun upgrade(
        preferences: PreferencesHelper,
        preferenceStore: PreferenceStore,
        scope: CoroutineScope,
    ): Boolean {
        val context = preferences.context
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        preferences.migrateContentRatingPreferences()
        val oldVersion = preferences.lastVersionCode().get()
        if (oldVersion < BuildConfig.VERSION_CODE) {
            prefs.edit {
                remove(AppDownloadInstallJob.NOTIFY_ON_INSTALL_KEY)
            }
            preferences.lastVersionCode().set(BuildConfig.VERSION_CODE)

            if (oldVersion in 1..2) {
                // Cancel stale 0.0.3 WorkManager entries referencing old eu.kanade.tachiyomi.* worker classes
                val wm = WorkManager.getInstance(context)
                wm.cancelAllWork()
                wm.pruneWork()
            }
            if (oldVersion < 4 && preferences.dohProvider() == 9) {
                prefs.edit { remove(PreferenceKeys.dohProvider) }
            }

            if (BuildConfig.INCLUDE_UPDATER) {
                AppUpdateJob.setupTask(context)
            }
            ExtensionUpdateJob.setupTask(context)
            LibraryUpdateJob.setupTask(context)
            BackupCreatorJob.setupTask(context)

            if (oldVersion == 0) {
                return BuildConfig.DEBUG
            }

            return true
        }
        return false
    }
}
