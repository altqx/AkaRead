package eu.kanade.tachiyomi.network

import okhttp3.MediaType
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.io.IOException

class ProgressResponseBody
    @JvmOverloads
    constructor(
        private val responseBody: ResponseBody,
        private val progressListener: ProgressListener,
        private val existingSize: Long = 0L,
    ) : ResponseBody() {
        private val bufferedSource: BufferedSource by lazy {
            source(responseBody.source()).buffer()
        }

        override fun contentType(): MediaType? = responseBody.contentType()

        override fun contentLength(): Long = responseBody.contentLength()

        override fun source(): BufferedSource = bufferedSource

        private fun source(source: Source): Source {
            return object : ForwardingSource(source) {
                var totalBytesRead = existingSize

                @Throws(IOException::class)
                override fun read(
                    sink: Buffer,
                    byteCount: Long,
                ): Long {
                    val bytesRead = super.read(sink, byteCount)
                    if (bytesRead != -1L) totalBytesRead += bytesRead
                    val length = responseBody.contentLength()
                    val totalLength = if (length == -1L) -1L else length + existingSize
                    progressListener.update(totalBytesRead, totalLength, bytesRead == -1L)
                    return bytesRead
                }
            }
        }
    }
