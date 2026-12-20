package app.akaread.core.preferences

import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import dev.zacsweers.metro.Inject

@Inject
class SecurityPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun crashReportsEnabled(): Preference<Boolean> = preferenceStore.getBoolean(KEY_CRASH_REPORTS_ENABLED, true)

    fun analyticsEnabled(): Preference<Boolean> = preferenceStore.getBoolean(KEY_ANALYTICS_ENABLED, true)

    fun incognitoMode(): Preference<Boolean> = preferenceStore.getBoolean(KEY_INCOGNITO_MODE, false)

    fun incognitoExtensions(): Preference<Set<String>> = preferenceStore.getStringSet(KEY_INCOGNITO_EXTENSIONS, emptySet())

    fun lockAfter(): Preference<Int> = preferenceStore.getInt(KEY_LOCK_AFTER, 0)

    fun useAuthenticator(): Preference<Boolean> = preferenceStore.getBoolean(KEY_USE_AUTHENTICATOR, false)

    companion object {
        const val KEY_CRASH_REPORTS_ENABLED = "acra.enable"
        const val KEY_ANALYTICS_ENABLED = "enable_analytics"
        const val KEY_INCOGNITO_MODE = "incognito_mode"
        const val KEY_INCOGNITO_EXTENSIONS = "incognito_extensions"
        const val KEY_LOCK_AFTER = "lock_after"
        const val KEY_USE_AUTHENTICATOR = "use_biometrics"
    }
}
