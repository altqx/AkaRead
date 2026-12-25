package app.akaread.network

import android.content.Context
import android.content.res.Configuration
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import app.akaread.R
import app.akaread.core.preferences.NetworkPreferences
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.abi.NetworkDelegate
import app.akaread.network.dns.CustomHostsParser
import app.akaread.network.dns.CustomHostsTable
import app.akaread.network.interceptor.CloudflareChallengeQueue
import app.akaread.network.interceptor.WebViewChallengeException
import app.akaread.network.proxy.LocalProxyRelay
import app.akaread.network.proxy.ProxyRuleResolver
import app.akaread.util.system.launchUI
import app.akaread.util.system.toast
import java.util.concurrent.atomic.AtomicReference

class CustomHostsStateHolder(
    private val networkPreferences: NetworkPreferences,
) {
    private val tableRef = AtomicReference(CustomHostsParser.parse(networkPreferences.customDnsHosts().get()).table)

    fun currentTable(): CustomHostsTable = tableRef.get()

    fun refresh() {
        tableRef.set(CustomHostsParser.parse(networkPreferences.customDnsHosts().get()).table)
    }
}

class AppNetworkFactory(
    context: Context,
    preferences: PreferencesHelper,
    networkPreferences: NetworkPreferences,
    customHostsStateHolder: CustomHostsStateHolder,
    sourceUrlOverrideRegistry: SourceUrlOverrideRegistry,
    proxyRuleResolver: ProxyRuleResolver,
    localProxyRelay: LocalProxyRelay,
    challengeQueue: CloudflareChallengeQueue,
) : NetworkDelegate by NetworkClientFactory(
        context = context,
        config =
            NetworkConfig(
                verboseLogging = { preferences.verboseLogging().get() },
                redactSensitiveHeaders = { preferences.redactSensitiveHeaders().get() },
                dohConfig = {
                    DohConfig(
                        providerId = preferences.dohProvider(),
                        customUrl = networkPreferences.dohCustomUrl().get(),
                        customBootstrapIps = networkPreferences.dohCustomBootstrapIps().get(),
                        enableEch = networkPreferences.enableEch().get(),
                    )
                },
                customHostsProvider = customHostsStateHolder::currentTable,
                sourceUrlOverrideRegistry = sourceUrlOverrideRegistry,
                proxyRuleResolver = proxyRuleResolver,
                localProxyRelay = localProxyRelay,
                defaultUserAgent = {
                    preferences
                        .defaultUserAgent()
                        .get()
                        .ifBlank { preferences.defaultUserAgent().defaultValue }
                },
                flareSolverrConfig = {
                    FlareSolverrConfig(
                        enabled = preferences.useFlareSolverr(),
                        url = preferences.flareSolverrUrl(),
                    )
                },
                forceBypassCloudflare = { preferences.forceBypassCloudflare() },
                challengeQueue = challengeQueue,
                isNightMode = {
                    when (AppCompatDelegate.getDefaultNightMode()) {
                        AppCompatDelegate.MODE_NIGHT_YES -> true
                        AppCompatDelegate.MODE_NIGHT_NO -> false
                        else ->
                            (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                                Configuration.UI_MODE_NIGHT_YES
                    }
                },
                cloudflareFailureMessage = context.getString(R.string.failed_to_bypass_cloudflare),
                onChallengeWarning = { error ->
                    val message =
                        when (error.code) {
                            WebViewChallengeException.Code.WEBVIEW_REQUIRED -> R.string.webview_is_required
                            WebViewChallengeException.Code.WEBVIEW_OUTDATED -> R.string.please_update_webview
                            WebViewChallengeException.Code.OTHER -> null
                        }
                    if (message != null) {
                        launchUI {
                            context.toast(message, Toast.LENGTH_LONG)
                        }
                    }
                },
            ),
    )
