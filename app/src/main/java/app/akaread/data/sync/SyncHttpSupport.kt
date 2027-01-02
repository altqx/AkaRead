package app.akaread.data.sync

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

internal object SyncHttpSupport {
    fun nonRedirectingClient(baseClient: OkHttpClient): OkHttpClient =
        baseClient
            .newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    fun buildEndpoint(
        baseUrl: String,
        vararg segments: String,
    ): HttpUrl =
        baseUrl
            .trim()
            .trimEnd('/')
            .toHttpUrl()
            .newBuilder()
            .apply { segments.forEach { addPathSegment(it) } }
            .build()

    fun rejectRedirects(
        statusCode: Int,
        location: String?,
    ) {
        if (statusCode in 300..399) {
            throw SyncRedirectRejectedException(statusCode, location)
        }
    }
}
