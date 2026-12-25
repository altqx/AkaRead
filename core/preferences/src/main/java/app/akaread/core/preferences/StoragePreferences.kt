package app.akaread.core.preferences

import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import dev.zacsweers.metro.Inject

@Inject
class StoragePreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun baseStorageDirectory(): Preference<String> = preferenceStore.getString(KEY_BASE_STORAGE_DIRECTORY, "")

    fun backupsDirectory(): Preference<String> = preferenceStore.getString(KEY_BACKUPS_DIRECTORY, "")

    fun autoClearChapterCache(): Preference<Boolean> = preferenceStore.getBoolean(KEY_AUTO_CLEAR_CHAPTER_CACHE, false)

    fun saveComicInfo(): Preference<Boolean> = preferenceStore.getBoolean(KEY_SAVE_COMIC_INFO, true)

    fun downloadOnlyOverWifi(): Preference<Boolean> = preferenceStore.getBoolean(KEY_DOWNLOAD_ONLY_OVER_WIFI, true)

    fun offlineMode(): Preference<Boolean> = preferenceStore.getBoolean(KEY_OFFLINE_MODE, false)

    companion object {
        const val KEY_BASE_STORAGE_DIRECTORY = "pref_storage_location"
        const val KEY_BACKUPS_DIRECTORY = "pref_backups_location"
        const val KEY_AUTO_CLEAR_CHAPTER_CACHE = "auto_clear_chapter_cache"
        const val KEY_SAVE_COMIC_INFO = "save_comic_info"
        const val KEY_DOWNLOAD_ONLY_OVER_WIFI = "pref_download_only_over_wifi_key"
        const val KEY_OFFLINE_MODE = "offline_mode"

        val DEVICE_ONLY_KEYS: Set<String> = setOf(KEY_BASE_STORAGE_DIRECTORY, KEY_BACKUPS_DIRECTORY, KEY_OFFLINE_MODE)
    }
}
