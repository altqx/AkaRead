package app.akaread.ui.reader.viewer.pager

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import app.akaread.di.fromAppGraph
import ca.mpreg.imagedecoder.ImageDecoder
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.github.chrisbanes.photoview.PhotoView
import com.google.android.material.progressindicator.CircularProgressIndicator
import app.akaread.R
import app.akaread.databinding.ReaderErrorBinding
import eu.kanade.tachiyomi.source.model.Page
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import app.akaread.ui.reader.viewer.AmbientEdgeColorSampler
import app.akaread.ui.reader.viewer.ReaderErrorView
import app.akaread.ui.reader.viewer.ReaderPageImageView
import app.akaread.ui.reader.viewer.SpreadPairingHelper
import app.akaread.ui.reader.viewer.pager.PagerConfig.ZoomType
import app.akaread.ui.reader.viewer.widePageRotationDegrees
import app.akaread.util.system.ImageUtil
import app.akaread.util.system.ImageUtil.isPagePadded
import app.akaread.util.system.ThemeUtil
import app.akaread.util.system.bottomCutoutInset
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.topCutoutInset
import app.akaread.util.system.withUIContext
import app.akaread.util.view.backgroundColor
import app.akaread.util.view.isVisibleOnScreen
import app.akaread.widget.ViewPagerAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Dispatchers.Default
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * View of the ViewPager that contains a page of a chapter.
 */
