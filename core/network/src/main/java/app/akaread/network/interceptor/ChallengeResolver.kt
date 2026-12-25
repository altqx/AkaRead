package app.akaread.network.interceptor

import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.HttpUrl
import java.io.IOException

interface ChallengeResolver {
    fun resolve(
        url: HttpUrl,
        requestHeaders: Headers,
    ): ChallengeResolution
}

sealed class ChallengeResolution {
    data class Cleared(
        val cookie: Cookie? = null,
        val userAgent: String? = null,
    ) : ChallengeResolution()

    data object Interactive : ChallengeResolution()

    data object CanceledByUser : ChallengeResolution()

    data class Failed(
        val cause: Throwable? = null,
    ) : ChallengeResolution()
}

open class CloudflareBypassException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

class WebViewChallengeException(
    message: String,
    val code: Code = Code.OTHER,
    cause: Throwable? = null,
) : CloudflareBypassException(message, cause) {
    enum class Code {
        WEBVIEW_REQUIRED,
        WEBVIEW_OUTDATED,
        OTHER,
    }
}
