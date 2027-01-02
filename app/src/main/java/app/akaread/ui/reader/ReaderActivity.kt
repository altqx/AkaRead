package app.akaread.ui.reader

import android.annotation.SuppressLint
import app.akaread.util.storage.archive.EncryptedArchiveErrorReason
import app.akaread.util.storage.archive.EncryptedArchiveException
import android.app.Activity
import android.app.ActivityOptions
import android.app.assist.AssistContent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.text.style.DynamicDrawableSpan
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.KeyEvent
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import android.view.animation.AnimationUtils
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.content.withStyledAttributes
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.core.text.buildSpannedString
import androidx.core.text.inSpans
import androidx.core.transition.addListener
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.navigationBars
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsCompat.Type.tappableElement
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.view.updatePaddingRelative
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import app.akaread.BuildConfig
import app.akaread.R
import app.akaread.data.community.ChapterDiscussionService
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.data.preference.toggle
import app.akaread.data.track.TrackService
import app.akaread.databinding.ReaderActivityBinding
import ca.mpreg.imagedecoder.ImageDecoder
import app.akaread.presentation.reader.ReaderBottomButtonId
import app.akaread.presentation.reader.ReaderBottomButtonUi
import app.akaread.presentation.reader.ReaderSettingsState
import app.akaread.presentation.reader.ReaderSettingsTab
import eu.kanade.tachiyomi.source.model.Page
import app.akaread.ui.base.MaterialMenuSheet
import app.akaread.ui.base.activity.BaseActivity
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.reader.ReaderViewModel.SetAsCoverResult.AddToLibraryFirst
import app.akaread.ui.reader.ReaderViewModel.SetAsCoverResult.Error
import app.akaread.ui.reader.ReaderViewModel.SetAsCoverResult.Success
import app.akaread.ui.reader.settings.ScheduledColorFilter
import app.akaread.ui.reader.audio.ReaderAudioController
import app.akaread.core.model.PageBookmark
import app.akaread.data.bookmark.BookmarkTag
import app.akaread.data.bookmark.PanelCropRect
import app.akaread.di.appGraph
import app.akaread.ui.reader.bookmark.PageBookmarkDraft
import app.akaread.ui.reader.bookmark.ThumbnailScrubberPage
import app.akaread.ui.reader.cast.CastRemoteCommand
import app.akaread.ui.reader.cast.ReaderCastCoordinator
import app.akaread.ui.reader.compose.ReaderChromeHandlers
import app.akaread.ui.reader.compose.ReaderComposeChromeRoot
import app.akaread.ui.reader.compose.ReaderComposeChromeState
import app.akaread.ui.reader.input.KeyDispatchOutcome
import app.akaread.ui.reader.input.ReaderKeyAction
import app.akaread.ui.reader.input.ReaderKeyDispatcher
import app.akaread.ui.reader.input.ReaderKeymap
import app.akaread.ui.reader.input.ReaderKeymapCodec
import app.akaread.ui.reader.loader.HttpPageLoader
import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.model.ViewerChapters
import app.akaread.ui.reader.posture.FoldingFeatureSnapshot
import app.akaread.ui.reader.posture.ReaderPosture
import app.akaread.ui.reader.posture.ReaderPostureClassifier
import app.akaread.ui.reader.posture.ReaderPostureLayout
import app.akaread.ui.reader.posture.toSnapshot
import app.akaread.ui.reader.settings.FlashColor
import app.akaread.ui.reader.settings.OrientationType
import app.akaread.di.fromAppGraph
import app.akaread.ui.eink.EpdAction
import app.akaread.ui.eink.EpdWaveformController
import app.akaread.ui.eink.FrontlightController
import app.akaread.ui.eink.FrontlightEdge
import app.akaread.ui.reader.ocr.OcrHitLookupResult
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.settings.ReaderBottomButton
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.viewer.BaseViewer
import app.akaread.ui.reader.viewer.EinkPanelMask
import app.akaread.ui.reader.viewer.MagnifyingLoupeController
import app.akaread.ui.reader.viewer.PanelCropAndStitch
import app.akaread.ui.reader.viewer.PanelReadingDirection
import app.akaread.ui.reader.viewer.ReaderBackJumpStack
import app.akaread.ui.reader.viewer.ReaderJumpPoint
import app.akaread.ui.reader.viewer.ReaderMicroStatusMath
import app.akaread.ui.reader.viewer.ReaderMicroStatusState
import app.akaread.ui.reader.viewer.buildPageColorFilter
import app.akaread.ui.reader.viewer.computeContinuousSeekTarget
import app.akaread.ui.reader.viewer.usesPagedCropBorders
import app.akaread.ui.reader.viewer.pager.L2RPagerViewer
import app.akaread.ui.reader.viewer.pager.PagerViewer
import app.akaread.ui.reader.viewer.pager.R2LPagerViewer
import app.akaread.ui.reader.viewer.pager.VerticalPagerViewer
import app.akaread.ui.reader.viewer.webgpu.WebGpuViewer
import app.akaread.ui.reader.viewer.webgpu.WebGpuViewerContinuous
import app.akaread.ui.reader.viewer.webgpu.resolveWebGpuModeSpec
import app.akaread.ui.reader.viewer.webtoon.WebtoonViewer
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.webview.WebViewActivity
import app.akaread.ui.webview.compose.CloudflareChallengeDialog
import app.akaread.util.chapter.ChapterUtil.Companion.preferredChapterName
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.ThemeUtil
import app.akaread.util.system.contextCompatDrawable
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getBottomGestureInsets
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.hasSideNavBar
import app.akaread.util.system.isBottomTappable
import app.akaread.util.system.isLTR
import app.akaread.util.system.isTablet
import app.akaread.util.system.launchNonCancellable
import app.akaread.util.system.launchUI
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.system.toast
import app.akaread.util.system.withUIContext
import app.akaread.util.view.backgroundColor
import app.akaread.util.view.collapse
import app.akaread.util.view.doOnApplyWindowInsetsCompat
import app.akaread.util.view.expand
import app.akaread.util.view.hide
import app.akaread.util.view.isCollapsed
import app.akaread.util.view.isExpanded
import app.akaread.util.view.popupMenu
import app.akaread.util.view.snack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ReaderActivity :
    BaseActivity<ReaderActivityBinding>(),
    ReaderHost {
    val viewModel by viewModels<ReaderViewModel>()

    val scope = lifecycleScope

    var viewer: BaseViewer? = null
        private set

    var menuVisible = false
        private set

    private var menuTemporarilyVisible = false

    private var coroutine: Job? = null

    private var flashJob: Job? = null
    private var flashTimesCalled = 0

    private var isAutoScrolling = false
    private var autoScrollJob: Job? = null
    private var keepScreenOnPrefEnabled = true

    private var fromUrl = false

    private var config: ReaderConfig? = null

    var sheetManageNavColor = false

    private var themeLightStatusBars = false

    private val wic by lazy { WindowInsetsControllerCompat(window, binding.root) }
    private var lastVis = false

    private var snackbar: Snackbar? = null

    private var intentPageNumber: Int? = null

    var isLoading = false
    private var clearLoadingJob: Job? = null

    private var lastShiftDoubleState: Boolean? = null
    private var indexPageToShift: Int? = null
    private var indexChapterToShift: Long? = null

    private var lastCropRes = 0
    var manuallyShiftedPages = false
        private set

    private var didTransitionFromChapter = false
    private var visibleChapterRange = longArrayOf()
    private var backPressedCallback: OnBackPressedCallback? = null

    var isScrollingThroughPagesOrChapters = false

    private var hingeGapSize = 0
        set(value) {
            field = value
            (viewer as? PagerViewer)?.config?.hingeGapSize = value
            (viewer as? WebGpuViewer)?.hingeGapSize = value
        }

    private var lastFoldingFeatures: List<FoldingFeatureSnapshot> = emptyList()
    private var activePostureLayout: ReaderPostureLayout =
        ReaderPostureClassifier.computeLayout(
            posture = ReaderPosture.Flat,
            windowWidthPx = 0,
            windowHeightPx = 0,
            minCreasePaddingPx = 0,
            userPageLayoutValue = PageLayout.AUTOMATIC.value,
            userOverrodePostureLayout = false,
            isWebtoon = false,
            posturesEnabled = false,
        )
    private var userOverrodePostureLayout = false
    private var postureAppliedDualPage = false
    private var activeKeymap: ReaderKeymap = ReaderKeymap()
    private val rootPostureLayoutListener =
        View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val widthChanged = (right - left) != (oldRight - oldLeft)
            val heightChanged = (bottom - top) != (oldBottom - oldTop)
            if ((widthChanged || heightChanged) &&
                (lastFoldingFeatures.isNotEmpty() || activePostureLayout.posture !is ReaderPosture.Flat)
            ) {
                refreshReaderPostureLayout()
            }
        }

    private val composeChromeState = ReaderComposeChromeState()
    private val epdWaveformController: EpdWaveformController by fromAppGraph { it.epdWaveformController }
    private val frontlightController: FrontlightController by fromAppGraph { it.frontlightController }
    private val castCoordinator: ReaderCastCoordinator by fromAppGraph { it.readerCastCoordinator }
    private var guidedViewMaskOverlay: GuidedViewMaskOverlayView? = null
    private var frontlightActiveEdge: FrontlightEdge? = null
    private var frontlightTrackingSwipe = false
    private var frontlightDownX = 0f
    private var frontlightDownY = 0f
    private var frontlightLastY = 0f
    private var frontlightAccumulatedDy = 0f
    private var lastTapNormalizedX = 0.5f
    private var lastTapNormalizedY = 0.5f
    private var ocrLookupTapNormalizedX = 0.5f
    private var ocrLookupTapNormalizedY = 0.5f
    private val viewerLocationInWindow = IntArray(2)
    private var currentPageHasExtraPage = false
    private val guidedViewPreDrawListener =
        ViewTreeObserver.OnPreDrawListener {
            if (viewModel.guidedViewState.value.activeMask != null) {
                syncGuidedViewMaskOverlay()
            }
            true
        }
    private var composeChromeView: ComposeView? = null
    private var needsReaderRecreateOnSettingsDismiss = false
    private var audioController: ReaderAudioController? = null
    private var isBackgroundMusicMuted = false
    private var lastAudioChapterId: Long? = null

    private val backJumpStack = ReaderBackJumpStack()
    private var isNavigatingBackJump = false
    private var currentChapterIdForJump: Long? = null
    private var currentPageIndexForJump: Int = 0
    private var scrubStartRecorded = false

    private val loupeController by lazy {
        val density = resources.displayMetrics.density
        MagnifyingLoupeController(
            magnification = preferences.magnifyingLoupeZoom().get(),
            radiusPx = 80f * density,
            thumbOffsetPx = 104f * density,
            edgeMarginPx = 12f * density,
        )
    }
    private var loupePendingActivation: Runnable? = null
    private var loupeDownX = 0f
    private var loupeDownY = 0f

    private var sessionStartChapterId: Long? = null
    private var sessionStartPageIndex: Int = 0
    private var sessionStartElapsedMs: Long = 0L
    private var sessionPagesTurned: Int = 0
    private var microStatusTickerJob: Job? = null
    private var marqueeCropTargetPage: ReaderPage? = null
    private var marqueeCropTargetPages: List<ReaderPage> = emptyList()
    private var marqueeCropForBookmark: Boolean = false
    private var marqueeCropLoadJob: Job? = null
    private var pageActionTargetPage: ReaderPage? = null
    private var pageActionExtraPage: ReaderPage? = null
    private var chapterDiscussionJob: Job? = null

    private val pageBookmarkManager by lazy { applicationContext.appGraph.pageBookmarkManager }
    private var chapterPageBookmarks: List<PageBookmark> = emptyList()
    private var chapterBookmarkJob: Job? = null
    private var observedBookmarkChapterId: Long? = null

    companion object {
        const val SHIFT_DOUBLE_PAGES = "shiftingDoublePages"
        const val SHIFTED_PAGE_INDEX = "shiftedPageIndex"
        const val SHIFTED_CHAP_INDEX = "shiftedChapterIndex"

        const val TRANSITION_NAME = "${BuildConfig.APPLICATION_ID}.TRANSITION_NAME"
        const val VISIBLE_CHAPTERS = "${BuildConfig.APPLICATION_ID}.VISIBLE_CHAPTERS"
        const val EXTRA_OFFLINE_SESSION = "${BuildConfig.APPLICATION_ID}.OFFLINE_SESSION"

        fun newIntent(
            context: Context,
            manga: Manga,
            chapter: Chapter,
            offlineSession: Boolean = false,
        ): Intent {
            MainActivity.chapterIdToExitTo = 0L
            val intent = Intent(context, ReaderActivity::class.java)
            intent.putExtra("manga", manga.id)
            intent.putExtra("chapter", chapter.id)
            intent.putExtra(EXTRA_OFFLINE_SESSION, offlineSession)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return intent
        }

        fun newIntent(
            context: Context,
            mangaId: Long,
            chapterId: Long,
            offlineSession: Boolean = false,
        ): Intent {
            MainActivity.chapterIdToExitTo = 0L
            val intent = Intent(context, ReaderActivity::class.java)
            intent.putExtra("manga", mangaId)
            intent.putExtra("chapter", chapterId)
            intent.putExtra(EXTRA_OFFLINE_SESSION, offlineSession)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return intent
        }

        fun newIntentWithTransitionOptions(
            activity: Activity,
            manga: Manga,
            chapter: Chapter,
            sharedElement: View,
        ): Pair<Intent, Bundle?> {
            MainActivity.chapterIdToExitTo = 0L
            val intent = newIntent(activity, manga, chapter)
            intent.putExtra(TRANSITION_NAME, sharedElement.transitionName)
            val activityOptions =
                ActivityOptions.makeSceneTransitionAnimation(
                    activity,
                    sharedElement,
                    sharedElement.transitionName,
                )
            return intent to activityOptions.toBundle()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        SubsamplingScaleImageView.setPreferredBitmapConfig(Bitmap.Config.ARGB_8888)

        if (savedInstanceState == null && intent.extras?.getString(TRANSITION_NAME) != null) {
            window.requestFeature(Window.FEATURE_ACTIVITY_TRANSITIONS)
            findViewById<View>(android.R.id.content)?.let { contentView ->
                MainActivity.chapterIdToExitTo = 0L
                contentView.transitionName = intent.extras?.getString(TRANSITION_NAME)
                visibleChapterRange = intent.extras?.getLongArray(VISIBLE_CHAPTERS) ?: longArrayOf()
                didTransitionFromChapter = contentView.transitionName.contains("details chapter")
                setEnterSharedElementCallback(MaterialContainerTransformSharedElementCallback())
                window.sharedElementEnterTransition = buildContainerTransform(true)
                window.sharedElementReturnTransition = buildContainerTransform(false)
                postponeEnterTransition()
            }
        }

        super.onCreate(savedInstanceState)
        binding = ReaderActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)
        withStyledAttributes(null, intArrayOf(android.R.attr.windowLightStatusBar)) {
            themeLightStatusBars = getBoolean(0, false)
        }
        binding.root.requestApplyInsets()

        wic.isAppearanceLightStatusBars = themeLightStatusBars
        wic.isAppearanceLightNavigationBars = themeLightStatusBars

        backPressedCallback =
            object : OnBackPressedCallback(enabled = true) {
                override fun handleOnBackPressed() {
                    if (composeChromeState.marqueeCropActive) {
                        dismissMarqueeCrop()
                        return
                    }
                    if (loupeController.isActive) {
                        dismissMagnifyingLoupe()
                        return
                    }
                    if (binding.chaptersSheet.root.sheetBehavior
                            .isExpanded()
                    ) {
                        binding.chaptersSheet.root.lastScale = binding.chaptersSheet.root.scaleX
                        binding.chaptersSheet.root.sheetBehavior
                            ?.collapse()
                        reEnableBackPressedCallBack()
                        return
                    }
                    if (preferences.readerBackToPreviousPage().get()) {
                        val backTarget = backJumpStack.pop()
                        if (backTarget != null) {
                            navigateToBackJumpPoint(backTarget)
                            reEnableBackPressedCallBack()
                            return
                        }
                    }
                    reEnableBackPressedCallBack()
                }

                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    if (binding.chaptersSheet.root.sheetBehavior
                            .isExpanded()
                    ) {
                        binding.chaptersSheet.root.sheetBehavior
                            ?.startBackProgress(backEvent)
                    }
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    if (binding.chaptersSheet.root.sheetBehavior
                            .isExpanded()
                    ) {
                        binding.chaptersSheet.root.sheetBehavior
                            ?.updateBackProgress(backEvent)
                    }
                }

                override fun handleOnBackCancelled() {
                    if (binding.chaptersSheet.root.sheetBehavior
                            .isExpanded()
                    ) {
                        binding.chaptersSheet.root.sheetBehavior
                            ?.cancelBackProgress()
                    }
                }
            }
        onBackPressedDispatcher.addCallback(backPressedCallback!!)
        if (viewModel.needsInit()) {
            fromUrl = handleIntentAction(intent)
            if (!fromUrl) {
                val manga = intent.extras?.getLong("manga", -1L) ?: -1L
                val chapter = intent.extras?.getLong("chapter", -1L) ?: -1L
                val offlineSession = intent.extras?.getBoolean(EXTRA_OFFLINE_SESSION, false) ?: false
                if (manga == -1L || chapter == -1L) {
                    finish()
                    return
                }
                binding.pleaseWait.isVisible = true
                lifecycleScope.launchNonCancellable {
                    val initResult = viewModel.init(manga, chapter, offlineSession)
                    if (!initResult.getOrDefault(false)) {
                        val exception =
                            initResult.exceptionOrNull()
                                ?: IllegalStateException(getString(R.string.unknown_error))
                        withUIContext {
                            setInitialChapterError(exception)
                        }
                    } else {
                        withUIContext {
                            if (viewModel.state.value.viewerChapters != null) {
                                binding.pleaseWait.clearAnimation()
                                binding.pleaseWait.isVisible = false
                            }
                            SecureActivityDelegate.setSecure(this@ReaderActivity, viewModel.manga?.source)
                        }
                    }
                }
            } else {
                binding.pleaseWait.isVisible = true
            }
        }

        if (savedInstanceState != null) {
            menuVisible = savedInstanceState.getBoolean(::menuVisible.name)
            lastShiftDoubleState =
                savedInstanceState
                    .getBoolean(SHIFT_DOUBLE_PAGES)
                    .takeIf { savedInstanceState.containsKey(SHIFT_DOUBLE_PAGES) }
            indexPageToShift =
                savedInstanceState
                    .getInt(SHIFTED_PAGE_INDEX, Int.MIN_VALUE)
                    .takeIf { it != Int.MIN_VALUE }
            indexChapterToShift =
                savedInstanceState
                    .getLong(SHIFTED_CHAP_INDEX, Long.MIN_VALUE)
                    .takeIf { it != Long.MIN_VALUE }
        }

        binding.chaptersSheet.chaptersBottomSheet.setup(this)
        audioController = ReaderAudioController(this)
        config = ReaderConfig()
        initializeMenu()

        preferences
            .incognitoMode()
            .asImmediateFlowIn(lifecycleScope) {
                SecureActivityDelegate.setSecure(this, viewModel.manga?.source)
                viewModel.onIncognitoModeChanged()
            }
        preferences
            .readerBackToPreviousPage()
            .asImmediateFlowIn(lifecycleScope) { enabled ->
                if (!enabled) {
                    backJumpStack.clear()
                }
                reEnableBackPressedCallBack()
            }
        reEnableBackPressedCallBack()

        viewModel.state
            .map { it.isLoadingAdjacentChapter }
            .distinctUntilChanged()
            .onEach(::setProgressDialog)
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.manga }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach(::setManga)
            .launchIn(lifecycleScope)

        viewModel.state
            .map { it.viewerChapters }
            .distinctUntilChanged()
            .filterNotNull()
            .onEach(::setChapters)
            .launchIn(lifecycleScope)

        viewModel.eventFlow
            .onEach { event ->
                when (event) {
                    ReaderViewModel.Event.ReloadMangaAndChapters -> {
                        viewModel.manga?.let(::setManga)
                        viewModel.state.value.viewerChapters
                            ?.let(::setChapters)
                    }
                    ReaderViewModel.Event.ReloadViewerChapters -> {
                        viewModel.state.value.viewerChapters
                            ?.let(::setChapters)
                    }
                    is ReaderViewModel.Event.SetOrientation -> {
                        setOrientation(event.orientation)
                    }
                    is ReaderViewModel.Event.SavedImage -> {
                        onSaveImageResult(event.result)
                    }
                    is ReaderViewModel.Event.ShareImage -> {
                        onShareImageResult(event.file, event.page, event.extraPage)
                    }
                    is ReaderViewModel.Event.ShareImageError -> {
                        Timber.e(event.error)
                        toast(event.error.message ?: getString(R.string.unknown_error))
                    }
                    is ReaderViewModel.Event.CopyImage -> {
                        onCopyImageResult(event.file)
                    }
                    is ReaderViewModel.Event.SetCoverResult -> {
                        onSetAsCoverResult(event.result)
                    }
                    is ReaderViewModel.Event.ShareTrackingError -> {
                        showTrackingError(event.errors)
                    }
                    is ReaderViewModel.Event.AutoSwitchedToWebtoon -> {
                        snackbar?.dismiss()
                        snackbar =
                            Snackbar
                                .make(
                                    binding.readerLayout,
                                    R.string.posture_auto_webtoon_switched,
                                    Snackbar.LENGTH_LONG,
                                ).setAction(R.string.posture_auto_webtoon_keep_paged) {
                                    viewModel.declineAutoWebtoonForSeries(event.persistedForSeries)
                                }.also { it.show() }
                    }
                    is ReaderViewModel.Event.OcrLookupResult -> {
                        val lookup = event.result
                        if (lookup == null) {
                            toast("No OCR text found at tap location")
                        } else {
                            showOcrLookupDialog(lookup)
                        }
                    }
                    is ReaderViewModel.Event.SrsCardAdded -> {
                        toast("Added \"${event.card.term}\" to SRS deck")
                    }
                }
            }.launchIn(lifecycleScope)

        val guidedOverlay =
            GuidedViewMaskOverlayView(this).apply {
                layoutParams =
                    CoordinatorLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                isClickable = false
                isFocusable = false
                isVisible = false
            }
        val viewerIndex = binding.readerLayout.indexOfChild(binding.viewerContainer)
        binding.readerLayout.addView(guidedOverlay, if (viewerIndex >= 0) viewerIndex + 1 else 1)
        guidedViewMaskOverlay = guidedOverlay
        binding.viewerContainer.viewTreeObserver.addOnPreDrawListener(guidedViewPreDrawListener)
        binding.root.requestApplyInsets()

        preferences
            .guidedViewEnabled()
            .asImmediateFlowIn(lifecycleScope) { enabled ->
                if (!enabled) {
                    viewModel.resetGuidedView()
                    syncGuidedViewMaskOverlay(mask = null)
                } else {
                    val currentPage = viewModel.getCurrentChapter()?.pages?.getOrNull(currentPageIndexForJump)
                    if (currentPage != null && !currentPageHasExtraPage && !isDoublePageActive()) {
                        viewModel.analyzePageForGuidedView(currentPage, currentGuidedReadingDirection())
                    } else {
                        syncGuidedViewMaskOverlay()
                    }
                }
            }

        viewModel.guidedViewState
            .onEach { guidedState ->
                syncGuidedViewMaskOverlay(mask = guidedState.activeMask)
            }.launchIn(lifecycleScope)

        activeKeymap = ReaderKeymapCodec.decode(preferences.readerKeymapJson().get())
        preferences
            .readerKeymapJson()
            .asFlow()
            .onEach { raw -> activeKeymap = ReaderKeymapCodec.decode(raw) }
            .launchIn(lifecycleScope)

        preferences
            .readerFoldablePostures()
            .asFlow()
            .onEach { refreshReaderPostureLayout() }
            .launchIn(lifecycleScope)

        binding.root.addOnLayoutChangeListener(rootPostureLayoutListener)

        castCoordinator.state
            .onEach { castState ->
                composeChromeState.castState = castState
            }.launchIn(lifecycleScope)

        castCoordinator.commands
            .onEach { command ->
                when (command) {
                    CastRemoteCommand.NEXT_PAGE -> moveNextWithGuidedView()
                    CastRemoteCommand.PREV_PAGE -> movePreviousWithGuidedView()
                    CastRemoteCommand.NEXT_CHAPTER -> loadAdjacentChapterByDirection(true)
                    CastRemoteCommand.PREV_CHAPTER -> loadAdjacentChapterByDirection(false)
                    CastRemoteCommand.STOP -> castCoordinator.stopAll()
                }
            }.launchIn(lifecycleScope)

        lifecycleScope.launchUI {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker
                    .getOrCreate(this@ReaderActivity)
                    .windowLayoutInfo(this@ReaderActivity)
                    .collect { newLayoutInfo ->
                        lastFoldingFeatures =
                            newLayoutInfo.displayFeatures
                                .filterIsInstance<FoldingFeature>()
                                .map { it.toSnapshot() }
                        refreshReaderPostureLayout()
                    }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        castCoordinator.registerDisplayDiscovery()
    }

    override fun onStop() {
        castCoordinator.dismissPresentation()
        castCoordinator.unregisterDisplayDiscovery()
        super.onStop()
    }

    override fun onDestroy() {
        binding.root.removeOnLayoutChangeListener(rootPostureLayoutListener)
        binding.viewerContainer.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(guidedViewPreDrawListener)
        guidedViewMaskOverlay?.let { binding.readerLayout.removeView(it) }
        guidedViewMaskOverlay = null
        viewModel.resetGuidedView()
        viewModel.destroyOcr()
        castCoordinator.clearActiveChapter()
        castCoordinator.stopAll()
        clearMarqueeCropPreview()
        pauseAutoScroll()
        audioController?.release()
        audioController = null
        super.onDestroy()
        viewer?.destroy()
        binding.chaptersSheet.chaptersBottomSheet.adapter = null
        viewer = null
        config = null
        snackbar?.dismiss()
        snackbar = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(::menuVisible.name, menuVisible)
        viewer?.takeIf { it.supportsShiftDoublePage && isDoublePageActive(it) }?.let { activeViewer ->
            outState.putBoolean(SHIFT_DOUBLE_PAGES, activeViewer.isDoublePageShifted)
            if (activeViewer.isDoublePageShifted) {
                (activeViewer as? PagerViewer)?.getShiftedPage()?.let {
                    outState.putInt(SHIFTED_PAGE_INDEX, it.index)
                    outState.putLong(SHIFTED_CHAP_INDEX, it.chapter.chapter.id ?: 0L)
                }
            }
        }
        viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
        viewModel.onSaveInstanceState()
        super.onSaveInstanceState(outState)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.reader, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val showShift = canShiftDoublePage()
        binding.chaptersSheet.shiftPageButton.isVisible = showShift && canShowSplitAtBottom()
        updateSums()
        if (viewer?.supportsShiftDoublePage == true) {
            binding.chaptersSheet.shiftPageButton.icon =
                ContextCompat.getDrawable(this, composeShiftDoublePageIconRes())
        }
        setBottomNavButtons(preferences.pageLayout().get())
        syncComposeBottomButtons()
        return super.onPrepareOptionsMenu(menu)
    }

    private fun canShowSplitAtBottom(): Boolean =
        if (preferences.readerBottomButtons().isNotSet()) {
            isTablet()
        } else {
            ReaderBottomButton.ShiftDoublePage.isIn(preferences.readerBottomButtons().get())
        }

    fun setBottomNavButtons(pageLayout: Int) {
        binding.chaptersSheet.doublePage.icon =
            ContextCompat.getDrawable(this, composePageLayoutIconRes(pageLayout))
    }

    private fun updateOrientationShortcut(preference: Int) {
        val orientation = OrientationType.fromPreference(preference)
        binding.chaptersSheet.rotationSheetButton.setIconResource(orientation.iconRes)
    }

    private fun updateCropBordersShortcut() {
        val enabled =
            if (usesPagedCropBorders()) {
                preferences.cropBorders().get()
            } else {
                preferences.cropBordersWebtoon().get()
            }

        with(binding.chaptersSheet.cropBordersSheetButton) {
            val drawableRes =
                if (enabled) {
                    R.drawable.anim_free_to_crop
                } else {
                    R.drawable.anim_crop_to_free
                }
            if (lastCropRes != drawableRes) {
                val drawable = AnimatedVectorDrawableCompat.create(context, drawableRes)
                icon = drawable
                drawable?.start()
                lastCropRes = drawableRes
            }
            tooltipText =
                getString(
                    if (enabled) {
                        R.string.remove_crop
                    } else {
                        R.string.crop_borders
                    },
                )
        }
        syncComposeBottomButtons()
    }

    private fun updateBottomShortcuts() {
        val enabledButtons = preferences.readerBottomButtons().get()
        val activeViewer = viewer
        val isContinuous = activeViewer?.isContinuous == true
        val supportsCrop = activeViewer?.supportsCropBorders == true
        with(binding.chaptersSheet) {
            readingMode.isVisible = ReaderBottomButton.ReadingMode.isIn(enabledButtons)
            rotationSheetButton.isVisible =
                ReaderBottomButton.Rotation.isIn(enabledButtons)
            doublePage.isVisible = activeViewer?.supportsDoublePages == true &&
                ReaderBottomButton.PageLayout.isIn(enabledButtons)
            cropBordersSheetButton.isVisible =
                supportsCrop &&
                if (!isContinuous) {
                    ReaderBottomButton.CropBordersPaged.isIn(enabledButtons)
                } else {
                    ReaderBottomButton.CropBordersWebtoon.isIn(enabledButtons)
                }
            webviewButton.isVisible =
                ReaderBottomButton.WebView.isIn(enabledButtons)
            chaptersButton.isVisible =
                ReaderBottomButton.ViewChapters.isIn(enabledButtons)
            shiftPageButton.isVisible =
                canShiftDoublePage(activeViewer) &&
                canShowSplitAtBottom()
            updateSums()
        }
        syncComposeBottomButtons()
    }

    private fun updateSums() {
        with(binding.chaptersSheet) {
            val visibleButtons =
                listOf(
                    chaptersButton,
                    webviewButton,
                    readingMode,
                    rotationSheetButton,
                    cropBordersSheetButton,
                    doublePage,
                    shiftPageButton,
                ).count { it.isVisible }
            buttonGroup.weightSum = 1f + visibleButtons
        }
    }

    private fun syncComposeBottomButtons() {
        val enabledButtons = preferences.readerBottomButtons().get()
        val activeViewer = viewer
        val supportsDoublePages = activeViewer?.supportsDoublePages == true
        val supportsCropBorders = activeViewer?.supportsCropBorders == true
        val isContinuous = activeViewer?.isContinuous == true
        val showShift = canShiftDoublePage(activeViewer)
        val cropEnabled =
            if (usesPagedCropBorders(activeViewer)) {
                preferences.cropBorders().get()
            } else {
                preferences.cropBordersWebtoon().get()
            }
        composeChromeState.bottomButtons =
            ReaderBottomButtonUi
                .fromPrefValues(enabledButtons)
                .filter { button ->
                    when (button.id) {
                        ReaderBottomButtonId.PageLayout -> supportsDoublePages
                        ReaderBottomButtonId.ShiftDoublePage -> showShift && canShowSplitAtBottom()
                        ReaderBottomButtonId.CropBordersPaged -> supportsCropBorders && !isContinuous
                        ReaderBottomButtonId.CropBordersWebtoon -> supportsCropBorders && isContinuous
                        else -> true
                    }
                }.map { button ->
                    when (button.id) {
                        ReaderBottomButtonId.PageLayout -> button.copy(iconRes = composePageLayoutIconRes())
                        ReaderBottomButtonId.CropBordersPaged,
                        ReaderBottomButtonId.CropBordersWebtoon,
                        -> button.copy(isActive = cropEnabled)
                        ReaderBottomButtonId.ReadingMode ->
                            button.copy(
                                iconRes =
                                    ReadingModeType
                                        .fromPreference(
                                            viewModel.state.value.manga
                                                ?.readingModeType ?: 0,
                                        ).iconRes,
                            )
                        ReaderBottomButtonId.Rotation ->
                            button.copy(
                                iconRes =
                                    OrientationType
                                        .fromPreference(
                                            viewModel.manga?.orientationType
                                                ?: preferences.defaultOrientationType().get(),
                                        ).iconRes,
                            )
                        ReaderBottomButtonId.ShiftDoublePage -> button.copy(iconRes = composeShiftDoublePageIconRes())
                        else -> button
                    }
                } + ReaderBottomButtonId.DisplayOptions.toUi()
        composeChromeState.showShiftInTopBar = showShift && !canShowSplitAtBottom()
        composeChromeState.shiftTopIconRes = composeShiftDoublePageIconRes()
        composeChromeState.isRtl = isR2LViewer(activeViewer)
        composeChromeState.isContinuous = isWebtoonViewer(activeViewer)
        syncComposeVerticalSeekbarState()
        composeChromeState.selectedReadingModeFlag = viewModel.manga?.readingModeType ?: 0
        composeChromeState.selectedOrientationFlag =
            viewModel.manga?.orientationType ?: preferences.defaultOrientationType().get()
        composeChromeState.selectedPageLayoutValue =
            when (activeViewer) {
                is PagerViewer ->
                    when {
                        activeViewer.config.doublePages -> PageLayout.DOUBLE_PAGES.value
                        activeViewer.config.splitPages -> PageLayout.SPLIT_PAGES.value
                        else -> PageLayout.SINGLE_PAGE.value
                    }
                is WebGpuViewer ->
                    when {
                        !supportsDoublePages -> PageLayout.SINGLE_PAGE.value
                        activeViewer.isDualPageMode() -> PageLayout.DOUBLE_PAGES.value
                        else -> PageLayout.SINGLE_PAGE.value
                    }
                else ->
                    if (supportsDoublePages) {
                        preferences.pageLayout().get()
                    } else {
                        PageLayout.SINGLE_PAGE.value
                    }
            }
    }

    private fun composePageLayoutIconRes(pageLayout: Int = preferences.pageLayout().get()): Int {
        val activeViewer = viewer ?: return R.drawable.ic_single_page_24dp
        if (!activeViewer.supportsDoublePages) return R.drawable.ic_single_page_24dp
        val pagerViewer = activeViewer as? PagerViewer
        if (pagerViewer != null) {
            val isDoublePage =
                pageLayout == PageLayout.DOUBLE_PAGES.value ||
                    (pageLayout == PageLayout.AUTOMATIC.value && pagerViewer.config.doublePages)
            return when {
                isDoublePage -> R.drawable.ic_book_open_variant_24dp
                pagerViewer.config.splitPages -> R.drawable.ic_book_open_split_24dp
                else -> R.drawable.ic_single_page_24dp
            }
        }
        if (activeViewer is WebGpuViewer) {
            return if (activeViewer.isDualPageMode()) {
                R.drawable.ic_book_open_variant_24dp
            } else {
                R.drawable.ic_single_page_24dp
            }
        }
        return when (pageLayout) {
            PageLayout.DOUBLE_PAGES.value -> R.drawable.ic_book_open_variant_24dp
            PageLayout.SPLIT_PAGES.value -> R.drawable.ic_book_open_split_24dp
            else -> R.drawable.ic_single_page_24dp
        }
    }

    private fun composeShiftDoublePageIconRes(): Int {
        val activeViewer = viewer ?: return R.drawable.ic_page_next_outline_24dp
        if (!activeViewer.supportsShiftDoublePage) return R.drawable.ic_page_next_outline_24dp
        return if ((!activeViewer.isDoublePageShifted).xor(activeViewer.isReversed)) {
            R.drawable.ic_page_previous_outline_24dp
        } else {
            R.drawable.ic_page_next_outline_24dp
        }
    }

    fun shiftDoublePages(
        forceShift: Boolean? = null,
        page: ReaderPage? = null,
    ) {
        val activeViewer = viewer ?: return
        if (!activeViewer.supportsShiftDoublePage) return
        if (forceShift == activeViewer.isDoublePageShifted) return
        activeViewer.toggleDoublePageShift()
        (activeViewer as? PagerViewer)?.let { pViewer ->
            viewModel.state.value.viewerChapters?.let {
                pViewer.updateShifting(page)
                pViewer.setChaptersDoubleShift(it)
            }
        }
        invalidateOptionsMenu()
    }

    private fun popToMain() {
        if (fromUrl) {
            val intent =
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
            startActivity(intent)
            finishAfterTransition()
        } else {
            backPressedCallback?.isEnabled = false
            onBackPressedDispatcher.onBackPressed()
        }
    }

    fun reEnableBackPressedCallBack() {
        backPressedCallback?.isEnabled =
            composeChromeState.marqueeCropActive ||
            loupeController.isActive ||
            binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                .isExpanded() ||
            (preferences.readerBackToPreviousPage().get() && backJumpStack.isNotEmpty)
    }

    override fun finishAfterTransition() {
        if (didTransitionFromChapter && visibleChapterRange.isNotEmpty() && MainActivity.chapterIdToExitTo !in visibleChapterRange) {
            finish()
        } else {
            viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
            viewModel.onBackPressed()
            super.finishAfterTransition()
        }
    }

    override fun finish() {
        viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
        viewModel.onBackPressed()
        super.finish()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val dispatchOutcome =
            ReaderKeyDispatcher.decide(
                keymap = activeKeymap,
                keyCode = event.keyCode,
                isActionDown = event.action == KeyEvent.ACTION_DOWN,
                isActionUp = event.action == KeyEvent.ACTION_UP,
                repeatCount = event.repeatCount,
                shift = event.isShiftPressed,
                ctrl = event.isCtrlPressed,
                alt = event.isAltPressed,
                menuVisible = menuVisible,
                isZoomedIn = viewer?.isZoomedIn() == true,
            )
        when (dispatchOutcome) {
            is KeyDispatchOutcome.Trigger -> {
                executeReaderKeyAction(dispatchOutcome.action)
                return true
            }
            KeyDispatchOutcome.ConsumeSilently -> return true
            KeyDispatchOutcome.PassThrough -> Unit
        }
        // Consume confirm buttons so they don't activate menu buttons while theyre hidden
        if (!menuVisible && isConfirmKeyCode(event.keyCode)) {
            return true
        }
        val handled = viewer?.handleKeyEvent(event) ?: false
        return handled || super.dispatchKeyEvent(event)
    }

    private fun executeReaderKeyAction(action: ReaderKeyAction) {
        val activeViewer = viewer
        when (action) {
            ReaderKeyAction.NEXT_PAGE -> moveNextWithGuidedView()
            ReaderKeyAction.PREVIOUS_PAGE -> movePreviousWithGuidedView()
            ReaderKeyAction.SCROLL_DOWN -> {
                if (activeViewer != null && activeViewer.supportsContinuousAutoScroll) {
                    val step = (activeViewer.autoScrollViewportHeight() * 0.25f).toInt().coerceAtLeast(120)
                    activeViewer.scrollByPixels(step)
                } else {
                    activeViewer?.moveToNext()
                }
            }
            ReaderKeyAction.SCROLL_UP -> {
                if (activeViewer != null && activeViewer.supportsContinuousAutoScroll) {
                    val step = (activeViewer.autoScrollViewportHeight() * 0.25f).toInt().coerceAtLeast(120)
                    activeViewer.scrollByPixels(-step)
                } else {
                    activeViewer?.moveToPrevious()
                }
            }
            ReaderKeyAction.NEXT_CHAPTER -> loadAdjacentChapterByDirection(true)
            ReaderKeyAction.PREVIOUS_CHAPTER -> loadAdjacentChapterByDirection(false)
            ReaderKeyAction.TOGGLE_MENU -> toggleMenu()
            ReaderKeyAction.TOGGLE_BOOKMARK_PAGE -> toggleCurrentPageBookmarkQuick()
            ReaderKeyAction.TOGGLE_BOOKMARK_CHAPTER -> toggleCurrentChapterBookmark()
            ReaderKeyAction.TOGGLE_AUTO_SCROLL -> toggleAutoScroll()
            ReaderKeyAction.TOGGLE_CHAPTER_LIST -> toggleChapterList()
            ReaderKeyAction.ZOOM_IN -> activeViewer?.zoomIn()
            ReaderKeyAction.ZOOM_OUT -> activeViewer?.zoomOut()
            ReaderKeyAction.NO_OP -> Unit
        }
    }

    private fun toggleCurrentPageBookmarkQuick() {
        val seriesId = viewModel.manga?.id ?: return
        val chapterId = viewModel.getCurrentChapter()?.chapter?.id ?: return
        val pageIndex = currentPageIndexForJump
        val existing = chapterPageBookmarks.firstOrNull { it.pageIndex == pageIndex }
        lifecycleScope.launch {
            if (existing != null) {
                pageBookmarkManager.deleteBookmark(existing.id)
                toast(R.string.posture_page_bookmark_removed)
            } else {
                val scrollOffset = viewer?.currentSubPageScrollPosition()?.second ?: 0f
                pageBookmarkManager.saveBookmark(
                    seriesId = seriesId,
                    chapterId = chapterId,
                    pageIndex = pageIndex,
                    scrollOffsetRatio = scrollOffset,
                    panelCrop = null,
                    tag = BookmarkTag.fromWireValue(preferences.readerDefaultBookmarkTag().get()),
                    noteMarkdown = "",
                    color = 0,
                    existingId = 0L,
                )
                toast(R.string.posture_page_bookmark_added)
            }
        }
    }

    private fun refreshReaderPostureLayout() {
        val windowWidth = binding.root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val windowHeight = binding.root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val density = resources.displayMetrics.density
        val minTabletopPanePx = (120f * density).toInt()
        val minCreasePaddingPx = (8f * density).toInt()

        val posture =
            ReaderPostureClassifier.classify(
                features = lastFoldingFeatures,
                windowWidthPx = windowWidth,
                windowHeightPx = windowHeight,
                minTabletopPanePx = minTabletopPanePx,
            )
        if (posture is ReaderPosture.Flat) {
            userOverrodePostureLayout = false
        }

        val layout =
            ReaderPostureClassifier.computeLayout(
                posture = posture,
                windowWidthPx = windowWidth,
                windowHeightPx = windowHeight,
                minCreasePaddingPx = minCreasePaddingPx,
                userPageLayoutValue = preferences.pageLayout().get(),
                userOverrodePostureLayout = userOverrodePostureLayout,
                isWebtoon = isWebtoonViewer(),
                posturesEnabled = preferences.readerFoldablePostures().get(),
            )
        activePostureLayout = layout
        hingeGapSize = layout.hingeGapForViewerPx

        listOf(
            binding.viewerContainer,
            binding.colorOverlay,
            binding.magnifyingLoupeOverlay,
            binding.navigationOverlay,
        ).forEach { targetView ->
            targetView.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                bottomMargin = layout.viewerBottomMarginPx
            }
        }

        binding.chaptersSheet.root.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            gravity = if (layout.chaptersSheetGravityEnd) Gravity.END else Gravity.BOTTOM
            width =
                if (layout.chaptersSheetWidthPx == ReaderPostureClassifier.MATCH_PARENT_WIDTH) {
                    ViewGroup.LayoutParams.MATCH_PARENT
                } else {
                    layout.chaptersSheetWidthPx
                }
        }

        binding.pleaseWait.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            marginStart = layout.pleaseWaitMarginStartPx
        }
        binding.pageNumber.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            marginStart = layout.pageNumberMarginStartPx
        }

        composeChromeState.tabletopBottomPaneHeightPx = layout.tabletopBottomPaneHeightPx
        if (layout.tabletopBottomPaneHeightPx == 0) {
            composeChromeState.tabletopDeckDimmed = false
        }

        applyPostureDualPageToViewer(layout)
    }

    private fun applyPostureDualPageToViewer(layout: ReaderPostureLayout) {
        if (layout.forceDualPage) {
            when (val activeViewer = viewer) {
                is WebGpuViewer -> {
                    activeViewer.setDualPageOverride(true)
                    postureAppliedDualPage = true
                }
                is PagerViewer -> {
                    if (!activeViewer.config.doublePages) {
                        activeViewer.config.doublePages = true
                        if (activeViewer.config.autoDoublePages) {
                            activeViewer.config.splitPages = false
                        }
                        viewModel.state.value.viewerChapters?.let { activeViewer.setChapters(it) }
                    }
                    postureAppliedDualPage = true
                }
            }
        } else if (postureAppliedDualPage) {
            postureAppliedDualPage = false
            when (val activeViewer = viewer) {
                is WebGpuViewer -> {
                    activeViewer.setDualPageOverride(null)
                }
                is PagerViewer -> {
                    val targetDouble =
                        if (preferences.pageLayout().get() == PageLayout.AUTOMATIC.value) {
                            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                        } else {
                            preferences.pageLayout().get() == PageLayout.DOUBLE_PAGES.value
                        }
                    if (activeViewer.config.doublePages != targetDouble) {
                        activeViewer.config.doublePages = targetDouble
                        if (activeViewer.config.autoDoublePages) {
                            activeViewer.config.splitPages = preferences.automaticSplitsPage().get() && !targetDouble
                        }
                        viewModel.state.value.viewerChapters?.let { activeViewer.setChapters(it) }
                    }
                }
            }
        }
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent?,
    ): Boolean {
        // Each of these should only fire once per physical press, not on every auto-repeated
        // ACTION_DOWN a held key/button generates - matching the old ACTION_UP-based firing,
        // which has no repeat concept, only a single release.
        val isInitialPress = event?.repeatCount == 0
        when (keyCode) {
            KeyEvent.KEYCODE_N -> {
                if (isInitialPress) loadAdjacentChapterByDirection(true)
                return true
            }
            KeyEvent.KEYCODE_P -> {
                if (isInitialPress) loadAdjacentChapterByDirection(false)
                return true
            }
            KeyEvent.KEYCODE_L -> {
                if (isInitialPress) loadAdjacentChapterByDirection(isR2LViewer())
                return true
            }
            KeyEvent.KEYCODE_R -> {
                if (isInitialPress) loadAdjacentChapterByDirection(!isR2LViewer())
                return true
            }
            KeyEvent.KEYCODE_E -> {
                if (isInitialPress) moveNextWithGuidedView()
                return true
            }
            KeyEvent.KEYCODE_Q -> {
                if (isInitialPress) movePreviousWithGuidedView()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                if (isInitialPress) toggleMenu()
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                if (isInitialPress && !event.isFromSource(InputDevice.SOURCE_GAMEPAD)) {
                    toggleMenu()
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_C -> {
                if (isInitialPress) toggleChapterList()
                return true
            }
            KeyEvent.KEYCODE_SLASH, KeyEvent.KEYCODE_ESCAPE -> {
                val action =
                    if (event != null) {
                        resolveReaderDesktopKeyAction(
                            keyCode = keyCode,
                            isCtrlPressed = event.isCtrlPressed,
                            isAltPressed = event.isAltPressed,
                            isMetaPressed = event.isMetaPressed,
                        )
                    } else {
                        null
                    }
                return when (action) {
                    ReaderDesktopKeyAction.OPEN_CHAPTERS -> {
                        if (isInitialPress) toggleChapterList()
                        true
                    }
                    ReaderDesktopKeyAction.ESCAPE -> {
                        if (!isInitialPress) true else handleReaderEscapeKey()
                    }
                    null -> super.onKeyDown(keyCode, event)
                }
            }
            KeyEvent.KEYCODE_BUTTON_B -> {
                if (!isInitialPress) return true
                if (viewer?.isAtEndOfReader() == true) {
                    return false
                }
                if (binding.chaptersSheet.root.sheetBehavior
                        .isExpanded() &&
                    menuVisible
                ) {
                    binding.chaptersSheet.root.lastScale = binding.chaptersSheet.root.scaleX
                    binding.chaptersSheet.root.sheetBehavior
                        ?.collapse()
                    binding.chaptersSheet.chaptersBottomSheet.focusFirstReaderBottomButton()
                } else if (menuVisible) {
                    hideMenu()
                } else {
                    return false
                }
                return true
            }
            else -> return super.onKeyDown(keyCode, event)
        }
    }

    private fun toggleChapterList() {
        with(binding.chaptersSheet.chaptersBottomSheet) {
            if (sheetBehavior?.isExpanded() == false) {
                if (!menuVisible) {
                    toggleMenu()
                }
                sheetBehavior?.expand()
                focusCurrentChapter()
            } else {
                sheetBehavior?.collapse()
            }
        }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val handled = viewer?.handleGenericMotionEvent(event) ?: false
        return handled || super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && !isReaderOverlayVisible()) {
            val container = binding.viewerContainer
            val viewportW = container.width.toFloat()
            val viewportH = container.height.toFloat()
            if (viewportW > 0f && viewportH > 0f) {
                container.getLocationInWindow(viewerLocationInWindow)
                val localX = ev.x - viewerLocationInWindow[0]
                val localY = ev.y - viewerLocationInWindow[1]
                if (localX in 0f..viewportW && localY in 0f..viewportH) {
                    lastTapNormalizedX = (localX / viewportW).coerceIn(0f, 1f)
                    lastTapNormalizedY = (localY / viewportH).coerceIn(0f, 1f)
                }
            }
        }
        if (isAutoScrolling && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            pauseAutoScroll()
        }
        if (handleFrontlightEdgeSwipe(ev)) {
            return true
        }
        if (handleLoupeTouchEvent(ev)) {
            return true
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun buildContainerTransform(entering: Boolean): MaterialContainerTransform =
        MaterialContainerTransform(this, entering).apply {
            duration =
                (
                    resources?.getInteger(
                        if (entering) {
                            android.R.integer.config_longAnimTime
                        } else {
                            android.R.integer.config_mediumAnimTime
                        },
                    ) ?: 500
                ).toLong()
            addTarget(android.R.id.content)
        }

    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded")
    private fun initializeMenu() {
        setSupportActionBar(binding.toolbar)

        binding.touchView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                if (!binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                        .isCollapsed()
                ) {
                    binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                        ?.collapse()
                }
            }
            true
        }

        with(binding.chaptersSheet) {
            with(doublePage) {
                setOnClickListener { onPageLayoutButtonClick() }
                setOnLongClickListener {
                    showPageLayoutMenu()
                    true
                }
            }
            cropBordersSheetButton.setOnClickListener {
                val pref =
                    if (usesPagedCropBorders()) {
                        preferences.cropBorders()
                    } else {
                        preferences.cropBordersWebtoon()
                    }
                pref.toggle()
            }

            with(rotationSheetButton) {
                tooltipText = getString(R.string.rotation)

                setOnClickListener { showRotationPopup() }
            }

            webviewButton.setOnClickListener {
                openMangaInBrowser()
            }

            displayOptions.setOnClickListener {
                openComposeSettings(ReaderSettingsTab.General)
            }

            displayOptions.setOnLongClickListener {
                openComposeSettings(ReaderSettingsTab.Filter)
                true
            }

            readingMode.setOnClickListener { showReadingModePopup() }
        }

        listOf(preferences.cropBorders(), preferences.cropBordersWebtoon())
            .forEach { pref ->
                pref
                    .asFlow()
                    .onEach { updateCropBordersShortcut() }
                    .launchIn(scope)
            }

        binding.chaptersSheet.shiftPageButton.setOnClickListener {
            shiftDoublePages()
            manuallyShiftedPages = true
        }

        setMenuVisibility(menuVisible, false)
        binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
            ?.isHideable = !menuVisible
        if (!menuVisible) {
            binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                ?.hide()
        }
        binding.chaptersSheet.root.sheetBehavior
            ?.isGestureInsetBottomIgnored = true
        val peek = 50.dpToPx
        lastVis = window.decorView.rootWindowInsetsCompat?.isVisible(statusBars()) ?: false
        var firstPass = true
        binding.readerLayout.doOnApplyWindowInsetsCompat { _, insets, _ ->
            setNavColor(insets)
            val systemInsets = insets.getInsetsIgnoringVisibility(systemBars())
            val currentOrientation = resources.configuration.orientation
            val isLandscapeFully =
                currentOrientation == Configuration.ORIENTATION_LANDSCAPE &&
                    (preferences.landscapeCutoutBehavior().get() == 1 || Build.VERSION.SDK_INT < Build.VERSION_CODES.P)
            val vis = insets.isVisible(statusBars())
            val fullscreen = preferences.fullscreen().get()
            val systemCutoutInsets = insets.getInsetsIgnoringVisibility(systemBars() or displayCutout())
            val cutoutInsets = insets.getInsetsIgnoringVisibility(displayCutout())
            if (!firstPass && lastVis != vis && fullscreen && !isInMultiWindowMode && !composeChromeState.marqueeCropActive) {
                onVisibilityChange(vis)
            }
            firstPass = false
            lastVis = vis
            wic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            if (!(fullscreen && !isInMultiWindowMode) && sheetManageNavColor) {
                binding.navBar.backgroundColor = if (!fullscreen) Color.TRANSPARENT else getResourceColor(R.attr.colorSurface)
            }
            binding.navBar.isVisible = insets.isVisible(navigationBars())
            if (insets.hasSideNavBar()) {
                if (!fullscreen) {
                    wic.isAppearanceLightNavigationBars = themeLightStatusBars
                }
                val tappableElement = insets.getInsetsIgnoringVisibility(tappableElement())
                val navOnLeft = tappableElement.left > tappableElement.right
                binding.navBar.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    val newGravity = if (navOnLeft) Gravity.LEFT else Gravity.RIGHT
                    if (gravity != newGravity) {
                        gravity = newGravity
                        height = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    width = if (navOnLeft) tappableElement.left else tappableElement.right
                }
            } else {
                binding.navBar.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    if (gravity != Gravity.BOTTOM) {
                        gravity = Gravity.BOTTOM
                        width = ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    height = insets.getInsetsIgnoringVisibility(tappableElement()).bottom
                }
            }
            binding.chaptersSheet.chaptersBottomSheet.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = systemInsets.left
                rightMargin = systemInsets.right
                height = 280.dpToPx + systemInsets.bottom
            }
            binding.chaptersSheet.topbarLayout.updatePadding(
                left = cutoutInsets.left,
                right = cutoutInsets.right,
            )
            binding.chaptersSheet.chapterRecycler.updatePadding(
                left = cutoutInsets.left,
                right = cutoutInsets.right,
            )
            binding.chaptersSheet.root.sheetBehavior
                ?.peekHeight =
                peek + insets.getBottomGestureInsets()
            binding.chaptersSheet.chapterRecycler.updatePaddingRelative(bottom = systemInsets.bottom)
            val noInsetForFullScreen = fullscreen && !isInMultiWindowMode

            val insetsToUse = if (!fullscreen) systemCutoutInsets else systemInsets
            listOfNotNull(
                binding.viewerContainer,
                guidedViewMaskOverlay,
                binding.navigationOverlay,
                binding.colorOverlay,
                binding.brightnessOverlay,
                binding.flashOverlay,
            ).forEach {
                it.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    if (!isLandscapeFully) {
                        val cutoutInsets =
                            insets.getInsetsIgnoringVisibility(displayCutout())
                        leftMargin = cutoutInsets.left
                        rightMargin = cutoutInsets.right
                    } else {
                        leftMargin = if (noInsetForFullScreen) 0 else insetsToUse.left
                        rightMargin = if (noInsetForFullScreen) 0 else insetsToUse.right
                    }
                    topMargin = if (noInsetForFullScreen) 0 else insetsToUse.top
                    bottomMargin = if (noInsetForFullScreen) 0 else insetsToUse.bottom
                }
            }
            binding.pageNumber.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                bottomMargin = if (noInsetForFullScreen) 0 else systemInsets.bottom
            }
            binding.viewerContainer.requestLayout()
        }
        setupComposeChrome()
    }

    private fun setupComposeChrome() {
        binding.appBar.isVisible = false
        binding.navLayout.isVisible = false
        binding.chaptersSheet.buttonGroup.isInvisible = true
        binding.chaptersSheet.root.composeChromeActive = true
        binding.chaptersSheet.root.isInvisible =
            !binding.chaptersSheet.root.sheetBehavior
                .isExpanded()

        val composeView =
            ComposeView(this).apply {
                layoutParams =
                    CoordinatorLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            }
        composeChromeView = composeView
        val brightnessIndex = binding.root.indexOfChild(binding.brightnessOverlay)
        if (brightnessIndex >= 0) {
            binding.root.addView(composeView, brightnessIndex)
        } else {
            binding.root.addView(composeView)
        }
        composeView.setContent {
            AppComposeTheme {
                ReaderComposeChromeRoot(composeChromeState, buildReaderChromeHandlers())
                CloudflareChallengeDialog()
            }
        }

        binding.chaptersSheet.root.sheetBehavior?.addBottomSheetCallback(
            object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onSlide(
                    bottomSheet: View,
                    slideOffset: Float,
                ) {
                    if (slideOffset > 0f) {
                        composeChromeState.bottomBarVisible = false
                    }
                }

                override fun onStateChanged(
                    bottomSheet: View,
                    newState: Int,
                ) {
                    when (newState) {
                        BottomSheetBehavior.STATE_DRAGGING -> {
                            composeChromeState.bottomBarVisible = false
                            composeChromeState.chaptersSheetExpanded = true
                        }
                        BottomSheetBehavior.STATE_EXPANDED -> {
                            composeChromeState.bottomBarVisible = false
                            composeChromeState.chaptersSheetExpanded = true
                            binding.chaptersSheet.root.isVisible = true
                            binding.chaptersSheet.buttonGroup.isVisible = true
                        }
                        BottomSheetBehavior.STATE_COLLAPSED -> {
                            composeChromeState.chaptersSheetExpanded = false
                            binding.chaptersSheet.buttonGroup.isInvisible = true
                            binding.chaptersSheet.root.isInvisible = true
                            composeChromeState.bottomBarVisible = menuVisible
                        }
                        BottomSheetBehavior.STATE_HIDDEN -> {
                            composeChromeState.chaptersSheetExpanded = false
                            composeChromeState.bottomBarVisible = false
                            binding.chaptersSheet.root.isInvisible = true
                        }
                    }
                }
            },
        )

        listOf<Flow<*>>(
            preferences.colorFilter().asFlow(),
            preferences.colorFilterMode().asFlow(),
            preferences.colorFilterValue().asFlow(),
            preferences.customBrightness().asFlow(),
            preferences.customBrightnessValue().asFlow(),
            preferences.grayscale().asFlow(),
            preferences.invertedColors().asFlow(),
            preferences.showPageNumber().asFlow(),
            preferences.fullscreen().asFlow(),
            preferences.keepScreenOn().asFlow(),
            preferences.readerShowFullMenuOnTap().asFlow(),
            preferences.alwaysShowChapterTransition().asFlow(),
            preferences.showChapterDiscussions().asFlow(),
            preferences.autoScrollSpeed().asFlow(),
            preferences.autoScrollControls().asFlow(),
            preferences.flashOnPageChange().asFlow(),
            preferences.flashDurationMillis().asFlow(),
            preferences.flashPageInterval().asFlow(),
            preferences.flashColor().asFlow(),
            preferences.cropBorders().asFlow(),
            preferences.cropBordersWebtoon().asFlow(),
            preferences.pageTransitions().asFlow(),
            preferences.invertDoublePages().asFlow(),
            preferences.webtoonInvertDoublePages().asFlow(),
            preferences.dualPageRotateToFit().asFlow(),
            preferences.dualPageRotateToFitInvert().asFlow(),
            preferences.dualPageRotateToFitWebtoon().asFlow(),
            preferences.dualPageRotateToFitInvertWebtoon().asFlow(),
            preferences.navigationModePager().asFlow(),
            preferences.navigationModeWebtoon().asFlow(),
            preferences.pagerNavInverted().asFlow(),
            preferences.webtoonNavInverted().asFlow(),
            preferences.readerTheme().asFlow(),
            preferences.imageScaleType().asFlow(),
            preferences.zoomStart().asFlow(),
            preferences.landscapeZoom().asFlow(),
            preferences.navigateToPan().asFlow(),
            preferences.pageLayout().asFlow(),
            preferences.pagerCutoutBehavior().asFlow(),
            preferences.landscapeCutoutBehavior().asFlow(),
            preferences.webtoonSidePadding().asFlow(),
            preferences.webtoonDoubleTapZoomEnabled().asFlow(),
            preferences.webtoonEnableZoomOut().asFlow(),
            preferences.webtoonPageLayout().asFlow(),
            preferences.readerVerticalSeekbarModes().asFlow(),
            preferences.readerVerticalSeekbarDockLeft().asFlow(),
            preferences.readerVerticalSeekbarHeightPercent().asFlow(),
            preferences.magnifyingLoupeEnabled().asFlow(),
            preferences.magnifyingLoupeZoom().asFlow(),
            preferences.bookFoldShadowEnabled().asFlow(),
            preferences.bookFoldShadowIntensity().asFlow(),
            preferences.doublePageSpreadGapDp().asFlow(),
            preferences.virtualBlankPageAtStart().asFlow(),
            preferences.readerMicroStatusBar().asFlow(),
            preferences.readerMicroStatusBatteryThreshold().asFlow(),
        ).forEach { flow ->
            flow.onEach {
                loupeController.magnification = preferences.magnifyingLoupeZoom().get()
                syncComposeVerticalSeekbarState()
                syncComposeSettingsState()
                refreshMicroStatusBar()
                config?.refreshPageNumberVisibility()
            }.launchIn(scope)
        }
        syncComposeBottomButtons()
        syncComposeSettingsState()
    }

    private fun buildReaderChromeHandlers(): ReaderChromeHandlers =
        ReaderChromeHandlers(
            onBack = { popToMain() },
            onTitleClick = {
                viewModel.manga?.id?.let { id ->
                    val intent = SearchActivity.openMangaIntent(this, id)
                    startActivity(intent)
                }
            },
            onBottomButton = { onComposeBottomButton(it) },
            onBottomButtonLongClick = { onComposeBottomButtonLongClick(it) },
            onMenuDismiss = { composeChromeState.activeMenuButton = null },
            onSelectReadingModeFlag = { flagValue ->
                viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
                viewModel.setMangaReadingMode(flagValue)
                syncComposeBottomButtons()
                syncComposeSettingsState()
            },
            onSelectOrientationFlag = { flagValue ->
                val newOrientation = OrientationType.fromPreference(flagValue)
                viewModel.setMangaOrientationType(newOrientation.flagValue)
                updateOrientationShortcut(newOrientation.flagValue)
                syncComposeBottomButtons()
                syncComposeSettingsState()
            },
            onSelectPageLayoutValue = { layoutValue ->
                selectPageLayout(layoutValue)
                syncComposeBottomButtons()
                syncComposeSettingsState()
            },
            onShiftDoublePageTop = {
                shiftDoublePages()
                manuallyShiftedPages = true
            },
            onToggleBookmark = { toggleCurrentChapterBookmark() },
            onToggleBackgroundMusicMute = { toggleBackgroundMusicMute() },
            onToggleAutoScroll = { toggleAutoScroll() },
            onAutoScrollSpeedChange = { speed ->
                preferences.autoScrollSpeed().set(AutoScrollSpeed.clamp(speed))
                syncComposeSettingsState()
            },
            onShowAutoScrollControlsChange = { enabled ->
                preferences.autoScrollControls().set(enabled)
                syncComposeSettingsState()
            },
            onOpenInBrowser = { openChapterInBrowser() },
            onShareChapterUrl = { shareChapterUrl() },
            onOpenChapterDiscussions = { openChapterDiscussions() },
            onOpenCastSheet = {
                castCoordinator.refreshAvailableDisplays()
                composeChromeState.castRequiresPrivacyWarning =
                    preferences.incognitoMode().get() ||
                        (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
                composeChromeState.castSheetVisible = true
            },
            onDismissCastSheet = { composeChromeState.castSheetVisible = false },
            onCastSelectExternalDisplay = { displayId ->
                if (castCoordinator.startExternalDisplay(this, displayId)) {
                    syncActiveCastPosition()
                } else {
                    toast(R.string.unknown_error)
                }
            },
            onCastStartWebReceiver = {
                syncActiveCastPosition()
                if (castCoordinator.startWebReceiver() == null) {
                    toast(R.string.unknown_error)
                }
            },
            onCastCopyUrl = { url ->
                getSystemService<ClipboardManager>()?.setPrimaryClip(
                    ClipData.newPlainText(getString(R.string.couch_cast_action), url),
                )
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    toast(getString(R.string._copied_to_clipboard, getString(R.string.couch_cast_action)))
                }
            },
            onCastStop = { castCoordinator.stopAll() },
            onCastRemoteCommand = { castCoordinator.dispatchRemoteCommand(it) },
            onCastFitModeChange = { castCoordinator.updateConfig(fitMode = it) },
            onCastOrientationChange = { castCoordinator.updateConfig(orientation = it) },
            onSeekProgressChange = { onComposeSeekProgressChange(it) },
            onSeekProgressFinished = { onComposeSeekFinished() },
            onPreviousChapter = { loadAdjacentChapterByDirection(false) },
            onNextChapter = { loadAdjacentChapterByDirection(true) },
            onSettingsDismiss = {
                composeChromeState.settingsVisible = false
                composeChromeState.filterPreviewOn = false
                applyCustomBrightnessFromPrefs()
                if (needsReaderRecreateOnSettingsDismiss) {
                    needsReaderRecreateOnSettingsDismiss = false
                    recreate()
                }
            },
            onSettingsTabSelected = { tab ->
                composeChromeState.selectedSettingsTab = tab
                if (tab != ReaderSettingsTab.Filter) {
                    composeChromeState.filterPreviewOn = false
                }
                applyCustomBrightnessFromPrefs()
            },
            onPreviewToggle = {
                composeChromeState.filterPreviewOn = !composeChromeState.filterPreviewOn
                applyCustomBrightnessFromPrefs()
            },
            onOpenGlobalSettings = {
                startActivity(SearchActivity.openReaderSettings(this))
            },
            onCustomBrightnessEnabledChange = {
                preferences.customBrightness().set(it)
                syncComposeSettingsState()
            },
            onBrightnessChange = {
                preferences.customBrightnessValue().set(it.roundToInt())
                syncComposeSettingsState()
            },
            onColorFilterEnabledChange = {
                preferences.colorFilter().set(it)
                syncComposeSettingsState()
            },
            onColorFilterModeChange = {
                preferences.colorFilterMode().set(it)
                syncComposeSettingsState()
            },
            onRedChange = {
                setColorFilterChannel(0x00FF0000L, 16, (it * 255f).roundToInt())
                syncComposeSettingsState()
            },
            onGreenChange = {
                setColorFilterChannel(0x0000FF00L, 8, (it * 255f).roundToInt())
                syncComposeSettingsState()
            },
            onBlueChange = {
                setColorFilterChannel(0x000000FFL, 0, (it * 255f).roundToInt())
                syncComposeSettingsState()
            },
            onAlphaChange = {
                setColorFilterChannel(0xFF000000L, 24, (it * 255f).roundToInt())
                syncComposeSettingsState()
            },
            onGrayscaleChange = {
                preferences.grayscale().set(it)
                syncComposeSettingsState()
            },
            onInvertedChange = {
                preferences.invertedColors().set(it)
                syncComposeSettingsState()
            },
            onShowPageNumberChange = {
                preferences.showPageNumber().set(it)
                syncComposeSettingsState()
            },
            onFullscreenChange = {
                preferences.fullscreen().set(it)
                syncComposeSettingsState()
            },
            onKeepScreenOnChange = {
                preferences.keepScreenOn().set(it)
                syncComposeSettingsState()
            },
            onShowFullMenuOnTapChange = {
                preferences.readerShowFullMenuOnTap().set(it)
                syncComposeSettingsState()
            },
            onAlwaysShowChapterTransitionChange = {
                preferences.alwaysShowChapterTransition().set(it)
                syncComposeSettingsState()
            },
            onFlashEnabledChange = {
                preferences.flashOnPageChange().set(it)
                syncComposeSettingsState()
            },
            onFlashDurationChange = {
                preferences.flashDurationMillis().set(it)
                syncComposeSettingsState()
            },
            onFlashIntervalChange = {
                preferences.flashPageInterval().set(it)
                syncComposeSettingsState()
            },
            onFlashColorChange = {
                preferences.flashColor().set(it)
                syncComposeSettingsState()
            },
            onBackgroundMusicEnabledChange = {
                preferences.readerBackgroundMusicEnabled().set(it)
                syncComposeSettingsState()
            },
            onBackgroundMusicVolumeChange = {
                preferences.readerBackgroundMusicVolume().set(it.coerceIn(0, 100))
                syncComposeSettingsState()
            },
            onCropBordersChange = {
                preferences.cropBorders().set(it)
                syncComposeSettingsState()
            },
            onCropBordersWebtoonChange = { enabled ->
                if (viewer?.hasVisibleMargins() == true) {
                    preferences.cropBorders().set(enabled)
                } else {
                    preferences.cropBordersWebtoon().set(enabled)
                }
                syncComposeSettingsState()
            },
            onPageTransitionsChange = {
                preferences.pageTransitions().set(it)
                syncComposeSettingsState()
            },
            onInvertDoublePagesChange = { enabled ->
                preferences.invertDoublePages().set(enabled)
                syncComposeSettingsState()
            },
            onDualPageRotateToFitChange = { enabled ->
                preferences.dualPageRotateToFit().set(enabled)
                syncComposeSettingsState()
            },
            onDualPageRotateToFitInvertChange = { enabled ->
                preferences.dualPageRotateToFitInvert().set(enabled)
                syncComposeSettingsState()
            },
            onWebtoonInvertDoublePagesChange = { enabled ->
                preferences.webtoonInvertDoublePages().set(enabled)
                syncComposeSettingsState()
            },
            onDualPageRotateToFitWebtoonChange = { enabled ->
                preferences.dualPageRotateToFitWebtoon().set(enabled)
                syncComposeSettingsState()
            },
            onDualPageRotateToFitInvertWebtoonChange = { enabled ->
                preferences.dualPageRotateToFitInvertWebtoon().set(enabled)
                syncComposeSettingsState()
            },
            onNavigationModePagerChange = {
                preferences.navigationModePager().set(it)
                syncComposeSettingsState()
            },
            onNavigationModeWebtoonChange = {
                preferences.navigationModeWebtoon().set(it)
                syncComposeSettingsState()
            },
            onPagerNavInvertedChange = {
                preferences.pagerNavInverted().set(it)
                syncComposeSettingsState()
            },
            onWebtoonNavInvertedChange = {
                preferences.webtoonNavInverted().set(it)
                syncComposeSettingsState()
            },
            onReadingModeChange = {
                viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
                viewModel.setMangaReadingMode(ReadingModeType.fromSpinner(it).flagValue)
                syncComposeSettingsState()
            },
            onOrientationChange = {
                val newOrientation = OrientationType.fromSpinner(it)
                viewModel.setMangaOrientationType(newOrientation.flagValue)
                updateOrientationShortcut(newOrientation.flagValue)
                syncComposeBottomButtons()
                syncComposeSettingsState()
            },
            onBackgroundColorChange = {
                preferences.readerTheme().set(it)
                syncComposeSettingsState()
            },
            onImageScaleTypeChange = {
                preferences.imageScaleType().set(it)
                syncComposeSettingsState()
            },
            onZoomStartChange = {
                preferences.zoomStart().set(it)
                syncComposeSettingsState()
            },
            onLandscapeZoomChange = {
                preferences.landscapeZoom().set(it)
                syncComposeSettingsState()
            },
            onNavigateToPanChange = {
                preferences.navigateToPan().set(it)
                syncComposeSettingsState()
            },
            onPageLayoutChange = {
                userOverrodePostureLayout = true
                postureAppliedDualPage = false
                preferences.pageLayout().set(it)
                setBottomNavButtons(it)
                syncComposeBottomButtons()
                syncComposeSettingsState()
                refreshReaderPostureLayout()
            },
            onPagerCutoutChange = {
                preferences.pagerCutoutBehavior().set(it)
                syncComposeSettingsState()
            },
            onLandscapeCutoutChange = {
                preferences.landscapeCutoutBehavior().set(it)
                needsReaderRecreateOnSettingsDismiss = true
                syncComposeSettingsState()
            },
            onWebtoonSidePaddingChange = {
                preferences.webtoonSidePadding().set(it)
                syncComposeSettingsState()
            },
            onWebtoonDoubleTapZoomEnabledChange = {
                preferences.webtoonDoubleTapZoomEnabled().set(it)
                syncComposeSettingsState()
            },
            onWebtoonEnableZoomOutChange = {
                preferences.webtoonEnableZoomOut().set(it)
                syncComposeSettingsState()
            },
            onWebtoonPageLayoutChange = {
                preferences.webtoonPageLayout().set(it)
                syncComposeSettingsState()
            },
            onMagnifyingLoupeEnabledChange = {
                preferences.magnifyingLoupeEnabled().set(it)
                if (!it) dismissMagnifyingLoupe()
                syncComposeSettingsState()
            },
            onMagnifyingLoupeZoomChange = {
                val clamped = MagnifyingLoupeController.clampMagnification(it)
                preferences.magnifyingLoupeZoom().set(clamped)
                loupeController.magnification = clamped
                syncComposeSettingsState()
            },
            onBookFoldShadowEnabledChange = {
                preferences.bookFoldShadowEnabled().set(it)
                syncComposeSettingsState()
            },
            onBookFoldShadowIntensityChange = {
                preferences.bookFoldShadowIntensity().set(it.coerceIn(0, 100))
                syncComposeSettingsState()
            },
            onDoublePageSpreadGapDpChange = {
                preferences.doublePageSpreadGapDp().set(it.coerceIn(0, 24))
                syncComposeSettingsState()
            },
            onVirtualBlankPageAtStartChange = {
                preferences.virtualBlankPageAtStart().set(it)
                syncComposeSettingsState()
            },
            onReaderMicroStatusBarChange = {
                preferences.readerMicroStatusBar().set(it)
                syncComposeSettingsState()
                refreshMicroStatusBar()
                config?.refreshPageNumberVisibility()
            },
            onReaderMicroStatusBatteryThresholdChange = {
                preferences.readerMicroStatusBatteryThreshold().set(it.coerceIn(5, 100))
                syncComposeSettingsState()
                refreshMicroStatusBar()
            },
            onMarqueeCropConfirm = { rect ->
                val targets = marqueeCropTargetPages.ifEmpty { listOfNotNull(marqueeCropTargetPage) }
                val forBookmark = marqueeCropForBookmark
                val (_, bg) = resolveViewerShareParams(viewer)
                dismissMarqueeCrop()
                if (forBookmark) {
                    composeChromeState.pendingBookmarkPanelCrop =
                        PanelCropRect.fromCornersOrNull(rect.left, rect.top, rect.right, rect.bottom)
                    composeChromeState.bookmarkNoteSheetVisible = true
                } else if (targets.isNotEmpty()) {
                    viewModel.shareCroppedPages(targets, rect, bg)
                }
            },
            onMarqueeCropDismiss = {
                val forBookmark = marqueeCropForBookmark
                dismissMarqueeCrop()
                if (forBookmark) {
                    composeChromeState.bookmarkNoteSheetVisible = true
                }
            },
            onDogEarClick = { openPageBookmarkSheet() },
            onOpenPageBookmarkSheet = { openPageBookmarkSheet() },
            onSavePageBookmark = { draft -> savePageBookmarkDraft(draft) },
            onDeletePageBookmark = { bookmarkId -> deletePageBookmarkById(bookmarkId) },
            onDismissPageBookmarkSheet = {
                composeChromeState.bookmarkNoteSheetVisible = false
                composeChromeState.pendingBookmarkPanelCrop = null
            },
            onStartPanelBookmarkCrop = {
                composeChromeState.bookmarkNoteSheetVisible = false
                val currentPage = viewModel.getCurrentChapter()?.pages?.getOrNull(currentPageIndexForJump)
                if (currentPage != null) {
                    marqueeCropForBookmark = true
                    openMarqueeCrop(currentPage)
                }
            },
            onClearPanelBookmarkCrop = {
                composeChromeState.pendingBookmarkPanelCrop = null
            },
            onOpenThumbnailScrubber = { openChapterThumbnailScrubber() },
            onDismissThumbnailScrubber = { composeChromeState.thumbnailScrubberVisible = false },
            onThumbnailScrubPageSelected = { pageIndex ->
                jumpToPageIndexWithBackStack(pageIndex)
            },
            onOpenGoToPageDialog = { composeChromeState.goToPageDialogVisible = true },
            onDismissGoToPageDialog = { composeChromeState.goToPageDialogVisible = false },
            onGoToPageConfirmed = { pageIndex ->
                composeChromeState.goToPageDialogVisible = false
                jumpToPageIndexWithBackStack(pageIndex)
            },
            onPageActionSelected = { actionId ->
                handlePageActionSelected(actionId)
            },
            onDismissPageActionSheet = {
                dismissPageActionSheet()
            },
            onDiscussionLinkClick = { link ->
                dismissChapterDiscussionSheet()
                openInBrowser(link.url)
            },
            onDismissDiscussionSheet = {
                dismissChapterDiscussionSheet()
            },
            onTabletopPreviousPage = { movePreviousWithGuidedView() },
            onTabletopNextPage = { moveNextWithGuidedView() },
            onTabletopTogglePageBookmark = { toggleCurrentPageBookmarkQuick() },
            onTabletopOpenChapters = { toggleChapterList() },
            onTabletopOpenSettings = { openComposeSettings(ReaderSettingsTab.General) },
            onToggleTabletopDeckDim = {
                composeChromeState.tabletopDeckDimmed = !composeChromeState.tabletopDeckDimmed
            },
        )

    private fun openPageBookmarkSheet() {
        val pageIndex = currentPageIndexForJump
        val existing = chapterPageBookmarks.firstOrNull { it.pageIndex == pageIndex }
        composeChromeState.currentPageIndex = pageIndex
        composeChromeState.editingBookmark = existing
        composeChromeState.defaultBookmarkTag =
            BookmarkTag.fromWireValue(preferences.readerDefaultBookmarkTag().get())
        composeChromeState.bookmarkNoteSheetVisible = true
    }

    private fun savePageBookmarkDraft(draft: PageBookmarkDraft) {
        val seriesId = viewModel.manga?.id ?: return
        val chapterId = viewModel.getCurrentChapter()?.chapter?.id ?: return
        val scrollOffset = viewer?.currentSubPageScrollPosition()?.second ?: 0f
        composeChromeState.bookmarkNoteSheetVisible = false
        composeChromeState.pendingBookmarkPanelCrop = null
        lifecycleScope.launch {
            pageBookmarkManager.saveBookmark(
                seriesId = seriesId,
                chapterId = chapterId,
                pageIndex = draft.pageIndex,
                scrollOffsetRatio = scrollOffset,
                panelCrop = draft.panelCrop,
                tag = draft.tag,
                noteMarkdown = draft.noteMarkdown,
                color = draft.color,
                existingId = draft.existingId,
            )
        }
    }

    private fun deletePageBookmarkById(bookmarkId: Long) {
        composeChromeState.bookmarkNoteSheetVisible = false
        composeChromeState.pendingBookmarkPanelCrop = null
        lifecycleScope.launch {
            pageBookmarkManager.deleteBookmark(bookmarkId)
        }
    }

    private fun openChapterThumbnailScrubber() {
        val currentChapter = viewModel.getCurrentChapter() ?: return
        val pages = currentChapter.pages.orEmpty()
        if (pages.isEmpty()) return
        val bookmarksByPage = chapterPageBookmarks.associateBy { it.pageIndex }
        composeChromeState.currentPageIndex = currentPageIndexForJump
        composeChromeState.thumbnailScrubberIsOffline = currentChapter.pageLoader !is HttpPageLoader
        composeChromeState.thumbnailGridColumns = preferences.readerThumbnailGridColumns().get().coerceIn(2, 5)
        val chapterId = currentChapter.chapter.id ?: currentChapter.chapter.url.hashCode().toLong()
        composeChromeState.thumbnailScrubberPages =
            pages.map { page ->
                val bookmark = bookmarksByPage[page.index]
                ThumbnailScrubberPage(
                    index = page.index,
                    chapterId = chapterId,
                    imageModel = page.imageUrl,
                    streamProvider = if (page.imageUrl == null) page.stream else null,
                    isBookmarked = bookmark != null,
                    bookmarkAccentColor = bookmark?.color ?: 0,
                )
            }
        composeChromeState.thumbnailScrubberVisible = true
    }

    private fun jumpToPageIndexWithBackStack(pageIndex: Int) {
        val chapterId = viewModel.getCurrentChapter()?.chapter?.id
        if (chapterId != null && pageIndex != currentPageIndexForJump) {
            recordBackJumpIfNeeded(chapterId, pageIndex)
        }
        moveToPageIndex(pageIndex)
    }

    private fun observePageBookmarksForChapter(chapterId: Long?) {
        if (chapterId == null || observedBookmarkChapterId == chapterId) return
        observedBookmarkChapterId = chapterId
        chapterBookmarkJob?.cancel()
        chapterBookmarkJob =
            lifecycleScope.launch {
                pageBookmarkManager.observeForChapter(chapterId).collect { bookmarks ->
                    chapterPageBookmarks = bookmarks
                    syncCurrentPageBookmarkIndicator()
                }
            }
    }

    private fun syncCurrentPageBookmarkIndicator() {
        composeChromeState.showPageDogEar = preferences.readerShowPageDogEar().get()
        composeChromeState.currentPageIndex = currentPageIndexForJump
        val currentBookmark = chapterPageBookmarks.firstOrNull { it.pageIndex == currentPageIndexForJump }
        composeChromeState.isCurrentPageBookmarked = currentBookmark != null
        composeChromeState.currentPageBookmarkColor = currentBookmark?.color ?: 0
    }

    private fun openComposeSettings(tab: ReaderSettingsTab) {
        pauseAutoScroll()
        syncComposeSettingsState()
        composeChromeState.selectedSettingsTab = tab
        if (tab == ReaderSettingsTab.Filter) {
            composeChromeState.filterPreviewOn = true
        }
        composeChromeState.settingsVisible = true
        applyCustomBrightnessFromPrefs()
    }

    private fun applyCustomBrightnessFromPrefs() {
        val value = if (preferences.customBrightness().get()) preferences.customBrightnessValue().get() else 0
        applyCustomBrightnessValue(value)
    }

    private fun applyCustomBrightnessValue(value: Int) {
        val readerBrightness =
            when {
                value > 0 -> value / 100f
                value < 0 -> 0.01f
                else -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        window.attributes = window.attributes.apply { screenBrightness = readerBrightness }
        if (value < 0) {
            binding.brightnessOverlay.isVisible = true
            val alpha = (abs(value) * 2.56).toInt()
            binding.brightnessOverlay.setBackgroundColor(Color.argb(alpha, 0, 0, 0))
        } else {
            binding.brightnessOverlay.isVisible = false
        }
    }

    private fun syncComposeSettingsState() {
        val mangaViewer = viewModel.getMangaReadingMode()
        val isWebtoon = ReadingModeType.isWebtoonType(mangaViewer)
        val hasMargins =
            viewer?.hasVisibleMargins() == true ||
                mangaViewer == ReadingModeType.CONTINUOUS_VERTICAL.flagValue
        val color = preferences.colorFilterValue().get()
        val autoScrollSpeed = AutoScrollSpeed.clamp(preferences.autoScrollSpeed().get())
        val showAutoScrollControls = preferences.autoScrollControls().get()
        composeChromeState.autoScrollSpeed = autoScrollSpeed
        composeChromeState.showAutoScrollControls = showAutoScrollControls
        composeChromeState.isAutoScrolling = isAutoScrolling
        val spreadGapDp = preferences.doublePageSpreadGapDp().get()
        composeChromeState.bookFoldShadowEnabled = preferences.bookFoldShadowEnabled().get()
        composeChromeState.bookFoldShadowIntensity = (preferences.bookFoldShadowIntensity().get().coerceIn(0, 100)) / 100f
        composeChromeState.bookFoldSpreadGapPx = (spreadGapDp * resources.displayMetrics.density).roundToInt()
        composeChromeState.bookFoldDrawGutterStrip = viewer is WebGpuViewer
        composeChromeState.bookFoldGutterColor =
            androidx.compose.ui.graphics.Color(ThemeUtil.readerBackgroundColor(preferences.readerTheme().get()))
        composeChromeState.settingsState =
            ReaderSettingsState(
                brightness = preferences.customBrightnessValue().get().toFloat(),
                customBrightnessEnabled = preferences.customBrightness().get(),
                colorFilterEnabled = preferences.colorFilter().get(),
                colorFilterMode = preferences.colorFilterMode().get(),
                red = (color shr 16 and 0xFF) / 255f,
                green = (color shr 8 and 0xFF) / 255f,
                blue = (color and 0xFF) / 255f,
                alpha = (color shr 24 and 0xFF) / 255f,
                grayscale = preferences.grayscale().get(),
                inverted = preferences.invertedColors().get(),
                showPageNumber = preferences.showPageNumber().get(),
                fullscreen = preferences.fullscreen().get(),
                keepScreenOn = preferences.keepScreenOn().get(),
                showFullMenuOnTap = preferences.readerShowFullMenuOnTap().get(),
                alwaysShowChapterTransition = preferences.alwaysShowChapterTransition().get(),
                autoScrollSpeed = autoScrollSpeed,
                showAutoScrollControls = showAutoScrollControls,
                flashEnabled = preferences.flashOnPageChange().get(),
                flashDurationMillis = preferences.flashDurationMillis().get(),
                flashInterval = preferences.flashPageInterval().get(),
                flashColor = preferences.flashColor().get(),
                backgroundMusicEnabled = preferences.readerBackgroundMusicEnabled().get(),
                backgroundMusicVolume = preferences.readerBackgroundMusicVolume().get(),
                cropBorders = preferences.cropBorders().get(),
                cropBordersWebtoon =
                    if (hasMargins) {
                        preferences.cropBorders().get()
                    } else {
                        preferences.cropBordersWebtoon().get()
                    },
                pageTransitions = preferences.pageTransitions().get(),
                invertDoublePages = preferences.invertDoublePages().get(),
                dualPageRotateToFit = preferences.dualPageRotateToFit().get(),
                dualPageRotateToFitInvert = preferences.dualPageRotateToFitInvert().get(),
                webtoonInvertDoublePages = preferences.webtoonInvertDoublePages().get(),
                dualPageRotateToFitWebtoon = preferences.dualPageRotateToFitWebtoon().get(),
                dualPageRotateToFitInvertWebtoon = preferences.dualPageRotateToFitInvertWebtoon().get(),
                navigationModePager = preferences.navigationModePager().get(),
                navigationModeWebtoon = preferences.navigationModeWebtoon().get(),
                pagerNavInverted = preferences.pagerNavInverted().get(),
                webtoonNavInverted = preferences.webtoonNavInverted().get(),
                isWebtoon = isWebtoon,
                readingMode = ReadingModeType.fromPreference(viewModel.manga?.readingModeType ?: 0).prefValue,
                orientation = OrientationType.fromPreference(viewModel.manga?.orientationType ?: 0).prefValue,
                backgroundColor = preferences.readerTheme().get(),
                imageScaleType = preferences.imageScaleType().get(),
                zoomStart = preferences.zoomStart().get(),
                landscapeZoom = preferences.landscapeZoom().get(),
                navigateToPan = preferences.navigateToPan().get(),
                pageLayout = preferences.pageLayout().get(),
                pagerCutoutBehavior = preferences.pagerCutoutBehavior().get(),
                landscapeCutoutBehavior = preferences.landscapeCutoutBehavior().get(),
                webtoonSidePadding = preferences.webtoonSidePadding().get(),
                webtoonDoubleTapZoomEnabled = preferences.webtoonDoubleTapZoomEnabled().get(),
                webtoonEnableZoomOut = preferences.webtoonEnableZoomOut().get(),
                webtoonPageLayout = preferences.webtoonPageLayout().get(),
                magnifyingLoupeEnabled = preferences.magnifyingLoupeEnabled().get(),
                magnifyingLoupeZoom = preferences.magnifyingLoupeZoom().get(),
                bookFoldShadowEnabled = preferences.bookFoldShadowEnabled().get(),
                bookFoldShadowIntensity = preferences.bookFoldShadowIntensity().get(),
                doublePageSpreadGapDp = spreadGapDp,
                virtualBlankPageAtStart = preferences.virtualBlankPageAtStart().get(),
                readerMicroStatusBar = preferences.readerMicroStatusBar().get(),
                readerMicroStatusBatteryThreshold = preferences.readerMicroStatusBatteryThreshold().get(),
            )
    }

    private fun setColorFilterChannel(
        mask: Long,
        bitShift: Int,
        value: Int,
    ) {
        val currentColor = preferences.colorFilterValue().get()
        val updatedColor = (value shl bitShift) or (currentColor and mask.inv().toInt())
        preferences.colorFilterValue().set(updatedColor)
    }

    private fun onComposeBottomButton(id: ReaderBottomButtonId) {
        when (id) {
            ReaderBottomButtonId.ViewChapters -> binding.chaptersSheet.chaptersButton.performClick()
            ReaderBottomButtonId.WebView -> binding.chaptersSheet.webviewButton.performClick()
            ReaderBottomButtonId.ReadingMode -> {
                composeChromeState.selectedReadingModeFlag = viewModel.manga?.readingModeType ?: 0
                composeChromeState.activeMenuButton = ReaderBottomButtonId.ReadingMode
            }
            ReaderBottomButtonId.Rotation -> {
                composeChromeState.selectedOrientationFlag =
                    viewModel.manga?.orientationType ?: preferences.defaultOrientationType().get()
                composeChromeState.activeMenuButton = ReaderBottomButtonId.Rotation
            }
            ReaderBottomButtonId.CropBordersPaged,
            ReaderBottomButtonId.CropBordersWebtoon,
            -> {
                val pref =
                    if (usesPagedCropBorders()) {
                        preferences.cropBorders()
                    } else {
                        preferences.cropBordersWebtoon()
                    }
                pref.toggle()
            }
            ReaderBottomButtonId.PageLayout -> {
                if (!toggleAutomaticPageLayout()) {
                    syncComposeBottomButtons()
                    composeChromeState.activeMenuButton = ReaderBottomButtonId.PageLayout
                } else if (viewer is WebGpuViewer) {
                    syncComposeBottomButtons()
                    syncComposeSettingsState()
                }
            }
            ReaderBottomButtonId.ShiftDoublePage -> {
                shiftDoublePages()
                manuallyShiftedPages = true
            }
            ReaderBottomButtonId.DisplayOptions -> openComposeSettings(ReaderSettingsTab.General)
        }
    }

    private fun onComposeBottomButtonLongClick(id: ReaderBottomButtonId) {
        when (id) {
            ReaderBottomButtonId.PageLayout -> {
                syncComposeBottomButtons()
                composeChromeState.activeMenuButton = ReaderBottomButtonId.PageLayout
            }
            ReaderBottomButtonId.DisplayOptions -> openComposeSettings(ReaderSettingsTab.Filter)
            else -> Unit
        }
    }

    private fun showReadingModePopup() {
        binding.chaptersSheet.readingMode.popupMenu(
            items = ReadingModeType.entries.map { it.flagValue to it.stringRes },
            selectedItemId = viewModel.manga?.readingModeType,
        ) {
            viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
            viewModel.setMangaReadingMode(itemId)
        }
    }

    private fun showRotationPopup() {
        binding.chaptersSheet.rotationSheetButton.popupMenu(
            items = OrientationType.entries.map { it.flagValue to it.stringRes },
            selectedItemId =
                viewModel.manga?.orientationType
                    ?: preferences.defaultOrientationType().get(),
        ) {
            val newOrientation = OrientationType.fromPreference(itemId)
            viewModel.setMangaOrientationType(newOrientation.flagValue)
            updateOrientationShortcut(newOrientation.flagValue)
            syncComposeBottomButtons()
        }
    }

    private fun onPageLayoutButtonClick() {
        if (!toggleAutomaticPageLayout()) {
            showPageLayoutMenu()
        }
    }

    private fun toggleAutomaticPageLayout(): Boolean {
        if (preferences.pageLayout().get() != PageLayout.AUTOMATIC.value) return false
        userOverrodePostureLayout = true
        postureAppliedDualPage = false
        return when (val activeViewer = viewer) {
            is PagerViewer -> {
                activeViewer.config.doublePages = !activeViewer.config.doublePages
                reloadChapters(activeViewer.config.doublePages, true)
                true
            }
            is WebGpuViewer -> {
                activeViewer.setDualPageOverride(!activeViewer.isDualPageMode())
                invalidateOptionsMenu()
                true
            }
            else -> false
        }
    }

    private fun selectPageLayout(layoutValue: Int) {
        userOverrodePostureLayout = true
        postureAppliedDualPage = false
        val newLayout = PageLayout.fromPreference(layoutValue)
        if (preferences.pageLayout().get() == PageLayout.AUTOMATIC.value) {
            when (val activeViewer = viewer) {
                is PagerViewer -> {
                    activeViewer.config.doublePages = newLayout == PageLayout.DOUBLE_PAGES
                    if (newLayout == PageLayout.SINGLE_PAGE) {
                        preferences.automaticSplitsPage().set(false)
                    } else if (newLayout == PageLayout.SPLIT_PAGES) {
                        preferences.automaticSplitsPage().set(true)
                    }
                    reloadChapters(activeViewer.config.doublePages, true)
                }
                is WebGpuViewer -> {
                    activeViewer.setDualPageOverride(newLayout == PageLayout.DOUBLE_PAGES)
                    invalidateOptionsMenu()
                }
                else -> Unit
            }
        } else {
            preferences.pageLayout().set(newLayout.value)
        }
    }

    private fun onComposeSeekProgressChange(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        val activeViewer = viewer
        val pages = viewModel.getCurrentChapter()?.pages
        if (activeViewer != null && activeViewer.isContinuous && !pages.isNullOrEmpty()) {
            val target = computeContinuousSeekTarget(pages.size, clamped)
            val previousIndex = composeChromeState.lastSeekIndex
            if (!scrubStartRecorded && target.pageIndex != currentPageIndexForJump) {
                viewModel.getCurrentChapter()?.chapter?.id?.let { chapterId ->
                    scrubStartRecorded = true
                    recordBackJumpIfNeeded(chapterId, target.pageIndex)
                }
            }
            composeChromeState.seekProgress = clamped
            composeChromeState.lastSeekIndex = target.pageIndex
            isScrollingThroughPagesOrChapters = true
            if (activeViewer.seekToChapterProgress(pages, clamped)) {
                val pageText = (target.pageIndex + 1).toString()
                if (composeChromeState.isRtl) {
                    composeChromeState.rightPageText = pageText
                } else {
                    composeChromeState.leftPageText = pageText
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 &&
                    previousIndex >= 0 &&
                    target.pageIndex != previousIndex
                ) {
                    composeChromeView?.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
                }
                return
            }
        }
        val lastIndex = (composeChromeState.seekTotalPages - 1).coerceAtLeast(0)
        val valueTo = max(lastIndex.toFloat(), 1f)
        val index = (clamped * valueTo).roundToInt().coerceIn(0, lastIndex)
        if (index == composeChromeState.lastSeekIndex) return
        if (!scrubStartRecorded && index != currentPageIndexForJump) {
            viewModel.getCurrentChapter()?.chapter?.id?.let { chapterId ->
                scrubStartRecorded = true
                recordBackJumpIfNeeded(chapterId, index)
            }
        }
        val previousIndex = composeChromeState.lastSeekIndex
        composeChromeState.lastSeekIndex = index
        composeChromeState.seekProgress = clamped
        isScrollingThroughPagesOrChapters = true
        moveToPageIndex(index)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && previousIndex >= 0) {
            composeChromeView?.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
        }
    }

    private fun onComposeSeekFinished() {
        isScrollingThroughPagesOrChapters = false
        scrubStartRecorded = false
    }

    override fun onContinuousProgressChanged(progress: Float) {
        if (!isScrollingThroughPagesOrChapters) {
            composeChromeState.seekProgress = progress.coerceIn(0f, 1f)
        }
    }

    override fun onContinuousScrollPositionChanged(
        page: ReaderPage,
        inPageFraction: Float,
    ) {
        viewModel.onContinuousScrollPositionChanged(page, inPageFraction)
    }

    private fun loadAdjacentChapterByDirection(next: Boolean) {
        if (isLoading) {
            return
        }
        isScrollingThroughPagesOrChapters = true
        lifecycleScope.launch {
            val adjChapter = viewModel.adjacentChapter(next)
            if (adjChapter != null) {
                composeChromeState.isPreviousLoading = !next
                composeChromeState.isNextLoading = next
                composeChromeState.isLoadingAdjacent = true
                loadChapter(adjChapter)
            } else {
                isScrollingThroughPagesOrChapters = false
                toast(
                    if (next) {
                        R.string.theres_no_next_chapter
                    } else {
                        R.string.theres_no_previous_chapter
                    },
                )
            }
        }
    }

    suspend fun loadChapter(chapter: Chapter) {
        loadChapter(ReaderChapter(chapter))
    }

    private suspend fun loadChapter(chapter: ReaderChapter) {
        chapter.chapter.id?.let { targetChapterId ->
            if (targetChapterId != currentChapterIdForJump) {
                recordBackJumpIfNeeded(targetChapterId, chapter.chapter.last_page_read.coerceAtLeast(0))
            }
        }
        viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
        val lastPage = viewModel.loadChapter(chapter)
        if (lastPage == null || lastPage < 0) {
            isScrollingThroughPagesOrChapters = false
            composeChromeState.isPreviousLoading = false
            composeChromeState.isNextLoading = false
            composeChromeState.isLoadingAdjacent = false
            binding.chaptersSheet.root.resetChapter()
            return
        }
        scope.launchUI {
            moveToPageIndex(lastPage, false, chapterChange = true)
        }
        refreshChapters()
    }

    fun setNavColor(insets: WindowInsetsCompat) {
        // Status bar is always transparent; navigationBarColor is deprecated on API 35+ (edge-to-edge
        // is enforced there and this setter is a no-op), kept only so pre-35 devices don't show the
        // system's default opaque nav bar behind our transparent content. The actual nav bar scrim is
        // drawn by binding.navBar instead, which works consistently across all API levels.
        sheetManageNavColor =
            when {
                isInMultiWindowMode -> {
                    binding.navBar.backgroundColor = getResourceColor(R.attr.colorSurfaceContainer)
                    false
                }
                insets.isBottomTappable() -> {
                    binding.navBar.backgroundColor = Color.TRANSPARENT
                    false
                }
                insets.hasSideNavBar() -> {
                    binding.navBar.backgroundColor =
                        ColorUtils.setAlphaComponent(
                            getResourceColor(R.attr.colorSurface),
                            200,
                        )
                    false
                }
                else -> {
                    true
                }
            }
    }

    private fun showPageLayoutMenu() {
        with(binding.chaptersSheet.doublePage) {
            val selectedId =
                when {
                    isDoublePageActive(viewer) -> PageLayout.DOUBLE_PAGES
                    (viewer as? PagerViewer)?.config?.splitPages == true -> PageLayout.SPLIT_PAGES
                    else -> PageLayout.SINGLE_PAGE
                }
            popupMenu(
                items =
                    listOf(
                        PageLayout.SINGLE_PAGE,
                        PageLayout.DOUBLE_PAGES,
                        PageLayout.SPLIT_PAGES,
                    ).map { it.value to it.stringRes },
                selectedItemId = selectedId.value,
            ) {
                selectPageLayout(itemId)
            }
        }
    }

    override fun hideMenu() {
        if (menuVisible && !isScrollingThroughPagesOrChapters) {
            setMenuVisibility(false)
        }
    }

    private fun setMenuVisibility(
        visible: Boolean,
        animate: Boolean = true,
    ) {
        val oldVisibility = menuVisible
        if (visible && !oldVisibility) {
            snapshotOcrTapCoordinates()
        }
        menuVisible = visible
        if (visible) {
            coroutine?.cancel()
            pauseAutoScroll()
        }
        binding.viewerContainer.requestLayout()
        if (visible) {
            snackbar?.dismiss()
            wic.show(systemBars())
            wic.isAppearanceLightStatusBars = themeLightStatusBars
            wic.isAppearanceLightNavigationBars = themeLightStatusBars
            composeChromeState.topBarVisible = true
            composeChromeState.bottomBarVisible =
                !binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    .isExpanded()

            if (binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    .isExpanded()
            ) {
                binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    ?.isHideable = false
            }
            if (!binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    .isExpanded() &&
                sheetManageNavColor
            ) {
                binding.navBar.backgroundColor = Color.TRANSPARENT
            }
            if (animate && oldVisibility != menuVisible) {
                if (!menuTemporarilyVisible) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                }
                binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    ?.collapse()
            }
        } else {
            binding.touchView.isVisible = false
            composeChromeState.activeMenuButton = null
            composeChromeState.topBarVisible = false
            composeChromeState.bottomBarVisible = false
            if (composeChromeState.marqueeCropActive) {
                wic.show(systemBars())
                wic.isAppearanceLightStatusBars = false
                wic.isAppearanceLightNavigationBars = false
            } else if (preferences.fullscreen().get() && !isInMultiWindowMode) {
                wic.hide(systemBars())
                wic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            } else {
                wic.isAppearanceLightStatusBars = false
                wic.isAppearanceLightNavigationBars = window.decorView.rootWindowInsetsCompat?.hasSideNavBar() == true
            }

            if (animate && oldVisibility) {
                binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    ?.isHideable = true
                binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                    ?.hide()
            }
        }
        menuTemporarilyVisible = false
    }

    private fun isR2LViewer(candidate: BaseViewer? = viewer): Boolean = candidate?.isReversed == true

    private fun isWebtoonViewer(candidate: BaseViewer? = viewer): Boolean = candidate?.isContinuous == true

    private fun syncComposeVerticalSeekbarState() {
        val verticalModes = preferences.readerVerticalSeekbarModes().get()
        val effectiveMode = ReadingModeType.fromPreference(viewModel.getMangaReadingMode())
        composeChromeState.useVerticalSeekbar = effectiveMode.prefValue.toString() in verticalModes
        composeChromeState.verticalSeekbarDockLeft = preferences.readerVerticalSeekbarDockLeft().get()
        composeChromeState.verticalSeekbarHeightPercent = preferences.readerVerticalSeekbarHeightPercent().get()
    }

    private fun usesPagedCropBorders(candidate: BaseViewer? = viewer): Boolean = candidate?.usesPagedCropBorders == true

    private fun isDoublePageActive(candidate: BaseViewer? = viewer): Boolean =
        (candidate as? PagerViewer)?.config?.doublePages == true ||
            (candidate as? WebGpuViewer)?.isDualPageMode() == true

    private fun canShiftDoublePage(candidate: BaseViewer? = viewer): Boolean =
        candidate?.supportsShiftDoublePage == true && isDoublePageActive(candidate)

    private fun createStandardViewer(mangaViewer: Int): BaseViewer =
        when (mangaViewer) {
            ReadingModeType.LEFT_TO_RIGHT.flagValue -> L2RPagerViewer(this)
            ReadingModeType.VERTICAL.flagValue -> VerticalPagerViewer(this)
            ReadingModeType.WEBTOON.flagValue -> WebtoonViewer(this)
            ReadingModeType.CONTINUOUS_VERTICAL.flagValue -> WebtoonViewer(this, hasMargins = true)
            else -> R2LPagerViewer(this)
        }

    private fun createViewer(mangaViewer: Int): BaseViewer {
        if (!preferences.highQualityRenderer().get()) {
            return createStandardViewer(mangaViewer)
        }
        return runCatching {
            val spec = resolveWebGpuModeSpec(mangaViewer)
            if (spec.isContinuous) {
                WebGpuViewerContinuous(this, useGap = spec.useGap)
            } else {
                WebGpuViewer(this, isReversed = spec.isReversed, isVertical = spec.isVertical)
            }
        }.onFailure { error ->
            Timber.e(error, "Failed to initialize WebGPU viewer; falling back to standard renderer")
            toast(R.string.webgpu_renderer_fallback)
        }.getOrElse {
            createStandardViewer(mangaViewer)
        }
    }

    fun fallbackFromWebGpuToStandard() {
        val currentWebGpu = viewer as? WebGpuViewer ?: return
        if (isFinishing || isDestroyed) return

        viewModel.updateCurrentSubPagePosition(currentWebGpu.currentSubPageScrollPosition())
        val wasShifted = currentWebGpu.isDoublePageShifted
        pauseAutoScroll()
        currentWebGpu.destroy()
        binding.viewerContainer.removeAllViews()

        toast(R.string.webgpu_renderer_fallback)

        val fallbackViewer = createStandardViewer(viewModel.getMangaReadingMode())
        viewer = fallbackViewer
        fallbackViewer.setPageColorFilter(
            buildPageColorFilter(
                preferences.grayscale().get(),
                preferences.invertedColors().get(),
            ),
        )
        binding.viewerContainer.addView(fallbackViewer.getView())

        if (fallbackViewer is PagerViewer) {
            fallbackViewer.config.hingeGapSize = hingeGapSize
            if (preferences.pageLayout().get() == PageLayout.AUTOMATIC.value) {
                setDoublePageMode(fallbackViewer)
            }
            fallbackViewer.config.shiftDoublePage = wasShifted
        }

        binding.navigationOverlay.isLTR = !isR2LViewer(fallbackViewer)
        binding.viewerContainer.setBackgroundColor(
            if (isWebtoonViewer(fallbackViewer)) {
                Color.BLACK
            } else {
                getResourceColor(R.attr.background)
            },
        )
        invalidateOptionsMenu()
        updateCropBordersShortcut()
        updateBottomShortcuts()
        syncComposeVerticalSeekbarState()
        syncComposeSettingsState()

        viewModel.state.value.viewerChapters?.let { chapters ->
            chapters.currChapter.requestedPage = chapters.currChapter.chapter.last_page_read
            chapters.currChapter.requestedPageScrollFraction = chapters.currChapter.chapter.last_page_scroll_fraction
            fallbackViewer.setChapters(chapters)
        }
    }

    private fun setManga(manga: Manga) {
        val prevViewer = viewer
        val mangaViewer = viewModel.getMangaReadingMode()
        val newViewer = createViewer(mangaViewer)

        if (window.sharedElementEnterTransition is MaterialContainerTransform &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S
        ) {
            // Wait until transition is complete to avoid crash on API 26
            window.sharedElementEnterTransition.addListener(
                onEnd = { setOrientation(viewModel.getMangaOrientationType()) },
            )
        } else {
            setOrientation(viewModel.getMangaOrientationType())
        }

        if (prevViewer != null) {
            pauseAutoScroll()
            prevViewer.destroy()
            binding.viewerContainer.removeAllViews()
        }
        viewer = newViewer
        newViewer.setPageColorFilter(
            buildPageColorFilter(
                preferences.grayscale().get(),
                preferences.invertedColors().get(),
            ),
        )
        binding.viewerContainer.addView(newViewer.getView())

        if (newViewer is PagerViewer) {
            newViewer.config.hingeGapSize = hingeGapSize
            if (preferences.pageLayout().get() == PageLayout.AUTOMATIC.value) {
                setDoublePageMode(newViewer)
            }
            lastShiftDoubleState?.let { newViewer.config.shiftDoublePage = it }
        } else if (newViewer is WebGpuViewer) {
            newViewer.hingeGapSize = hingeGapSize
            lastShiftDoubleState?.let {
                if (it != newViewer.isDoublePageShifted) {
                    newViewer.toggleDoublePageShift()
                }
            }
        }

        binding.navigationOverlay.isLTR = !isR2LViewer(viewer)
        binding.viewerContainer.setBackgroundColor(
            if (isWebtoonViewer(viewer)) {
                Color.BLACK
            } else {
                getResourceColor(R.attr.background)
            },
        )

        composeChromeState.title = manga.title
        composeChromeState.subtitle =
            viewModel.getCurrentChapter()?.chapter?.preferredChapterName(this, manga, preferences)
        composeChromeState.lastSeekIndex = -1

        binding.pleaseWait.isVisible = true
        binding.pleaseWait.startAnimation(AnimationUtils.loadAnimation(this, R.anim.fade_in_long))
        invalidateOptionsMenu()
        updateCropBordersShortcut()
        updateBottomShortcuts()
        syncComposeVerticalSeekbarState()
        val viewerMode =
            ReadingModeType.fromPreference(
                viewModel.state.value.manga
                    ?.readingModeType ?: 0,
            )
        binding.chaptersSheet.readingMode.setIconResource(viewerMode.iconRes)
        syncComposeSettingsState()
        postureAppliedDualPage = false
        refreshReaderPostureLayout()
        startPostponedEnterTransition()
    }

    override fun onPause() {
        pauseAutoScroll()
        dismissMagnifyingLoupe()
        microStatusTickerJob?.cancel()
        microStatusTickerJob = null
        audioController?.onPause()
        viewModel.updateCurrentSubPagePosition(viewer?.currentSubPageScrollPosition())
        viewModel.saveCurrentChapterReadingProgress()
        super.onPause()
    }

    fun toggleAutoScroll() {
        if (isAutoScrolling) {
            pauseAutoScroll()
        } else {
            startAutoScroll()
        }
    }

    private fun startAutoScroll() {
        val currentViewer = viewer ?: return
        if (!currentViewer.canAutoScrollForward()) {
            toast(R.string.theres_no_next_chapter)
            return
        }
        isAutoScrolling = true
        composeChromeState.isAutoScrolling = true
        applyKeepScreenOn()
        setMenuVisibility(false)
        restartAutoScrollJob()
    }

    fun pauseAutoScroll() {
        if (!isAutoScrolling && autoScrollJob == null) return
        isAutoScrolling = false
        composeChromeState.isAutoScrolling = false
        autoScrollJob?.cancel()
        autoScrollJob = null
        applyKeepScreenOn()
    }

    private fun restartAutoScrollJob() {
        autoScrollJob?.cancel()
        if (!isAutoScrolling) return
        val currentViewer =
            viewer ?: run {
                pauseAutoScroll()
                return
            }
        autoScrollJob =
            lifecycleScope.launch {
                if (currentViewer.supportsContinuousAutoScroll) {
                    var carryPx = 0f
                    var lastFrameNanos = awaitFrame()
                    while (isActive && isAutoScrolling && viewer === currentViewer) {
                        if (!currentViewer.canAutoScrollForward()) {
                            pauseAutoScroll()
                            break
                        }
                        val frameNanos = awaitFrame()
                        if (!isAutoScrolling || viewer !== currentViewer) break
                        val speed = AutoScrollSpeed.clamp(preferences.autoScrollSpeed().get())
                        val deltaPx =
                            AutoScrollSpeed.frameScrollDeltaPx(
                                speed = speed,
                                viewportHeightPx = currentViewer.autoScrollViewportHeight(),
                                deltaNanos = frameNanos - lastFrameNanos,
                            )
                        lastFrameNanos = frameNanos
                        val (scrollPx, nextCarry) = AutoScrollSpeed.accumulateScrollPx(carryPx, deltaPx)
                        carryPx = nextCarry
                        if (scrollPx > 0) {
                            currentViewer.scrollByPixels(scrollPx)
                        }
                    }
                } else {
                    while (isActive && isAutoScrolling && viewer === currentViewer) {
                        if (!currentViewer.canAutoScrollForward()) {
                            pauseAutoScroll()
                            break
                        }
                        val speed = AutoScrollSpeed.clamp(preferences.autoScrollSpeed().get())
                        delay(AutoScrollSpeed.pagedIntervalMs(speed))
                        if (!isActive || !isAutoScrolling || viewer !== currentViewer) break
                        if (!currentViewer.canAutoScrollForward()) {
                            pauseAutoScroll()
                            break
                        }
                        currentViewer.moveToNext()
                    }
                }
            }
    }

    private fun applyKeepScreenOn() {
        if (keepScreenOnPrefEnabled || isAutoScrolling) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onResume() {
        super.onResume()
        audioController?.onResume()
        config?.refreshColorFilter()
        viewModel.onReaderResumed()
        startMicroStatusTicker()
    }

    override fun onMultiWindowModeChanged(
        isInMultiWindowMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        config?.setFullscreen()
        (viewer as? PagerViewer)?.refreshCutoutInsets()
        if (isInMultiWindowMode) {
            wic.show(systemBars())
        } else if (!menuVisible && preferences.fullscreen().get()) {
            wic.hide(systemBars())
            wic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
        binding.root.requestApplyInsets()
    }

    fun reloadChapters(
        doublePages: Boolean,
        force: Boolean = false,
    ) {
        val pViewer = viewer as? PagerViewer ?: return
        val viewerChapters = viewModel.state.value.viewerChapters
        if (viewerChapters != null) {
            pViewer.updateShifting()
        }
        if (!force && pViewer.config.autoDoublePages) {
            setDoublePageMode(pViewer)
        } else {
            pViewer.config.doublePages = doublePages
            if (pViewer.config.autoDoublePages) {
                pViewer.config.splitPages = preferences.automaticSplitsPage().get() && !pViewer.config.doublePages
            }
        }
        if (viewerChapters == null) return
        if (doublePages) {
            // If we're moving from single to double, we want the current page to be the first page
            val currentIndex =
                composeChromeState.lastSeekIndex.takeIf { it >= 0 }
                    ?: viewModel.getCurrentChapter()?.chapter?.last_page_read
                    ?: 0
            viewModel.getCurrentChapter()?.requestedPage = currentIndex
            pViewer.hasMoved = false
            pViewer.config.shiftDoublePage = shouldShiftDoublePages(currentIndex)
        }
        pViewer.setChaptersDoubleShift(viewerChapters)
        invalidateOptionsMenu()
    }

    private fun shouldShiftDoublePages(currentIndex: Int): Boolean {
        val currentChapter = viewModel.getCurrentChapter()
        return (
            currentIndex +
                (currentChapter?.pages?.take(currentIndex)?.count { it.alonePage } ?: 0)
        ) % 2 != 0
    }

    fun setChapters(viewerChapters: ViewerChapters) {
        binding.pleaseWait.clearAnimation()
        binding.pleaseWait.isVisible = false
        if (indexChapterToShift != null && indexPageToShift != null) {
            viewerChapters.currChapter.pages?.find { it.index == indexPageToShift && it.chapter.chapter.id == indexChapterToShift }?.let {
                (viewer as? PagerViewer)?.updateShifting(it)
            }
            indexChapterToShift = null
            indexPageToShift = null
        }
        val currentChapterPageCount = viewerChapters.currChapter.pages?.size ?: 1
        if (lastShiftDoubleState == null) {
            manuallyShiftedPages = false
        }
        lastShiftDoubleState = null
        viewer?.setChapters(viewerChapters)
        intentPageNumber?.let { moveToPageIndex(it) }
        intentPageNumber = null
        val chapter = viewerChapters.currChapter.chapter
        composeChromeState.title = viewModel.manga!!.title
        composeChromeState.subtitle = chapter.preferredChapterName(this, viewModel.manga!!, preferences)
        syncComposeTopBarChapterState(chapter)
        syncChapterAudioState(viewerChapters.currChapter, force = true)
        audioController?.onChapterChanged(viewerChapters.currChapter)
        syncActiveCastPosition(viewerChapters.currChapter, currentPageIndexForJump)
        composeChromeState.hasMultiplePages = currentChapterPageCount > 1
        composeChromeState.hasPreviousChapter = viewerChapters.prevChapter != null
        composeChromeState.hasNextChapter = viewerChapters.nextChapter != null
        composeChromeState.isRtl = isR2LViewer()
        composeChromeState.seekTotalPages = currentChapterPageCount
        composeChromeState.lastSeekIndex = -1
        if (currentChapterPageCount <= 1) {
            composeChromeState.seekProgress = 0f
        }
        if (didTransitionFromChapter) {
            MainActivity.chapterIdToExitTo = viewerChapters.currChapter.chapter.id ?: 0L
        }
    }

    private fun setInitialChapterError(error: Throwable) {
        binding.pleaseWait.clearAnimation()
        binding.pleaseWait.isVisible = false
        val encryptedError = findEncryptedArchiveException(error)
        if (encryptedError != null) {
            if (encryptedError.reason == EncryptedArchiveErrorReason.FORMAT_UNSUPPORTED) {
                applicationContext.toast(R.string.storage_archive_password_unsupported)
                finish()
            } else {
                showArchivePasswordPrompt(encryptedError.reason == EncryptedArchiveErrorReason.WRONG_PASSPHRASE)
            }
            return
        }
        Timber.e(error)
        applicationContext.toast(formatInitialChapterError(error))
        finish()
    }

    private fun findEncryptedArchiveException(error: Throwable?): EncryptedArchiveException? {
        var current = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is EncryptedArchiveException) return current
            current = current.cause
            depth++
        }
        return null
    }

    private fun showArchivePasswordPrompt(isRetry: Boolean) {
        val container =
            android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                val pad = (20 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad / 2, pad, 0)
            }
        val passwordInput =
            android.widget.EditText(this).apply {
                hint = getString(R.string.storage_archive_password_hint)
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                isSingleLine = true
            }
        val saveArchiveCheck =
            android.widget.CheckBox(this).apply {
                text = getString(R.string.storage_archive_password_save_archive)
                isChecked = true
            }
        val saveSeriesCheck =
            android.widget.CheckBox(this).apply {
                text = getString(R.string.storage_archive_password_save_series)
            }
        val saveVaultCheck =
            android.widget.CheckBox(this).apply {
                text = getString(R.string.storage_archive_password_save_vault)
            }
        container.addView(passwordInput)
        container.addView(saveArchiveCheck)
        container.addView(saveSeriesCheck)
        container.addView(saveVaultCheck)

        materialAlertDialog()
            .setTitle(R.string.storage_archive_password_prompt_title)
            .setMessage(
                if (isRetry) {
                    R.string.storage_archive_password_wrong
                } else {
                    R.string.storage_archive_password_prompt_body
                },
            ).setView(container)
            .setCancelable(false)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val chars = passwordInput.text?.toString().orEmpty().toCharArray()
                if (chars.isEmpty()) {
                    showArchivePasswordPrompt(isRetry = true)
                    return@setPositiveButton
                }
                val saveArchive = saveArchiveCheck.isChecked
                val saveSeries = saveSeriesCheck.isChecked
                val saveVault = saveVaultCheck.isChecked
                binding.pleaseWait.isVisible = true
                lifecycleScope.launchNonCancellable {
                    val retryResult =
                        try {
                            viewModel.tryArchivePassphrase(
                                password = chars,
                                saveForArchive = saveArchive,
                                saveForSeries = saveSeries,
                                saveToVault = saveVault,
                            )
                        } finally {
                            chars.fill('\u0000')
                        }
                    withUIContext {
                        if (retryResult.getOrDefault(false)) {
                            binding.pleaseWait.clearAnimation()
                            binding.pleaseWait.isVisible = false
                        } else {
                            setInitialChapterError(
                                retryResult.exceptionOrNull() ?: IllegalStateException(getString(R.string.unknown_error)),
                            )
                        }
                    }
                }
            }.setNegativeButton(android.R.string.cancel) { _, _ ->
                finish()
            }.show()
    }

    private fun formatInitialChapterError(error: Throwable): String {
        val unwrapped =
            if (error is IOException && error.cause != null && error.message == error.cause?.toString()) {
                error.cause!!
            } else {
                error
            }
        val raw = unwrapped.message?.trim().orEmpty()
        val isObfuscatedToken =
            raw.length <= 3 && raw.all { it.isLetterOrDigit() || it == '$' || it == '_' }
        return if (raw.isNotEmpty() && !isObfuscatedToken) {
            raw
        } else {
            val causeMessage = unwrapped.cause?.message?.trim().orEmpty()
            if (causeMessage.isNotEmpty() && causeMessage.length > 3) {
                causeMessage
            } else {
                getString(R.string.unknown_error)
            }
        }
    }

    private fun setProgressDialog(show: Boolean) {
        composeChromeState.isLoadingAdjacent = show
        if (!show) {
            composeChromeState.isPreviousLoading = false
            composeChromeState.isNextLoading = false
            binding.chaptersSheet.root.resetChapter()
        }
        clearLoadingJob?.cancel()
        if (show) {
            clearLoadingJob = null
            isLoading = true
        } else {
            clearLoadingJob =
                scope.launchUI {
                    delay(100.milliseconds)
                    isLoading = false
                }
        }
    }

    private fun moveToPageIndex(
        index: Int,
        animated: Boolean = true,
        chapterChange: Boolean = false,
    ) {
        try {
            val viewer = viewer ?: return
            val currentChapter = viewModel.getCurrentChapter() ?: return
            val page = currentChapter.pages?.getOrNull(index) ?: return
            val scrollFraction = if (chapterChange) currentChapter.requestedPageScrollFraction else 0f
            if (chapterChange && scrollFraction > 0.001f) {
                viewer.restorePagePosition(page, scrollFraction)
            } else {
                viewer.moveToPage(page, animated)
            }
        } finally {
            if (chapterChange) {
                isScrollingThroughPagesOrChapters = false
            }
        }
    }

    private fun syncActiveCastPosition(
        chapter: ReaderChapter? = viewModel.getCurrentChapter(),
        pageIndex: Int = currentPageIndexForJump,
    ) {
        val seriesTitle = viewModel.manga?.title.orEmpty()
        castCoordinator.updateActiveReaderPosition(
            seriesTitle = seriesTitle,
            chapter = chapter,
            pageIndex = pageIndex,
        )
    }

    private fun refreshChapters() {
        binding.chaptersSheet.chaptersBottomSheet.refreshList()
    }

    /**
     * Briefly flashes the screen black/white to reduce ghosting on e-ink displays.
     */
    private fun flashPage() {
        if (!preferences.flashOnPageChange().get()) return

        val interval = preferences.flashPageInterval().get().coerceAtLeast(1)
        val shouldFlash = flashTimesCalled % interval == 0
        flashTimesCalled++
        if (!shouldFlash) return

        val durationHalf = preferences.flashDurationMillis().get() / 2L
        val color = preferences.flashColor().get()

        flashJob?.cancel()
        flashJob =
            scope.launch {
                binding.flashOverlay.isVisible = true
                binding.flashOverlay.setBackgroundColor(
                    if (color == FlashColor.BLACK) Color.BLACK else Color.WHITE,
                )
                delay(durationHalf)
                if (color == FlashColor.WHITE_BLACK) {
                    binding.flashOverlay.setBackgroundColor(Color.BLACK)
                }
                delay(durationHalf)
                binding.flashOverlay.isVisible = false
            }
    }

    @SuppressLint("SetTextI18n")
    override fun onPageSelected(
        page: ReaderPage,
        hasExtraPage: Boolean,
    ) {
        viewModel.onPageSelected(page, hasExtraPage)
        flashPage()
        if (preferences.epdWaveformControl().get()) {
            epdWaveformController.preferRegalForPageTurns = preferences.epdPreferRegal().get()
            epdWaveformController.fullRefreshEveryNPages = preferences.epdFullRefreshInterval().get()
            epdWaveformController.dispatch(EpdAction.PAGE_TURN, binding.viewerContainer)
        }
        syncChapterAudioState(page.chapter)
        audioController?.onPageSelected(page)
        currentPageHasExtraPage = hasExtraPage
        if (preferences.guidedViewEnabled().get() && !hasExtraPage && !isDoublePageActive()) {
            viewModel.analyzePageForGuidedView(page, currentGuidedReadingDirection())
        } else {
            viewModel.resetGuidedView()
        }
        syncGuidedViewMaskOverlay()
        val pages = page.chapter.pages ?: return
        val chapterId = page.chapter.chapter.id
        currentChapterIdForJump = chapterId
        currentPageIndexForJump = page.index
        syncActiveCastPosition(page.chapter, page.index)
        observePageBookmarksForChapter(chapterId)
        syncCurrentPageBookmarkIndicator()
        composeChromeState.hasDualSpread = hasExtraPage
        if (sessionStartChapterId != chapterId) {
            sessionStartChapterId = chapterId
            sessionStartPageIndex = page.index
            sessionStartElapsedMs = SystemClock.elapsedRealtime()
            sessionPagesTurned = 0
        } else {
            sessionPagesTurned++
        }

        val effectiveR2L = isR2LViewer()
        val currentPage =
            if (hasExtraPage) {
                val invertDoublePage =
                    (viewer as? PagerViewer)?.config?.invertDoublePages
                        ?: if (viewer is WebGpuViewer) preferences.invertDoublePages().get() else false
                if ((!effectiveR2L).xor(invertDoublePage)) {
                    "${page.number}-${page.number + 1}"
                } else {
                    "${page.number + 1}-${page.number}"
                }
            } else {
                "${page.number}${if (page.firstHalf == false) "*" else ""}"
            }

        val totalPages = pages.size.toString()
        binding.pageNumber.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            marginStart = activePostureLayout.pageNumberMarginStartPx
        }
        binding.pageNumber.text = if (resources.isLTR) "$currentPage/$totalPages" else "$totalPages/$currentPage"
        if (binding.chaptersSheet.chaptersBottomSheet.selectedChapterId != page.chapter.chapter.id) {
            binding.chaptersSheet.chaptersBottomSheet.refreshList()
            syncComposeTopBarChapterState(page.chapter.chapter)
        }
        val progress = page.index + if (hasExtraPage) 1 else 0
        val composeValueTo = max(pages.lastIndex.toFloat(), 1f)
        val composeValue = if (progress == pages.lastIndex) progress else page.index
        composeChromeState.seekTotalPages = pages.size
        if (!isScrollingThroughPagesOrChapters || !isWebtoonViewer()) {
            composeChromeState.seekProgress =
                if (isWebtoonViewer() && pages.isNotEmpty()) {
                    (page.index.toFloat() / pages.size.toFloat()).coerceIn(0f, 1f)
                } else {
                    composeValue.toFloat() / composeValueTo
                }
        }
        composeChromeState.lastSeekIndex = page.index
        if (effectiveR2L) {
            composeChromeState.rightPageText = currentPage
            composeChromeState.leftPageText = totalPages
        } else {
            composeChromeState.leftPageText = currentPage
            composeChromeState.rightPageText = totalPages
        }
        refreshMicroStatusBar(
            pageIndex = page.index,
            pageLabel = if (resources.isLTR) "$currentPage/$totalPages" else "$totalPages/$currentPage",
            totalPages = pages.size,
            isRtl = effectiveR2L,
        )
    }

    override fun onPageLongTap(
        page: ReaderPage,
        extraPage: ReaderPage?,
    ) {
        val chapterPages = page.chapter.pages.orEmpty()
        val canStitchStrips =
            viewer?.isContinuous == true &&
                chapterPages.size - page.index >= 2
        val baseItems =
            if (extraPage != null) {
                listOf(
                    MaterialMenuSheet.MenuSheetItem(
                        3,
                        R.drawable.ic_outline_share_24dp,
                        R.string.share_second_page,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        4,
                        R.drawable.ic_outline_save_24dp,
                        R.string.save_second_page,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        9,
                        R.drawable.ic_content_copy_24dp,
                        R.string.copy_second_page,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        5,
                        R.drawable.ic_outline_photo_24dp,
                        R.string.set_second_page_as_cover,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        0,
                        R.drawable.ic_share_24dp,
                        R.string.share_first_page,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        1,
                        R.drawable.ic_save_24dp,
                        R.string.save_first_page,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        8,
                        R.drawable.ic_content_copy_24dp,
                        R.string.copy_first_page,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        2,
                        R.drawable.ic_photo_24dp,
                        R.string.set_first_page_as_cover,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        6,
                        R.drawable.ic_share_all_outline_24dp,
                        R.string.share_combined_pages,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        7,
                        R.drawable.ic_save_all_outline_24dp,
                        R.string.save_combined_pages,
                    ),
                )
            } else {
                listOf(
                    MaterialMenuSheet.MenuSheetItem(
                        0,
                        R.drawable.ic_share_24dp,
                        R.string.share,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        1,
                        R.drawable.ic_save_24dp,
                        R.string.save,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        8,
                        R.drawable.ic_content_copy_24dp,
                        R.string.copy_value,
                    ),
                    MaterialMenuSheet.MenuSheetItem(
                        2,
                        R.drawable.ic_photo_24dp,
                        R.string.set_as_cover,
                    ),
                )
            }
        val items =
            buildList {
                addAll(baseItems)
                add(
                    MaterialMenuSheet.MenuSheetItem(
                        10,
                        R.drawable.ic_outline_photo_24dp,
                        R.string.crop_and_share_panel,
                    ),
                )
                if (canStitchStrips) {
                    add(
                        MaterialMenuSheet.MenuSheetItem(
                            11,
                            R.drawable.ic_share_all_outline_24dp,
                            R.string.stitch_and_share_strips,
                        ),
                    )
                }
                add(
                    MaterialMenuSheet.MenuSheetItem(
                        id = 12,
                        drawable = R.drawable.ic_translate_24dp,
                        text = "OCR & dictionary lookup",
                    ),
                )
                add(
                    MaterialMenuSheet.MenuSheetItem(
                        id = 13,
                        drawable = R.drawable.ic_search_24dp,
                        text = "Search OCR text in chapter",
                    ),
                )
            }
        snapshotOcrTapCoordinates()
        pageActionTargetPage = page
        pageActionExtraPage = extraPage
        composeChromeState.pageActionSheetItems = items
        composeChromeState.pageActionSheetVisible = true
        if (binding.chaptersSheet.root.sheetBehavior
                .isExpanded()
        ) {
            binding.chaptersSheet.root.sheetBehavior
                ?.collapse()
        }
    }

    private fun dismissPageActionSheet() {
        composeChromeState.pageActionSheetVisible = false
        composeChromeState.pageActionSheetItems = emptyList()
        pageActionTargetPage = null
        pageActionExtraPage = null
    }

    private fun handlePageActionSelected(item: Int) {
        val page = pageActionTargetPage ?: return
        val extraPage = pageActionExtraPage
        val chapterPages = page.chapter.pages.orEmpty()
        dismissPageActionSheet()
        when (item) {
            0 -> viewModel.shareImage(page)
            1 -> viewModel.saveImage(page)
            2 -> showSetCoverPrompt(page)
            3 -> extraPage?.let { viewModel.shareImage(it) }
            4 -> extraPage?.let { viewModel.saveImage(it) }
            5 -> extraPage?.let { showSetCoverPrompt(it) }
            8 -> viewModel.copyImage(page)
            9 -> extraPage?.let { viewModel.copyImage(it) }
            10 -> openMarqueeCrop(page)
            11 -> {
                val strips = chapterPages.drop(page.index).take(PanelCropAndStitch.DEFAULT_MAX_STRIPS)
                val (_, bg) = resolveViewerShareParams(viewer)
                viewModel.shareStitchedPages(strips, bg)
            }
            12 -> triggerOcrLookup(page)
            13 -> showChapterOcrSearchDialog()
            6, 7 ->
                extraPage?.let { secondPage ->
                    val (isLTR, bg) = resolveViewerShareParams(viewer)
                    if (item == 6) {
                        viewModel.shareImages(page, secondPage, isLTR, bg)
                    } else {
                        viewModel.saveImages(page, secondPage, isLTR, bg)
                    }
                }
        }
    }

    override fun requestPreload(chapter: ReaderChapter) = requestPreloadChapter(chapter)

    fun requestPreloadChapter(chapter: ReaderChapter) {
        lifecycleScope.launch {
            viewModel.preloadChapter(chapter)
        }
    }

    override fun toggleMenu() {
        if (!menuVisible && preferences.readerShowFullMenuOnTap().get()) {
            setMenuVisibility(true)
            return
        }
        if (!binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                .isCollapsed()
        ) {
            binding.chaptersSheet.chaptersBottomSheet.sheetBehavior
                ?.collapse()
            return
        }
        setMenuVisibility(!menuVisible)
    }

    override fun showMenu() {
        if (!menuVisible) {
            setMenuVisibility(true)
        }
    }

    private fun onCopyImageResult(file: File) {
        val clipboardManager = getSystemService<ClipboardManager>() ?: return
        val uri = file.getUriCompat(this)
        clipboardManager.setPrimaryClip(ClipData.newUri(contentResolver, "", uri))
        toast(R.string.image_copied_to_clipboard)
    }

    private fun showSetCoverPrompt(page: ReaderPage) {
        if (page.status != Page.State.READY) return

        materialAlertDialog()
            .setMessage(R.string.use_image_as_cover)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewModel.setAsCover(page)
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun onShareImageResult(
        file: File,
        page: ReaderPage,
        secondPage: ReaderPage? = null,
    ) {
        val manga = viewModel.manga ?: return
        val chapter = page.chapter.chapter

        val decimalFormat =
            DecimalFormat("#.###", DecimalFormatSymbols().apply { decimalSeparator = '.' })

        val pageNumber =
            if (secondPage != null) {
                getString(
                    R.string.pages_,
                    if (resources.isLTR) "${page.number}-${page.number + 1}" else "${page.number + 1}-${page.number}",
                )
            } else {
                getString(R.string.page_, page.number)
            }
        val text = "${manga.title}: ${if (chapter.isRecognizedNumber) {
            getString(R.string.chapter_, decimalFormat.format(chapter.chapter_number))
        } else {
            chapter.preferredChapterName(this, manga, preferences)
        }
        }, $pageNumber"

        val stream = file.getUriCompat(this)
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_STREAM, stream)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                clipData = ClipData.newRawUri(null, stream)
                type = "image/*"
            }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        val chapterUrl = viewModel.getChapterUrl() ?: return
        outContent.webUri = chapterUrl.toUri()
    }

    private fun onSaveImageResult(result: ReaderViewModel.SaveImageResult) {
        when (result) {
            is ReaderViewModel.SaveImageResult.Success -> {
                toast(R.string.picture_saved)
            }
            is ReaderViewModel.SaveImageResult.Error -> {
                Timber.e(result.error)
            }
        }
    }

    private fun onSetAsCoverResult(result: ReaderViewModel.SetAsCoverResult) {
        toast(
            when (result) {
                Success -> R.string.cover_updated
                AddToLibraryFirst -> R.string.must_be_in_library_to_edit
                Error -> R.string.failed_to_update_cover
            },
        )
    }

    private fun showTrackingError(errors: List<Pair<TrackService, String?>>) {
        if (errors.isEmpty()) return
        snackbar?.dismiss()
        val errorText =
            if (errors.size > 1 || errors.first().second.isNullOrBlank()) {
                getString(R.string.failed_to_update_, errors.joinToString(", ") { getString(it.first.nameRes()) })
            } else {
                val (service, errorMessage) = errors.first()
                buildSpannedString {
                    val icon =
                        contextCompatDrawable(service.getLogo())
                            ?.mutate()
                            ?.run {
                                (this as? BitmapDrawable)?.takeIf { intrinsicWidth > 0 && intrinsicHeight > 0 }?.run {
                                    val targetConfig =
                                        bitmap.config?.takeIf {
                                            Build.VERSION.SDK_INT < Build.VERSION_CODES.O || it != Bitmap.Config.HARDWARE
                                        } ?: Bitmap.Config.ARGB_8888
                                    val newBitmap =
                                        createBitmap(
                                            intrinsicWidth,
                                            intrinsicHeight,
                                            targetConfig,
                                        )
                                    val canvas = Canvas(newBitmap)
                                    val bgColor = ColorUtils.setAlphaComponent(service.getLogoColor(), 255)
                                    canvas.drawColor(bgColor)
                                    val sourceBitmap =
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
                                            bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                        } else {
                                            bitmap
                                        }
                                    if (sourceBitmap != null) {
                                        try {
                                            canvas.drawBitmap(sourceBitmap, 0f, 0f, null)
                                        } finally {
                                            if (sourceBitmap !== bitmap) {
                                                sourceBitmap.recycle()
                                            }
                                        }
                                    }
                                    newBitmap.toDrawable(resources)
                                } ?: this
                            }?.takeIf { it.intrinsicWidth > 0 && it.intrinsicHeight > 0 }
                            ?.apply {
                                val size =
                                    resources.getDimension(com.google.android.material.R.dimen.design_snackbar_text_size)
                                val dRatio = intrinsicWidth / intrinsicHeight.toFloat()
                                setBounds(0, 0, (size * dRatio).roundToInt(), size.roundToInt())
                            }
                    if (icon != null) {
                        val alignment =
                            if (Build.VERSION.SDK_INT >=
                                Build.VERSION_CODES.Q
                            ) {
                                DynamicDrawableSpan.ALIGN_CENTER
                            } else {
                                DynamicDrawableSpan.ALIGN_BASELINE
                            }
                        inSpans(ImageSpan(icon, alignment)) { append("image") }
                        append(" - $errorMessage")
                    } else {
                        append("${getString(service.nameRes())} - $errorMessage")
                    }
                }
            }
        snackbar = binding.readerLayout.snack(errorText, 5000)
    }

    private fun onVisibilityChange(visible: Boolean) {
        if (visible && !menuTemporarilyVisible && !menuVisible && !composeChromeState.topBarVisible) {
            menuTemporarilyVisible = true
            coroutine =
                scope.launchUI {
                    delay(2.seconds)
                    if (window.decorView.rootWindowInsetsCompat?.isVisible(statusBars()) == true) {
                        menuTemporarilyVisible = false
                        setMenuVisibility(false)
                    }
                }
            val fullscreen = preferences.fullscreen().get()
            if (sheetManageNavColor) {
                binding.navBar.backgroundColor =
                    if (!fullscreen) {
                        Color.TRANSPARENT
                    } else {
                        ColorUtils.setAlphaComponent(
                            getResourceColor(R.attr.colorSurface),
                            if (binding.root.rootWindowInsetsCompat?.hasSideNavBar() == true) {
                                255
                            } else {
                                179
                            },
                        )
                    }
            }
            composeChromeState.topBarVisible = true
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        } else if (!visible && (menuTemporarilyVisible || menuVisible)) {
            if (menuTemporarilyVisible && !menuVisible) {
                setMenuVisibility(false)
            }
            coroutine?.cancel()
        }
    }

    private fun setDoublePageMode(viewer: PagerViewer) {
        val currentOrientation = resources.configuration.orientation
        viewer.config.doublePages = (currentOrientation == Configuration.ORIENTATION_LANDSCAPE)
        if (viewer.config.autoDoublePages) {
            viewer.config.splitPages = preferences.automaticSplitsPage().get() && !viewer.config.doublePages
        }
    }

    private fun handleIntentAction(intent: Intent): Boolean {
        val uri = intent.data ?: return false
        if (!viewModel.canLoadUrl(uri)) {
            openInBrowser(intent.data!!.toString(), true)
            finishAfterTransition()
            return true
        }
        setMenuVisibility(visible = false, animate = true)
        scope.launch(Dispatchers.IO) {
            try {
                val pageNumber = viewModel.intentPageNumber(uri)
                withContext(Dispatchers.Main) {
                    intentPageNumber = pageNumber
                }
                viewModel.loadChapterURL(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    setInitialChapterError(e)
                }
            }
        }
        return true
    }

    private fun openMangaInBrowser() {
        val source = viewModel.getSource() ?: return
        val chapterUrl = viewModel.getChapterUrl() ?: return

        val intent =
            WebViewActivity.newIntent(
                applicationContext,
                chapterUrl,
                source.id,
                viewModel.manga!!.title,
            )
        startActivity(intent)
    }

    private fun syncComposeTopBarChapterState(chapter: Chapter? = viewModel.getCurrentChapter()?.chapter) {
        composeChromeState.isChapterBookmarked = chapter?.bookmark ?: false
        composeChromeState.canOpenChapterInBrowser = viewModel.getSource() != null && viewModel.getChapterUrl(chapter) != null
        composeChromeState.showChapterDiscussions = preferences.showChapterDiscussions().get() && viewModel.manga != null
    }

    fun onChapterBookmarkChanged(chapter: Chapter) {
        val currentChapter = viewModel.getCurrentChapter()?.chapter ?: return
        if (currentChapter.id == chapter.id) {
            currentChapter.bookmark = chapter.bookmark
            composeChromeState.isChapterBookmarked = chapter.bookmark
        }
    }

    private fun toggleCurrentChapterBookmark() {
        val currentChapter = viewModel.getCurrentChapter()?.chapter ?: return
        viewModel.toggleBookmark(currentChapter)
        composeChromeState.isChapterBookmarked = currentChapter.bookmark
        binding.chaptersSheet.chaptersBottomSheet.refreshList()
    }

    private fun toggleBackgroundMusicMute() {
        if (!preferences.readerBackgroundMusicEnabled().get()) {
            preferences.readerBackgroundMusicEnabled().set(true)
            isBackgroundMusicMuted = false
            audioController?.setMuted(false)
        } else {
            isBackgroundMusicMuted = !isBackgroundMusicMuted
            audioController?.setMuted(isBackgroundMusicMuted)
        }
        composeChromeState.isBackgroundMusicMuted =
            isBackgroundMusicMuted || !preferences.readerBackgroundMusicEnabled().get()
        syncComposeSettingsState()
    }

    private fun syncChapterAudioState(
        readerChapter: ReaderChapter?,
        force: Boolean = false,
    ) {
        val chapterId = readerChapter?.chapter?.id
        if (!force && chapterId != null && chapterId == lastAudioChapterId) return
        lastAudioChapterId = chapterId
        val hasAudio =
            readerChapter?.let { ch ->
                ch.pageLoader?.hasAudio(ch.pages.orEmpty()) == true
            } ?: false
        composeChromeState.hasBackgroundMusic = hasAudio
        composeChromeState.isBackgroundMusicMuted =
            isBackgroundMusicMuted || !preferences.readerBackgroundMusicEnabled().get()
    }

    private fun openChapterInBrowser() {
        val chapterUrl = viewModel.getChapterUrl() ?: return
        openInBrowser(chapterUrl, forceBrowser = true, fullBrowser = true)
    }

    fun openChapterDiscussions(chapter: Chapter? = viewModel.getCurrentChapter()?.chapter) {
        if (!preferences.showChapterDiscussions().get()) return
        val manga = viewModel.manga ?: return
        val chapterNumber = chapter?.chapter_number?.takeIf { it >= 0f }
        val chapterLabel = chapter?.preferredChapterName(this, manga, preferences)
        val mangaDexChapterUuid = ChapterDiscussionService.extractMangaDexChapterUuid(chapter?.url)
        val mangaDexMangaUuid =
            ChapterDiscussionService.extractMangaDexMangaUuid(
                mangaUrl = manga.url,
                externalLinks = manga.externalLinks.map { it.label to it.url },
            )
        val subtitle =
            if (!chapterLabel.isNullOrBlank()) {
                "${manga.title} · $chapterLabel"
            } else {
                manga.title
            }
        chapterDiscussionJob?.cancel()
        composeChromeState.discussionSheet =
            app.akaread.presentation.community.DiscussionSheetState(
                visible = true,
                title = getString(R.string.chapter_discussions),
                subtitle = subtitle,
                loading = true,
                links = emptyList(),
            )
        chapterDiscussionJob =
            lifecycleScope.launch {
                val tracks =
                    withContext(Dispatchers.IO) {
                        manga.id?.let { appGraph.trackRepository.getBySeriesId(it) }.orEmpty()
                    }
                val anilistMediaId = tracks.firstOrNull { it.syncId == app.akaread.data.track.TrackManager.ANILIST }?.remoteId
                val malMediaId = tracks.firstOrNull { it.syncId == app.akaread.data.track.TrackManager.MYANIMELIST }?.remoteId
                val request =
                    app.akaread.data.community.ChapterDiscussionRequest(
                        seriesTitle = manga.title,
                        chapterNumber = chapterNumber,
                        chapterLabel = chapterLabel,
                        anilistMediaId = anilistMediaId,
                        malMediaId = malMediaId,
                        mangaDexChapterUuid = mangaDexChapterUuid,
                        mangaDexMangaUuid = mangaDexMangaUuid,
                    )
                val links =
                    withContext(Dispatchers.IO) {
                        appGraph.chapterDiscussionService.fetchDiscussions(request, enabled = true)
                    }
                if (isFinishing || isDestroyed || !composeChromeState.discussionSheet.visible) return@launch
                composeChromeState.discussionSheet =
                    composeChromeState.discussionSheet.copy(
                        loading = false,
                        links = links,
                    )
            }
    }

    private fun dismissChapterDiscussionSheet() {
        chapterDiscussionJob?.cancel()
        chapterDiscussionJob = null
        composeChromeState.discussionSheet = app.akaread.presentation.community.DiscussionSheetState()
    }

    private fun shareChapterUrl() {
        val chapterUrl = viewModel.getChapterUrl() ?: return
        val manga = viewModel.manga ?: return
        val chapter = viewModel.getCurrentChapter()?.chapter ?: return
        val chapterName = chapter.preferredChapterName(this, manga, preferences)
        val intent =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, chapterUrl)
                putExtra(Intent.EXTRA_TITLE, "${manga.title} - $chapterName")
            }
        startActivity(Intent.createChooser(intent, getString(R.string.share)))
    }

    fun setOrientation(orientation: Int) {
        val newOrientation = OrientationType.fromPreference(orientation)
        if (newOrientation.flag != requestedOrientation) {
            requestedOrientation = newOrientation.flag
        }
    }

    private inner class ReaderConfig {
        var showNewChapter = false
        private var brightnessJob: Job? = null
        private var colorFilterJob: Job? = null
        private var scheduledColorFilterJob: Job? = null

        init {
            preferences
                .defaultOrientationType()
                .asFlow()
                .drop(1)
                .onEach {
                    delay(250.milliseconds)
                    setOrientation(viewModel.getMangaOrientationType())
                }.launchIn(scope)

            preferences.showPageNumber().asImmediateFlowIn(scope) { setPageNumberVisibility(it) }

            preferences
                .landscapeCutoutBehavior()
                .asFlow()
                .drop(1)
                .onEach { binding.root.requestApplyInsets() }
                .launchIn(scope)

            preferences.fullscreen().asImmediateFlowIn(scope) { setFullscreen() }

            preferences.keepScreenOn().asImmediateFlowIn(scope) {
                keepScreenOnPrefEnabled = it
                applyKeepScreenOn()
            }

            preferences.readerBackgroundMusicEnabled().asImmediateFlowIn(scope) { enabled ->
                audioController?.setEnabled(enabled)
                composeChromeState.isBackgroundMusicMuted = isBackgroundMusicMuted || !enabled
                syncComposeSettingsState()
            }

            preferences.readerBackgroundMusicVolume().asImmediateFlowIn(scope) { volume ->
                audioController?.setVolume(volume / 100f)
                syncComposeSettingsState()
            }

            preferences.customBrightness().asImmediateFlowIn(scope) { setCustomBrightness(it) }

            preferences.colorFilter().asImmediateFlowIn(scope) { refreshColorFilter() }

            preferences.colorFilterMode().asImmediateFlowIn(scope) { refreshColorFilter() }

            preferences.scheduledColorFilter().asImmediateFlowIn(scope) { refreshColorFilter() }

            preferences.scheduledColorFilterStart().asImmediateFlowIn(scope) { refreshColorFilter() }

            preferences.scheduledColorFilterEnd().asImmediateFlowIn(scope) { refreshColorFilter() }

            merge(preferences.grayscale().asFlow(), preferences.invertedColors().asFlow())
                .onEach { setLayerPaint(preferences.grayscale().get(), preferences.invertedColors().get()) }
                .launchIn(lifecycleScope)

            preferences.alwaysShowChapterTransition().asImmediateFlowIn(scope) {
                showNewChapter = it
            }

            preferences.showChapterDiscussions().asImmediateFlowIn(scope) {
                syncComposeTopBarChapterState()
            }

            preferences.pageLayout().asImmediateFlowIn(scope) { setBottomNavButtons(it) }

            preferences
                .automaticSplitsPage()
                .asFlow()
                .drop(1)
                .onEach {
                    val isPaused = !this@ReaderActivity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    if (isPaused) {
                        (viewer as? PagerViewer)?.config?.let { config ->
                            reloadChapters(config.doublePages, true)
                        }
                    }
                }.launchIn(scope)

            preferences.readerBottomButtons().asImmediateFlowIn(scope) { updateBottomShortcuts() }
        }

        private fun setPageNumberVisibility(visible: Boolean) {
            val useMicroStatus = preferences.readerMicroStatusBar().get()
            binding.pageNumber.visibility = if (visible && !useMicroStatus) View.VISIBLE else View.INVISIBLE
        }

        fun refreshPageNumberVisibility() {
            setPageNumberVisibility(preferences.showPageNumber().get())
        }

        fun setFullscreen() {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            wic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            binding.root.rootWindowInsetsCompat?.let { setNavColor(it) }
            binding.root.requestApplyInsets()
        }

        private fun setCustomBrightness(enabled: Boolean) {
            brightnessJob?.cancel()
            if (enabled) {
                brightnessJob =
                    preferences
                        .customBrightnessValue()
                        .asFlow()
                        .sample(100.milliseconds)
                        .onEach { applyCustomBrightnessValue(it) }
                        .launchIn(scope)
            } else {
                brightnessJob = null
                applyCustomBrightnessValue(0)
            }
        }

        fun refreshColorFilter() {
            val manualEnabled = preferences.colorFilter().get()
            val scheduleEnabled = preferences.scheduledColorFilter().get()
            val startMinutes = preferences.scheduledColorFilterStart().get()
            val endMinutes = preferences.scheduledColorFilterEnd().get()
            val calendar = java.util.Calendar.getInstance()
            val nowMinutes = ScheduledColorFilter.currentMinutesOfDay(calendar)
            val scheduledActive =
                scheduleEnabled && ScheduledColorFilter.isWithinWindow(nowMinutes, startMinutes, endMinutes)
            val effectiveEnabled =
                ScheduledColorFilter.shouldEnableColorFilter(
                    manualEnabled = manualEnabled,
                    scheduleEnabled = scheduleEnabled,
                    nowMinutes = nowMinutes,
                    startMinutes = startMinutes,
                    endMinutes = endMinutes,
                )
            setColorFilter(effectiveEnabled, manualEnabled = manualEnabled, scheduledActive = scheduledActive)

            scheduledColorFilterJob?.cancel()
            scheduledColorFilterJob =
                if (scheduleEnabled && startMinutes != endMinutes) {
                    val delayMs =
                        ScheduledColorFilter.millisUntilNextBoundary(
                            nowMinutes = nowMinutes,
                            nowSecond = calendar.get(java.util.Calendar.SECOND),
                            startMinutes = startMinutes,
                            endMinutes = endMinutes,
                        )
                    scope.launch {
                        delay(delayMs)
                        refreshColorFilter()
                    }
                } else {
                    null
                }
        }

        private fun setColorFilter(
            enabled: Boolean,
            manualEnabled: Boolean,
            scheduledActive: Boolean,
        ) {
            colorFilterJob?.cancel()
            if (enabled) {
                colorFilterJob =
                    preferences
                        .colorFilterValue()
                        .asFlow()
                        .sample(100.milliseconds)
                        .onEach { value ->
                            val effectiveValue =
                                ScheduledColorFilter.resolveEffectiveColorFilterValue(
                                    configuredColor = value,
                                    manualEnabled = manualEnabled,
                                    scheduledActive = scheduledActive,
                                )
                            setColorFilterValue(effectiveValue)
                        }.launchIn(scope)
            } else {
                colorFilterJob = null
                binding.colorOverlay.isVisible = false
            }
        }

        private fun setColorFilterValue(value: Int) {
            binding.colorOverlay.isVisible = true
            binding.colorOverlay.setFilterColor(value, preferences.colorFilterMode().get())
        }

        private fun setLayerPaint(
            grayscale: Boolean,
            invertedColors: Boolean,
        ) {
            viewer?.setPageColorFilter(buildPageColorFilter(grayscale, invertedColors))
        }
    }

    private fun recordBackJumpIfNeeded(
        targetChapterId: Long,
        targetPageIndex: Int,
    ) {
        if (!preferences.readerBackToPreviousPage().get() || isNavigatingBackJump) return
        val fromChapterId = currentChapterIdForJump ?: return
        val fromPoint = ReaderJumpPoint(fromChapterId, currentPageIndexForJump)
        val toPoint = ReaderJumpPoint(targetChapterId, targetPageIndex)
        if (backJumpStack.recordJump(fromPoint, toPoint)) {
            reEnableBackPressedCallBack()
        }
    }

    private fun navigateToBackJumpPoint(point: ReaderJumpPoint) {
        val currentChapter = viewModel.getCurrentChapter()
        if (currentChapter?.chapter?.id == point.chapterId) {
            isNavigatingBackJump = true
            try {
                moveToPageIndex(point.pageIndex, animated = true)
                toast(R.string.returned_to_previous_position)
            } finally {
                isNavigatingBackJump = false
            }
            return
        }
        lifecycleScope.launch {
            isNavigatingBackJump = true
            try {
                val targetChapter =
                    viewModel.getChapters().firstOrNull { it.chapter.id == point.chapterId }?.chapter
                        ?: return@launch
                val loaded = viewModel.loadChapter(ReaderChapter(targetChapter))
                if (loaded != null && loaded >= 0) {
                    withUIContext {
                        moveToPageIndex(point.pageIndex, animated = false, chapterChange = true)
                        refreshChapters()
                        toast(R.string.returned_to_previous_position)
                    }
                }
            } finally {
                isNavigatingBackJump = false
                reEnableBackPressedCallBack()
            }
        }
    }

    private fun handleReaderEscapeKey(): Boolean {
        if (composeChromeState.marqueeCropActive) {
            dismissMarqueeCrop()
            return true
        }
        if (loupeController.isActive) {
            dismissMagnifyingLoupe()
            return true
        }
        if (composeChromeState.settingsVisible) {
            composeChromeState.settingsVisible = false
            composeChromeState.filterPreviewOn = false
            applyCustomBrightnessFromPrefs()
            return true
        }
        if (binding.chaptersSheet.root.sheetBehavior
                .isExpanded()
        ) {
            binding.chaptersSheet.root.lastScale = binding.chaptersSheet.root.scaleX
            binding.chaptersSheet.root.sheetBehavior
                ?.collapse()
            return true
        }
        if (menuVisible) {
            hideMenu()
            return true
        }
        if (preferences.readerBackToPreviousPage().get() && backJumpStack.isNotEmpty) {
            val target = backJumpStack.pop()
            if (target != null) {
                navigateToBackJumpPoint(target)
                reEnableBackPressedCallBack()
                return true
            }
        }
        popToMain()
        return true
    }

    private data class DecodedMarqueePreview(
        val tiles: List<Bitmap>,
        val targetPages: List<ReaderPage>,
        val originalWidth: Int,
        val originalHeight: Int,
        val initialScrollFraction: Float,
    )

    private fun openMarqueeCrop(page: ReaderPage) {
        clearMarqueeCropPreview()
        val isContinuousViewer = viewer?.isContinuous == true
        val subPagePos = viewer?.currentSubPageScrollPosition()
        val pageScrollFraction =
            if (subPagePos != null && subPagePos.first == page.index) {
                subPagePos.second.coerceIn(0f, 1f)
            } else {
                0f
            }
        val includeAdjacentWebtoonSlices = isContinuousViewer && !marqueeCropForBookmark
        marqueeCropTargetPage = page
        marqueeCropTargetPages = listOf(page)
        composeChromeState.marqueeCropForBookmark = marqueeCropForBookmark
        composeChromeState.marqueeCropIsWebtoon = isContinuousViewer
        composeChromeState.marqueeCropInitialScrollFraction = pageScrollFraction
        composeChromeState.marqueeCropActive = true
        wic.show(systemBars())
        wic.isAppearanceLightStatusBars = false
        wic.isAppearanceLightNavigationBars = false
        setMenuVisibility(false, animate = false)
        reEnableBackPressedCallBack()
        if (page.stream == null) return
        marqueeCropLoadJob =
            lifecycleScope.launch(Dispatchers.IO) {
                val decoded =
                    runCatching {
                        decodeMarqueePreviewBundle(
                            anchorPage = page,
                            isWebtoon = isContinuousViewer,
                            includeAdjacentSlices = includeAdjacentWebtoonSlices,
                            anchorScrollFraction = pageScrollFraction,
                        )
                    }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (!composeChromeState.marqueeCropActive || marqueeCropTargetPage !== page) {
                        decoded?.tiles?.forEach { if (!it.isRecycled) it.recycle() }
                        return@withContext
                    }
                    if (decoded != null) {
                        marqueeCropTargetPages = decoded.targetPages
                        composeChromeState.marqueeCropPreviewTiles = decoded.tiles
                        composeChromeState.marqueeCropOriginalWidth = decoded.originalWidth
                        composeChromeState.marqueeCropOriginalHeight = decoded.originalHeight
                        composeChromeState.marqueeCropInitialScrollFraction = decoded.initialScrollFraction
                    }
                }
            }
    }

    private fun dismissMarqueeCrop() {
        marqueeCropTargetPage = null
        marqueeCropTargetPages = emptyList()
        marqueeCropForBookmark = false
        composeChromeState.marqueeCropForBookmark = false
        composeChromeState.marqueeCropIsWebtoon = false
        composeChromeState.marqueeCropInitialScrollFraction = 0f
        composeChromeState.marqueeCropActive = false
        clearMarqueeCropPreview()
        wic.isAppearanceLightStatusBars = if (menuVisible) themeLightStatusBars else false
        wic.isAppearanceLightNavigationBars =
            if (menuVisible) {
                themeLightStatusBars
            } else {
                window.decorView.rootWindowInsetsCompat?.hasSideNavBar() == true
            }
        if (!menuVisible && preferences.fullscreen().get() && !isInMultiWindowMode) {
            wic.hide(systemBars())
            wic.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
        reEnableBackPressedCallBack()
    }

    private fun clearMarqueeCropPreview() {
        marqueeCropLoadJob?.cancel()
        marqueeCropLoadJob = null
        val previous = composeChromeState.marqueeCropPreviewTiles
        composeChromeState.marqueeCropPreviewTiles = emptyList()
        composeChromeState.marqueeCropOriginalWidth = 0
        composeChromeState.marqueeCropOriginalHeight = 0
        previous.forEach { if (!it.isRecycled) it.recycle() }
    }

    private fun decodeMarqueePreviewBundle(
        anchorPage: ReaderPage,
        isWebtoon: Boolean,
        includeAdjacentSlices: Boolean,
        anchorScrollFraction: Float,
    ): DecodedMarqueePreview? {
        val anchorBytes = anchorPage.stream?.invoke()?.use { it.readBytes() } ?: return null
        val anchorDims = readImageBounds(anchorBytes)
        val isShortWebtoonSlice =
            includeAdjacentSlices &&
                anchorDims != null &&
                anchorDims.first > 0 &&
                anchorDims.second.toFloat() / anchorDims.first.toFloat() < 2.5f

        val pagesToDecode =
            if (isShortWebtoonSlice) {
                val chapterPages = anchorPage.chapter.pages.orEmpty()
                buildList {
                    chapterPages
                        .getOrNull(anchorPage.index - 1)
                        ?.takeIf { it.status == Page.State.READY && it.stream != null }
                        ?.let(::add)
                    add(anchorPage)
                    chapterPages
                        .getOrNull(anchorPage.index + 1)
                        ?.takeIf { it.status == Page.State.READY && it.stream != null }
                        ?.let(::add)
                }
            } else {
                listOf(anchorPage)
            }

        if (pagesToDecode.size == 1) {
            val (tiles, origW, origH) = decodeMarqueePageTiles(anchorBytes, isWebtoon) ?: return null
            return DecodedMarqueePreview(
                tiles = tiles,
                targetPages = pagesToDecode,
                originalWidth = origW,
                originalHeight = origH,
                initialScrollFraction = anchorScrollFraction,
            )
        }

        val byteEntries = mutableListOf<Pair<ReaderPage, ByteArray>>()
        val sizeList = mutableListOf<Pair<Int, Int>>()
        for (p in pagesToDecode) {
            val bytes = if (p === anchorPage) anchorBytes else p.stream?.invoke()?.use { it.readBytes() } ?: continue
            val dims = readImageBounds(bytes) ?: continue
            byteEntries.add(p to bytes)
            sizeList.add(dims)
        }
        val stitchPlan = PanelCropAndStitch.computeVerticalStitchPlan(sizeList) ?: return null
        val allTiles = mutableListOf<Bitmap>()
        var anchorStartY = 0
        var anchorScaledH = stitchPlan.totalHeight
        for (placement in stitchPlan.placements) {
            val (pageItem, bytes) = byteEntries[placement.sourceIndex]
            if (pageItem === anchorPage) {
                anchorStartY = placement.destTop
                anchorScaledH = placement.destHeight
            }
            val decoded = decodeMarqueePageTiles(bytes, isWebtoon = true)
            if (decoded != null) {
                allTiles.addAll(decoded.first)
            }
        }
        if (allTiles.isEmpty()) return null
        val combinedFraction =
            if (stitchPlan.totalHeight > 0) {
                ((anchorStartY + anchorScrollFraction * anchorScaledH) / stitchPlan.totalHeight.toFloat()).coerceIn(0f, 1f)
            } else {
                anchorScrollFraction
            }
        return DecodedMarqueePreview(
            tiles = allTiles,
            targetPages = byteEntries.map { it.first },
            originalWidth = stitchPlan.targetWidth,
            originalHeight = stitchPlan.totalHeight,
            initialScrollFraction = combinedFraction,
        )
    }

    private fun readImageBounds(bytes: ByteArray): Pair<Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) {
            return opts.outWidth to opts.outHeight
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun decodeMarqueePageTiles(
        bytes: ByteArray,
        isWebtoon: Boolean,
    ): Triple<List<Bitmap>, Int, Int>? {
        val tileHeightMax = 2048
        val maxDisplayWidth = resources.displayMetrics.widthPixels.coerceIn(720, 1280)
        val bounds = readImageBounds(bytes)
        val isTall =
            bounds != null &&
                PanelCropAndStitch.isTallStrip(bounds.first, bounds.second, forceWebtoon = isWebtoon)

        if (bounds != null && isTall) {
            val origW = bounds.first
            val origH = bounds.second
            var sampleSize = 1
            while (origW / (sampleSize * 2) >= maxDisplayWidth) {
                sampleSize *= 2
            }
            val regionDecoder =
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        android.graphics.BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
                    } else {
                        android.graphics.BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
                    }
                }.getOrNull()
            if (regionDecoder != null) {
                val tiles = mutableListOf<Bitmap>()
                try {
                    val stepSrcH = (tileHeightMax * sampleSize).coerceAtLeast(512)
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    var top = 0
                    while (top < origH) {
                        val bottom = (top + stepSrcH).coerceAtMost(origH)
                        val tile =
                            regionDecoder.decodeRegion(
                                android.graphics.Rect(0, top, origW, bottom),
                                decodeOpts,
                            )
                        if (tile != null) {
                            tiles.add(tile)
                        }
                        top = bottom
                    }
                } finally {
                    regionDecoder.recycle()
                }
                if (tiles.isNotEmpty()) {
                    return Triple(tiles, origW, origH)
                }
            }
        }

        val maxEdge = 2048
        if (bounds != null && !isTall) {
            var sampleSize = 1
            while (
                bounds.first / (sampleSize * 2) >= maxEdge ||
                bounds.second / (sampleSize * 2) >= maxEdge
            ) {
                sampleSize *= 2
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sampleSize })
            if (bmp != null) {
                return Triple(listOf(bmp), bounds.first, bounds.second)
            }
        }

        val full = ImageDecoder.open(java.io.ByteArrayInputStream(bytes)).use { it.decodeToBitmap() }
        val origW = full.width
        val origH = full.height
        val tallDecoded = PanelCropAndStitch.isTallStrip(origW, origH, forceWebtoon = isWebtoon)
        if (tallDecoded) {
            val scale = if (origW > maxDisplayWidth) maxDisplayWidth.toFloat() / origW.toFloat() else 1f
            val scaledW = (origW * scale).toInt().coerceAtLeast(1)
            val scaledH = (origH * scale).toInt().coerceAtLeast(1)
            val working =
                if (scale < 0.99f) {
                    Bitmap.createScaledBitmap(full, scaledW, scaledH, true).also {
                        if (it !== full) full.recycle()
                    }
                } else {
                    full
                }
            if (working.height <= tileHeightMax) {
                return Triple(listOf(working), origW, origH)
            }
            val tiles = mutableListOf<Bitmap>()
            var y = 0
            while (y < working.height) {
                val h = (working.height - y).coerceAtMost(tileHeightMax)
                tiles.add(Bitmap.createBitmap(working, 0, y, working.width, h))
                y += h
            }
            working.recycle()
            return Triple(tiles, origW, origH)
        }
        val longest = maxOf(origW, origH)
        if (longest <= maxEdge) {
            return Triple(listOf(full), origW, origH)
        }
        val scale = maxEdge.toFloat() / longest.toFloat()
        val scaled =
            Bitmap.createScaledBitmap(
                full,
                (origW * scale).toInt().coerceAtLeast(1),
                (origH * scale).toInt().coerceAtLeast(1),
                true,
            )
        if (scaled !== full) {
            full.recycle()
        }
        return Triple(listOf(scaled), origW, origH)
    }

    private fun resolveViewerShareParams(activeViewer: BaseViewer?): Pair<Boolean, Int> {
        val isReversed = activeViewer?.isReversed ?: false
        val invertDouble =
            when (activeViewer) {
                is PagerViewer -> activeViewer.config.invertDoublePages
                else -> preferences.invertDoublePages().get()
            }
        val isLTR = (!isReversed).xor(invertDouble)
        val bg =
            when (activeViewer) {
                is PagerViewer -> ThemeUtil.readerBackgroundColor(activeViewer.config.readerTheme)
                is WebGpuViewer -> activeViewer.readerBackgroundColor()
                else -> ThemeUtil.readerBackgroundColor(preferences.readerTheme().get())
            }
        return isLTR to bg
    }

    private fun currentGuidedReadingDirection(): PanelReadingDirection =
        if (isR2LViewer()) PanelReadingDirection.RTL else PanelReadingDirection.LTR

    private fun isGuidedViewSuppressed(): Boolean =
        currentPageHasExtraPage ||
            isDoublePageActive() ||
            viewer?.isZoomedIn() == true

    private fun syncGuidedViewMaskOverlay(
        mask: EinkPanelMask? = viewModel.guidedViewState.value.activeMask,
    ) {
        val enabled = preferences.guidedViewEnabled().get() && !isGuidedViewSuppressed()
        guidedViewMaskOverlay?.updateMask(mask = mask, enabled = enabled)
    }

    fun stepGuidedViewPanel(forward: Boolean): Boolean {
        if (!preferences.guidedViewEnabled().get() || isGuidedViewSuppressed()) {
            return false
        }
        val panel = if (forward) viewModel.nextGuidedPanel() else viewModel.previousGuidedPanel()
        return panel != null
    }

    private fun moveNextWithGuidedView() {
        if (stepGuidedViewPanel(forward = true)) {
            return
        }
        viewer?.moveToNext()
    }

    private fun movePreviousWithGuidedView() {
        if (stepGuidedViewPanel(forward = false)) {
            return
        }
        viewer?.moveToPrevious()
    }

    private fun isReaderOverlayVisible(): Boolean =
        menuVisible ||
            composeChromeState.topBarVisible ||
            composeChromeState.bottomBarVisible ||
            composeChromeState.settingsVisible ||
            composeChromeState.pageActionSheetVisible ||
            composeChromeState.discussionSheet.visible ||
            composeChromeState.castSheetVisible ||
            composeChromeState.bookmarkNoteSheetVisible ||
            composeChromeState.thumbnailScrubberVisible ||
            composeChromeState.goToPageDialogVisible ||
            composeChromeState.marqueeCropActive ||
            binding.chaptersSheet.root.sheetBehavior.isExpanded()

    private fun snapshotOcrTapCoordinates() {
        ocrLookupTapNormalizedX = lastTapNormalizedX
        ocrLookupTapNormalizedY = lastTapNormalizedY
    }

    private fun handleFrontlightEdgeSwipe(ev: MotionEvent): Boolean {
        val canHandle =
            preferences.frontlightEdgeGestures().get() &&
                !menuVisible &&
                !composeChromeState.settingsVisible &&
                !composeChromeState.pageActionSheetVisible &&
                !composeChromeState.discussionSheet.visible &&
                !composeChromeState.marqueeCropActive &&
                !binding.chaptersSheet.root.sheetBehavior
                    .isExpanded() &&
                frontlightController.activeBridge() != null
        if (!canHandle) {
            frontlightActiveEdge = null
            frontlightTrackingSwipe = false
            frontlightAccumulatedDy = 0f
            return false
        }

        val viewportW = binding.viewerContainer.width.toFloat()
        val viewportH = binding.viewerContainer.height.toFloat()
        if (viewportW <= 0f || viewportH <= 0f) {
            frontlightActiveEdge = null
            frontlightTrackingSwipe = false
            frontlightAccumulatedDy = 0f
            return false
        }

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                frontlightTrackingSwipe = false
                frontlightAccumulatedDy = 0f
                frontlightActiveEdge = frontlightController.detectEdge(ev.x, viewportW)
                frontlightDownX = ev.x
                frontlightDownY = ev.y
                frontlightLastY = ev.y
                return false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                frontlightActiveEdge = null
                frontlightTrackingSwipe = false
                frontlightAccumulatedDy = 0f
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                val edge = frontlightActiveEdge ?: return false
                if (!frontlightTrackingSwipe) {
                    val dx = abs(ev.x - frontlightDownX)
                    val dy = abs(ev.y - frontlightDownY)
                    val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
                    if (dx > slop && dx > dy) {
                        frontlightActiveEdge = null
                        return false
                    }
                    if (dy > slop && dy > dx * 1.5f) {
                        frontlightTrackingSwipe = true
                        cancelPendingLoupeActivation()
                        frontlightLastY = ev.y
                        val cancelEvent =
                            MotionEvent
                                .obtain(
                                    ev.downTime,
                                    SystemClock.uptimeMillis(),
                                    MotionEvent.ACTION_CANCEL,
                                    ev.x,
                                    ev.y,
                                    ev.metaState,
                                ).apply {
                                    source = ev.source
                                }
                        try {
                            super.dispatchTouchEvent(cancelEvent)
                        } finally {
                            cancelEvent.recycle()
                        }
                        return true
                    }
                    return false
                }
                val deltaY = ev.y - frontlightLastY
                frontlightLastY = ev.y
                frontlightAccumulatedDy += deltaY
                val minStepPx = viewportH / 100f
                if (abs(frontlightAccumulatedDy) >= minStepPx) {
                    frontlightController.applyEdgeSwipe(
                        edge = edge,
                        deltaY = frontlightAccumulatedDy,
                        viewportHeight = viewportH,
                        context = this,
                    )
                    frontlightAccumulatedDy = 0f
                }
                return true
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            -> {
                val consumed = frontlightTrackingSwipe
                frontlightActiveEdge = null
                frontlightTrackingSwipe = false
                frontlightAccumulatedDy = 0f
                return consumed
            }
            else -> return false
        }
    }

    private fun triggerOcrLookup(page: ReaderPage) {
        viewModel.lookupOcrAt(
            page = page,
            normalizedX = ocrLookupTapNormalizedX,
            normalizedY = ocrLookupTapNormalizedY,
            viewportWidth = binding.viewerContainer.width.toFloat(),
            viewportHeight = binding.viewerContainer.height.toFloat(),
        )
    }

    private fun showOcrLookupDialog(lookup: OcrHitLookupResult) {
        val dict = lookup.dictionaryLookup
        val topEntry = dict?.entries?.firstOrNull()
        val message =
            buildString {
                append(lookup.matchedText)
                if (topEntry != null) {
                    append("\n\n")
                    append(topEntry.expression)
                    if (topEntry.reading.isNotBlank() && topEntry.reading != topEntry.expression) {
                        append(" [").append(topEntry.reading).append("]")
                    }
                    if (topEntry.glossary.isNotEmpty()) {
                        append("\n").append(topEntry.glossary.take(4).joinToString("; "))
                    }
                } else if (lookup.deinflectionCandidates.isNotEmpty()) {
                    append("\n\nCandidates: ")
                    append(lookup.deinflectionCandidates.take(5).joinToString(", "))
                }
            }
        materialAlertDialog()
            .setTitle(dict?.dictionaryForm?.ifBlank { "OCR Lookup" } ?: "OCR Lookup")
            .setMessage(message)
            .setPositiveButton("Add to SRS") { _, _ ->
                viewModel.addSrsCardFromLookup(lookup)
            }.setNegativeButton(android.R.string.cancel) { _, _ ->
                viewModel.clearOcrLookup()
            }.show()
    }

    private fun showChapterOcrSearchDialog() {
        val input =
            android.widget.EditText(this).apply {
                hint = "Search OCR text"
                isSingleLine = true
            }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container =
            android.widget.FrameLayout(this).apply {
                setPadding(pad, pad / 2, pad, 0)
                addView(input)
            }
        materialAlertDialog()
            .setTitle("Search OCR text in chapter")
            .setView(container)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val query = input.text?.toString().orEmpty().trim()
                if (query.isEmpty()) return@setPositiveButton
                val matches = viewModel.searchChapterOcr(query)
                if (matches.isEmpty()) {
                    toast("No OCR matches for \"$query\"")
                    return@setPositiveButton
                }
                val labels =
                    matches
                        .map { match ->
                            "Page ${match.pageIndex + 1}: ${match.block.text.take(48)}"
                        }.toTypedArray()
                materialAlertDialog()
                    .setTitle("OCR matches (${matches.size})")
                    .setItems(labels) { _, which ->
                        val target = matches.getOrNull(which) ?: return@setItems
                        jumpToPageIndexWithBackStack(target.pageIndex)
                    }.setNegativeButton(android.R.string.cancel, null)
                    .show()
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private class GuidedViewMaskOverlayView(
        context: Context,
    ) : View(context) {
        private var activeMask: EinkPanelMask? = null
        private val maskPaint =
            Paint().apply {
                color = Color.argb(176, 0, 0, 0)
                style = Paint.Style.FILL
            }
        private val contentRect = RectF()
        private val drawRect = RectF()

        fun updateMask(
            mask: EinkPanelMask?,
            enabled: Boolean,
        ) {
            val effectiveMask = if (enabled) mask else null
            val shouldBeVisible = effectiveMask != null && effectiveMask.maskRegions.isNotEmpty()
            if (activeMask == effectiveMask && isVisible == shouldBeVisible) {
                return
            }
            activeMask = effectiveMask
            isVisible = shouldBeVisible
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val mask = activeMask ?: return
            val content =
                computeAspectFitContentRect(
                    viewWidth = width.toFloat(),
                    viewHeight = height.toFloat(),
                    pageWidth = mask.pageWidth,
                    pageHeight = mask.pageHeight,
                ) ?: return
            contentRect.set(content.left, content.top, content.right, content.bottom)
            val pageW = mask.pageWidth.toFloat()
            val pageH = mask.pageHeight.toFloat()
            for (region in mask.maskRegions) {
                val normLeft = (region.left.toFloat() / pageW).coerceIn(0f, 1f)
                val normTop = (region.top.toFloat() / pageH).coerceIn(0f, 1f)
                val normRight = (region.right.toFloat() / pageW).coerceIn(0f, 1f)
                val normBottom = (region.bottom.toFloat() / pageH).coerceIn(0f, 1f)
                drawRect.set(
                    contentRect.left + normLeft * contentRect.width(),
                    contentRect.top + normTop * contentRect.height(),
                    contentRect.left + normRight * contentRect.width(),
                    contentRect.top + normBottom * contentRect.height(),
                )
                canvas.drawRect(drawRect, maskPaint)
            }
        }
    }

    private fun handleLoupeTouchEvent(ev: MotionEvent): Boolean {
        val loupeEnabled =
            preferences.magnifyingLoupeEnabled().get() &&
                !menuVisible &&
                !composeChromeState.settingsVisible &&
                !composeChromeState.pageActionSheetVisible &&
                !composeChromeState.discussionSheet.visible &&
                !composeChromeState.marqueeCropActive &&
                !binding.chaptersSheet.root.sheetBehavior
                    .isExpanded()
        if (!loupeEnabled) {
            if (loupeController.isActive || loupePendingActivation != null) {
                dismissMagnifyingLoupe()
            }
            return false
        }

        val viewportW = binding.viewerContainer.width.toFloat()
        val viewportH = binding.viewerContainer.height.toFloat()
        if (viewportW <= 0f || viewportH <= 0f) return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelPendingLoupeActivation()
                loupeDownX = ev.x
                loupeDownY = ev.y
                val downTime = ev.downTime
                val downMetaState = ev.metaState
                val downSource = ev.source
                val runnable =
                    Runnable {
                        loupePendingActivation = null
                        val snapshot = captureViewerSnapshot() ?: return@Runnable
                        val placement = loupeController.activate(loupeDownX, loupeDownY, viewportW, viewportH)
                        if (placement != null) {
                            binding.magnifyingLoupeOverlay.updateSnapshot(snapshot)
                            binding.magnifyingLoupeOverlay.updatePlacement(placement)
                            val cancelEvent =
                                MotionEvent
                                    .obtain(
                                        downTime,
                                        SystemClock.uptimeMillis(),
                                        MotionEvent.ACTION_CANCEL,
                                        loupeDownX,
                                        loupeDownY,
                                        downMetaState,
                                    ).apply {
                                        source = downSource
                                    }
                            try {
                                super.dispatchTouchEvent(cancelEvent)
                            } finally {
                                cancelEvent.recycle()
                            }
                            reEnableBackPressedCallBack()
                        } else if (!snapshot.isRecycled) {
                            snapshot.recycle()
                        }
                    }
                loupePendingActivation = runnable
                binding.root.postDelayed(runnable, LOUPE_HOLD_DELAY_MS)
                return false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                cancelPendingLoupeActivation()
                if (loupeController.isActive) {
                    dismissMagnifyingLoupe()
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (loupeController.isActive) {
                    val placement = loupeController.move(ev.x, ev.y, viewportW, viewportH)
                    binding.magnifyingLoupeOverlay.updatePlacement(placement)
                    return true
                }
                if (loupePendingActivation != null) {
                    val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
                    if (kotlin.math.hypot((ev.x - loupeDownX).toDouble(), (ev.y - loupeDownY).toDouble()) > slop) {
                        cancelPendingLoupeActivation()
                    }
                }
                return false
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
            -> {
                cancelPendingLoupeActivation()
                if (loupeController.isActive) {
                    dismissMagnifyingLoupe()
                    return true
                }
                return false
            }
            else -> return false
        }
    }

    private fun captureViewerSnapshot(): Bitmap? {
        val container = binding.viewerContainer
        if (container.width <= 0 || container.height <= 0) return null
        return runCatching {
            val bitmap = createBitmap(container.width, container.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            container.draw(canvas)
            bitmap
        }.getOrNull()
    }

    private fun cancelPendingLoupeActivation() {
        loupePendingActivation?.let { binding.root.removeCallbacks(it) }
        loupePendingActivation = null
    }

    private fun dismissMagnifyingLoupe() {
        cancelPendingLoupeActivation()
        loupeController.dismiss()
        binding.magnifyingLoupeOverlay.clear()
        reEnableBackPressedCallBack()
    }

    private fun startMicroStatusTicker() {
        microStatusTickerJob?.cancel()
        microStatusTickerJob =
            lifecycleScope.launch {
                while (true) {
                    refreshMicroStatusBar()
                    delay(30_000L)
                }
            }
    }

    private fun refreshMicroStatusBar(
        pageIndex: Int = currentPageIndexForJump,
        pageLabel: String = composeChromeState.microStatusState.pageLabel,
        totalPages: Int = composeChromeState.seekTotalPages,
        isRtl: Boolean = composeChromeState.isRtl,
    ) {
        val enabled = preferences.readerMicroStatusBar().get()
        if (!enabled) {
            if (composeChromeState.microStatusState.visible) {
                composeChromeState.microStatusState = ReaderMicroStatusState(visible = false)
            }
            return
        }
        val batteryManager = getSystemService<BatteryManager>()
        val battery =
            batteryManager
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 }
        val elapsedSec = ((SystemClock.elapsedRealtime() - sessionStartElapsedMs).coerceAtLeast(0L)) / 1000f
        val pace =
            if (sessionPagesTurned >= 2 && elapsedSec > 0f) {
                (elapsedSec / sessionPagesTurned).coerceIn(
                    ReaderMicroStatusMath.MIN_SECONDS_PER_PAGE,
                    ReaderMicroStatusMath.MAX_SECONDS_PER_PAGE,
                )
            } else {
                ReaderMicroStatusMath.DEFAULT_SECONDS_PER_PAGE
            }
        val bgColor = ThemeUtil.readerBackgroundColor(preferences.readerTheme().get())
        val useDarkContent = ColorUtils.calculateLuminance(bgColor) > 0.5
        val clockText = DateFormat.getTimeFormat(this).format(java.util.Date())
        composeChromeState.microStatusState =
            ReaderMicroStatusState(
                visible = true,
                clockText = clockText,
                batteryPercent = battery,
                batteryThresholdPercent = preferences.readerMicroStatusBatteryThreshold().get(),
                currentPageIndex = pageIndex,
                pageLabel = pageLabel,
                totalPages = totalPages,
                sessionStartPageIndex = sessionStartPageIndex,
                secondsPerPage = pace,
                isRtl = isRtl,
                useDarkContent = useDarkContent,
            )
    }
}

