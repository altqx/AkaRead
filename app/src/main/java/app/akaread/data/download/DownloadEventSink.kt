package app.akaread.data.download

import android.content.Intent
import app.akaread.data.download.model.Download

/**
 * Receives lifecycle and progress callbacks from [Downloader].
 */
interface DownloadEventSink {
    fun onProgressChange(download: Download)

    fun onError(
        error: String? = null,
        chapter: String? = null,
        mangaTitle: String? = null,
        customIntent: Intent? = null,
    )

    fun onWarning(reason: String)

    fun onDownloadPaused()

    fun onDownloadCompleted(download: Download) {}

    fun onQueueEmpty()

    fun dismiss()
}
