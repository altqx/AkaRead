package app.akaread.extension.abi

import android.app.Application
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory

interface NetworkDelegate {
    val client: OkHttpClient
    val cookieJar: AndroidCookieJar
    val defaultUserAgent: String
}

/**
 * Runtime bridge supplied once by the host app so the standalone `:extension-abi`
 * module can satisfy compiled third-party extension calls without depending on `:app`.
 */
object ExtensionAbiRuntime {
    @Volatile
    var versionCode: Int = 0
        private set

    @Volatile
    var versionName: String = ""
        private set

    @Volatile
    var supportedImageMimeTypes: List<String> = emptyList()
        private set

    @Volatile
    private var networkProvider: (() -> NetworkDelegate)? = null

    fun networkDelegate(): NetworkDelegate =
        checkNotNull(networkProvider) { "ExtensionAbiRuntime.initialize() must be called before accessing network" }()

    fun initialize(
        application: Application,
        versionCode: Int,
        versionName: String,
        supportedImageMimeTypes: List<String>,
        networkProvider: () -> NetworkDelegate,
        jsonFactory: () -> Json = {
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
        },
    ) {
        this.versionCode = versionCode
        this.versionName = versionName
        this.supportedImageMimeTypes = supportedImageMimeTypes
        this.networkProvider = networkProvider

        Injekt.addSingleton(application)
        Injekt.addSingletonFactory { NetworkHelper(application, networkProvider()) }
        Injekt.addSingletonFactory { JavaScriptEngine(application) }
        Injekt.addSingletonFactory { jsonFactory() }
    }
}
