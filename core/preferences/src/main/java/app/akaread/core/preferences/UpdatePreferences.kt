package app.akaread.core.preferences

import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import dev.zacsweers.metro.Inject

@Inject
class UpdatePreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun appShouldAutoUpdate(): Preference<Int> = preferenceStore.getInt(KEY_SHOULD_AUTO_UPDATE, AUTO_UPDATE_ONLY_ON_UNMETERED)

    fun skippedAppUpdateVersion(): Preference<String> = preferenceStore.getString(KEY_SKIPPED_APP_UPDATE_VERSION, "")

    fun autoUpdateExtensions(): Preference<Int> = preferenceStore.getInt(KEY_AUTO_UPDATE_EXTENSIONS, AUTO_UPDATE_ONLY_ON_UNMETERED)

    fun lastExtCheck(): Preference<Long> = preferenceStore.getLong(KEY_LAST_EXT_CHECK, 0L)

    companion object {
        const val KEY_SHOULD_AUTO_UPDATE = "should_auto_update"
        const val KEY_SKIPPED_APP_UPDATE_VERSION = "pref_skip_update_version"
        const val KEY_AUTO_UPDATE_EXTENSIONS = "auto_update_extensions"
        const val KEY_LAST_EXT_CHECK = "last_ext_check"

        const val AUTO_UPDATE_ALWAYS = 0
        const val AUTO_UPDATE_ONLY_ON_UNMETERED = 1
        const val AUTO_UPDATE_NEVER = 2

        val APP_STATE_KEYS: Set<String> = setOf(KEY_SKIPPED_APP_UPDATE_VERSION)
    }
}
