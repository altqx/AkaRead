package app.akaread.extension.abi

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.BinaryFormat
import kotlinx.serialization.StringFormat
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.get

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
    var maxContentRating: () -> SManga.ContentRating = { SManga.ContentRating.Adults }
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
        maxContentRating: () -> SManga.ContentRating,
        networkProvider: () -> NetworkDelegate,
        jsonFactory: () -> Json = {
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
            }
        },
        binaryFormatFactory: (() -> BinaryFormat)? = null,
    ) {
        this.versionCode = versionCode
        this.versionName = versionName
        this.supportedImageMimeTypes = supportedImageMimeTypes
        this.maxContentRating = maxContentRating
        this.networkProvider = networkProvider

        Injekt.addSingleton(application)
        Injekt.addSingleton<Context>(application)
        Injekt.addSingletonFactory { NetworkHelper(application, networkProvider()) }
        Injekt.addSingletonFactory { JavaScriptEngine(application) }
        Injekt.addSingletonFactory { jsonFactory() }
        Injekt.addSingletonFactory<StringFormat> { Injekt.get<Json>() }
        binaryFormatFactory?.let { factory ->
            Injekt.addSingletonFactory<BinaryFormat> { factory() }
        }
    }
}
