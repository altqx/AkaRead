package app.akaread.network

import android.content.Context
import android.widget.Toast
import app.akaread.R
import app.akaread.data.preference.PreferencesHelper
import app.akaread.extension.abi.NetworkDelegate
import app.akaread.network.interceptor.WebViewChallengeException
import app.akaread.util.system.launchUI
import app.akaread.util.system.toast

class AppNetworkFactory(
    context: Context,
    preferences: PreferencesHelper,
) : NetworkDelegate by NetworkClientFactory(
        context = context,
        config =
            NetworkConfig(
                verboseLogging = { preferences.verboseLogging().get() },
                redactSensitiveHeaders = { preferences.redactSensitiveHeaders().get() },
                dohProvider = { preferences.dohProvider() },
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
