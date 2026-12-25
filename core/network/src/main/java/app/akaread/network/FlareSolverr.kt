package app.akaread.network

import app.akaread.network.interceptor.webViewOrigin
import eu.kanade.tachiyomi.network.jsonMime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

data class FlareSolverrConfig(
    val enabled: Boolean,
    val url: String,
) {
    fun endpoint(): HttpUrl? = if (enabled) FlareSolverr.endpoint(url) else null
}

class FlareSolverr(
    dohConfig: DohConfig,
) {
    constructor(dohProvider: Int) : this(DohConfig(providerId = dohProvider))

    private val client =
        OkHttpClient
            .Builder()
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(10.seconds)
            .readTimeout(65.seconds)
            .callTimeout(65.seconds)
            .withDoh(
                config = dohConfig,
                connectTimeoutMillis = 10_000L,
                readTimeoutMillis = 65_000L,
                writeTimeoutMillis = 10_000L,
                callTimeoutMillis = 65_000L,
            ).build()

    fun solve(
        endpoint: HttpUrl,
        site: HttpUrl,
    ): Clearance? =
        try {
            client.newCall(request(endpoint, site)).execute().use { response ->
                if (!response.isSuccessful) return null
                val source = response.body.source()
                if (source.request(MAX_RESPONSE_BYTES)) return null
                parseClearance(site, source.readUtf8())
            }
        } catch (_: IOException) {
            null
        }

    companion object {
        private const val MAX_RESPONSE_BYTES = 256 * 1024L
        private val json = Json { ignoreUnknownKeys = true }

        fun endpoint(value: String): HttpUrl? {
            val address = value.trim()
            if (address.isEmpty() || address.any { it.isWhitespace() || it == '\\' }) return null
            val explicitScheme = "://" in address
            val url = (if (explicitScheme) address else "https://$address").toHttpUrlOrNull() ?: return null
            if (!explicitScheme && '.' !in url.host && ':' !in url.host && url.host != "localhost") return null
            if (url.username.isNotEmpty() || url.password.isNotEmpty() || url.query != null || url.fragment != null) return null
            val path = url.encodedPath.trimEnd('/')
            return url.newBuilder().encodedPath(if (path.endsWith("/v1")) path else "$path/v1").build()
        }

        fun request(
            endpoint: HttpUrl,
            site: HttpUrl,
        ): Request {
            val body =
                buildJsonObject {
                    put("cmd", "request.get")
                    put("url", site.webViewOrigin() + "/")
                    put("returnOnlyCookies", true)
                    put("maxTimeout", 60_000)
                }
            return Request
                .Builder()
                .url(endpoint)
                .post(body.toString().toRequestBody(jsonMime))
                .build()
        }

        fun parseClearance(
            site: HttpUrl,
            body: String,
        ): Clearance? {
            val result =
                try {
                    json.decodeFromString<Result>(body)
                } catch (_: IllegalArgumentException) {
                    return null
                }
            val solution = result.solution ?: return null
            if (result.status != "ok" || solution.status !in 200..299) return null
            if (solution.url.toHttpUrlOrNull()?.webViewOrigin() != site.webViewOrigin()) return null
            if (solution.userAgent.isBlank() || solution.userAgent.any { it !in ' '..'~' }) return null

            val clearance = solution.cookies.firstOrNull { it.name == "cf_clearance" } ?: return null
            if (clearance.path != "/" || !clearance.matchesHost(site)) return null
            if (clearance.value.isBlank() || clearance.value.any { it !in '!'..'~' || it in ";,\"\\" }) return null
            if (clearance.secure && !site.isHttps) return null
            val cookie =
                Cookie
                    .Builder()
                    .name(clearance.name)
                    .value(clearance.value)
                    .hostOnlyDomain(site.host)
                    .httpOnly()
                    .apply { if (site.isHttps) secure() }
                    .build()
            return Clearance(cookie, solution.userAgent)
        }
    }

    class Clearance(
        val cookie: Cookie,
        val userAgent: String,
    )

    @Serializable
    private class Result(
        val status: String,
        val solution: Solution? = null,
    )

    @Serializable
    private class Solution(
        val url: String,
        val userAgent: String,
        val status: Int,
        val cookies: List<SolverCookie>,
    )

    @Serializable
    private class SolverCookie(
        val name: String,
        val value: String,
        val domain: String,
        val path: String = "/",
        val secure: Boolean = false,
    ) {
        fun matchesHost(site: HttpUrl): Boolean {
            val host = domain.removePrefix(".")
            if (site.host.equals(host, ignoreCase = true)) return true
            return domain.startsWith('.') && '.' in host && site.host.endsWith(domain, ignoreCase = true)
        }
    }
}
