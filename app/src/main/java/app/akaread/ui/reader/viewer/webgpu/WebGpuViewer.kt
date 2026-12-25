package app.akaread.ui.reader.viewer.webgpu

import android.app.ActivityManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.ColorFilter
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.core.content.getSystemService
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import ca.mpreg.imagedecoder.ImageDecoder
import ca.mpreg.webgpuviewer.closeTo
import ca.mpreg.webgpuviewer.filter.FilterLut3d
import ca.mpreg.webgpuviewer.renderer.GainmapInput
import ca.mpreg.webgpuviewer.renderer.Image
import ca.mpreg.webgpuviewer.renderer.ImageFilter
import ca.mpreg.webgpuviewer.renderer.Sampler
import ca.mpreg.webgpuviewer.transition.TransitionBasic
import ca.mpreg.webgpuviewer.transition.TransitionCube
import ca.mpreg.webgpuviewer.transition.TransitionCubeOuter
import ca.mpreg.webgpuviewer.transition.TransitionFade
import ca.mpreg.webgpuviewer.transition.TransitionFadeWhite
import ca.mpreg.webgpuviewer.transition.TransitionFlip
import ca.mpreg.webgpuviewer.transition.TransitionFlipLeft
import ca.mpreg.webgpuviewer.transition.TransitionFlipRight
import ca.mpreg.webgpuviewer.transition.TransitionNone
import ca.mpreg.webgpuviewer.transition.TransitionSphere
import ca.mpreg.webgpuviewer.transition.TransitionStackDown
import ca.mpreg.webgpuviewer.transition.TransitionStackLeft
import ca.mpreg.webgpuviewer.transition.TransitionStackRight
import ca.mpreg.webgpuviewer.transition.TransitionStackUp
import ca.mpreg.webgpuviewer.viewer.AnimationFrame
import ca.mpreg.webgpuviewer.viewer.ImagePage
import ca.mpreg.webgpuviewer.viewer.ImageViewer
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuousState
import ca.mpreg.webgpuviewer.viewer.ImageViewerState
import app.akaread.R
import app.akaread.data.download.DownloadManager
import app.akaread.di.fromAppGraph
import eu.kanade.tachiyomi.source.model.Page
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.reader.ReaderHost
import app.akaread.ui.reader.loader.HttpPageLoader
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.model.ViewerChapters
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReaderBackgroundColor
import app.akaread.ui.reader.viewer.AmbientEdgeColorSampler
import app.akaread.ui.reader.viewer.BaseViewer
import app.akaread.ui.reader.viewer.PAN_STEP
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.ui.reader.viewer.WHEEL_ZOOM_FACTOR
import app.akaread.ui.reader.viewer.hasMissingChapters
import app.akaread.ui.reader.viewer.usesPagedCropBorders
import app.akaread.ui.reader.viewer.navigation.DisabledNavigation
import app.akaread.ui.reader.viewer.navigation.EdgeNavigation
import app.akaread.ui.reader.viewer.navigation.KindlishNavigation
import app.akaread.ui.reader.viewer.navigation.LNavigation
import app.akaread.ui.reader.viewer.navigation.RightAndLeftNavigation
import app.akaread.ui.reader.viewer.pager.PagerConfig
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.system.getResourceColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.TreeSet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow

private const val SCALE_TYPE_FIT_WIDTH = 3
private const val SCALE_TYPE_FIT_HEIGHT = 4
private const val SCALE_TYPE_ORIGINAL = 5
internal const val ZOOM_STEP_FACTOR = 1.25f

