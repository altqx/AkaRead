package app.akaread.core.preferences

import app.akaread.data.preference.Preference
import app.akaread.data.preference.PreferenceStore
import dev.zacsweers.metro.Inject

@Inject
class NetworkPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun verboseLogging(defaultValue: Boolean = false): Preference<Boolean> = preferenceStore.getBoolean(KEY_VERBOSE_LOGGING, defaultValue)

    fun redactSensitiveHeaders(): Preference<Boolean> = preferenceStore.getBoolean(KEY_REDACT_SENSITIVE_HEADERS, true)

    fun dohProvider(): Preference<Int> = preferenceStore.getInt(KEY_DOH_PROVIDER, -1)

    fun defaultUserAgent(defaultValue: String = DEFAULT_USER_AGENT): Preference<String> =
        preferenceStore.getString(KEY_DEFAULT_USER_AGENT, defaultValue)

    fun useFlareSolverr(): Preference<Boolean> = preferenceStore.getBoolean(KEY_USE_FLARE_SOLVERR, false)

    fun flareSolverrUrl(): Preference<String> = preferenceStore.getString(KEY_FLARE_SOLVERR_URL, "")

    companion object {
        const val KEY_VERBOSE_LOGGING = "verbose_logging"
        const val KEY_REDACT_SENSITIVE_HEADERS = "redact_sensitive_headers"
        const val KEY_DOH_PROVIDER = "doh_provider"
        const val KEY_DEFAULT_USER_AGENT = "default_user_agent"
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"

        val KEY_USE_FLARE_SOLVERR = Preference.privateKey("use_flaresolverr")
        val KEY_FLARE_SOLVERR_URL = Preference.privateKey("flaresolverr_url")

        val DEVICE_ONLY_KEYS: Set<String> = setOf(KEY_USE_FLARE_SOLVERR, KEY_FLARE_SOLVERR_URL)
    }
}
