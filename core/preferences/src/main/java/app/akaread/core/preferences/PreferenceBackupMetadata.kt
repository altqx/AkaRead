package app.akaread.core.preferences

import app.akaread.data.preference.Preference

/**
 * Aggregates backup classification metadata co-located with `:core:preferences` slices.
 */
object PreferenceBackupMetadata {
    val deviceOnlyKeys: Set<String> =
        NetworkPreferences.DEVICE_ONLY_KEYS +
            StoragePreferences.DEVICE_ONLY_KEYS

    val appStateKeys: Set<String> = UpdatePreferences.APP_STATE_KEYS

    fun isDeviceOnly(key: String): Boolean = key in deviceOnlyKeys

    fun isAppState(key: String): Boolean = key in appStateKeys

    fun isExcludedFromBackup(
        key: String,
        includePrivate: Boolean = false,
    ): Boolean = (!includePrivate && Preference.isPrivate(key)) || isDeviceOnly(key) || isAppState(key)
}