open class WebGpuViewer(
    val activity: ReaderActivity,
    override val isReversed: Boolean,
    val isVertical: Boolean,
    override val isContinuous: Boolean = false,
    val viewerState: ImageViewerState = ImageViewerState(isVertical = isVertical, isReversed = isReversed),
) : BaseViewer {
    protected val host: ReaderHost
        get() = activity

    val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }

    override val supportsCropBorders: Boolean = true
    override val supportsDoublePages: Boolean
        get() = !isContinuous
    override val supportsShiftDoublePage: Boolean
        get() = !isContinuous

    @Volatile
    private var doublePageShifted: Boolean = false

    @Volatile
    private var virtualBlankPageAtStart: Boolean = activity.preferences.virtualBlankPageAtStart().get()

    @Volatile
    private var dualPageOverride: Boolean? = null

    @Volatile
    var hingeGapSize: Int = 0
        set(value) {
            if (field != value) {
                field = value
                viewerState.invalidate()
            }
        }

    override val isDoublePageShifted: Boolean
        get() = doublePageShifted

    protected val preferences get() = activity.preferences

    @Volatile
    protected var usePageTransitions: Boolean = activity.preferences.pageTransitions().get()

    protected val scope = MainScope()

    private val decodeWorkerCount =
        computeWebGpuDecodeWorkerCount(
            isLowRamDevice = activity.getSystemService<ActivityManager>()?.isLowRamDevice == true,
        )
    private val decodeThreadCounter = AtomicInteger(1)
    private val decodeExecutor =
        Executors.newFixedThreadPool(decodeWorkerCount) { runnable ->
            Thread(runnable, "WebGpuViewer-Decode-${decodeThreadCounter.getAndIncrement()}").apply { isDaemon = true }
        }
    private val decodeDispatcher = decodeExecutor.asCoroutineDispatcher()
    private val gpuUploadMutex = Mutex()

    private val animationDispatcher = Dispatchers.Default.limitedParallelism(2)

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = Object()

    @Volatile
    private var destroyed = false

    @Volatile
    private var cachedBackgroundColor: Int? = null

    private val pageCache = LinkedHashMap<PageKey, ViewerPage>()
    private val decodeQueue = ArrayDeque<ViewerReaderPage>()
    private val loadJobs = HashMap<PageKey, Job>()
    private val watchJobs = HashMap<PageKey, Job>()
    private val loneIndices = HashMap<Long?, TreeSet<Int>>()
    private val chapterPreloadsInFlight = HashSet<Long?>()
    private val deferredCleanup = mutableListOf<ImagePage>()

    var pageColorFilter: ColorFilter? = null
        private set

    private val colorFilterPass = FilterLut3d()

    private var activeImageFilters: List<ImageFilter> = emptyList()

    private var navigator: ViewerNavigation = buildNavigator()

    @Volatile
    var viewerChapters: ViewerChapters? = null

    @Volatile
    var currentPage: ViewerPage? = null

    @Volatile
    private var pinnedFromPage: ImagePage? = null

    private val wideAspect = 1.2f
    private val pairAspectTolerance = 0.1f

    private val composeView: ComposeView by lazy {
        ComposeView(activity).apply {
            layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                AppComposeTheme {
                    Content(modifier = Modifier.fillMaxSize())
                }
            }
        }
    }

    internal enum class SpreadPosition {
        LEFT,
        RIGHT,
        SINGLE,
    }

    private sealed class PageKey {
        data class Reader(
            val chapterId: Long?,
            val index: Int,
        ) : PageKey()

        data class Transition(
            val prevId: Long?,
            val nextId: Long?,
        ) : PageKey()
    }

    enum class PageState {
        IDLE,
        QUEUED,
        LOADING,
        DECODING,
    }

    abstract class ViewerPage {
        abstract val prevChapter: ReaderChapter?
        abstract val nextChapter: ReaderChapter?
        abstract val prev: ViewerPage?
        abstract val next: ViewerPage?

        @Volatile
        var state: PageState = PageState.IDLE

        @Volatile
        open var imagePage: ImagePage = ImagePage.Dummy(400, 400)

        open val isDecoded = true
    }

    inner class ViewerTransitionPage(
        override val prevChapter: ReaderChapter?,
        override val nextChapter: ReaderChapter?,
    ) : ViewerPage() {
        override var imagePage: ImagePage = TransitionPage(this@WebGpuViewer, prevChapter, nextChapter)

        override val prev: ViewerPage?
            get() = prevChapter?.pages?.lastOrNull()?.let { getPage(it, currentPage) }

        override val next: ViewerPage?
            get() = nextChapter?.pages?.firstOrNull()?.let { getPage(it, currentPage) }
    }

    inner class ViewerReaderPage(
        val page: ReaderPage,
    ) : ViewerPage() {
        var spreadPage: ImagePage.ImageSpread? = null

        @Volatile
        internal var taggedSpreadPosition: SpreadPosition? = null

        internal val aspectRatio: Float?
            get() =
                (imagePage as? ImagePage.ImageSingle)?.takeIf { it !is ImagePage.Compose }?.let {
                    val height = it.trimHeight
                    if (it.isDecoded && height > 0) it.trimWidth.toFloat() / height else null
                }

        internal val spreadPosition: SpreadPosition
            get() {
                taggedSpreadPosition?.let { return it }
                if (standsAlone) return SpreadPosition.SINGLE
                return derivedSpreadPosition(page)
            }

        internal val standsAlone: Boolean
            get() = taggedSpreadPosition == SpreadPosition.SINGLE || (aspectRatio ?: 0f) > wideAspect

        override var imagePage: ImagePage = ProgressPage(this@WebGpuViewer)

        override val isDecoded
            get() =
                imagePage.let {
                    it !is ImagePage.Compose && (it as? ImagePage.ImageSingle)?.isDecoded == true
                }

        override val prevChapter: ReaderChapter?
            get() =
                when (page.chapter) {
                    viewerChapters?.currChapter -> viewerChapters?.prevChapter
                    viewerChapters?.nextChapter -> viewerChapters?.currChapter
                    else -> null
                }

        override val nextChapter: ReaderChapter?
            get() =
                when (page.chapter) {
                    viewerChapters?.currChapter -> viewerChapters?.nextChapter
                    viewerChapters?.prevChapter -> viewerChapters?.currChapter
                    else -> null
                }

        override val prev: ViewerPage?
            get() =
                page.chapter.pages?.let { pages ->
                    pages.getOrNull(page.index - 1)?.let { getPage(it, currentPage) } ?: run {
                        val prevChapter = prevChapter ?: return@run getPage(null, page.chapter, currentPage)
                        if (prevChapter.state !is ReaderChapter.State.Loaded) {
                            requestChapterPreload(prevChapter)
                        }
                        val mustShowTransition =
                            shouldInsertWebGpuTransition(
                                alwaysShowTransition = preferences.alwaysShowChapterTransition().get(),
                                hasMissingChapters = hasMissingChapters(page.chapter, prevChapter),
                                adjacentPagesLoaded = prevChapter.pages != null,
                            )
                        if (mustShowTransition) {
                            getPage(prevChapter, page.chapter, currentPage)
                        } else {
                            prevChapter.pages?.lastOrNull()?.let { getPage(it, currentPage) }
                        }
                    }
                }

        override val next: ViewerPage?
            get() =
                page.chapter.pages?.let { pages ->
                    pages.getOrNull(page.index + 1)?.let { getPage(it, currentPage) } ?: run {
                        val nextChapter = nextChapter ?: return@run getPage(page.chapter, null, currentPage)
                        if (nextChapter.state !is ReaderChapter.State.Loaded) {
                            requestChapterPreload(nextChapter)
                        }
                        val mustShowTransition =
                            shouldInsertWebGpuTransition(
                                alwaysShowTransition = preferences.alwaysShowChapterTransition().get(),
                                hasMissingChapters = hasMissingChapters(nextChapter, page.chapter),
                                adjacentPagesLoaded = nextChapter.pages != null,
                            )
                        if (mustShowTransition) {
                            getPage(page.chapter, nextChapter, currentPage)
                        } else {
                            nextChapter.pages?.firstOrNull()?.let { getPage(it, currentPage) }
                        }
                    }
                }
    }

    init {
        applyViewerPreferences(resetPages = false)
        applyImageFilters()
        initNavigationOverlay()

        viewerState.apply {
            fetchPage = fetch@{ index ->
                val current = currentPage ?: return@fetch null
                if (index == 0) {
                    return@fetch buildSpreadPage(getSpreadAnchor(current))
                }
                var page = current
                val step = if (index > 0) 1 else -1
                repeat(abs(index)) {
                    page = nextPage(page, step) ?: return@fetch null
                }
                buildSpreadPage(page)
            }

            onRenderUnavailable = { reason ->
                Timber.e("WebGPU renderer unavailable: %s", reason)
                this@WebGpuViewer.scope.launch {
                    if (!destroyed) {
                        activity.fallbackFromWebGpuToStandard()
                    }
                }
            }

            onPageChange = onPageChange@{ delta ->
                val current = currentPage ?: return@onPageChange
                var next = current
                val step = if (delta > 0) 1 else -1
                repeat(abs(delta)) {
                    next = nextPage(next, step) ?: return@onPageChange
                }
                currentPage = next

                val settled = next
                this@WebGpuViewer.scope.launch {
                    if (!isContinuous) {
                        val isEndOfManga = settled is ViewerTransitionPage && settled.nextChapter == null
                        if (isEndOfManga) {
                            host.showMenu()
                        } else if (!activity.isScrollingThroughPagesOrChapters && settled !is ViewerTransitionPage) {
                            host.hideMenu()
                        }
                        reportPageSelected(settled)
                        if (settled is ViewerTransitionPage) {
                            onTransitionPageActive(settled.prevChapter, settled.nextChapter)
                        }
                    }
                    preloadPages(settled)
                }
            }

            onTap = { offset ->
                handleTap(offset.x, offset.y)
            }

            onLongTap = { _ ->
                if (activity.menuVisible || preferences.readWithLongTap().get()) {
                    resolveLongTapPage()?.let { readerPage ->
                        host.onPageLongTap(readerPage.page, spreadPartner(readerPage)?.page)
                    }
                }
            }
        }

        repeat(decodeWorkerCount) {
            scope.launch(decodeDispatcher) {
                runDecodeLoop()
            }
        }

        observePreferences()
    }

    protected open fun resolveLongTapPage(): ViewerReaderPage? = currentPage as? ViewerReaderPage

    protected open fun onPageDecoded(page: ViewerReaderPage) {}

    protected open fun onChapterTargetSelected(
        targetPage: ReaderPage,
        requestedScrollFraction: Float,
    ) {}

    protected open fun onWebtoonSidePaddingChanged(sidePadding: Int) {}

    protected open fun onBackgroundColorChanged(color: Int) {}

    private fun initNavigationOverlay() {
        val newUserPref =
            if (isContinuous) {
                preferences.showNavigationOverlayNewUserWebtoon()
            } else {
                preferences.showNavigationOverlayNewUser()
            }
        val isNewUser = newUserPref.get()
        if (isNewUser) {
            newUserPref.set(false)
        }
        val showOnStart = isNewUser || preferences.showNavigationOverlayOnStart().get()
        activity.binding.navigationOverlay.setNavigation(navigator, showOnStart)
    }

    private fun observePreferences() {
        preferences
            .readerTheme()
            .asFlow()
            .drop(1)
            .onEach { applyViewerPreferences(resetPages = true) }
            .launchIn(scope)
        preferences
            .bookFoldShadowEnabled()
            .asFlow()
            .drop(1)
            .onEach {
                applyTransition()
                viewerState.invalidate()
            }.launchIn(scope)
        preferences
            .virtualBlankPageAtStart()
            .asFlow()
            .drop(1)
            .onEach { enabled ->
                if (!isContinuous && virtualBlankPageAtStart != enabled) {
                    virtualBlankPageAtStart = enabled
                    synchronized(lock) {
                        pageCache.values.forEach { (it as? ViewerReaderPage)?.spreadPage = null }
                        currentPage = currentPage?.let { getSpreadAnchor(it) }
                    }
                    currentPage?.let {
                        reportPageSelected(it)
                        preloadPages(it)
                    }
                    viewerState.invalidate()
                }
            }.launchIn(scope)
        preferences
            .cropBorders()
            .asFlow()
            .drop(1)
            .onEach { if (usesPagedCropBorders) applyViewerPreferences(resetPages = true) }
            .launchIn(scope)
        preferences
            .cropBordersWebtoon()
            .asFlow()
            .drop(1)
            .onEach { if (!usesPagedCropBorders) applyViewerPreferences(resetPages = true) }
            .launchIn(scope)
        preferences
            .webgpuUpscaler()
            .asFlow()
            .drop(1)
            .onEach { applySamplers() }
            .launchIn(scope)
        preferences
            .webgpuDownscaler()
            .asFlow()
            .drop(1)
            .onEach { applySamplers() }
            .launchIn(scope)
        preferences
            .webgpuTransitionAnimation()
            .asFlow()
            .drop(1)
            .onEach { applyTransition() }
            .launchIn(scope)
        preferences
            .webgpuAnime4k()
            .asFlow()
            .drop(1)
            .onEach { applyImageFilters() }
            .launchIn(scope)
        preferences
            .webgpuAutoLevels()
            .asFlow()
            .drop(1)
            .onEach { applyImageFilters() }
            .launchIn(scope)
        preferences
            .webgpuAutoLevelsWhiteThreshold()
            .asFlow()
            .drop(1)
            .onEach { applyImageFilters() }
            .launchIn(scope)
        preferences
            .webgpuAutoLevelsStrength()
            .asFlow()
            .drop(1)
            .onEach { applyImageFilters() }
            .launchIn(scope)
        preferences
            .webgpuColorizationPreset()
            .asFlow()
            .drop(1)
            .onEach { applyImageFilters() }
            .launchIn(scope)
        preferences
            .webgpuEinkPreset()
            .asFlow()
            .drop(1)
            .onEach { applyImageFilters() }
            .launchIn(scope)
        preferences
            .pagerCutoutBehavior()
            .asFlow()
            .drop(1)
            .onEach { applyCutoutMode() }
            .launchIn(scope)
        preferences
            .pageLayout()
            .asFlow()
            .drop(1)
            .onEach {
                if (!isContinuous) {
                    dualPageOverride = null
                    if (!isDualPageMode()) {
                        doublePageShifted = false
                    }
                    applyViewerPreferences(resetPages = true)
                    activity.invalidateOptionsMenu()
                }
            }.launchIn(scope)
        preferences
            .imageScaleType()
            .asFlow()
            .drop(1)
            .onEach { if (!isContinuous) applyViewerPreferences(resetPages = true) }
            .launchIn(scope)
        preferences
            .zoomStart()
            .asFlow()
            .drop(1)
            .onEach { if (!isContinuous) applyViewerPreferences(resetPages = true) }
            .launchIn(scope)
        preferences
            .landscapeZoom()
            .asFlow()
            .drop(1)
            .onEach { if (!isContinuous) applyViewerPreferences(resetPages = true) }
            .launchIn(scope)
        preferences
            .webtoonDoubleTapZoomEnabled()
            .asFlow()
            .drop(1)
            .onEach { enabled ->
                if (isContinuous) {
                    viewerState.doubleTapGesturesEnabled = enabled
                }
            }.launchIn(scope)
        preferences
            .webtoonEnableZoomOut()
            .asFlow()
            .drop(1)
            .onEach { enabled ->
                if (isContinuous) {
                    (viewerState as? ImageViewerContinuousState)?.let { state ->
                        state.minScale = resolveWebGpuContinuousMinScale(enabled)
                        state.invalidate()
                    }
                }
            }.launchIn(scope)
        preferences
            .alwaysShowChapterTransition()
            .asFlow()
            .drop(1)
            .onEach {
                currentPage?.let { preloadPages(it) }
                viewerState.invalidate()
            }.launchIn(scope)
        preferences
            .webtoonSidePadding()
            .asFlow()
            .drop(1)
            .onEach { padding ->
                if (isContinuous) {
                    onWebtoonSidePaddingChanged(padding)
                }
            }.launchIn(scope)
        preferences
            .pageTransitions()
            .asFlow()
            .drop(1)
            .onEach { usePageTransitions = it }
            .launchIn(scope)
        preferences
            .invertDoublePages()
            .asFlow()
            .drop(1)
            .onEach {
                if (!isContinuous) {
                    currentPage?.let { reportPageSelected(it) }
                }
            }.launchIn(scope)
        preferences
            .navigationModePager()
            .asFlow()
            .drop(1)
            .onEach {
                if (!isContinuous) {
                    navigator = buildNavigator()
                    activity.binding.navigationOverlay.setNavigation(navigator, true)
                }
            }.launchIn(scope)
        preferences
            .navigationModeWebtoon()
            .asFlow()
            .drop(1)
            .onEach {
                if (isContinuous) {
                    navigator = buildNavigator()
                    activity.binding.navigationOverlay.setNavigation(navigator, true)
                }
            }.launchIn(scope)
        preferences
            .pagerNavInverted()
            .asFlow()
            .drop(1)
            .onEach {
                if (!isContinuous) {
                    navigator = buildNavigator()
                    activity.binding.navigationOverlay.showNavigationAgain()
                }
            }.launchIn(scope)
        preferences
            .webtoonNavInverted()
            .asFlow()
            .drop(1)
            .onEach {
                if (isContinuous) {
                    navigator = buildNavigator()
                    activity.binding.navigationOverlay.showNavigationAgain()
                }
            }.launchIn(scope)
    }

    private fun buildNavigator(): ViewerNavigation {
        val mode =
            if (isContinuous) {
                preferences.navigationModeWebtoon().get()
            } else {
                preferences.navigationModePager().get()
            }
        val invert =
            if (isContinuous) {
                preferences.webtoonNavInverted().get()
            } else {
                preferences.pagerNavInverted().get()
            }
        val defaultNav =
            when {
                isContinuous || isVertical -> LNavigation()
                else -> RightAndLeftNavigation()
            }
        return when (mode) {
            1 -> LNavigation()
            2 -> KindlishNavigation()
            3 -> EdgeNavigation()
            4 -> RightAndLeftNavigation()
            5 -> DisabledNavigation()
            else -> defaultNav
        }.also { it.invertMode = invert }
    }

    private fun handleTap(
        x: Float,
        y: Float,
    ) {
        when (resolveWebGpuTapAction(x, y, navigator)) {
            ViewerNavigation.NavigationRegion.MENU -> host.toggleMenu()
            ViewerNavigation.NavigationRegion.NEXT -> moveToNext()
            ViewerNavigation.NavigationRegion.PREV -> moveToPrevious()
            ViewerNavigation.NavigationRegion.RIGHT -> moveRight()
            ViewerNavigation.NavigationRegion.LEFT -> moveLeft()
        }
    }

    internal fun readerBackgroundColor(): Int =
        cachedBackgroundColor
            ?: when (ReaderBackgroundColor.fromPreference(preferences.readerTheme().get())) {
                ReaderBackgroundColor.WHITE -> Color.WHITE
                ReaderBackgroundColor.BLACK -> Color.BLACK
                ReaderBackgroundColor.GRAY -> Color.rgb(32, 33, 37)
                ReaderBackgroundColor.SMART_PAGE,
                ReaderBackgroundColor.SMART_THEME,
                ->
                    activity.getResourceColor(R.attr.background)
            }.also { cachedBackgroundColor = it }

    private fun applySamplers() {
        val resolved =
            WebGpuViewerPreferences.resolve(
                upscalerPref = preferences.webgpuUpscaler().get(),
                downscalerPref = preferences.webgpuDownscaler().get(),
                transitionPref = preferences.webgpuTransitionAnimation().get(),
            )
        viewerState.upscaler =
            when (resolved.upscaler) {
                WebGpuUpscaler.CATMULL_ROM -> Sampler.catmullRom()
                WebGpuUpscaler.BOX -> Sampler.box()
            }
        viewerState.downscaler =
            when (resolved.downscaler) {
                WebGpuDownscaler.BOX -> Sampler.box()
                WebGpuDownscaler.CATMULL_ROM -> Sampler.catmullRom()
            }
        viewerState.invalidate()
    }

    private fun applyImageFilters() {
        val nextFilters =
            buildWebGpuImageFilters(
                WebGpuShaderSettings(
                    anime4kEnabled = preferences.webgpuAnime4k().get(),
                    autoLevelsEnabled = preferences.webgpuAutoLevels().get(),
                    autoLevelsWhiteThresholdPercent = preferences.webgpuAutoLevelsWhiteThreshold().get(),
                    autoLevelsStrengthPercent = preferences.webgpuAutoLevelsStrength().get(),
                    colorizationPreset = WebGpuColorizationPreset.fromPreference(preferences.webgpuColorizationPreset().get()),
                    einkPreset = WebGpuEinkPreset.fromPreference(preferences.webgpuEinkPreset().get()),
                ),
            )
        val previousFilters = activeImageFilters
        activeImageFilters = nextFilters
        viewerState.imageFilters = nextFilters
        previousFilters.forEach { it.cleanup() }
        viewerState.invalidate()
    }

    private fun applyTransition() {
        if (!isContinuous && !isVertical && preferences.bookFoldShadowEnabled().get()) {
            viewerState.transition =
                when {
                    isDualPageMode() -> TransitionFlip
                    isReversed -> TransitionFlipRight
                    else -> TransitionFlipLeft
                }
            return
        }
        val transition = WebGpuTransitionAnimation.fromPreference(preferences.webgpuTransitionAnimation().get())
        viewerState.transition =
            when (transition) {
                WebGpuTransitionAnimation.BASIC -> if (isVertical) TransitionBasic.Vertical else TransitionBasic
                WebGpuTransitionAnimation.FLIP -> TransitionFlip
                WebGpuTransitionAnimation.FLIP_LEFT -> TransitionFlipLeft
                WebGpuTransitionAnimation.FLIP_RIGHT -> TransitionFlipRight
                WebGpuTransitionAnimation.STACK_LEFT -> TransitionStackLeft
                WebGpuTransitionAnimation.STACK_RIGHT -> TransitionStackRight
                WebGpuTransitionAnimation.STACK_UP -> TransitionStackUp
                WebGpuTransitionAnimation.STACK_DOWN -> TransitionStackDown
                WebGpuTransitionAnimation.SPHERE -> TransitionSphere
                WebGpuTransitionAnimation.CUBE_INSIDE -> TransitionCube
                WebGpuTransitionAnimation.CUBE_OUTSIDE -> TransitionCubeOuter
                WebGpuTransitionAnimation.FADE -> TransitionFade
                WebGpuTransitionAnimation.FADE_WHITE -> TransitionFadeWhite
                WebGpuTransitionAnimation.NONE -> TransitionNone
            }
    }

    private fun applyCutoutMode() {
        when (preferences.pagerCutoutBehavior().get()) {
            PagerConfig.CUTOUT_IGNORE -> viewerState.avoidCutout = false
            PagerConfig.CUTOUT_START_EXTENDED -> {
                viewerState.avoidCutout = true
                viewerState.alwaysAvoidCutout = true
            }
            else -> {
                viewerState.avoidCutout = true
                viewerState.alwaysAvoidCutout = false
            }
        }
    }

    private fun applyViewerPreferences(resetPages: Boolean) {
        cachedBackgroundColor = null
        val bgColor = readerBackgroundColor()
        if (resetPages) {
            onBackgroundColorChanged(bgColor)
        }
        applyTransition()
        applyCutoutMode()
        applySamplers()
        viewerState.doubleTapGesturesEnabled =
            if (isContinuous) {
                preferences.webtoonDoubleTapZoomEnabled().get()
            } else {
                true
            }
        (viewerState as? ImageViewerContinuousState)?.let { state ->
            state.backgroundColor = bgColor
            state.cropBorders = cropBorders
            state.minScale = resolveWebGpuContinuousMinScale(preferences.webtoonEnableZoomOut().get())
            if (this is WebGpuViewerContinuous && useGap) {
                state.pageGap = 0.02f
            }
        }
        if (!resetPages) return

        synchronized(lock) {
            decodeQueue.clear()
            loadJobs.values.forEach { it.cancel() }
            loadJobs.clear()
            watchJobs.values.forEach { it.cancel() }
            watchJobs.clear()
            pageCache.values.forEach {
                it.state = PageState.IDLE
                (it as? ViewerReaderPage)?.spreadPage?.let(::cleanupImage)
                cleanupImage(it.imagePage)
            }
            pageCache.clear()

            currentPage =
                (currentPage as? ViewerReaderPage)?.page?.let { getPage(it) }
                    ?: (currentPage as? ViewerTransitionPage)?.let {
                        getPage(it.prevChapter, it.nextChapter)
                    }
            currentPage?.let { preloadPages(it) }
        }
        viewerState.invalidate()
    }

    @Composable
    protected open fun Content(modifier: Modifier) {
        ImageViewer(modifier = modifier, state = viewerState)
    }

    override fun getView(): View = composeView

    override fun setPageColorFilter(filter: ColorFilter?) {
        pageColorFilter = filter
        val lut = buildLutFromColorFilter(filter)
        colorFilterPass.lut = lut
        colorFilterPass.enabled = lut != null
        viewerState.filters.filters = if (lut != null) listOf(colorFilterPass) else emptyList()
        viewerState.invalidate()
    }

    override fun isAtEndOfReader(): Boolean {
        val current = currentPage
        return current is ViewerTransitionPage && current.nextChapter == null
    }

    override fun isZoomedIn(): Boolean {
        val page = viewerState.getPage(0) ?: return false
        return page.scale > page.homeScale + 0.01f
    }

    override fun zoomIn() {
        applyZoomFactor(ZOOM_STEP_FACTOR)
    }

    override fun zoomOut() {
        applyZoomFactor(1f / ZOOM_STEP_FACTOR)
    }

    override fun zoomBy(rate: Float) {
        if (rate == 0f) return
        applyZoomFactor(1f + rate * 0.04f)
    }

    override fun pan(
        dxRatio: Float,
        dyRatio: Float,
    ) {
        val page = viewerState.getPage(0) ?: return
        val scale = page.scale
        val targetX = (page.x - dxRatio / scale).coerceIn(page.minX(scale), page.maxX(scale))
        val targetY = (page.y - dyRatio / scale).coerceIn(page.minY(scale), page.maxY(scale))
        page.setPos(targetX, targetY, scale)
    }

    protected open fun applyZoomFactor(factor: Float) {
        if (viewerState.width <= 0 || viewerState.height <= 0) return
        val page = viewerState.getPage(0) ?: return
        val scale = (page.scale * factor).coerceIn(page.homeScale, page.maxScale)
        page.setPos(
            page.x.coerceIn(page.minX(scale), page.maxX(scale)),
            page.y.coerceIn(page.minY(scale), page.maxY(scale)),
            scale,
        )
    }

    override fun destroy() {
        destroyed = true
        scope.cancel()
        decodeExecutor.shutdownNow()
        decodeDispatcher.close()

        synchronized(lock) {
            decodeQueue.clear()
            loadJobs.values.forEach { it.cancel() }
            loadJobs.clear()
            watchJobs.values.forEach { it.cancel() }
            watchJobs.clear()
            pinnedFromPage = null
            pageCache.values.forEach {
                it.state = PageState.IDLE
                (it as? ViewerReaderPage)?.spreadPage?.cleanup()
                it.imagePage.cleanup()
            }
            pageCache.clear()
            deferredCleanup.forEach { it.cleanup() }
            deferredCleanup.clear()
            loneIndices.clear()
            chapterPreloadsInFlight.clear()
            lock.notifyAll()
        }
        viewerState.imageFilters = emptyList()
        activeImageFilters.forEach { it.cleanup() }
        activeImageFilters = emptyList()
        colorFilterPass.cleanup()
    }

    open val preloadAhead = 5
    open val preloadBehind = 2

    open val cacheSize: Int
        get() = 1 + preloadAhead + preloadBehind + if (isDualPageMode()) 3 else 1

    protected val cropBorders: Boolean
        get() =
            if (usesPagedCropBorders) {
                preferences.cropBorders().get()
            } else {
                preferences.cropBordersWebtoon().get()
            }

    private val zoomStartPosition: Int
        get() =
            resolveWebGpuZoomStartPosition(
                pref = preferences.zoomStart().get(),
                isVertical = isVertical,
                isReversed = isReversed,
            )

    fun isDualPageMode(): Boolean {
        if (isContinuous) return false
        dualPageOverride?.let { return it }
        return when (preferences.pageLayout().get()) {
            PageLayout.DOUBLE_PAGES.value -> true
            PageLayout.AUTOMATIC.value -> {
                val width = viewerState.width
                val height = viewerState.height
                if (width > 0 && height > 0) {
                    width.toFloat() / height > 1f
                } else {
                    activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                }
            }
            else -> false
        }
    }

    fun setDualPageOverride(enabled: Boolean?) {
        if (isContinuous || dualPageOverride == enabled) return
        dualPageOverride = enabled
        if (!isDualPageMode()) {
            doublePageShifted = false
        }
        applyTransition()
        synchronized(lock) {
            pageCache.values.forEach { (it as? ViewerReaderPage)?.spreadPage = null }
            currentPage = currentPage?.let { getSpreadAnchor(it) }
        }
        currentPage?.let {
            reportPageSelected(it)
            preloadPages(it)
        }
        viewerState.invalidate()
    }

    private val anchorPosition get() = if (isReversed) SpreadPosition.RIGHT else SpreadPosition.LEFT
    private val partnerPosition get() = if (isReversed) SpreadPosition.LEFT else SpreadPosition.RIGHT

    override fun toggleDoublePageShift() {
        doublePageShifted = !doublePageShifted
        synchronized(lock) {
            pageCache.values.forEach { (it as? ViewerReaderPage)?.spreadPage = null }
            currentPage = currentPage?.let { getSpreadAnchor(it) }
        }
        currentPage?.let {
            reportPageSelected(it)
            preloadPages(it)
        }
        viewerState.invalidate()
    }

    private fun derivedSpreadPosition(page: ReaderPage): SpreadPosition {
        if (!isDualPageMode()) return SpreadPosition.SINGLE
        val previousLone = synchronized(lock) { loneIndices[page.chapter.chapter.id]?.lower(page.index) }
        val offset = spreadOffset(page.index, previousLone, doublePageShifted xor virtualBlankPageAtStart)
        return if (offset >= 0 && offset % 2 == 0) anchorPosition else partnerPosition
    }

    private fun noteIfLone(page: ViewerReaderPage) {
        val indices = loneIndices.getOrPut(page.page.chapter.chapter.id) { TreeSet() }
        if (page.standsAlone) indices.add(page.page.index) else indices.remove(page.page.index)
    }

    private fun canPairShapes(
        anchor: ViewerReaderPage,
        partner: ViewerReaderPage,
    ): Boolean {
        if (anchor.taggedSpreadPosition != null && partner.taggedSpreadPosition != null) return true
        val a = anchor.aspectRatio ?: return true
        val b = partner.aspectRatio ?: return true
        return abs(a - b) <= pairAspectTolerance
    }

    private fun getSpreadAnchor(page: ViewerPage): ViewerPage {
        if (!isDualPageMode() || page !is ViewerReaderPage) return page
        if (page.spreadPosition == partnerPosition) {
            val prev = page.prev as? ViewerReaderPage ?: return page
            if (prev.page.chapter == page.page.chapter &&
                prev.spreadPosition == anchorPosition &&
                canPairShapes(prev, page)
            ) {
                return prev
            }
        }
        return page
    }

    private fun spreadPartner(page: ViewerReaderPage): ViewerReaderPage? {
        if (!isDualPageMode() || page.spreadPosition != anchorPosition) return null
        val next = (page.next as? ViewerReaderPage)?.takeIf { it.page.chapter == page.page.chapter } ?: return null
        return next.takeIf { it.spreadPosition == partnerPosition && canPairShapes(page, it) }
    }

    private fun reportPageSelected(page: ViewerPage) {
        val readerPage = page as? ViewerReaderPage ?: return
        val partner = spreadPartner(readerPage)
        host.onPageSelected(readerPage.page, partner != null)
    }

    private fun buildSpreadPage(page: ViewerPage): ImagePage {
        if (page !is ViewerReaderPage || !isDualPageMode()) {
            return page.imagePage
        }
        val imagePage = page.imagePage
        if (page.spreadPosition == SpreadPosition.SINGLE) {
            page.spreadPage = null
            return imagePage
        }
        val partnerImagePage = spreadPartner(page)?.imagePage
        val left = if (page.spreadPosition == SpreadPosition.LEFT) imagePage else partnerImagePage
        val right = if (page.spreadPosition == SpreadPosition.RIGHT) imagePage else partnerImagePage
        val existing = page.spreadPage
        if (existing != null && existing.left === left && existing.right === right) {
            return existing
        }
        return ImagePage.ImageSpread(left, right).also { page.spreadPage = it }
    }

    private fun pageKey(page: ViewerPage): PageKey =
        when (page) {
            is ViewerReaderPage -> PageKey.Reader(page.page.chapter.chapter.id, page.page.index)
            is ViewerTransitionPage -> PageKey.Transition(page.prevChapter?.chapter?.id, page.nextChapter?.chapter?.id)
            else -> PageKey.Transition(null, null)
        }

    private fun findInCache(key: PageKey): ViewerPage? = pageCache[key]

    protected fun viewerPageFor(imagePage: ImagePage): ViewerPage? =
        synchronized(lock) {
            pageCache.values.firstOrNull { it.imagePage === imagePage }
        }

    private fun pageInCache(page: ViewerPage): Boolean = pageCache[pageKey(page)] === page

    private fun isPinnedImage(image: ImagePage): Boolean {
        val pinned = pinnedFromPage ?: return false
        if (pinned === image) return true
        return pinned is ImagePage.ImageSpread && (pinned.left === image || pinned.right === image)
    }

    private fun isPinned(page: ViewerPage): Boolean = isPinnedImage(page.imagePage)

    private fun cleanupImage(image: ImagePage) {
        if (isPinnedImage(image)) deferredCleanup.add(image) else image.cleanup()
    }

    private fun flushDeferredCleanup() {
        val iterator = deferredCleanup.iterator()
        while (iterator.hasNext()) {
            val image = iterator.next()
            if (!isPinnedImage(image)) {
                image.cleanup()
                iterator.remove()
            }
        }
    }

    private fun queueForDecode(
        page: ViewerReaderPage,
        prioritize: Boolean = false,
    ) {
        if (page.isDecoded) return
        when (page.state) {
            PageState.IDLE -> {
                page.state = PageState.QUEUED
                if (prioritize) {
                    decodeQueue.addLast(page)
                } else {
                    decodeQueue.addFirst(page)
                }
                lock.notify()
            }
            PageState.QUEUED -> {
                if (prioritize && decodeQueue.remove(page)) {
                    decodeQueue.addLast(page)
                }
            }
            PageState.LOADING, PageState.DECODING -> Unit
        }
    }

    private suspend fun runDecodeLoop() {
        try {
            while (!destroyed) {
                val page =
                    synchronized(lock) {
                        while (decodeQueue.isEmpty()) {
                            if (destroyed) return
                            lock.wait()
                        }
                        val candidate = decodeQueue.removeLast()
                        if (pageInCache(candidate) && !candidate.isDecoded) {
                            candidate.apply { state = PageState.DECODING }
                        } else {
                            if (pageInCache(candidate)) candidate.state = PageState.IDLE
                            null
                        }
                    } ?: continue

                try {
                    decodeReaderPage(page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (e !is Exception && e !is OutOfMemoryError) throw e
                    Timber.e(e, "WebGPU decodeReaderPage failed")
                    synchronized(lock) {
                        if (pageInCache(page) && !page.isDecoded && !page.imagePage.destroyed) {
                            val old = page.imagePage
                            page.imagePage = ErrorPage(this@WebGpuViewer, page, e)
                            page.state = PageState.IDLE
                            cleanupImage(old)
                            page.imagePage.invalidate()
                        } else if (pageInCache(page)) {
                            page.state = PageState.IDLE
                        }
                    }
                }
            }
        } catch (_: InterruptedException) {
        } catch (_: CancellationException) {
        } catch (e: Exception) {
            Timber.e(e, "WebGPU decode worker died")
        }
    }

    private fun evictFarthestPage(
        reference: ViewerPage? = null,
        keep: ViewerPage? = null,
    ): Boolean {
        val current = reference ?: currentPage ?: return false
        val candidates =
            pageCache.values
                .filter { it !== current && it !== keep && it !== currentPage && !isPinned(it) }
                .toMutableSet()
        if (candidates.isEmpty()) return false

        val reach = cacheSize

        fun findNext(page: ViewerPage): ViewerPage? =
            when (page) {
                is ViewerReaderPage -> {
                    val chapterId = page.page.chapter.chapter.id
                    val nextIndex = page.page.index + 1
                    candidates.find {
                        it is ViewerReaderPage &&
                            it.page.chapter.chapter.id == chapterId &&
                            it.page.index == nextIndex
                    } ?: candidates.find {
                        it is ViewerTransitionPage && it.prevChapter?.chapter?.id == chapterId
                    } ?: page.nextChapter?.chapter?.id?.let { nextChapterId ->
                        candidates.find {
                            it is ViewerReaderPage &&
                                it.page.chapter.chapter.id == nextChapterId &&
                                it.page.index == 0
                        }
                    }
                }
                is ViewerTransitionPage -> {
                    val nextChapterId = page.nextChapter?.chapter?.id
                    candidates.find {
                        it is ViewerReaderPage &&
                            it.page.chapter.chapter.id == nextChapterId &&
                            it.page.index == 0
                    }
                }
                else -> null
            }

        fun findPrev(page: ViewerPage): ViewerPage? =
            when (page) {
                is ViewerReaderPage -> {
                    val chapterId = page.page.chapter.chapter.id
                    val prevIndex = page.page.index - 1
                    candidates.find {
                        it is ViewerReaderPage &&
                            it.page.chapter.chapter.id == chapterId &&
                            it.page.index == prevIndex
                    } ?: candidates.find {
                        it is ViewerTransitionPage && it.nextChapter?.chapter?.id == chapterId
                    } ?: page.prevChapter?.let { prevChapter ->
                        prevChapter.pages?.lastIndex?.let { lastIndex ->
                            candidates.find {
                                it is ViewerReaderPage &&
                                    it.page.chapter.chapter.id == prevChapter.chapter.id &&
                                    it.page.index == lastIndex
                            }
                        }
                    }
                }
                is ViewerTransitionPage -> {
                    val prevChapterId = page.prevChapter?.chapter?.id
                    page.prevChapter?.pages?.lastIndex?.let { lastIndex ->
                        candidates.find {
                            it is ViewerReaderPage &&
                                it.page.chapter.chapter.id == prevChapterId &&
                                it.page.index == lastIndex
                        }
                    }
                }
                else -> null
            }

        var farthest: ViewerPage? = null
        var forward: ViewerPage? = current
        var backward: ViewerPage? = current

        for (i in 0 until reach) {
            if (candidates.isEmpty()) break
            forward = forward?.let { findNext(it) }
            backward = backward?.let { findPrev(it) }
            if (forward == null && backward == null) break
            if (forward != null && candidates.remove(forward)) farthest = forward
            if (backward != null && candidates.remove(backward)) farthest = backward
        }

        val toRemove = candidates.firstOrNull() ?: farthest ?: return false
        pageCache.remove(pageKey(toRemove))
        decodeQueue.remove(toRemove)
        toRemove.state = PageState.IDLE
        (toRemove as? ViewerReaderPage)?.spreadPage?.let(::cleanupImage)
        cleanupImage(toRemove.imagePage)
        return true
    }

    fun getPage(
        page: ReaderPage,
        referencePage: ViewerPage? = null,
    ): ViewerPage {
        val key = PageKey.Reader(page.chapter.chapter.id, page.index)
        return synchronized(lock) {
            findInCache(key) ?: ViewerReaderPage(page).also { newPage ->
                pageCache[key] = newPage
                val limit = cacheSize
                while (pageCache.size > limit) {
                    if (!evictFarthestPage(referencePage ?: newPage, keep = newPage)) break
                }
            }
        }
    }

    fun getPage(
        prevChapter: ReaderChapter?,
        nextChapter: ReaderChapter?,
        referencePage: ViewerPage? = null,
    ): ViewerPage {
        val key = PageKey.Transition(prevChapter?.chapter?.id, nextChapter?.chapter?.id)
        return synchronized(lock) {
            findInCache(key) ?: ViewerTransitionPage(prevChapter, nextChapter).also { newPage ->
                pageCache[key] = newPage
                val limit = cacheSize
                while (pageCache.size > limit) {
                    if (!evictFarthestPage(referencePage ?: newPage, keep = newPage)) break
                }
            }
        }
    }

    protected fun onTransitionPageActive(
        prevChapter: ReaderChapter?,
        nextChapter: ReaderChapter?,
    ) {
        val curr = viewerChapters?.currChapter
        val toChapter =
            when {
                prevChapter == null || nextChapter == null -> null
                prevChapter == curr -> nextChapter
                nextChapter == curr -> prevChapter
                else -> nextChapter
            } ?: return
        requestChapterPreload(toChapter, retryError = true)
    }

    protected fun requestChapterPreload(
        chapter: ReaderChapter,
        retryError: Boolean = false,
    ) {
        val chapterState = chapter.state
        val shouldRequest =
            chapterState is ReaderChapter.State.Wait ||
                (retryError && chapterState is ReaderChapter.State.Error)
        if (!shouldRequest) return
        val chapterId = chapter.chapter.id
        synchronized(lock) {
            if (!chapterPreloadsInFlight.add(chapterId)) return
        }
        scope.launch {
            try {
                host.requestPreload(chapter)
            } finally {
                synchronized(lock) { chapterPreloadsInFlight.remove(chapterId) }
            }
        }
    }

    private fun requestDownload(page: ViewerReaderPage) {
        val loader = page.page.chapter.pageLoader ?: return
        synchronized(lock) {
            loadJobs.remove(pageKey(page))?.cancel()
            val start = if (loader is HttpPageLoader) CoroutineStart.UNDISPATCHED else CoroutineStart.DEFAULT
            loadJobs[pageKey(page)] =
                scope.launch(Dispatchers.IO, start = start) {
                    loader.loadPage(page.page)
                }
        }
    }

    internal fun retryLoad(page: ViewerReaderPage) {
        synchronized(lock) {
            if (!pageInCache(page) || page.imagePage !is ErrorPage) return
            val old = page.imagePage
            page.imagePage = ProgressPage(this)
            cleanupImage(old)
            if (page.state != PageState.LOADING) page.state = PageState.IDLE
        }
        page.page.chapter.pageLoader
            ?.retryPage(page.page)
        synchronized(lock) {
            if (pageInCache(page)) queueForDecode(page, prioritize = true)
        }
        viewerState.invalidate()
    }

    private fun startPageLoad(page: ViewerReaderPage) {
        if (page.page.chapter.pageLoader == null) {
            synchronized(lock) { if (pageInCache(page)) page.state = PageState.IDLE }
            return
        }
        if (page.page.status == Page.State.READY) {
            synchronized(lock) {
                if (pageInCache(page) && !page.isDecoded) {
                    page.state = PageState.IDLE
                    queueForDecode(page, prioritize = currentPage?.let { pageKey(it) == pageKey(page) } ?: false)
                } else if (pageInCache(page)) {
                    page.state = PageState.IDLE
                }
            }
            return
        }

        synchronized(lock) {
            if (!pageInCache(page)) return
            page.state = PageState.LOADING
        }

        if (page.page.status == Page.State.QUEUE) {
            requestDownload(page)
        }

        val watch =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val progressJob =
                        launch {
                            page.page.progressFlow.collect { value ->
                                synchronized(lock) {
                                    if (!pageInCache(page)) return@collect
                                    (page.imagePage as? ProgressPage)?.progress = value / 100f
                                }
                            }
                        }

                    page.page.statusFlow
                        .takeWhile { state ->
                            if (!synchronized(lock) { pageInCache(page) }) return@takeWhile false
                            when (state) {
                                Page.State.QUEUE,
                                Page.State.LOAD_PAGE,
                                Page.State.DOWNLOAD_IMAGE,
                                -> true
                                Page.State.ERROR,
                                Page.State.READY,
                                -> false
                            }
                        }.collect {}

                    progressJob.cancel()

                    synchronized(lock) {
                        val status = page.page.status
                        if (pageInCache(page) && status == Page.State.ERROR) {
                            val old = page.imagePage
                            if (old is ProgressPage) {
                                page.imagePage = ErrorPage(this@WebGpuViewer, page, null)
                                cleanupImage(old)
                                viewerState.invalidate()
                            }
                        }
                        if (pageInCache(page) && page.state == PageState.LOADING) {
                            page.state = PageState.IDLE
                            if (page.page.status == Page.State.READY && !page.isDecoded) {
                                queueForDecode(
                                    page,
                                    prioritize = currentPage?.let { pageKey(it) == pageKey(page) } ?: false,
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "WebGPU startPageLoad error")
                    synchronized(lock) { if (pageInCache(page)) page.state = PageState.IDLE }
                } finally {
                    val self = coroutineContext[Job]
                    synchronized(lock) {
                        if (watchJobs[pageKey(page)] === self) watchJobs.remove(pageKey(page))
                    }
                }
            }
        synchronized(lock) {
            watchJobs.remove(pageKey(page))?.cancel()
            watchJobs[pageKey(page)] = watch
        }
        watch.start()
    }

    private suspend fun decodeReaderPage(page: ViewerReaderPage) {
        if (page.page.status != Page.State.READY) {
            startPageLoad(page)
            return
        }
        val stream =
            page.page.stream?.invoke() ?: run {
                synchronized(lock) { if (pageInCache(page)) page.state = PageState.IDLE }
                return
            }

        stream.use { input ->
            synchronized(lock) {
                if (!pageInCache(page) || page.isDecoded) {
                    if (pageInCache(page)) page.state = PageState.IDLE
                    return
                }
            }
            val started = SystemClock.uptimeMillis()
            val dec = ImageDecoder.open(input)
            var kept = false
            try {
                decodeInto(page, dec) { kept = true }
            } finally {
                if (!kept) dec.close()
                Timber.d("WebGPU decoded page ${page.page.number} in ${SystemClock.uptimeMillis() - started}ms")
            }
        }
    }

    private suspend fun decodeInto(
        page: ViewerReaderPage,
        dec: ImageDecoder,
        keep: () -> Unit,
    ) {
        if (isDualPageMode()) {
            page.taggedSpreadPosition =
                when (dec.getTag("PageName")) {
                    "Left" -> SpreadPosition.LEFT
                    "Right" -> SpreadPosition.RIGHT
                    null -> null
                    else -> SpreadPosition.SINGLE
                }
        }

        val themePref = preferences.readerTheme().get()
        val useAmbientEdge = AmbientEdgeColorSampler.isEnabled(themePref)
        val isSmartBg = ReaderBackgroundColor.fromPreference(themePref).isSmartColor

        val firstFrame = dec.decodeNext()
        val backgroundColor =
            when {
                useAmbientEdge && !dec.isHdr ->
                    AmbientEdgeColorSampler.sampleRgbaBuffer(
                        buffer = firstFrame.image,
                        width = firstFrame.width,
                        height = firstFrame.height,
                        fallbackColor = readerBackgroundColor(),
                    )
                isSmartBg -> null
                else -> readerBackgroundColor()
            }
        var orphan: Image? = null
        try {
            if (!synchronized(lock) { pageInCache(page) }) return
            val animated = dec.hasNext
            val gainmap =
                if (!animated && dec.hdrKind == ImageDecoder.HdrKind.GAINMAP) {
                    dec.getGainmap()
                } else {
                    null
                }
            val hdrHeadroom = gainmap?.headroomStops ?: dec.hdrHeadroom
            val trimColors =
                if (!animated && cropBorders) {
                    listOf(
                        floatArrayOf(1f, 1f, 1f),
                        floatArrayOf(0f, 0f, 0f),
                    )
                } else {
                    null
                }
            val firstImage =
                gpuUploadMutex.withLock {
                    Image(
                        firstFrame.image,
                        firstFrame.width,
                        firstFrame.height,
                        createMipMaps = !animated,
                        trimColors = trimColors,
                        trimThreshold = 0.15f,
                        backgroundColor = backgroundColor,
                        hdr = dec.isHdr,
                        hdrHeadroom = hdrHeadroom,
                        gainmap =
                            gainmap?.let {
                                GainmapInput(
                                    pixels = it.pixels,
                                    width = it.width,
                                    height = it.height,
                                    channels = it.channels,
                                    gamma = it.gamma,
                                    minContentBoost = it.minContentBoost,
                                    maxContentBoost = it.maxContentBoost,
                                    offsetSdr = it.offsetSdr,
                                    offsetHdr = it.offsetHdr,
                                )
                            },
                    )
                }.also {
                    it.crop = false
                    orphan = it
                }
            val firstDuration = firstFrame.duration
            firstFrame.close()

            var decoded = false
            synchronized(lock) {
                if (!pageInCache(page) || page.isDecoded || page.imagePage.destroyed) {
                    if (pageInCache(page)) page.state = PageState.IDLE
                    return
                }
                val imagePage = ImagePage.ImageSingle(firstImage)
                orphan = null
                val old = page.imagePage
                page.imagePage = imagePage
                cleanupImage(old)
                if (old.isOnScreen) imagePage.fadeIn()
                if (!isContinuous && !isDualPageMode() && !applyWideZoomIfNeeded(imagePage)) {
                    applyFitModeAnchor(imagePage)
                }
                page.state = PageState.IDLE

                if (animated) {
                    keep()
                    val release = { dec.close() }
                    imagePage.animate(firstDuration, release) {
                        withContext(animationDispatcher) {
                            if (dec.hasNext) {
                                val next = dec.decodeNext()
                                AnimationFrame(next.image, next.duration) { next.close() }
                            } else {
                                null
                            }
                        }
                    }
                }
                noteIfLone(page)
                decoded = true
                viewerState.invalidate()
            }
            if (decoded) {
                onPageDecoded(page)
            }
        } finally {
            firstFrame.close()
            orphan?.let { ImagePage.ImageSingle(it).cleanup() }
        }
    }

    private fun applyWideZoomIfNeeded(page: ImagePage.ImageSingle): Boolean {
        if (!preferences.landscapeZoom().get()) return false
        val screenW = viewerState.width
        val screenH = viewerState.viewportHeight
        if (screenW <= 0 || screenH <= 0 || page.trimWidth <= screenW) return false
        val image = page.image ?: return false
        val aspectRatio =
            min(
                page.trimWidth.toFloat() / page.trimHeight.toFloat(),
                image.width.toFloat() / image.height.toFloat(),
            )
        if (aspectRatio < 1.1f) return false
        val isWide =
            listOf(viewerPageFor(page)?.prev, viewerPageFor(page)?.next)
                .mapNotNull { (it as? ViewerReaderPage)?.aspectRatio }
                .any { abs(aspectRatio / 2f - it) <= pairAspectTolerance } ||
                (aspectRatio > 2f * screenW.toFloat() / screenH)
        if (!isWide) return false

        page.parent = viewerState
        page.homeScale = screenW.toFloat() / (page.trimWidth / 2f)
        page.scale = page.homeScale
        val minX = page.minX(page.homeScale)
        val maxX = page.maxX(page.homeScale)
        page.x =
            when (zoomStartPosition) {
                2 -> maxX
                3 -> minX
                else -> 0f
            }
        page.y = page.homeY
        return true
    }

    private fun applyFitModeAnchor(page: ImagePage.ImageSingle) {
        val scaleType = preferences.imageScaleType().get()
        if (scaleType != SCALE_TYPE_FIT_WIDTH && scaleType != SCALE_TYPE_FIT_HEIGHT && scaleType != SCALE_TYPE_ORIGINAL) {
            return
        }
        val screenW = viewerState.width
        val screenH = viewerState.viewportHeight
        if (screenW <= 0 || screenH <= 0) return
        val w = page.trimWidth.toFloat()
        val h = page.trimHeight.toFloat()
        if (w <= 0f || h <= 0f) return

        page.parent = viewerState
        page.homeScale =
            when (scaleType) {
                SCALE_TYPE_FIT_WIDTH -> screenW / w
                SCALE_TYPE_FIT_HEIGHT -> screenH / h
                else -> 1f
            }.coerceAtLeast(0.01f)
        page.scale = page.homeScale
        if (scaleType == SCALE_TYPE_ORIGINAL && page.homeScale < page.minScale) {
            page.minScale = page.homeScale
        }
        val minX = page.minX(page.homeScale)
        val maxX = page.maxX(page.homeScale)
        page.x =
            when (zoomStartPosition) {
                2 -> maxX
                3 -> minX
                else -> 0f
            }
        page.y = page.homeY
    }

    protected fun preloadPage(
        page: ViewerPage,
        prioritize: Boolean = false,
    ) {
        synchronized(lock) {
            val cachedPage = findInCache(pageKey(page)) ?: return
            if (cachedPage is ViewerReaderPage) {
                queueForDecode(cachedPage, prioritize)
            }
        }
    }

    private fun resetQueues(window: Set<PageKey>) {
        synchronized(lock) {
            val stale = decodeQueue.filter { pageKey(it) !in window }
            decodeQueue.removeAll(stale.toSet())
            stale.forEach { if (it.state == PageState.QUEUED) it.state = PageState.IDLE }

            pruneOutOfWindowLoadJobs(loadJobs, window) { key ->
                (pageCache[key] as? ViewerReaderPage)?.let {
                    if (it.state == PageState.LOADING && it.page.status == Page.State.QUEUE) {
                        watchJobs.remove(key)?.cancel()
                        it.state = PageState.IDLE
                    }
                }
            }
        }
    }

    private fun startDownload(page: ViewerPage) {
        synchronized(lock) {
            val cachedPage = findInCache(pageKey(page)) as? ViewerReaderPage ?: return
            if (cachedPage.page.status == Page.State.READY || cachedPage.isDecoded) return
            when (cachedPage.state) {
                PageState.LOADING -> {
                    if (cachedPage.page.status == Page.State.QUEUE) requestDownload(cachedPage)
                    return
                }
                PageState.DECODING -> return
                PageState.QUEUED -> decodeQueue.remove(cachedPage)
                PageState.IDLE -> Unit
            }
            cachedPage.state = PageState.IDLE
            startPageLoad(cachedPage)
        }
    }

    protected fun preloadPages(page: ViewerPage) {
        val cachedPage = synchronized(lock) { findInCache(pageKey(page)) } ?: return

        val prevPages = mutableListOf<ViewerPage>()
        var p: ViewerPage? = cachedPage
        for (i in 0 until preloadBehind) {
            p = p?.prev ?: break
            prevPages.add(p)
        }
        prevPages.asReversed().forEach { preloadPage(it) }

        val nextPages = mutableListOf<ViewerPage>()
        p = cachedPage
        for (i in 0 until preloadAhead) {
            p = p?.next ?: break
            nextPages.add(p)
        }
        resetQueues((prevPages + cachedPage + nextPages).mapTo(HashSet()) { pageKey(it) })

        startDownload(cachedPage)
        nextPages.forEach { startDownload(it) }
        prevPages.forEach { startDownload(it) }

        nextPages.asReversed().forEach { preloadPage(it) }
        cachedPage.next?.let { preloadPage(it, prioritize = true) }
        preloadPage(cachedPage, prioritize = true)
    }

    override fun setChapters(chapters: ViewerChapters) {
        val pages = chapters.currChapter.pages
        if (pages.isNullOrEmpty()) return

        val previousCurrChapterId = viewerChapters?.currChapter?.chapter?.id
        val current = currentPage
        val action =
            resolveWebGpuChapterUpdate(
                hasCurrentPage = current != null,
                currentReaderChapterId = (current as? ViewerReaderPage)?.page?.chapter?.chapter?.id,
                isCurrentPageTransition = current is ViewerTransitionPage,
                previousCurrChapterId = previousCurrChapterId,
                newCurrChapterId = chapters.currChapter.chapter.id,
            )

        viewerChapters = chapters

        when (action) {
            WebGpuChapterUpdateAction.INITIAL_LOAD,
            WebGpuChapterUpdateAction.SWITCH_CHAPTER,
            -> {
                val targetReaderPage = pages[chapters.currChapter.requestedPage.coerceIn(0, pages.lastIndex)]
                val anchor = getSpreadAnchor(getPage(targetReaderPage))
                currentPage = anchor
                onChapterTargetSelected(targetReaderPage, chapters.currChapter.requestedPageScrollFraction)
                if (action == WebGpuChapterUpdateAction.INITIAL_LOAD) {
                    reportPageSelected(anchor)
                }
                preloadPages(anchor)
            }
            WebGpuChapterUpdateAction.KEEP_CURRENT -> {
                current?.let { preloadPages(it) }
            }
        }
        viewerState.invalidate()
    }

    override fun moveToPage(
        page: ReaderPage,
        animated: Boolean,
    ) {
        pinnedFromPage = currentPage?.let { buildSpreadPage(it) }
        moveToPage(getSpreadAnchor(getPage(page)), animated)
    }

    private fun moveToPage(
        newPage: ViewerPage,
        animated: Boolean = true,
    ) {
        val previousPage = currentPage
        val fromSpread = previousPage?.let { buildSpreadPage(it) }
        pinnedFromPage = fromSpread
        synchronized(lock) { flushDeferredCleanup() }

        currentPage = newPage
        reportPageSelected(newPage)
        preloadPages(newPage)

        val isEndOfManga = newPage is ViewerTransitionPage && newPage.nextChapter == null
        if (!isContinuous) {
            if (isEndOfManga) {
                host.showMenu()
            } else if (!activity.isScrollingThroughPagesOrChapters) {
                host.hideMenu()
            }
        }
        if (newPage is ViewerTransitionPage) {
            onTransitionPageActive(newPage.prevChapter, newPage.nextChapter)
        }

        if (previousPage == null) return

        val direction =
            when (previousPage) {
                is ViewerReaderPage ->
                    when (newPage) {
                        is ViewerReaderPage ->
                            if (previousPage.page.chapter == newPage.page.chapter) {
                                (newPage.page.index - previousPage.page.index).coerceIn(-1, 1)
                            } else if (previousPage.page.chapter == newPage.prevChapter) {
                                1
                            } else {
                                -1
                            }
                        is ViewerTransitionPage -> if (previousPage.page.chapter == newPage.prevChapter) 1 else -1
                        else -> 0
                    }
                is ViewerTransitionPage ->
                    when (newPage) {
                        is ViewerReaderPage -> if (previousPage.nextChapter == newPage.page.chapter) 1 else -1
                        else -> 0
                    }
                else -> 0
            }

        if (animated && direction != 0 && fromSpread != null) {
            animateTurn(direction, fromSpread)
        } else {
            viewerState.invalidate()
        }
    }

    protected open fun animateTurn(
        direction: Int,
        fromSpread: ImagePage,
    ) {
        viewerState.transitionFromPage = fromSpread
        viewerState.animatePageTurn(if (isReversed) direction else -direction)
    }

    override fun moveToNext() {
        if (isReversed) moveLeft() else moveRight()
    }

    override fun moveToPrevious() {
        if (isReversed) moveRight() else moveLeft()
    }

    protected open fun moveRight() {
        viewerState.getPage(0)?.let { page ->
            if (preferences.navigateToPan().get()) {
                val minX = page.minX(page.scale)
                val maxX = page.maxX(page.scale)
                val currentX = page.animationTargetX ?: page.x
                val c = if (isVertical && zoomStartPosition == 3) -1 else 1
                val x = (currentX - c / page.scale).coerceIn(minX, maxX)
                if (!currentX.closeTo(x)) {
                    page.animateTo(targetX = x, targetY = page.y)
                    return
                }
            }
            navigateSpread(if (isReversed) -1 else 1)
        }
    }

    protected open fun moveLeft() {
        viewerState.getPage(0)?.let { page ->
            if (preferences.navigateToPan().get()) {
                val minX = page.minX(page.scale)
                val maxX = page.maxX(page.scale)
                val currentX = page.animationTargetX ?: page.x
                val c = if (isVertical && zoomStartPosition == 3) -1 else 1
                val x = (currentX + c / page.scale).coerceIn(minX, maxX)
                if (!currentX.closeTo(x)) {
                    page.animateTo(targetX = x, targetY = page.y)
                    return
                }
            }
            navigateSpread(if (isReversed) 1 else -1)
        }
    }

    private fun nextPage(
        from: ViewerPage,
        direction: Int,
    ): ViewerPage? {
        var page = getSpreadAnchor(from)
        page =
            if (direction > 0) {
                if (page is ViewerReaderPage && spreadPartner(page) != null) {
                    page.next?.next ?: return null
                } else {
                    page.next ?: return null
                }
            } else {
                page.prev ?: return null
            }
        return getSpreadAnchor(page)
    }

    private fun navigateSpread(direction: Int) {
        val target = currentPage?.let { nextPage(it, direction) } ?: return
        val shouldAnimate = usePageTransitions || (!isContinuous && !isVertical && preferences.bookFoldShadowEnabled().get())
        moveToPage(target, animated = shouldAnimate)
    }

    override fun handleKeyEvent(event: KeyEvent): Boolean {
        val isUp = event.action == KeyEvent.ACTION_UP
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isInitialDown = isDown && event.repeatCount == 0
        val volumeKeysEnabled = preferences.readWithVolumeKeys().get()
        val volumeKeysInverted = preferences.readWithVolumeKeysInverted().get()

        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (!volumeKeysEnabled || activity.menuVisible) return false
                if (isInitialDown) {
                    if (volumeKeysInverted) moveToPrevious() else moveToNext()
                }
            }
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (!volumeKeysEnabled || activity.menuVisible) return false
                if (isInitialDown) {
                    if (volumeKeysInverted) moveToNext() else moveToPrevious()
                }
            }
            KeyEvent.KEYCODE_SPACE -> {
                if (activity.menuVisible) return false
                if (isInitialDown || (isContinuous && isDown)) {
                    if (event.isShiftPressed) moveToPrevious() else moveToNext()
                }
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (activity.menuVisible) return false
                if (isZoomedIn() && isDown) {
                    pan(PAN_STEP, 0f)
                } else if (isInitialDown) {
                    moveRight()
                }
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (activity.menuVisible) return false
                if (isZoomedIn() && isDown) {
                    pan(-PAN_STEP, 0f)
                } else if (isInitialDown) {
                    moveLeft()
                }
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (activity.menuVisible) return false
                if (isContinuous) {
                    if (isDown) moveToNext()
                } else if (isZoomedIn() && isDown) {
                    pan(0f, PAN_STEP)
                } else if (isInitialDown) {
                    moveToNext()
                }
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (activity.menuVisible) return false
                if (isContinuous) {
                    if (isDown) moveToPrevious()
                } else if (isZoomedIn() && isDown) {
                    pan(0f, -PAN_STEP)
                } else if (isInitialDown) {
                    moveToPrevious()
                }
            }
            KeyEvent.KEYCODE_PAGE_DOWN -> if (isInitialDown || (isContinuous && isDown)) moveToNext()
            KeyEvent.KEYCODE_PAGE_UP -> if (isInitialDown || (isContinuous && isDown)) moveToPrevious()
            KeyEvent.KEYCODE_BUTTON_L1 -> if (isInitialDown) moveToPrevious()
            KeyEvent.KEYCODE_BUTTON_R1 -> if (isInitialDown) moveToNext()
            KeyEvent.KEYCODE_BUTTON_Y -> if (isDown) zoomIn()
            KeyEvent.KEYCODE_BUTTON_X -> if (isDown) zoomOut()
            else -> return false
        }
        return true
    }

    override fun handleGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_CLASS_POINTER) && event.action == MotionEvent.ACTION_SCROLL) {
            val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (vScroll == 0.0f) return false
            if (event.metaState and KeyEvent.META_CTRL_ON != 0) {
                applyZoomFactor(WHEEL_ZOOM_FACTOR.pow(vScroll))
            } else if (isContinuous) {
                scrollByPixels((-vScroll * 200f).toInt())
            } else if (vScroll < 0.0f) {
                moveToNext()
            } else {
                moveToPrevious()
            }
            return true
        }
        return false
    }
}

internal fun computeWebGpuDecodeWorkerCount(
    isLowRamDevice: Boolean,
    availableProcessors: Int = Runtime.getRuntime().availableProcessors(),
): Int = if (isLowRamDevice) 1 else (availableProcessors / 2).coerceIn(2, 4)

internal fun <K> pruneOutOfWindowLoadJobs(
    loadJobs: MutableMap<K, Job>,
    window: Set<K>,
    onPruned: (K) -> Unit = {},
) {
    val iterator = loadJobs.entries.iterator()
    while (iterator.hasNext()) {
        val (key, job) = iterator.next()
        if (key in window) continue
        job.cancel()
        iterator.remove()
        onPruned(key)
    }
}
