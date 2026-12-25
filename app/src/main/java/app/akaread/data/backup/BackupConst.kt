package app.akaread.data.backup

import app.akaread.core.preferences.PreferenceBackupMetadata
import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceKeys
import app.akaread.BuildConfig.APPLICATION_ID as ID

object BackupConst {
    private const val NAME = "BackupRestorer"
    const val EXTRA_URI = "$ID.$NAME.EXTRA_URI"

    // Filter options
    const val BACKUP_CATEGORY = 0x1
    const val BACKUP_CATEGORY_MASK = 0x1
    const val BACKUP_CHAPTER = 0x2
    const val BACKUP_CHAPTER_MASK = 0x2
    const val BACKUP_HISTORY = 0x4
    const val BACKUP_HISTORY_MASK = 0x4
    const val BACKUP_TRACK = 0x8
    const val BACKUP_TRACK_MASK = 0x8
    const val BACKUP_APP_PREFS = 0x10
    const val BACKUP_APP_PREFS_MASK = 0x10
    const val BACKUP_SOURCE_PREFS = 0x20
    const val BACKUP_SOURCE_PREFS_MASK = 0x20
    const val BACKUP_CUSTOM_INFO = 0x40
    const val BACKUP_CUSTOM_INFO_MASK = 0x40
    const val BACKUP_READ_MANGA = 0x80
    const val BACKUP_READ_MANGA_MASK = 0x80
    const val BACKUP_EXTENSION_REPOS = 0x100
    const val BACKUP_EXTENSION_REPOS_MASK = 0x100
    const val BACKUP_PRIVATE_PREFS = 0x200
    const val BACKUP_PRIVATE_PREFS_MASK = 0x200
    const val BACKUP_LIBRARY = 0x400
    const val BACKUP_LIBRARY_MASK = 0x400

    const val BACKUP_ALL = 0x57F

    // Restore options
    const val RESTORE_LIBRARY = 0x1
    const val RESTORE_LIBRARY_MASK = 0x1
    const val RESTORE_CATEGORY = 0x2
    const val RESTORE_CATEGORY_MASK = 0x2
    const val RESTORE_APP_PREFS = 0x4
    const val RESTORE_APP_PREFS_MASK = 0x4
    const val RESTORE_EXTENSION_REPOS = 0x8
    const val RESTORE_EXTENSION_REPOS_MASK = 0x8
    const val RESTORE_SOURCE_PREFS = 0x10
    const val RESTORE_SOURCE_PREFS_MASK = 0x10

    const val RESTORE_ALL = 0x1F

    fun isAppState(key: String): Boolean = key in APP_STATE_PREFERENCE_KEYS || key.startsWith(APP_STATE_PREFIX)

    fun isPrivatePreference(key: String): Boolean = Preference.isPrivate(key) || key in PRIVATE_PREFERENCE_KEYS

    fun isAppPreference(key: String): Boolean =
        key !in EXTENSION_REPO_PREFERENCE_KEYS &&
            key !in DEVICE_ONLY_PREFERENCE_KEYS &&
            !isAppState(key)

    fun shouldBackupAppPreference(
        key: String,
        includePrivate: Boolean,
    ): Boolean = isAppPreference(key) && (includePrivate || !isPrivatePreference(key))

    private const val APP_STATE_PREFIX = "__APP_STATE_"

    private val DEVICE_ONLY_PREFERENCE_KEYS =
        PreferenceBackupMetadata.deviceOnlyKeys +
            setOf(
                PreferenceKeys.backupDirectory,
                PreferenceKeys.downloadsDirectory,
                PreferenceKeys.deniedA11FilePermission,
                PreferenceKeys.syncDeviceId,
                PreferenceKeys.readerFoldablePostures,
                PreferenceKeys.offlineMode,
            )

    private val PRIVATE_PREFERENCE_KEYS =
        setOf(
            PreferenceKeys.browseSearchHistory,
            PreferenceKeys.librarySearchSuggestion,
            "pref_self_hosted_servers",
        )

    private val APP_STATE_PREFERENCE_KEYS =
        PreferenceBackupMetadata.appStateKeys +
            setOf(
                PreferenceKeys.lastAutoBackupTimestamp,
                PreferenceKeys.lastSeenUpdatesTimestamp,
                PreferenceKeys.unseenUpdatesCount,
                PreferenceKeys.lastUsedCatalogueSource,
                PreferenceKeys.lastUsedCategory,
                PreferenceKeys.lastUsedCategoryAtTop,
                PreferenceKeys.lastUnlock,
                PreferenceKeys.trackingsToAddOnline,
                PreferenceKeys.skipUpdateVersion,
                "library_unseen_updates_count",
                "library_update_last_timestamp",
                "last_library_suggestion",
                "last_used_source",
                "last_used_sources",
                "last_version_code",
                PreferenceKeys.shownOnboardingFlow,
                PreferenceKeys.syncYomiCursor,
                PreferenceKeys.webDavLastEtag,
            )

    val EXTENSION_REPO_PREFERENCE_KEYS = setOf("extension_repos", "extension_repo_metadata")
}
