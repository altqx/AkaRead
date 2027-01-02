package app.akaread.ui.reader.viewer.webtoon

import android.annotation.SuppressLint
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.FrameLayout.LayoutParams
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.google.android.material.progressindicator.CircularProgressIndicator
import app.akaread.databinding.ReaderErrorBinding
import eu.kanade.tachiyomi.source.model.Page
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.viewer.ReaderErrorView
import app.akaread.ui.reader.viewer.ReaderPageImageView
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.dpToPx
import app.akaread.util.system.launchIO
import app.akaread.util.system.withIOContext
import app.akaread.util.system.withUIContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Holder of the webtoon reader for a single page of a chapter.
 *
 * @param frame the root view for this holder.
 * @param viewer the webtoon viewer.
 * @constructor creates a new webtoon holder.
 */
class WebtoonPageHolder(
    private val frame: ReaderPageImageView,
    viewer: WebtoonViewer,
) : WebtoonBaseHolder(frame, viewer) {
    /**
     * Loading progress bar to indicate the current progress.
     */
    private val progressBar = createProgressBar()

    /**
     * Progress bar container. Needed to keep a minimum height size of the holder, otherwise the
     * adapter would create more views to fill the screen, which is not wanted.
     */
    private lateinit var progressContainer: ViewGroup

    /**
     * Error layout to show when the image fails to load.
     */
    private var errorLayout: ReaderErrorView? = null

    /**
     * Getter to retrieve the height of the recycler view.
     */
    private val parentHeight
        get() = viewer.recycler.height

    /**
     * Page of a chapter.
     */
    private var page: ReaderPage? = null

    private var scope: CoroutineScope? = null

    /**
     * Job for loading the page.
     */
    private var loadJob: Job? = null

    /**
     * Job for progress changes of the page.
     */
    private var progressJob: Job? = null

    private var reloadJob: Job? = null

    private var activeStandardStreamToken: Any? = null

    private var needsReloadOnAttach: Boolean = false

    internal var isImageDecoded: Boolean = false
        private set

    init {
        refreshLayoutParams()
        frame.setBackgroundColor(Color.BLACK)
        frame.pageColorFilter = viewer.pageColorFilter

        frame.onImageLoaded = { onImageDecoded() }
        frame.onImageLoadError = { onImageDecodeError() }
        frame.onScaleChanged = { viewer.activity.hideMenu() }
        frame.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    if (needsReloadOnAttach && page != null && loadJob?.isActive != true) {
                        needsReloadOnAttach = false
                        launchLoadJob()
                    }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    if (page != null && (!isImageDecoded || activeStandardStreamToken != null)) {
                        needsReloadOnAttach = true
                    }
                    cancelScope()
                }
            },
        )
    }

    /**
     * Binds the given [page] with this view holder, subscribing to its state.
     */
    fun bind(page: ReaderPage) {
        this.page = page
        isImageDecoded = false
        needsReloadOnAttach = false
        cancelReloadJob()
        frame.pageColorFilter = viewer.pageColorFilter
        launchLoadJob()
        refreshLayoutParams()
    }

    private fun refreshLayoutParams() {
        frame.layoutParams =
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                val margin = Resources.getSystem().displayMetrics.widthPixels * (viewer.config.sidePadding / 100f)
                marginEnd = margin.toInt()
                marginStart = margin.toInt()
            }
        if (viewer.hasMargins) {
            frame.updatePaddingRelative(bottom = 15.dpToPx)
        }
    }

    /**
     * Called when the view is recycled and added to the view pool.
     */
    override fun recycle() {
        page = null
        isImageDecoded = false
        needsReloadOnAttach = false
        activeStandardStreamToken = null
        cancelScope()

        removeErrorLayout()
        frame.recycle()
        progressBar.setProgress(0)
    }

    private fun ensureScope(): CoroutineScope = scope ?: MainScope().also { scope = it }

    private fun cancelScope() {
        scope?.cancel()
        scope = null
        loadJob = null
        progressJob = null
        reloadJob = null
    }

    /**
     * Observes the status of the page and notify the changes.
     *
     * @see processStatus
     */
    private fun launchLoadJob() {
        cancelLoadJob()
        loadJob = ensureScope().launch { loadPageAndProcessStatus() }
    }

    private suspend fun loadPageAndProcessStatus() {
        val page = page ?: return
        val loader = page.chapter.pageLoader ?: return
        supervisorScope {
            launchIO { loader.loadPage(page) }
            page.statusFlow.collectLatest { processStatus(it) }
        }
    }

    /**
     * Observes the progress of the page and updates view.
     */
    private fun launchProgressJob() {
        cancelProgressJob()

        val page = page ?: return
        progressJob =
            ensureScope().launch {
                page.progressFlow.collectLatest { progressBar.setProgress(it, true) }
            }
    }

    /**
     * Called when the status of the page changes.
     *
     * @param status the new status of the page.
     */
    private suspend fun processStatus(status: Page.State) {
        when (status) {
            Page.State.QUEUE -> setQueued()
            Page.State.LOAD_PAGE -> setLoading()
            Page.State.DOWNLOAD_IMAGE -> {
                launchProgressJob()
                setDownloading()
            }
            Page.State.READY -> {
                cancelProgressJob()
                setImage()
            }
            Page.State.ERROR -> {
                setError()
                cancelProgressJob()
            }
        }
    }

    /**
     * Cancels loading the page and processing changes to the page's status.
     */
    private fun cancelLoadJob() {
        loadJob?.cancel()
    }

    /**
     * Unsubscribes from the progress subscription.
     */
    private fun cancelProgressJob() {
        progressJob?.cancel()
    }

    private fun cancelReloadJob() {
        reloadJob?.cancel()
        reloadJob = null
    }

    /**
     * Called when the page is queued.
     */
    private fun setQueued() {
        progressContainer.isVisible = true
        progressBar.isVisible = true
        removeErrorLayout()
    }

    /**
     * Called when the page is loading.
     */
    private fun setLoading() {
        progressContainer.isVisible = true
        progressBar.isVisible = true
        removeErrorLayout()
    }

    /**
     * Called when the page is downloading
     */
    private fun setDownloading() {
        progressContainer.isVisible = true
        progressBar.isVisible = true
        removeErrorLayout()
    }

    /**
     * Called when the page is ready.
     */
    private suspend fun setImage() {
        isImageDecoded = false
        cancelReloadJob()
        progressContainer.isVisible = true
        progressBar.isVisible = true
        removeErrorLayout()

        val streamFn = page?.stream ?: return
        val cropBorders =
            viewer.config.run {
                if (viewer.hasMargins) {
                    verticalCropBorders
                } else {
                    webtoonCropBorders
                }
            }
        val targetWidth = resolveTargetWidth()

        val prepared =
            try {
                withIOContext {
                    preparePageImage(streamFn, cropBorders, targetWidth)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e)
                setError()
                return
            }

        when (prepared) {
            is PreparedPage.Strips -> {
                var strips: WebtoonStripImageView.StripsImage? = prepared.image
                try {
                    withUIContext {
                        val ready = strips ?: return@withUIContext
                        strips = null
                        frame.setStripImage(
                            ready,
                            isReload = false,
                            onReload = {
                                reloadStrips(streamFn, cropBorders, targetWidth, prepared.reprocessOnReload)
                            },
                        )
                    }
                } catch (e: CancellationException) {
                    strips?.recycle()
                    throw e
                }
            }
            is PreparedPage.Animated -> {
                withUIContext {
                    frame.setImage(
                        prepared.buffer,
                        ReaderPageImageView.Config(
                            zoomDuration = viewer.config.doubleTapAnimDuration,
                            minimumScaleType = SubsamplingScaleImageView.SCALE_TYPE_FIT_WIDTH,
                            cropBorders = cropBorders,
                        ),
                    )
                }
            }
            is PreparedPage.Standard -> {
                showStandardImage(prepared.stream, cropBorders)
            }
        }
    }

    private suspend fun preparePageImage(
        streamFn: () -> InputStream,
        cropBorders: Boolean,
        targetWidth: Int,
    ): PreparedPage {
        val buffered = streamFn().buffered()
        var handoffStream = false
        try {
            val isAnimated = ImageUtil.isAnimatedAndSupported(buffered)
            if (isAnimated) {
                return PreparedPage.Animated(ByteBuffer.wrap(buffered.readBytes()))
            }

            val maxStripHeight = WebtoonStripDecoder.maxStripHeight
            val (bounds, canReuseStream) = readImageBounds(buffered)
            val boundsKnown = bounds.outWidth > 0 && bounds.outHeight > 0
            val needsWideProcessing = (viewer.config.rotateToFit || viewer.config.splitPages) && bounds.outWidth > bounds.outHeight

            var bufferedConsumed = false

            fun reopenIfNeeded(): BufferedInputStream {
                if (canReuseStream && !bufferedConsumed) {
                    bufferedConsumed = true
                    handoffStream = true
                    return buffered
                }
                return streamFn().buffered()
            }

            if (needsWideProcessing) {
                val processedBytes = process(reopenIfNeeded(), isWide = true).use { it.readBytes() }
                val processedBounds =
                    BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { options ->
                        BitmapFactory.decodeByteArray(processedBytes, 0, processedBytes.size, options)
                    }
                if (!cropBorders &&
                    shouldUseStripedRendering(processedBounds.outWidth, processedBounds.outHeight, isAnimated = false, maxStripHeight)
                ) {
                    val strips =
                        WebtoonStripDecoder.decode(
                            openStream = { ByteArrayInputStream(processedBytes) },
                            cropBorders = false,
                            targetWidth = targetWidth,
                            maxStripHeight = maxStripHeight,
                        )
                    if (strips != null) {
                        return PreparedPage.Strips(strips, reprocessOnReload = true)
                    }
                }
                return PreparedPage.Standard(ByteArrayInputStream(processedBytes))
            }

            if (cropBorders ||
                (boundsKnown && !shouldUseStripedRendering(bounds.outWidth, bounds.outHeight, isAnimated = false, maxStripHeight))
            ) {
                return PreparedPage.Standard(reopenIfNeeded())
            }

            val stripOpenStream: () -> InputStream = {
                if (canReuseStream && !bufferedConsumed) {
                    bufferedConsumed = true
                    handoffStream = true
                    buffered
                } else {
                    streamFn()
                }
            }
            val strips =
                WebtoonStripDecoder.decode(
                    openStream = stripOpenStream,
                    cropBorders = cropBorders,
                    targetWidth = targetWidth,
                    maxStripHeight = maxStripHeight,
                )
            if (strips != null) {
                return PreparedPage.Strips(strips, reprocessOnReload = false)
            }
            return PreparedPage.Standard(reopenIfNeeded())
        } finally {
            if (!handoffStream) {
                runCatching { buffered.close() }
            }
        }
    }

    private suspend fun showStandardImage(
        openStream: InputStream,
        cropBorders: Boolean,
    ) {
        var streamClosed = false
        fun closeStream() {
            if (!streamClosed) {
                streamClosed = true
                runCatching { openStream.close() }
            }
        }

        val token = Any()
        activeStandardStreamToken = token
        try {
            withUIContext {
                frame.setImage(
                    openStream,
                    isAnimated = false,
                    config =
                        ReaderPageImageView.Config(
                            zoomDuration = viewer.config.doubleTapAnimDuration,
                            minimumScaleType = SubsamplingScaleImageView.SCALE_TYPE_FIT_WIDTH,
                            cropBorders = cropBorders,
                        ),
                )
            }
        } catch (t: Throwable) {
            if (activeStandardStreamToken === token) {
                activeStandardStreamToken = null
            }
            closeStream()
            throw t
        }
        // Keep the input stream open until the holder is recycled so SubsamplingScaleImageView can read tiles.
        suspendCancellableCoroutine<Nothing> { continuation ->
            continuation.invokeOnCancellation {
                if (activeStandardStreamToken === token) {
                    activeStandardStreamToken = null
                }
                closeStream()
            }
        }
    }

    private fun reloadStrips(
        streamFn: () -> InputStream,
        cropBorders: Boolean,
        targetWidth: Int,
        reprocess: Boolean,
    ) {
        cancelReloadJob()
        reloadJob =
            ensureScope().launch {
                var decoded: WebtoonStripImageView.StripsImage? = null
                try {
                    decoded =
                        withIOContext {
                            val sourceFn =
                                if (reprocess) {
                                    val bytes = process(streamFn().buffered()).use { it.readBytes() }
                                    ({ ByteArrayInputStream(bytes) })
                                } else {
                                    streamFn
                                }
                            WebtoonStripDecoder.decode(
                                openStream = sourceFn,
                                cropBorders = cropBorders,
                                targetWidth = targetWidth,
                            )
                        }
                    if (!isActive) {
                        decoded?.recycle()
                        return@launch
                    }
                    if (decoded == null) {
                        onImageDecodeError()
                        return@launch
                    }
                    val ready = decoded
                    decoded = null
                    frame.setStripImage(
                        ready,
                        isReload = true,
                        onReload = { reloadStrips(streamFn, cropBorders, targetWidth, reprocess) },
                    )
                } catch (e: CancellationException) {
                    decoded?.recycle()
                    throw e
                } catch (e: Exception) {
                    decoded?.recycle()
                    Timber.e(e)
                    onImageDecodeError()
                }
            }
    }

    private fun readImageBounds(stream: BufferedInputStream): Pair<BitmapFactory.Options, Boolean> {
        stream.mark(BOUNDS_MARK_LIMIT)
        val options =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                BitmapFactory.decodeStream(stream, null, this)
            }
        val resetOk =
            try {
                stream.reset()
                true
            } catch (_: IOException) {
                false
            }
        return options to resetOk
    }

    private fun resolveTargetWidth(): Int {
        val measuredWidth = frame.width
        if (measuredWidth > 0) return measuredWidth
        val displayWidth = Resources.getSystem().displayMetrics.widthPixels
        val margin = displayWidth * (viewer.config.sidePadding / 100f)
        return (displayWidth - (margin * 2).toInt()).coerceAtLeast(1)
    }

    private sealed interface PreparedPage {
        data class Strips(
            val image: WebtoonStripImageView.StripsImage,
            val reprocessOnReload: Boolean,
        ) : PreparedPage

        data class Animated(
            val buffer: ByteBuffer,
        ) : PreparedPage

        data class Standard(
            val stream: InputStream,
        ) : PreparedPage
    }

    private companion object {
        const val BOUNDS_MARK_LIMIT = 1024 * 1024
    }

    private fun process(
        imageStream: InputStream,
        isWide: Boolean? = null,
    ): InputStream {
        if (viewer.config.rotateToFit) {
            return ImageUtil.rotateDualPage(imageStream, viewer.config.rotateToFitInvert)
        }

        if (!viewer.config.splitPages) {
            return imageStream
        }

        if (isWide == false) {
            return imageStream
        }

        if (isWide == true) {
            return imageStream.use {
                ImageUtil.splitAndStackBitmap(it, viewer.config.invertDoublePages, viewer.hasMargins)
            }
        }

        val bytes = imageStream.use { it.readBytes() }
        val options =
            BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
            }
        if (options.outWidth <= options.outHeight) {
            return ByteArrayInputStream(bytes)
        }

        return ImageUtil.splitAndStackBitmap(ByteArrayInputStream(bytes), viewer.config.invertDoublePages, viewer.hasMargins)
    }

    /**
     * Called when the page has an error.
     */
    private fun setError() {
        isImageDecoded = false
        progressContainer.isVisible = false
        showErrorLayout(false)
    }

    /**
     * Called when the image is decoded and going to be displayed.
     */
    private fun onImageDecoded() {
        isImageDecoded = true
        progressContainer.isVisible = false
        viewer.onPageImageDecoded(page, frame)
    }

    /**
     * Called when the image fails to decode.
     */
    private fun onImageDecodeError() {
        isImageDecoded = false
        progressContainer.isVisible = false
        showErrorLayout(true)
    }

    /**
     * Creates a new progress bar.
     */
    @SuppressLint("PrivateResource")
    private fun createProgressBar(): CircularProgressIndicator {
        progressContainer = FrameLayout(context)
        frame.addView(progressContainer, MATCH_PARENT, parentHeight)

        val progress =
            CircularProgressIndicator(context).apply {
                isIndeterminate = false
                setWavelength(10.dpToPx)
                progress = 10
                waveAmplitude = 1.dpToPx
                waveSpeed = 20
                val size = 48.dpToPx
                layoutParams =
                    LayoutParams(size, size).apply {
                        gravity = Gravity.CENTER
                    }
            }
        progressContainer.addView(progress)
        return progress
    }

    private fun showErrorLayout(withOpenInWebView: Boolean): ReaderErrorBinding {
        if (errorLayout == null) {
            errorLayout = ReaderErrorBinding.inflate(LayoutInflater.from(context), frame, true).root
            errorLayout?.binding?.actionRetry?.setOnClickListener {
                page?.let { it.chapter.pageLoader?.retryPage(it) }
            }
        }
        val imageUrl =
            if (withOpenInWebView) {
                page?.imageUrl
            } else {
                viewer.activity.viewModel.getChapterUrl(page?.chapter?.chapter)
            }
        return errorLayout!!.configureView(
            imageUrl,
            viewer.activity.viewModel.manga
                ?.source,
        )
    }

    private fun removeErrorLayout() {
        errorLayout?.let {
            frame.removeView(it)
            errorLayout = null
        }
    }
}
