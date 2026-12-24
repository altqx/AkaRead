package app.akaread.data.sync

import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

data class WebDavConfig(
    val baseUrl: String,
    val username: String = "",
    val password: String = "",
    val remotePath: String = DEFAULT_REMOTE_FILENAME,
) {
    companion object {
        const val DEFAULT_REMOTE_FILENAME = "akaread-sync.akabk"
    }
}

sealed interface WebDavFetchResult {
    data class Found(
        val bytes: ByteArray,
        val etag: String?,
    ) : WebDavFetchResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Found) return false
            return bytes.contentEquals(other.bytes) && etag == other.etag
        }

        override fun hashCode(): Int = 31 * bytes.contentHashCode() + (etag?.hashCode() ?: 0)
    }

    data class NotModified(
        val etag: String?,
    ) : WebDavFetchResult

    data object NotFound : WebDavFetchResult
}

sealed interface WebDavUploadResult {
    data class Success(
        val etag: String?,
    ) : WebDavUploadResult

    data class Conflict(
        val serverEtag: String?,
        val statusCode: Int,
    ) : WebDavUploadResult
}

class WebDavSyncService(
    baseClient: OkHttpClient,
) {
    private val client: OkHttpClient =
        baseClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    fun headEtag(config: WebDavConfig): String? {
        val request =
            requestBuilder(config)
                .head()
                .build()
        return client.newCall(request).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            when {
                response.code == 404 -> null
                response.isSuccessful -> response.header("ETag")
                else -> throw IOException("WebDAV HEAD failed with HTTP ${response.code}")
            }
        }
    }

    fun fetch(
        config: WebDavConfig,
        ifNoneMatch: String? = null,
    ): WebDavFetchResult {
        val builder = requestBuilder(config).get()
        if (!ifNoneMatch.isNullOrBlank()) {
            builder.header("If-None-Match", ifNoneMatch)
        }
        return client.newCall(builder.build()).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            when {
                response.code == 404 -> WebDavFetchResult.NotFound
                response.code == 304 -> WebDavFetchResult.NotModified(response.header("ETag") ?: ifNoneMatch)
                response.isSuccessful -> {
                    val bytes = response.body?.bytes() ?: byteArrayOf()
                    WebDavFetchResult.Found(bytes = bytes, etag = response.header("ETag"))
                }
                else -> throw IOException("WebDAV GET failed with HTTP ${response.code}")
            }
        }
    }

    fun upload(
        config: WebDavConfig,
        payload: ByteArray,
        expectedEtag: String? = null,
    ): WebDavUploadResult {
        val builder =
            requestBuilder(config)
                .put(payload.toRequestBody(MEDIA_TYPE_OCTET_STREAM))
        if (expectedEtag.isNullOrBlank()) {
            builder.header("If-None-Match", "*")
        } else {
            builder.header("If-Match", expectedEtag)
        }
        return client.newCall(builder.build()).execute().use { response ->
            rejectRedirects(response.code, response.header("Location"))
            when {
                response.isSuccessful -> WebDavUploadResult.Success(response.header("ETag"))
                response.code == 412 || response.code == 409 -> {
                    WebDavUploadResult.Conflict(
                        serverEtag = response.header("ETag"),
                        statusCode = response.code,
                    )
                }
                else -> throw IOException("WebDAV PUT failed with HTTP ${response.code}")
            }
        }
    }

    private fun requestBuilder(config: WebDavConfig): Request.Builder {
        val url = resolveRemoteUrl(config.baseUrl, config.remotePath)
        val builder = Request.Builder().url(url)
        if (config.username.isNotBlank() || config.password.isNotBlank()) {
            builder.header("Authorization", Credentials.basic(config.username, config.password))
        }
        return builder
    }

    private fun resolveRemoteUrl(
        baseUrl: String,
        remotePath: String,
    ): HttpUrl {
        val base = baseUrl.trim().trimEnd('/').toHttpUrl()
        val segments = remotePath.trim().split('/').filter { it.isNotBlank() }
        return base
            .newBuilder()
            .apply { segments.forEach { addPathSegment(it) } }
            .build()
    }

    private fun rejectRedirects(
        statusCode: Int,
        location: String?,
    ) {
        if (statusCode in 300..399 && statusCode != 304) {
            throw SyncRedirectRejectedException(statusCode, location)
        }
    }

    companion object {
        private val MEDIA_TYPE_OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}