private const val LOUPE_HOLD_DELAY_MS = 380L

internal enum class ReaderDesktopKeyAction {
    OPEN_CHAPTERS,
    ESCAPE,
}

internal fun resolveReaderDesktopKeyAction(
    keyCode: Int,
    isCtrlPressed: Boolean = false,
    isAltPressed: Boolean = false,
    isMetaPressed: Boolean = false,
): ReaderDesktopKeyAction? {
    if (isCtrlPressed || isAltPressed || isMetaPressed) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_SLASH -> ReaderDesktopKeyAction.OPEN_CHAPTERS
        KeyEvent.KEYCODE_ESCAPE -> ReaderDesktopKeyAction.ESCAPE
        else -> null
    }
}

internal data class AspectFitRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float
        get() = right - left

    val height: Float
        get() = bottom - top
}

internal fun computeAspectFitContentRect(
    viewWidth: Float,
    viewHeight: Float,
    pageWidth: Int,
    pageHeight: Int,
): AspectFitRect? {
    if (viewWidth <= 0f || viewHeight <= 0f || pageWidth <= 0 || pageHeight <= 0) return null
    val pageW = pageWidth.toFloat()
    val pageH = pageHeight.toFloat()
    val scale = minOf(viewWidth / pageW, viewHeight / pageH)
    val contentW = pageW * scale
    val contentH = pageH * scale
    val left = (viewWidth - contentW) * 0.5f
    val top = (viewHeight - contentH) * 0.5f
    return AspectFitRect(
        left = left,
        top = top,
        right = left + contentW,
        bottom = top + contentH,
    )
}

internal fun isConfirmKeyCode(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_BUTTON_A ||
        keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == KeyEvent.KEYCODE_ENTER ||
        keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
