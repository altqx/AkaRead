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

    fun dohCustomUrl(): Preference<String> = preferenceStore.getString(KEY_DOH_CUSTOM_URL, "")

    fun dohCustomBootstrapIps(): Preference<String> = preferenceStore.getString(KEY_DOH_CUSTOM_BOOTSTRAP_IPS, "")

    fun enableEch(): Preference<Boolean> = preferenceStore.getBoolean(KEY_ENABLE_ECH, true)

    fun customDnsHosts(): Preference<String> = preferenceStore.getString(KEY_CUSTOM_DNS_HOSTS, "")

    fun sourceBaseUrlOverrides(): Preference<String> = preferenceStore.getString(KEY_SOURCE_BASE_URL_OVERRIDES, "")

    fun proxyGlobalConfig(): Preference<String> = preferenceStore.getString(KEY_PROXY_GLOBAL_CONFIG, "")

    fun proxySourceOverrides(): Preference<String> = preferenceStore.getString(KEY_PROXY_SOURCE_OVERRIDES, "")

    fun proxyBypassHosts(): Preference<String> = preferenceStore.getString(KEY_PROXY_BYPASS_HOSTS, "")

    fun proxyCredentialsEncrypted(): Preference<String> = preferenceStore.getString(KEY_PROXY_CREDENTIALS_ENC, "")

    fun showCloudflareChallenges(): Preference<Boolean> = preferenceStore.getBoolean(KEY_SHOW_CLOUDFLARE_CHALLENGES, true)

    fun webViewAdBlockEnabled(): Preference<Boolean> = preferenceStore.getBoolean(KEY_WEBVIEW_ADBLOCK_ENABLED, true)

    fun webViewAdBlockListUrls(): Preference<String> = preferenceStore.getString(KEY_WEBVIEW_ADBLOCK_LIST_URLS, "")

    fun webViewAdBlockPausedHosts(): Preference<Set<String>> = preferenceStore.getStringSet(KEY_WEBVIEW_ADBLOCK_PAUSED_HOSTS, emptySet())

    fun defaultUserAgent(defaultValue: String = DEFAULT_USER_AGENT): Preference<String> =
        preferenceStore.getString(KEY_DEFAULT_USER_AGENT, defaultValue)

    fun useFlareSolverr(): Preference<Boolean> = preferenceStore.getBoolean(KEY_USE_FLARE_SOLVERR, false)

    fun flareSolverrUrl(): Preference<String> = preferenceStore.getString(KEY_FLARE_SOLVERR_URL, "")

    companion object {
        const val KEY_VERBOSE_LOGGING = "verbose_logging"
        const val KEY_REDACT_SENSITIVE_HEADERS = "redact_sensitive_headers"
        const val KEY_DOH_PROVIDER = "doh_provider"
        const val KEY_ENABLE_ECH = "pref_enable_ech"
        const val KEY_DEFAULT_USER_AGENT = "default_user_agent"
        const val KEY_SHOW_CLOUDFLARE_CHALLENGES = "pref_show_cloudflare_challenges"
        const val KEY_WEBVIEW_ADBLOCK_ENABLED = "pref_webview_adblock_enabled"
        const val KEY_WEBVIEW_ADBLOCK_LIST_URLS = "pref_webview_adblock_list_urls"
        const val KEY_WEBVIEW_ADBLOCK_PAUSED_HOSTS = "pref_webview_adblock_paused_hosts"
        const val MINIMUM_USER_AGENT_CHROME_MAJOR = 149

        fun resolveDefaultUserAgent(installedMajor: Int?): String {
            val chromeMajor = maxOf(installedMajor ?: MINIMUM_USER_AGENT_CHROME_MAJOR, MINIMUM_USER_AGENT_CHROME_MAJOR)
            return "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/$chromeMajor.0.0.0 Mobile Safari/537.36"
        }

        val DEFAULT_USER_AGENT: String = resolveDefaultUserAgent(null)

        val KEY_USE_FLARE_SOLVERR = Preference.privateKey("use_flaresolverr")
        val KEY_FLARE_SOLVERR_URL = Preference.privateKey("flaresolverr_url")
        val KEY_DOH_CUSTOM_URL = Preference.privateKey("doh_custom_url")
        val KEY_DOH_CUSTOM_BOOTSTRAP_IPS = Preference.privateKey("doh_custom_bootstrap_ips")
        val KEY_CUSTOM_DNS_HOSTS = Preference.privateKey("custom_dns_hosts")
        val KEY_SOURCE_BASE_URL_OVERRIDES = Preference.privateKey("source_base_url_overrides")
        val KEY_PROXY_GLOBAL_CONFIG = Preference.privateKey("proxy_global_config")
        val KEY_PROXY_SOURCE_OVERRIDES = Preference.privateKey("proxy_source_overrides")
        val KEY_PROXY_BYPASS_HOSTS = Preference.privateKey("proxy_bypass_hosts")
        val KEY_PROXY_CREDENTIALS_ENC = Preference.privateKey("proxy_credentials_enc")

        val DEVICE_ONLY_KEYS: Set<String> =
            setOf(
                KEY_USE_FLARE_SOLVERR,
                KEY_FLARE_SOLVERR_URL,
                KEY_CUSTOM_DNS_HOSTS,
                KEY_PROXY_GLOBAL_CONFIG,
                KEY_PROXY_SOURCE_OVERRIDES,
                KEY_PROXY_BYPASS_HOSTS,
                KEY_PROXY_CREDENTIALS_ENC,
            )
    }
}
