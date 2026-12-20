package app.akaread.network.interceptor

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Catches uncaught exceptions from later interceptors and rethrows as an [IOException]
 * to keep OkHttp calls from terminating with unexpected failures.
 */
class UncaughtExceptionInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response =
        try {
            chain.proceed(chain.request())
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            val message = e.message?.takeIf { it.isNotBlank() }
            if (message != null) {
                throw IOException(message, e)
            } else {
                throw IOException(e)
            }
        }
}