@SuppressLint("ViewConstructor")
class PagerPageHolder(
    val viewer: PagerViewer,
    val page: ReaderPage,
    private var extraPage: ReaderPage? = null,
) : ReaderPageImageView(viewer.activity),
    ViewPagerAdapter.PositionableView {
    /**
     * Item that identifies this view. Needed by the adapter to not recreate views.
     */
    override val item
        get() = page to extraPage

    /**
     * Loading progress bar to indicate the current progress.
     */
    private val progressBar = createProgressBar()

    /**
     * Error layout to show when the image fails to load.
     */
    private var errorLayout: ReaderErrorView? = null

    /**
     * Job for loading the page.
     */
    private var loadJob: Job? = null

    /**
     * Job for status changes of the page.
     */
    private var statusJob: Job? = null

    /**
     * Job for progress changes of the page.
     */
    private var progressJob: Job? = null

    /**
     * Job for loading the page.
     */
    private var extraLoadJob: Job? = null

    /**
     * Job for status changes of the page.
     */
    private var extraStatusJob: Job? = null

    /**
     * Job for progress changes of the page.
     */
    private var extraProgressJob: Job? = null

    /**
     * Job used to read the header of the image. This is needed in order to instantiate
     * the appropriate image view depending if the image is animated (GIF).
     */
    private var readImageHeaderJob: Job? = null
    private var bgJob: Job? = null

    private var status = page.status
    private var extraStatus = extraPage?.status ?: Page.State.READY
    private var progress: Int = 0
    private var extraProgress: Int = 0

    private var scope = MainScope()

    init {
        addView(progressBar)
        pageColorFilter = viewer.pageColorFilter
        if (viewer.config.hingeGapSize > 0) {
            progressBar.updateLayoutParams<MarginLayoutParams> {
                marginStart = ((context.resources.displayMetrics.widthPixels) / 2 + viewer.config.hingeGapSize) / 2
            }
        }
        launchLoadJob()
        setBackgroundColor(
            when (ReaderBackgroundColor.fromPreference(viewer.config.readerTheme)) {
                ReaderBackgroundColor.SMART_PAGE,
                ReaderBackgroundColor.SMART_THEME,
                -> Color.TRANSPARENT
                else -> ThemeUtil.readerBackgroundColor(viewer.config.readerTheme)
            },
        )
        progressBar.foregroundTintList =
            ColorStateList.valueOf(
                context.getResourceColor(
                    if (isInvertedFromTheme()) {
                        R.attr.colorPrimaryInverse
                    } else {
                        R.attr.colorPrimary
                    },
                ),
            )
    }

    override fun onImageLoaded() {
        super.onImageLoaded()
        (pageView as? SubsamplingScaleImageView)?.apply {
            if (this@PagerPageHolder.extraPage == null &&
                this@PagerPageHolder.page.longPage == null &&
                sHeight < sWidth
            ) {
                this@PagerPageHolder.page.longPage = true
            }
        }
        onImageDecoded()
    }

    override fun onNeedsLandscapeZoom() {
        (pageView as? SubsamplingScaleImageView)?.apply {
            if (viewer.heldForwardZoom?.first == page.index) {
                landscapeZoom(viewer.heldForwardZoom?.second)
                viewer.heldForwardZoom = null
            } else if (isVisibleOnScreen()) {
                landscapeZoom(true)
            }
        }
    }

    override fun onScaleChanged(newScale: Float) {
        super.onScaleChanged(newScale)
        viewer.hideMenuIfVisible(item)
    }

    override fun onImageLoadError() {
        super.onImageLoadError()
        onImageDecodeError()
    }

    /**
     * Called when this view is detached from the window. Unsubscribes any active subscription.
     */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        cancelProgressJob(1)
        cancelLoadJob(1)
        cancelProgressJob(2)
        cancelLoadJob(2)
        cancelReadImageHeader()
        (pageView as? SubsamplingScaleImageView)?.setOnImageEventListener(null)
    }

    /**
     * Starts loading the page and processing changes to the page's status.
     *
     * @see processStatus
     */
    private fun launchLoadJob() {
        loadJob?.cancel()
        statusJob?.cancel()
        extraLoadJob?.cancel()
        extraStatusJob?.cancel()

        val loader = page.chapter.pageLoader ?: return
        loadJob =
            scope.launch {
                loader.loadPage(page)
            }
        statusJob =
            scope.launch {
                page.statusFlow.collectLatest { processStatus(it) }
            }
        val extraPage = extraPage ?: return
        extraLoadJob =
            scope.launch {
                loader.loadPage(extraPage)
            }
        extraStatusJob =
            scope.launch {
                extraPage.statusFlow.collectLatest { processStatus2(it) }
            }
    }

    private fun launchProgressJob() {
        progressJob?.cancel()
        progressJob =
            scope.launch {
                page.progressFlow.collectLatest { value ->
                    progress = value
                    if (extraPage == null) {
                        setProgress(progress)
                    } else {
                        setProgress(((progress + extraProgress) / 2 * 0.95f).roundToInt())
                    }
                }
            }
    }

    private fun launchProgressJob2() {
        val extraPage = extraPage ?: return
        extraProgressJob?.cancel()
        extraProgressJob =
            scope.launch {
                extraPage.progressFlow.collectLatest { value ->
                    extraProgress = value
                    setProgress(((progress + extraProgress) / 2 * 0.95f).roundToInt())
                }
            }
    }

    fun onPageSelected(forward: Boolean?) {
        (pageView as? SubsamplingScaleImageView)?.apply {
            if (isReady) {
                landscapeZoom(forward)
            } else {
                forward ?: return@apply
                setOnImageEventListener(
                    object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                        override fun onReady() {
                            setupZoom(imageConfig)
                            landscapeZoom(forward)
                            this@PagerPageHolder.onImageLoaded()
                        }

                        override fun onImageLoadError(e: Exception) {
                            onImageDecodeError()
                        }
                    },
                )
            }
        }
    }

    /** Check if the image can be panned to the left */
    fun canPanLeft(): Boolean = canPan { it.left }

    /** Check if the image can be panned to the right */
    fun canPanRight(): Boolean = canPan { it.right }

    /** Check if the image can be panned upward */
    fun canPanUp(): Boolean = canPan { it.top }

    /** Check if the image can be panned downward */
    fun canPanDown(): Boolean = canPan { it.bottom }

    /**
     * Check whether the image can be panned.
     * @param fn a function that returns the direction to check for
     */
    private fun canPan(fn: (RectF) -> Float): Boolean {
        (pageView as? SubsamplingScaleImageView)?.let { view ->
            RectF().let {
                view.getPanRemaining(it)
                return fn(it) > 0.01f
            }
        }
        return false
    }

    /**
     * Pans the image to the left by a screen's width worth.
     */
    fun panLeft() {
        pan { center, view -> center.also { it.x -= view.width / view.scale } }
    }

    /**
     * Pans the image to the right by a screen's width worth.
     */
    fun panRight() {
        pan { center, view -> center.also { it.x += view.width / view.scale } }
    }

    /**
     * Whether the image is currently zoomed in past its default scale.
     */
    fun isZoomedIn(): Boolean {
        val view = pageView as? SubsamplingScaleImageView ?: return false
        return view.scale > view.minScale + 0.01f
    }

    /**
     * Re-applies cutout insets, e.g. after entering/exiting multi-window mode, without
     * reloading the page or resetting its zoom/pan position.
     */
    fun refreshCutoutInsets() {
        if (status != Page.State.READY) return
        refreshCutoutInsets(imageConfig)
    }

    /**
     * Zooms the image in by one step, e.g. from a gamepad or keyboard press.
     */
    fun zoomIn() = animateZoomBy(ZOOM_STEP)

    /**
     * Zooms the image out by one step, e.g. from a gamepad or keyboard press.
     */
    fun zoomOut() = animateZoomBy(1 / ZOOM_STEP)

    private fun animateZoomBy(factor: Float) {
        (pageView as? SubsamplingScaleImageView)?.let { view ->
            val target = (view.scale * factor).coerceIn(view.minScale, view.maxScale)
            view
                .animateScale(target)
                ?.withEasing(SubsamplingScaleImageView.EASE_OUT_QUAD)
                ?.withDuration(200)
                ?.withInterruptible(true)
                ?.start()
        }
    }

    /**
     * Applies one non-animated zoom step scaled by [rate] (-1 = fastest zoom out, 1 = fastest
     * zoom in). Meant to be called repeatedly (e.g. every frame) while a zoom input is held,
     * such as the L2/R2 trigger axes or right stick.
     */
    fun zoomBy(rate: Float) {
        (pageView as? SubsamplingScaleImageView)?.let { view ->
            val center = view.center ?: return
            val factor = 1f + (ZOOM_HOLD_FACTOR - 1f) * rate.coerceIn(-1f, 1f)
            val target = (view.scale * factor).coerceIn(view.minScale, view.maxScale)
            view.setScaleAndCenter(target, center)
        }
    }

    fun zoomByFactor(factor: Float) {
        when (val view = pageView) {
            is SubsamplingScaleImageView -> {
                val center = view.center ?: return
                val target = (view.scale * factor).coerceIn(view.minScale, view.maxScale)
                view.setScaleAndCenter(target, center)
            }
            is PhotoView -> {
                val target = (view.scale * factor).coerceIn(view.minimumScale, view.maximumScale)
                view.setScale(target, false)
            }
        }
    }

    /**
     * Pans the image by a fraction of its width/height, used for gamepad/keyboard panning
     * while the image is zoomed in.
     */
    fun panBy(
        dxRatio: Float,
        dyRatio: Float,
    ) {
        (pageView as? SubsamplingScaleImageView)?.let { view ->
            if (view.scale <= view.minScale) return
            val center = view.center ?: return
            val target =
                PointF(
                    center.x + view.width * dxRatio / view.scale,
                    center.y + view.height * dyRatio / view.scale,
                )
            view
                .animateCenter(target)
                ?.withEasing(SubsamplingScaleImageView.EASE_OUT_QUAD)
                ?.withDuration(100)
                ?.withInterruptible(true)
                ?.start()
        }
    }

    /**
     * Pans the image.
     * @param fn a function that computes the new center of the image
     */
    private fun pan(fn: (PointF, SubsamplingScaleImageView) -> PointF) {
        (pageView as? SubsamplingScaleImageView)?.let { view ->
            val target = fn(view.center ?: return, view)
            view
                .animateCenter(target)
                ?.withEasing(SubsamplingScaleImageView.EASE_OUT_QUAD)
                ?.withDuration(250)
                ?.withInterruptible(true)
                ?.start()
        }
    }

    private fun SubsamplingScaleImageView.landscapeZoom(forward: Boolean?) {
        forward ?: return
        if (viewer.config.landscapeZoom &&
            viewer.config.imageScaleType == SubsamplingScaleImageView.SCALE_TYPE_CENTER_INSIDE &&
            sWidth > sHeight &&
            scale == minScale
        ) {
            postDelayed(
                {
                    if (!isAttachedToWindow || !isReady || sHeight <= 0) return@postDelayed
                    val point =
                        when (viewer.config.imageZoomType) {
                            ZoomType.Left -> if (forward) PointF(0F, 0F) else PointF(sWidth.toFloat(), 0F)
                            ZoomType.Right -> if (forward) PointF(sWidth.toFloat(), 0F) else PointF(0F, 0F)
                            ZoomType.Center -> center.also { it?.y = 0F }
                        }

                    val rootInsets = viewer.activity.window.decorView.rootWindowInsets
                    val topInsets =
                        if (viewer.activity.isInMultiWindowMode) {
                            0f
                        } else {
                            rootInsets?.topCutoutInset()?.toFloat() ?: 0f
                        }
                    val bottomInsets =
                        if (viewer.activity.isInMultiWindowMode) {
                            0f
                        } else {
                            rootInsets?.bottomCutoutInset()?.toFloat() ?: 0f
                        }
                    val targetScale = (height.toFloat() - topInsets - bottomInsets) / sHeight.toFloat()
                    animateScaleAndCenter(min(targetScale, minScale * 2), point)
                        ?.withDuration(500)
                        ?.withEasing(SubsamplingScaleImageView.EASE_IN_OUT_QUAD)
                        ?.withInterruptible(true)
                        ?.start()
                },
                500,
            )
        }
    }

    /**
     * Called when the status of the page changes.
     *
     * @param status the new status of the page.
     */
    private fun processStatus(status: Page.State) {
        this.status = status
        when (status) {
            Page.State.QUEUE -> setQueued()
            Page.State.LOAD_PAGE -> setLoading()
            Page.State.DOWNLOAD_IMAGE -> {
                launchProgressJob()
                setDownloading()
            }
            Page.State.READY -> {
                if (extraStatus == Page.State.READY || extraPage == null) {
                    setImage()
                }
                cancelProgressJob(1)
            }
            Page.State.ERROR -> {
                setError()
                cancelProgressJob(1)
            }
        }
    }

    /**
     * Called when the status of the page changes.
     *
     * @param status the new status of the page.
     */
    private fun processStatus2(status: Page.State) {
        this.extraStatus = status
        when (status) {
            Page.State.QUEUE -> setQueued()
            Page.State.LOAD_PAGE -> setLoading()
            Page.State.DOWNLOAD_IMAGE -> {
                launchProgressJob2()
                setDownloading()
            }
            Page.State.READY -> {
                if (this.status == Page.State.READY) {
                    setImage()
                }
                cancelProgressJob(2)
            }
            Page.State.ERROR -> {
                setError()
                cancelProgressJob(2)
            }
        }
    }

    /**
     * Cancels loading the page and processing changes to the page's status.
     */
    private fun cancelLoadJob(page: Int) {
        if (page == 1) {
            loadJob?.cancel()
            loadJob = null
            statusJob?.cancel()
            statusJob = null
        } else {
            extraLoadJob?.cancel()
            extraLoadJob = null
            extraStatusJob?.cancel()
            extraStatusJob = null
        }
    }

    private fun cancelProgressJob(page: Int) {
        (if (page == 1) progressJob else extraProgressJob)?.cancel()
        if (page == 1) {
            progressJob = null
        } else {
            extraProgressJob = null
        }
    }

    /**
     * Unsubscribes from the read image header subscription.
     */
    private fun cancelReadImageHeader() {
        readImageHeaderJob?.cancel()
        readImageHeaderJob = null
        bgJob?.cancel()
        bgJob = null
    }

    /**
     * Called when the page is queued.
     */
    private fun setQueued() {
        progressBar.isVisible = true
        errorLayout?.isVisible = false
    }

    /**
     * Called when the page is loading.
     */
    private fun setLoading() {
        progressBar.isVisible = true
        errorLayout?.isVisible = false
    }

    /**
     * Called when the page is downloading.
     */
    private fun setDownloading() {
        progressBar.isVisible = true
        errorLayout?.isVisible = false
    }

    /**
     * Called when the page is ready.
     */
    private fun setImage() {
        progressBar.isVisible = true
        if (extraPage == null) {
            setProgress(100)
        } else {
            setProgress(95)
        }
        errorLayout?.isVisible = false

        cancelReadImageHeader()

        readImageHeaderJob =
            scope.launchIO {
                val streamFn = page.stream ?: return@launchIO
                val streamFn2 = extraPage?.stream

                var stream: InputStream? = null
                var stream2: InputStream? = null
                var openStream: InputStream? = null
                try {
                    val openedStream = streamFn().buffered()
                    stream = openedStream
                    val openedStream2 = streamFn2?.invoke()?.buffered()
                    stream2 = openedStream2
                    val isAnimated = ImageUtil.isAnimatedAndSupported(openedStream)
                    openStream = this@PagerPageHolder.mergeOrSplitPages(openedStream, openedStream2, isAnimated)
                    val bgColor = ReaderBackgroundColor.fromPreference(viewer.config.readerTheme)
                    val useAmbientEdge = AmbientEdgeColorSampler.isEnabled(viewer.config.readerTheme)
                    val useDynamicBg = bgColor.isSmartColor
                    if (isAnimated) {
                        val animatedBuffer = ByteBuffer.wrap(openStream.use { it.readBytes() })
                        withUIContext {
                            setImage(animatedBuffer, imageConfig)
                            if (useDynamicBg && page.bg != null) {
                                pageView?.background = page.bg
                            }
                        }
                    } else if (useDynamicBg) {
                        val bgType = getBGType(viewer.config.readerTheme, useAmbientEdge, context)
                        if (page.bg != null && page.bgType == bgType) {
                            withUIContext {
                                setImage(openStream, false, imageConfig)
                                pageView?.background = page.bg
                            }
                        } else {
                            val bytesArray = openStream.use { it.readBytes() }
                            val boundItem = item
                            val bgDeferred =
                                scope.async(Default) {
                                    try {
                                        setBG(bytesArray, useAmbientEdge)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Timber.e(e.localizedMessage)
                                        ColorDrawable(Color.WHITE)
                                    }
                                }
                            bgJob = bgDeferred
                            val bytesStream = bytesArray.inputStream()
                            withUIContext {
                                setImage(bytesStream, false, imageConfig)
                            }
                            val computedBg = bgDeferred.await()
                            withUIContext {
                                if (isActive && item == boundItem) {
                                    pageView?.background = computedBg
                                    page.bg = computedBg
                                    page.bgType = bgType
                                }
                            }
                        }
                    } else {
                        withUIContext {
                            setImage(openStream, false, imageConfig)
                        }
                    }
                } catch (e: CancellationException) {
                    try {
                        (openStream ?: stream)?.close()
                        stream2?.close()
                    } catch (_: Exception) {
                    }
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Failed to load reader page")
                    try {
                        (openStream ?: stream)?.close()
                        stream2?.close()
                    } catch (_: Exception) {
                    }
                    withUIContext {
                        onImageDecodeError()
                    }
                }
            }
    }

    private val imageConfig: Config
        get() =
            Config(
                zoomDuration = viewer.config.doubleTapAnimDuration,
                minimumScaleType = viewer.config.imageScaleType,
                cropBorders = viewer.config.imageCropBorders,
                zoomStartPosition = viewer.config.imageZoomType,
                landscapeZoom = viewer.config.landscapeZoom,
                insetInfo =
                    InsetInfo(
                        cutoutBehavior = viewer.config.cutoutBehavior,
                        topCutoutInset =
                            viewer.activity.window.decorView.rootWindowInsets
                                ?.topCutoutInset()
                                ?.toFloat() ?: 0f,
                        bottomCutoutInset =
                            viewer.activity.window.decorView.rootWindowInsets
                                ?.bottomCutoutInset()
                                ?.toFloat() ?: 0f,
                        isFullscreen =
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                                viewer.config.isFullscreen &&
                                !viewer.activity.isInMultiWindowMode,
                        insets = viewer.activity.window.decorView.rootWindowInsets,
                    ),
                hingeGapSize = viewer.config.hingeGapSize,
            )

    private suspend fun setBG(
        bytesArray: ByteArray,
        useAmbientEdge: Boolean,
    ): Drawable =
        withContext(Default) {
            val preferences by fromAppGraph { it.preferencesHelper }
            val bounds = decodeBounds(bytesArray)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / (sampleSize * 2) >= BG_SAMPLE_TARGET_PX) {
                sampleSize *= 2
            }
            val decodeOptions =
                BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = if (useAmbientEdge) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
                }
            val bitmap = BitmapFactory.decodeByteArray(bytesArray, 0, bytesArray.size, decodeOptions)
            try {
                if (useAmbientEdge) {
                    val fallback = ThemeUtil.readerBackgroundColor(preferences.readerTheme().get())
                    ColorDrawable(AmbientEdgeColorSampler.sampleEdgeColor(bitmap, fallback))
                } else {
                    ImageUtil.autoSetBackground(
                        bitmap,
                        preferences.readerTheme().get() == 2,
                        context,
                    )
                }
            } finally {
                if (bitmap != null && !bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

    private fun decodeBounds(bytes: ByteArray): BitmapFactory.Options =
        BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
        }

    /**
     * Called when the page has an error.
     */
    private fun setError() {
        progressBar.isVisible = false
        showErrorLayout(false)
    }

    /**
     * Called when the image is decoded and going to be displayed.
     */
    private fun onImageDecoded() {
        progressBar.isVisible = false
    }

    /**
     * Called when an image fails to decode.
     */
    private fun onImageDecodeError() {
        progressBar.isVisible = false
        showErrorLayout(true)
    }

    /**
     * Creates a new progress bar.
     */
    private fun createProgressBar(): CircularProgressIndicator =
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

    private fun isInvertedFromTheme(): Boolean =
        when (backgroundColor) {
            Color.WHITE -> context.isInNightMode()
            Color.BLACK -> !context.isInNightMode()
            else -> false
        }

    private fun showErrorLayout(withOpenInWebView: Boolean): ReaderErrorBinding {
        if (errorLayout == null) {
            errorLayout = ReaderErrorBinding.inflate(LayoutInflater.from(context), this, true).root
            errorLayout?.viewer = viewer
            errorLayout?.binding?.actionRetry?.setOnClickListener {
                val loader = page.chapter.pageLoader ?: return@setOnClickListener
                val extra = extraPage
                if (page.status == Page.State.ERROR || extra?.status == Page.State.ERROR) {
                    if (page.status == Page.State.ERROR) {
                        loader.retryPage(page)
                    }
                    if (extra != null && extra.status == Page.State.ERROR) {
                        loader.retryPage(extra)
                    }
                } else {
                    loader.retryPage(page)
                    extra?.let(loader::retryPage)
                }
            }
        }
        val imageUrl =
            if (withOpenInWebView) {
                page.imageUrl
            } else {
                viewer.activity.viewModel.getChapterUrl(page.chapter.chapter)
            }
        return errorLayout!!.configureView(
            imageUrl,
            viewer.activity.viewModel.manga
                ?.source,
        )
    }

    private suspend fun mergeOrSplitPages(
        imageStream: InputStream,
        imageStream2: InputStream?,
        isAnimated: Boolean,
    ): InputStream {
        if (isAnimated) {
            closeStreams(imageStream2)
            if (page.longPage == null) {
                page.longPage = true
                if (viewer.config.splitPages || imageStream2 != null) {
                    splitDoublePages()
                }
            }
            scope.launchUI { setProgress(100) }
            return imageStream
        }
        if (viewer.config.rotateToFit && imageStream2 == null) {
            scope.launchUI { setProgress(100) }
            return supportHingeIfThere(
                ImageUtil.rotateDualPage(imageStream, viewer.config.rotateToFitInvert),
            )
        }
        if (page.longPage == true && viewer.config.splitPages) {
            val imageBytes = imageStream.readBytes()
            val imageBitmap =
                try {
                    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                } catch (e: Exception) {
                    closeStreams(imageStream)
                    Timber.e("Cannot split page ${e.message}")
                    return imageBytes.inputStream()
                } ?: run {
                    closeStreams(imageStream)
                    return imageBytes.inputStream()
                }
            return try {
                val isLTR = (viewer !is R2LPagerViewer).xor(viewer.config.invertDoublePages)
                ImageUtil.splitBitmap(imageBitmap, (page.firstHalf == false).xor(!isLTR)) {
                    scope.launchUI { setProgress(it) }
                }
            } finally {
                if (!imageBitmap.isRecycled) {
                    imageBitmap.recycle()
                }
            }
        }
        if (imageStream2 == null) {
            if (viewer.config.splitPages && page.longPage == null) {
                val imageBytes = imageStream.readBytes()
                val bounds = decodeBounds(imageBytes)
                val height = bounds.outHeight
                val width = bounds.outWidth
                if (height <= 0 || width <= 0) {
                    closeStreams(imageStream)
                    page.longPage = true
                    splitDoublePages()
                    Timber.e("Cannot split page: invalid bounds")
                    return imageBytes.inputStream()
                }
                return if (height < width) {
                    closeStreams(imageStream)
                    page.longPage = true
                    splitDoublePages()
                    val imageBitmap =
                        try {
                            BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        } catch (e: Exception) {
                            Timber.e("Cannot split page ${e.message}")
                            return imageBytes.inputStream()
                        } ?: return imageBytes.inputStream()
                    try {
                        val isLTR = (viewer !is R2LPagerViewer).xor(viewer.config.invertDoublePages)
                        ImageUtil.splitBitmap(imageBitmap, !isLTR) {
                            scope.launchUI { setProgress(it) }
                        }
                    } finally {
                        if (!imageBitmap.isRecycled) {
                            imageBitmap.recycle()
                        }
                    }
                } else {
                    page.longPage = false
                    imageBytes.inputStream()
                }
            }
            return supportHingeIfThere(imageStream)
        }
        if (page.fullPage == true) {
            val stream =
                if (viewer.config.rotateToFit) {
                    ImageUtil.rotateDualPage(imageStream, viewer.config.rotateToFitInvert)
                } else {
                    imageStream
                }
            return supportHingeIfThere(stream)
        }
        val imageBytes = imageStream.readBytes()
        val bounds = decodeBounds(imageBytes)
        scope.launchUI { setProgress(96) }
        val height = bounds.outHeight
        val width = bounds.outWidth
        if (height <= 0 || width <= 0) {
            closeStreams(imageStream, imageStream2)
            page.fullPage = true
            splitDoublePages()
            Timber.e("Cannot combine pages: invalid bounds")
            return supportHingeIfThere(imageBytes.inputStream())
        }

        val imageBytes2 by lazy { imageStream2.readBytes() }
        val isLTR = (viewer !is R2LPagerViewer).xor(viewer.config.invertDoublePages)

        val pages = page.chapter.pages
        if (height < width) {
            if (extraPage?.index == 1) {
                setExtraPageBitmap(imageBytes2, isLTR)?.recycle()
            }
            closeStreams(imageStream, imageStream2)
            val oldValue = page.fullPage
            page.fullPage = true
            delayPageUpdate {
                val thirdPageIsStart = pages?.getOrNull(2)?.isStartPage == true
                val extraPageIsEnd = extraPage?.isEndPage == true
                if (page.index == 0 &&
                    (
                        (viewer.config.shiftDoublePage && !thirdPageIsStart) ||
                            extraPage?.isEndPage == true
                    ) &&
                    oldValue != true
                ) {
                    viewer.activity.shiftDoublePages(extraPageIsEnd || thirdPageIsStart, extraPage)
                } else {
                    viewer.splitDoublePages(page)
                }
                extraPage = null
            }
            val degrees =
                widePageRotationDegrees(
                    width = width,
                    height = height,
                    isAnimated = false,
                    rotateToFit = viewer.config.rotateToFit,
                    invert = viewer.config.rotateToFitInvert,
                )
            val resultStream =
                if (degrees != 0f) {
                    ImageUtil.rotateImage(imageBytes, degrees)
                } else {
                    imageBytes.inputStream()
                }
            return supportHingeIfThere(resultStream)
        }
        var imageBitmap: Bitmap? = null
        var imageBitmap2: Bitmap? = null
        try {
            val isNotEndPage: ReaderPage.() -> Boolean =
                { isEndPage != true || (page.endPageConfidence ?: 0) > (endPageConfidence ?: 0) }
            val isFirstPageNotEnd by lazy { pages?.get(0)?.let { it.isNotEndPage() } != false }
            val isThirdPageNotEnd by lazy { pages?.getOrNull(2)?.let { it.isNotEndPage() } == true }
            val shouldShiftAnyway = !viewer.activity.manuallyShiftedPages && page.endPageConfidence == 3
            if (page.index <= 2 && page.isEndPage == null && page.fullPage == null) {
                imageBitmap =
                    try {
                        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                    } catch (e: Exception) {
                        closeStreams(imageStream, imageStream2)
                        page.fullPage = true
                        splitDoublePages()
                        Timber.e("Cannot combine pages ${e.message}")
                        return supportHingeIfThere(imageBytes.inputStream())
                    }
                if (imageBitmap != null) {
                    page.endPageConfidence = imageBitmap.isPagePadded(rightSide = !isLTR)
                }
                if (extraPage?.index == 1 && extraPage?.isEndPage == null) {
                    imageBitmap2 = setExtraPageBitmap(imageBytes2, isLTR)
                }
                if (page.index == 1 &&
                    page.isEndPage == true &&
                    viewer.config.shiftDoublePage &&
                    (isFirstPageNotEnd || isThirdPageNotEnd)
                ) {
                    closeStreams(imageStream, imageStream2)
                    shiftDoublePages(false)
                    return supportHingeIfThere(imageBytes.inputStream())
                } else if (page.isEndPage == true &&
                    when (page.index) {
                        2 -> pages?.get(0)?.fullPage != true
                        1 -> isFirstPageNotEnd
                        0 -> extraPage?.endPageConfidence != 3 || page.endPageConfidence == 3
                        else -> false
                    }
                ) {
                    closeStreams(imageStream, imageStream2)
                    shiftDoublePages(true)
                    extraPage = null
                    return supportHingeIfThere(imageBytes.inputStream())
                }
            } else if (shouldShiftAnyway && (page.index == 0 || page.index == 2)) {
                closeStreams(imageStream, imageStream2)
                shiftDoublePages(true)
                extraPage = null
                return supportHingeIfThere(imageBytes.inputStream())
            } else if (shouldShiftAnyway &&
                page.index == 1 &&
                viewer.config.shiftDoublePage &&
                (isFirstPageNotEnd && isThirdPageNotEnd)
            ) {
                closeStreams(imageStream, imageStream2)
                shiftDoublePages(false)
                return supportHingeIfThere(imageBytes.inputStream())
            }

            val bounds2 =
                imageBitmap2?.let {
                    BitmapFactory.Options().apply {
                        outWidth = it.width
                        outHeight = it.height
                    }
                } ?: decodeBounds(imageBytes2)
            scope.launchUI { setProgress(97) }
            val height2 = bounds2.outHeight
            val width2 = bounds2.outWidth

            if (height2 <= 0 || width2 <= 0 || height2 < width2) {
                closeStreams(imageStream, imageStream2)
                extraPage?.fullPage = true
                page.isolatedPage = true
                splitDoublePages()
                return supportHingeIfThere(imageBytes.inputStream())
            }
            val bg = ThemeUtil.readerBackgroundColor(viewer.config.readerTheme)
            closeStreams(imageStream, imageStream2)

            val decodedBitmap2 =
                imageBitmap2 ?: try {
                    BitmapFactory.decodeByteArray(imageBytes2, 0, imageBytes2.size)
                } catch (e: Exception) {
                    extraPage?.fullPage = true
                    page.isolatedPage = true
                    splitDoublePages()
                    Timber.e("Cannot combine pages ${e.message}")
                    return supportHingeIfThere(imageBytes.inputStream())
                } ?: run {
                    extraPage?.fullPage = true
                    page.isolatedPage = true
                    splitDoublePages()
                    return supportHingeIfThere(imageBytes.inputStream())
                }
            imageBitmap2 = decodedBitmap2

            extraPage?.let { extraPage ->
                val shouldSubShiftAnyway =
                    !viewer.activity.manuallyShiftedPages &&
                        extraPage.isStartPage == true &&
                        extraPage.endPageConfidence == 0
                if (extraPage.index <= 2 &&
                    extraPage.endPageConfidence != 3 &&
                    extraPage.isStartPage == null &&
                    extraPage.fullPage == null
                ) {
                    extraPage.startPageConfidence = decodedBitmap2.isPagePadded(rightSide = isLTR)
                    if (extraPage.isStartPage == true) {
                        if (extraPage.endPageConfidence != null) {
                            extraPage.endPageConfidence = 0
                        }
                        shiftDoublePages(page.index == 0 || pages?.get(0)?.fullPage == true)
                        this.extraPage = null
                        return supportHingeIfThere(imageBytes.inputStream())
                    }
                } else if (shouldSubShiftAnyway && page.index == 1 && !viewer.config.shiftDoublePage) {
                    shiftDoublePages(true)
                    return supportHingeIfThere(imageBytes.inputStream())
                }
            }
            if (extraPage == null) {
                return supportHingeIfThere(imageBytes.inputStream())
            }
            val decodedBitmap1 =
                imageBitmap ?: try {
                    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                } catch (e: Exception) {
                    page.fullPage = true
                    splitDoublePages()
                    Timber.e("Cannot combine pages ${e.message}")
                    return supportHingeIfThere(imageBytes.inputStream())
                } ?: run {
                    page.fullPage = true
                    splitDoublePages()
                    return supportHingeIfThere(imageBytes.inputStream())
                }
            imageBitmap = decodedBitmap1

            val effectiveGap = SpreadPairingHelper.effectiveSpreadGapPx(viewer.config.hingeGapSize, viewer.config.spreadGapPx)
            return ImageUtil.mergeBitmaps(decodedBitmap1, decodedBitmap2, isLTR, bg, effectiveGap, context) {
                scope.launchUI { setProgress(it) }
            }
        } finally {
            imageBitmap?.let { if (!it.isRecycled) it.recycle() }
            imageBitmap2?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    fun setProgress(progress: Int) {
        val scaledProgress = 85 * progress / 100 + 10
        progressBar.setProgress(scaledProgress, true)
    }

    private fun setExtraPageBitmap(
        imageBytes2: ByteArray,
        isLTR: Boolean,
    ): Bitmap? {
        val earlyImageBitmap2 = decodeBitmapOrNull(imageBytes2) ?: return null
        val paddedPageConfidence = earlyImageBitmap2.isPagePadded(rightSide = !isLTR)
        if (paddedPageConfidence == 3) {
            extraPage?.endPageConfidence = paddedPageConfidence
        }
        return earlyImageBitmap2
    }

    private fun decodeBitmapOrNull(bytes: ByteArray): Bitmap? {
        try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { return it }
        } catch (_: Exception) {
        }
        return try {
            ImageDecoder.open(ByteArrayInputStream(bytes)).use { it.decodeToBitmap() }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun supportHingeIfThere(imageStream: InputStream): InputStream {
        if (viewer.config.hingeGapSize > 0 && !ImageUtil.isAnimatedAndSupported(imageStream)) {
            val imageBytes = imageStream.readBytes()
            val imageBitmap =
                try {
                    BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                } catch (e: Exception) {
                    closeStreams(imageStream)
                    val wasNotFullPage = page.fullPage != true
                    page.fullPage = true
                    if (wasNotFullPage) {
                        splitDoublePages()
                    }
                    return imageBytes.inputStream()
                } ?: run {
                    closeStreams(imageStream)
                    val wasNotFullPage = page.fullPage != true
                    page.fullPage = true
                    if (wasNotFullPage) {
                        splitDoublePages()
                    }
                    return imageBytes.inputStream()
                }
            return try {
                val isLTR = (viewer !is R2LPagerViewer).xor(viewer.config.invertDoublePages)
                val bg = ThemeUtil.readerBackgroundColor(viewer.config.readerTheme)
                ImageUtil.padSingleImage(
                    imageBitmap = imageBitmap,
                    isLTR = isLTR,
                    atBeginning = if (viewer.config.doublePages) page.index == 0 else null,
                    background = bg,
                    hingeGap = viewer.config.hingeGapSize,
                    context = context,
                )
            } finally {
                if (!imageBitmap.isRecycled) {
                    imageBitmap.recycle()
                }
            }
        }
        return imageStream
    }

    private suspend fun closeStreams(
        stream1: InputStream?,
        stream2: InputStream? = null,
    ) {
        withContext(Dispatchers.IO) {
            stream1?.close()
            stream2?.close()
        }
    }

    private fun shiftDoublePages(shift: Boolean) {
        delayPageUpdate { viewer.activity.shiftDoublePages(shift, page) }
    }

    private fun splitDoublePages() {
        delayPageUpdate { viewer.splitDoublePages(page) }
    }

    private fun delayPageUpdate(callback: () -> Unit) {
        scope.launchUI {
            callback()
            if (extraPage?.fullPage == true || page.fullPage == true) {
                extraPage = null
            }
        }
    }

    private fun getBGType(
        readerTheme: Int,
        useAmbientEdge: Boolean,
        context: Context,
    ): Int =
        when {
            useAmbientEdge -> 100
            ReaderBackgroundColor.fromPreference(readerTheme) == ReaderBackgroundColor.SMART_THEME ->
                if (context.isInNightMode()) 2 else 1
            else -> 0 + (context.resources.configuration?.orientation ?: 0) * 10
        } + item.hashCode()
}

private const val BG_SAMPLE_TARGET_PX = 256
private const val ZOOM_STEP = 1.25f

/** Per-tick scale multiplier at full rate for [PagerPageHolder.zoomBy]'s held zoom. */
private const val ZOOM_HOLD_FACTOR = 1.035f
