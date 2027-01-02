package app.akaread.ui.reader.cast

import android.app.Activity
import android.app.Presentation
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class ReaderExternalPresentation(
    activity: Activity,
    display: Display,
    private val stateFlow: StateFlow<CastSessionState>,
    private val pageLoader: suspend (chapterId: Long, pageIndex: Int) -> CastPagePayload?,
) : Presentation(activity, display) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var rootFrame: FrameLayout? = null
    private var imageView: ImageView? = null
    private var currentBitmap: Bitmap? = null
    private var lastLoadedKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val image =
            ImageView(context).apply {
                layoutParams =
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Gravity.CENTER,
                    )
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
            }
        val frame =
            FrameLayout(context).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                addView(image)
            }
        rootFrame = frame
        imageView = image
        setContentView(frame)

        collectJob =
            scope.launch {
                stateFlow.collect { state ->
                    applyState(state)
                }
            }
    }

    private suspend fun applyState(state: CastSessionState) {
        val frame = rootFrame ?: return
        val image = imageView ?: return
        frame.setBackgroundColor(state.config.backgroundColor)
        image.rotation = state.config.orientation.degrees.toFloat()
        image.scaleType =
            when (state.config.fitMode) {
                CastFitMode.FIT_SCREEN -> ImageView.ScaleType.FIT_CENTER
                CastFitMode.FIT_WIDTH -> ImageView.ScaleType.CENTER_CROP
                CastFitMode.FIT_HEIGHT -> ImageView.ScaleType.FIT_CENTER
                CastFitMode.ORIGINAL -> ImageView.ScaleType.CENTER_INSIDE
            }

        if (state.totalPages <= 0 || state.chapterId <= 0L) return
        val pageKey = "${state.chapterId}:${state.pageIndex}"
        if (pageKey == lastLoadedKey) return

        val decoded =
            withContext(Dispatchers.IO) {
                try {
                    val payload = pageLoader(state.chapterId, state.pageIndex) ?: return@withContext null
                    decodeBoundedBitmap(payload.bytes, maxDim = 2560)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Timber.w(t, "Failed to decode cast presentation page")
                    null
                }
            } ?: return

        lastLoadedKey = pageKey
        val previous = currentBitmap
        currentBitmap = decoded
        image.setImageBitmap(decoded)
        if (previous != null && previous !== decoded && !previous.isRecycled) {
            previous.recycle()
        }
    }

    override fun onStop() {
        collectJob?.cancel()
        collectJob = null
        imageView?.setImageDrawable(null)
        currentBitmap?.takeIf { !it.isRecycled }?.recycle()
        currentBitmap = null
        lastLoadedKey = null
        scope.cancel()
        super.onStop()
    }

    private fun decodeBoundedBitmap(
        bytes: ByteArray,
        maxDim: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }
}
