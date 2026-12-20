package eu.kanade.tachiyomi.network

import android.content.Context
import app.akaread.extension.abi.ExtensionAbiRuntime
import app.akaread.extension.abi.NetworkDelegate
import okhttp3.OkHttpClient

class NetworkHelper(
    val context: Context,
    private val delegate: NetworkDelegate,
) {
    constructor(context: Context) : this(context, ExtensionAbiRuntime.networkDelegate())

    val cookieJar: AndroidCookieJar
        get() = delegate.cookieJar

    val client: OkHttpClient
        get() = delegate.client

    /**
     * @deprecated The regular client handles Cloudflare by default since extensions-lib 1.5
     */
    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient
        get() = client

    val defaultUserAgent: String
        get() = delegate.defaultUserAgent

    fun defaultUserAgentProvider(): String = defaultUserAgent

    companion object {
        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/149.0.0.0 Mobile Safari/537.36"
    }
}
