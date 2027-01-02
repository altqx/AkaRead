package app.akaread.ui.manga

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.service.chooser.ChooserAction
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.appcompat.widget.PopupMenu
import androidx.appcompat.widget.SearchView
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.graphics.ColorUtils
import androidx.core.net.toUri
import androidx.palette.graphics.Palette
import app.akaread.di.AppGraph
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.ControllerChangeType
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import app.akaread.R
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Chapter
import app.akaread.data.database.models.Manga
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.MassDownloadGuard
import app.akaread.data.download.model.Download
import app.akaread.data.image.coil.getBestColor
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.preference.ChapterSwipeAction
import app.akaread.data.track.model.TrackSearch
import app.akaread.presentation.core.components.BulkActionItem
import app.akaread.presentation.manga.ChapterDownloadMenuAction
import app.akaread.presentation.manga.ChapterDownloadProgress
import app.akaread.presentation.manga.ChapterDownloadStateHolder
import app.akaread.presentation.manga.ChapterSelectionStateHolder
import app.akaread.presentation.manga.ChapterUiState
import app.akaread.presentation.manga.CoverMenuAction
import app.akaread.presentation.manga.DescriptionMarkdownParser
import app.akaread.presentation.manga.MangaDetailsHeaderUiState
import app.akaread.presentation.manga.MangaDetailsUiState
import app.akaread.presentation.manga.TagMenuAction
import app.akaread.presentation.manga.TextMenuAction
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import app.akaread.source.icon
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.base.SelectionRangeHelper
import app.akaread.ui.base.SelectionState
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.controller.BaseCoroutineController
import app.akaread.ui.base.controller.DialogController
import app.akaread.ui.library.FilteredLibraryController
import app.akaread.ui.library.LibraryController
import app.akaread.ui.main.FloatingSearchInterface
import app.akaread.ui.main.HingeSupportedController
import app.akaread.ui.main.MainActivity
import app.akaread.ui.main.SearchActivity
import app.akaread.ui.main.compose.mainShellState
import app.akaread.ui.manga.chapter.ChapterItem
import app.akaread.ui.manga.chapter.ChaptersSortBottomSheet
import app.akaread.ui.manga.compose.MangaDetailsBinding
import app.akaread.ui.manga.compose.MangaDetailsComposeHost
import app.akaread.ui.manga.compose.MangaDetailsUiMapper
import app.akaread.ui.manga.compose.MangaNotesDialog
import app.akaread.ui.manga.compose.createMangaDetailsBinding
import app.akaread.ui.manga.compose.setOwnersFrom
import app.akaread.ui.manga.track.TrackItem
import app.akaread.ui.manga.track.TrackingBottomSheet
import app.akaread.ui.migration.manga.design.PreMigrationController
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.recents.RecentsController
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.source.BrowseController
import app.akaread.ui.source.browse.BrowseSourceController
import app.akaread.ui.source.globalsearch.GlobalSearchController
import app.akaread.ui.webview.WebViewActivity
import app.akaread.util.addOrRemoveToFavorites
import app.akaread.util.chapter.formatScheduledUnlock
import app.akaread.util.chapter.isRestricted
import app.akaread.util.chapter.updateTrackChapterMarkedAsRead
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.isLocal
import app.akaread.util.manga.ReleaseScheduleFormatter
import app.akaread.util.moveCategories
import app.akaread.util.storage.getUriCompat
import app.akaread.util.system.activityOptionsBackgroundOptions
import app.akaread.util.system.addCheckBoxPrompt
import app.akaread.util.system.clipboardHasImage
import app.akaread.util.system.clipboardManager
import app.akaread.util.system.contextCompatColor
import app.akaread.util.system.dpToPx
import app.akaread.util.system.getClipboardImageUri
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.ignoredSystemInsets
import app.akaread.util.system.isInNightMode
import app.akaread.util.system.isLandscape
import app.akaread.util.system.isOnline
import app.akaread.util.system.isPromptChecked
import app.akaread.util.system.isTablet
import app.akaread.util.system.launchUI
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.openInBrowser
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.system.setCustomTitleAndMessage
import app.akaread.util.system.toast
import app.akaread.util.view.activityBinding
import app.akaread.util.view.backgroundColor
import app.akaread.util.view.copyToClipboard
import app.akaread.util.view.doOnApplyWindowInsetsCompat
import app.akaread.util.view.getText
import app.akaread.util.view.gradientBackgroundColor
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.previousController
import app.akaread.util.view.requestFilePermissionsSafe
import app.akaread.util.view.setOnQueryTextChangeListener
import app.akaread.util.view.setTextColorAlpha
import app.akaread.util.view.snack
import app.akaread.util.view.toolbarHeight
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Clock
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.lerp as lerpComposeColor

class MangaDetailsController :
    BaseCoroutineController<MangaDetailsBinding, MangaDetailsPresenter>,
    ActionMode.Callback,
    MangaDetailsAdapter.MangaDetailsInterface,
    SmallToolbarInterface,
    HingeSupportedController {
    constructor(
        manga: Manga?,
        fromCatalogue: Boolean = false,
        smartSearchConfig: BrowseController.SmartSearchConfig? = null,
        update: Boolean = false,
        shouldLockIfNeeded: Boolean = false,
    ) : super(
        Bundle().apply {
            putLong(MANGA_EXTRA, manga?.id ?: 0)
            putBoolean(FROM_CATALOGUE_EXTRA, fromCatalogue)
            putParcelable(SMART_SEARCH_CONFIG_EXTRA, smartSearchConfig)
            putBoolean(UPDATE_EXTRA, update)
        },
    ) {
        this.manga = manga
        val resolvedSource = manga?.let { AppGraph.get().sourceManager.getOrStub(it.source) }
        source = resolvedSource
        this.shouldLockIfNeeded = shouldLockIfNeeded
        presenter =
            if (manga != null && resolvedSource != null) {
                MangaDetailsPresenter(manga, resolvedSource)
            } else {
                MangaDetailsPresenter(
                    Manga.create("", "", 0L),
                    AppGraph.get().sourceManager.getOrStub(0L),
                )
            }
    }

    constructor(mangaId: Long) : this(
        AppGraph.get().databaseHelper.getManga(mangaId).executeAsBlocking(),
    )

    constructor(bundle: Bundle) : this(bundle.getLong(MANGA_EXTRA)) {
        val notificationId = bundle.getInt("notificationId", -1)
        val context = applicationContext ?: return
        if (notificationId > -1) {
            NotificationReceiver.dismissNotification(
                context,
                notificationId,
                bundle.getInt("groupId", 0),
            )
        }
    }

    private var manga: Manga? = null
    private var source: Source? = null
    private var hasPoppedMissingManga = false
    private var colorAnimator: ValueAnimator? = null
    override val presenter: MangaDetailsPresenter
    private var themeColors = MangaDetailsColors()
    private var headerColor: Int? = null
    private var toolbarIsColored = false
    private var snack: Snackbar? = null
    val shouldLockIfNeeded: Boolean
    val fromCatalogue = args.getBoolean(FROM_CATALOGUE_EXTRA, false)
    private var trackingBottomSheet: TrackingBottomSheet? = null
    private var startingRangeChapterPos: Int? = null
    private var rangeMode: RangeMode? = null
    private var editMangaDialog: EditMangaDialog? = null
    var refreshTracker: Int? = null
    private var chapterPopupMenu: Pair<Int, PopupMenu>? = null
    private var isPushing = true

    private var blockFavoriteButtonDrag = false

    var isTablet = false

    private var query = ""
    private var actionMode: ActionMode? = null
    private var actionModeActive by mutableStateOf(false)
    private var chapterSelection by mutableStateOf(SelectionState<Long>())
    private var chapterBulkActions by mutableStateOf<List<BulkActionItem>>(emptyList())

    private var headerHeight = 0
    private var fullCoverActive = false
    var returningFromReader = false
    private var floatingActionMode: android.view.ActionMode? = null

    private val listState = LazyListState()
    private var uiState by mutableStateOf<MangaDetailsUiState?>(null)
    private val chapterDownloadStateHolder = ChapterDownloadStateHolder()
    private val chapterSelectionStateHolder = ChapterSelectionStateHolder()
    private val lastDownloadStatusById = HashMap<Long, Download.State>()
    private var rebuildUiStateJob: Job? = null
    private var cachedClipboardHasImage = false
    private var cachedVisibleSourceChapters: List<ChapterItem>? = null
    private var cachedVisibleQuery: String? = null
    private var cachedVisibleChapters: List<ChapterItem> = emptyList()
    private var cachedVisibleIds: List<Long> = emptyList()
    private var cachedVisibleIdSet: HashSet<Long> = HashSet()
    private var descriptionExpanded by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private var errorMessage: String? = null
    private var scrollOffsetPx = 0f
    private var collapsedProgress = 0f
    private var topPaddingPx by mutableStateOf(0)
    private var bottomPaddingPx by mutableStateOf(0)
    private var hingeGapPx by mutableStateOf(0)
    private var backgroundArgb by mutableStateOf<Int?>(null)
    private var fullCoverVisible by mutableStateOf(false)
    private var scheduleDialogVisible by mutableStateOf(false)
    private var lastShowChapterThumbnails: Boolean? = null

    override fun getTitle(): String? = manga?.title

    override fun getIncognitoSourceId(): Long? = manga?.source

    override fun createBinding(inflater: LayoutInflater) = createMangaDetailsBinding(inflater.context)

    override fun onViewCreated(view: View) {
        super.onViewCreated(view)
        if (manga == null) {
            popMissingManga()
            return
        }
        activity?.let { binding.setOwnersFrom(it) }
        themeColors = themeColors.copy(cover = null)
        fullCoverActive = false
        descriptionExpanded = presenter.headerItem.startExpanded
        setAccentColorValue()
        setHeaderColorValue()
        setBackgroundColorValue()
        setTabletMode(view)
        setupInsets(view)
        setPaletteColor()
        refreshClipboardHasImage(view.context)

        rebuildUiState()
        applyShellImmersiveState(collapsedProgress)
        binding.composeView.setContent {
            AppComposeTheme {
                val dialogContext = binding.composeView.context
                val currentSchedule =
                    if (scheduleDialogVisible) {
                        presenter.estimateReleaseSchedule()
                    } else {
                        null
                    }
                val schedulePatternText =
                    if (currentSchedule != null) {
                        ReleaseScheduleFormatter.formatPattern(
                            context = dialogContext,
                            fetchInterval = presenter.manga.fetch_interval,
                            pattern = currentSchedule.pattern,
                        )
                    } else {
                        ""
                    }
                val scheduleNextUpdateText =
                    if (scheduleDialogVisible) {
                        ReleaseScheduleFormatter.formatDateLabel(presenter.manga.next_update)
                    } else {
                        null
                    }
                val scheduleIsOnBreak =
                    currentSchedule?.isOnBreak(java.time.LocalDate.now()) ?: false
                val swipeToEndPref = remember { presenter.preferences.swipeChapterToEndAction() }
                val swipeToStartPref = remember { presenter.preferences.swipeChapterToStartAction() }
                val swipeToEndAction by swipeToEndPref.asFlow().collectAsState(initial = swipeToEndPref.get())
                val swipeToStartAction by swipeToStartPref.asFlow().collectAsState(initial = swipeToStartPref.get())
                MangaDetailsComposeHost(
                    state =
                        uiState ?: MangaDetailsUiState(
                            header = MangaDetailsHeaderUiState(coverModel = null, title = ""),
                            isLoading = true,
                        ),
                    listState = listState,
                    shellState = mainShellState,
                    isTablet = isTablet,
                    hingeGapPx = hingeGapPx,
                    backgroundArgb = backgroundArgb,
                    fullCoverVisible = fullCoverVisible,
                    onDismissFullCover = { fullCoverVisible = false },
                    onSaveCover = { saveCover() },
                    onShareCover = { shareCover() },
                    onReplaceCover = { openEditMangaDialogAndPickCover() },
                    onDeleteCustomCover = { presenter.deleteCustomCover() },
                    onChapterClick = { onChapterClick(it) },
                    onChapterDownloadClick = { onChapterDownloadClick(it) },
                    onChapterDownloadMenuAction =
                        if (!actionModeActive) {
                            { chapter, action -> onChapterDownloadMenuAction(chapter, action) }
                        } else {
                            null
                        },
                    onChapterLongClick = { onChapterLongClick(it) },
                    onCoverClick = { fullCoverVisible = true },
                    onCoverMenuAction = { action ->
                        when (action) {
                            CoverMenuAction.COPY -> copyCoverToClipboard()
                            CoverMenuAction.PASTE -> pasteCoverFromClipboard()
                            CoverMenuAction.EDIT -> openEditMangaDialogAndPickCover()
                        }
                    },
                    onTextMenuAction = { text, action ->
                        when (action) {
                            TextMenuAction.COPY -> {
                                val label = if (text == manga?.title) R.string.title else 0
                                copyContentToClipboard(text, label, useToast = true)
                            }
                            TextMenuAction.SEARCH_LOCAL -> localSearch(text, false)
                            TextMenuAction.SEARCH_GLOBAL -> globalSearch(text)
                        }
                    },
                    onSourceClick = {
                        val sourceName = presenter.source.name
                        if (sourceName.isNotBlank()) {
                            if (previousController !is FilteredLibraryController) {
                                localSearch(sourceName, false)
                            } else {
                                globalSearch(sourceName)
                            }
                        }
                    },
                    onFavoriteClick = { favoriteManga(false) },
                    onFavoriteLongClick = { favoriteManga(true) },
                    onTrackClick = { showTrackingSheet() },
                    onShareClick = { prepareToShareManga() },
                    onEditClick = { openEditMangaDialog() },
                    onEditNotesClick = { openMangaNotesDialog() },
                    onWebViewClick = { openInWebView() },
                    onWebViewLongClick = { copyMangaUrl() },
                    onDiscussionsClick = { openSeriesDiscussions() },
                    onStartReadingClick = { readNextChapter(binding.composeView) },
                    onChapterFilterClick = { showChapterFilter() },
                    onToggleDescription = {
                        descriptionExpanded = !descriptionExpanded
                        rebuildUiState()
                    },
                    onDescriptionLinkClick = { url -> openDescriptionLink(url) },
                    onExternalLinkClick = ::openDescriptionLink,
                    onRelatedMangaClick = { card -> openRelatedManga(card.url) },
                    onTagClick = { showTagPopup(it) },
                    onTagAction = { tag, action ->
                        when (action) {
                            TagMenuAction.COPY -> copyContentToClipboard(tag, null)
                            TagMenuAction.SEARCH_LOCAL -> localSearch(tag, true)
                            TagMenuAction.SEARCH_SOURCE -> sourceSearch(tag)
                            TagMenuAction.SEARCH_GLOBAL -> globalSearch(tag)
                            TagMenuAction.SELECT_ALL -> showFloatingActionModeForAllTags()
                        }
                    },
                    onScheduleClick = {
                        if (presenter.manga.favorite) {
                            scheduleDialogVisible = true
                        }
                    },
                    scheduleDialogVisible = scheduleDialogVisible,
                    schedulePatternText = schedulePatternText,
                    scheduleNextUpdateText = scheduleNextUpdateText,
                    scheduleIsOnBreak = scheduleIsOnBreak,
                    scheduleFetchInterval = presenter.manga.fetch_interval,
                    onDismissScheduleDialog = { scheduleDialogVisible = false },
                    onSelectFetchIntervalDays = { days ->
                        presenter.updateFetchInterval(days)
                        rebuildUiState()
                    },
                    onRefresh = {
                        refreshing = true
                        rebuildUiState()
                        presenter.refreshAll()
                    },
                    onScroll = { offsetPx, progress, isColored -> onListScrolled(offsetPx, progress, isColored) },
                    swipeToEndAction = swipeToEndAction,
                    swipeToStartAction = swipeToStartAction,
                    onChapterSwipeAction = { chapter, action -> onChapterSwipeAction(chapter, action) },
                    bulkActions = chapterBulkActions,
                    onBulkActionClick = ::onChapterBulkActionClick,
                    liveDownloadStates = chapterDownloadStateHolder,
                    liveSelectionStates = chapterSelectionStateHolder,
                )
            }
        }

        presenter.onFirstLoad()
        updateToolbarTitleAlpha()
        if (presenter.preferences.themeMangaDetails()) {
            setItemColors()
        }
        requestFilePermissionsSafe(301, presenter.preferences, presenter.manga.isLocal())
    }

    private fun setAccentColorValue(colorToUse: Int? = null) {
        val context = view?.context ?: return
        setCoverColorValue(colorToUse)
        val newAccentColor =
            if (presenter.preferences.themeMangaDetails()) {
                (colorToUse ?: manga?.vibrantCoverColor)?.let {
                    val luminance = ColorUtils.calculateLuminance(it).toFloat()
                    if (if (!context.isInNightMode()) luminance > 0.4 else luminance <= 0.6) {
                        ColorUtils.blendARGB(
                            it,
                            context.contextCompatColor(R.color.colorOnDownloadBadgeDayNight),
                            (if (!context.isInNightMode()) luminance else -(luminance - 1)) * if (context.isInNightMode()) 0.33f else 0.5f,
                        )
                    } else {
                        it
                    }
                }
            } else {
                null
            }
        themeColors = themeColors.copy(accent = newAccentColor)
    }

    private fun setCoverColorValue(colorToUse: Int? = null) {
        val context = view?.context ?: return
        val colorBack = context.getResourceColor(R.attr.background)
        val newCoverColor =
            (
                if (presenter.preferences.themeMangaDetails()) {
                    (colorToUse ?: manga?.vibrantCoverColor)
                } else {
                    ColorUtils.blendARGB(
                        context.getResourceColor(R.attr.colorPrimary),
                        colorBack,
                        0.5f,
                    )
                }
            )?.let {
                val dominant = it
                val domLum = ColorUtils.calculateLuminance(dominant)
                val lumWrongForTheme =
                    (if (context.isInNightMode()) domLum > 0.8 else domLum <= 0.2)
                ColorUtils.blendARGB(
                    it,
                    colorBack,
                    if (lumWrongForTheme) 0.9f else 0.7f,
                )
            }
        themeColors = themeColors.copy(cover = newCoverColor)
    }

    private fun setHeaderColorValue(colorToUse: Int? = null) {
        val context = view?.context ?: return
        headerColor =
            if (presenter.preferences.themeMangaDetails()) {
                (colorToUse ?: manga?.vibrantCoverColor)?.let { color ->
                    val newColor =
                        makeColorFrom(color, context.getResourceColor(R.attr.colorSurfaceContainer))
                    activityBinding?.navBar?.backgroundColor =
                        ColorUtils.setAlphaComponent(
                            newColor,
                            Color.alpha(activityBinding?.navBar?.backgroundColor ?: Color.BLACK),
                        )
                    newColor
                }
            } else {
                null
            }
    }

    private fun setBackgroundColorValue(colorToUse: Int? = null) {
        val context = view?.context ?: return
        val baseBackground = context.getResourceColor(R.attr.background)
        val newBackgroundColor =
            if (presenter.preferences.themeMangaDetails()) {
                (colorToUse ?: manga?.vibrantCoverColor)?.let {
                    makeColorFrom(hueOf = it, satAndLumOf = baseBackground)
                }
            } else {
                null
            }
        themeColors = themeColors.copy(background = newBackgroundColor)
        backgroundArgb = newBackgroundColor
        val newColor = newBackgroundColor ?: baseBackground
        if (isBindingInitialized) {
            binding.composeView.setBackgroundColor(newColor)
        }
    }

    @ColorInt
    private fun makeColorFrom(
        @ColorInt hueOf: Int,
        @ColorInt satAndLumOf: Int,
    ): Int {
        val satLumArray = FloatArray(3)
        val hueArray = FloatArray(3)
        ColorUtils.colorToHSL(satAndLumOf, satLumArray)
        ColorUtils.colorToHSL(hueOf, hueArray)
        return ColorUtils.HSLToColor(
            floatArrayOf(
                hueArray[0],
                satLumArray[1],
                satLumArray[2],
            ),
        )
    }

    private fun setItemColors() {
        rebuildUiState()
    }

    private fun setTabletMode(view: View) {
        isTablet = view.context.isTablet() && view.context.isLandscape()
        if (isTablet) {
            updateForHinge()
        }
    }

    override fun updateForHinge() {
        if (isTablet) {
            hingeGapPx = (activity as? MainActivity)?.hingeGapSize?.takeIf { it > 0 } ?: 0
        }
    }

    override fun onDestroyView(view: View) {
        rebuildUiStateJob?.cancel()
        rebuildUiStateJob = null
        chapterDownloadStateHolder.clear()
        chapterSelectionStateHolder.clear()
        lastDownloadStatusById.clear()
        cachedVisibleSourceChapters = null
        cachedVisibleQuery = null
        destroyActionModeIfNeeded()
        colorAnimator?.cancel()
        colorAnimator = null
        snack?.dismiss()
        finishFloatingActionMode()
        trackingBottomSheet?.dismiss()
        trackingBottomSheet = null
        super.onDestroyView(view)
    }

    private fun setupInsets(view: View) {
        val appbarHeight = activityBinding?.appBar?.attrToolbarHeight ?: 0
        val initialTop =
            view.rootWindowInsetsCompat?.ignoredSystemInsets?.top
                ?: activityBinding
                    ?.root
                    ?.rootWindowInsetsCompat
                    ?.ignoredSystemInsets
                    ?.top
        if (initialTop != null) {
            val tHeight = toolbarHeight.takeIf { (it ?: 0) > 0 } ?: appbarHeight
            headerHeight = tHeight + initialTop
            topPaddingPx = headerHeight
        }
        view.doOnApplyWindowInsetsCompat { _, insets, _ ->
            val systemInsets = insets.ignoredSystemInsets
            val tHeight = toolbarHeight.takeIf { (it ?: 0) > 0 } ?: appbarHeight
            headerHeight = tHeight + systemInsets.top
            topPaddingPx = headerHeight
            bottomPaddingPx = systemInsets.bottom + 2.dpToPx
        }
    }

    private fun finishFloatingActionMode() {
        floatingActionMode ?: return
        floatingActionMode?.finish()
        floatingActionMode = null
    }

    private fun colorToolbar(
        isColor: Boolean,
        animate: Boolean = true,
    ) {
        if (isColor == toolbarIsColored || (isTablet && isColor)) return
        toolbarIsColored = isColor
        if (isControllerVisible) setTitle()
        if (actionMode != null) return
        applyShellImmersiveState(if (toolbarIsColored) collapsedProgress else 0f)
    }

    fun setPaletteColor() {
        val view = view ?: return

        val request =
            ImageRequest
                .Builder(view.context)
                .data(presenter.manga)
                .size(128, 128)
                .allowHardware(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCacheKey("${presenter.manga.key()}_palette")
                .target(
                    onSuccess = { image ->
                        val drawable = image.asDrawable(view.context.resources)
                        val bitmap = (drawable as? BitmapDrawable)?.bitmap
                        if (bitmap != null) {
                            Palette.from(bitmap).generate {
                                if (it == null) return@generate
                                if (presenter.preferences.themeMangaDetails()) {
                                    launchUI {
                                        val vibrantColor = it.getBestColor() ?: return@launchUI
                                        manga?.vibrantCoverColor = vibrantColor
                                        setAccentColorValue(vibrantColor)
                                        setHeaderColorValue(vibrantColor)
                                        setBackgroundColorValue(vibrantColor)
                                        if (isControllerVisible) {
                                            applyShellImmersiveState(collapsedProgress)
                                        }
                                        setItemColors()
                                    }
                                } else {
                                    setCoverColorValue()
                                    setBackgroundColorValue()
                                    if (isControllerVisible) {
                                        applyShellImmersiveState(collapsedProgress)
                                    }
                                    rebuildUiState()
                                }
                            }
                        }
                        if (isBindingInitialized) {
                            binding.mangaCoverFull.setImageDrawable(drawable)
                        }
                        rebuildUiState()
                    },
                ).build()
        view.context.imageLoader.enqueue(request)
    }

    private fun applyShellImmersiveState(progress: Float) {
        val shell = mainShellState ?: return
        val context = activity ?: view?.context ?: return
        shell.statusBarTransparent = true
        if (isTablet) {
            shell.toolbarTitleAlpha = 0f
            shell.appBarContainerColor = ComposeColor.Transparent
            return
        }
        val clamped = progress.coerceIn(0f, 1f)
        val scrollingColorInt = headerColor ?: context.getResourceColor(R.attr.colorSurfaceContainer)
        val scrollingColor = ComposeColor(scrollingColorInt)
        shell.toolbarTitleAlpha = clamped
        shell.appBarContainerColor =
            if (actionMode != null) {
                scrollingColor
            } else {
                scrollingColor.copy(alpha = clamped)
            }
    }

    private fun resetShellImmersiveState() {
        val shell = mainShellState ?: return
        shell.appBarContainerColor = null
        shell.toolbarTitleAlpha = null
        shell.statusBarTransparent = false
    }

    private fun setStatusBarAndToolbar() {
        val scrollingColor = headerColor ?: activity?.getResourceColor(R.attr.colorSurfaceContainer) ?: return
        val statusColor = themeColors.background ?: activity?.getResourceColor(R.attr.background) ?: return
        activityBinding?.statusBar?.gradientBackgroundColor =
            if (toolbarIsColored) statusColor else Color.TRANSPARENT
        activityBinding?.appBar?.setBackgroundColor(
            if (toolbarIsColored) scrollingColor else Color.TRANSPARENT,
        )
        applyShellImmersiveState(collapsedProgress)
    }

    override fun onActivityResumed(activity: Activity) {
        super.onActivityResumed(activity)
        val currentManga = manga ?: return
        refreshClipboardHasImage(activity)
        if (isBindingInitialized && !isPushing) {
            presenter.isLockedFromSearch =
                shouldLockIfNeeded &&
                SecureActivityDelegate.shouldBeLocked()
            presenter.headerItem.isLocked = presenter.isLockedFromSearch
            currentManga.thumbnail_url = presenter.refreshMangaFromDb().thumbnail_url
            presenter.fetchChapters(refreshTracker == null)
            if (refreshTracker != null) {
                trackingBottomSheet?.refreshItem(refreshTracker ?: 0)
                presenter.refreshTracking(trackIndex = refreshTracker)
                refreshTracker = null
            }
            setPaletteColor()
        }
        if (isControllerVisible) {
            setStatusBarAndToolbar()
            val searchView =
                activityBinding
                    ?.toolbar
                    ?.menu
                    ?.findItem(R.id.action_search)
                    ?.actionView as? SearchView
            searchView?.post {
                setSearchViewListener(searchView)
            }
        }
    }

    private fun popMissingManga() {
        if (hasPoppedMissingManga) return
        hasPoppedMissingManga = true
        activity?.toast(R.string.no_results_found)
        if (activity is SearchActivity) {
            activity?.finish()
        } else if (router.backstack.any { it.controller === this }) {
            router.popController(this)
        }
    }

    override fun onAttach(view: View) {
        super.onAttach(view)
        if (manga == null) {
            popMissingManga()
            return
        }
        val currentShowThumbnails = presenter.manga.showChapterThumbnails(presenter.preferences)
        if (uiState != null &&
            (
                uiState?.header?.renderDescriptionImages != presenter.preferences.renderDescriptionImages().get() ||
                    lastShowChapterThumbnails != currentShowThumbnails
            )
        ) {
            rebuildUiState()
        }
        if (!returningFromReader) return
        returningFromReader = false
        viewScope.launchUI {
            presenter.getChaptersNow()
            rebuildUiState()
        }
    }

    override fun onChangeStarted(
        handler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeStarted(handler, type)
        isPushing = true
        if (type.isEnter) {
            if (isControllerVisible) {
                activityBinding?.appBar?.hideBigView(true, setTitleAlpha = false)
                activityBinding?.appBar?.setToolbarModeBy(this)
                activityBinding?.appBar?.useTabsInPreLayout = false
                activityBinding?.appBar?.updateAppBarAfterY(null)
                updateToolbarTitleAlpha(collapsedProgress)
                setStatusBarAndToolbar()
            }
        } else {
            floatingActionMode?.finish()
            floatingActionMode = null
            if (router.backstack.lastOrNull()?.controller is DialogController) {
                return
            }
            colorAnimator?.cancel()
            colorAnimator = null

            val colorSurface =
                activity?.getResourceColor(
                    R.attr.colorSurface,
                ) ?: Color.BLACK
            if (router.backstackSize > 0 &&
                router.backstack.last().controller !is MangaDetailsController
            ) {
                resetShellImmersiveState()
                if (router.backstack.last().controller !is FloatingSearchInterface) {
                    activityBinding?.appBar?.setBackgroundColor(colorSurface)
                }
                activityBinding?.statusBar?.gradientBackgroundColor =
                    activity?.getColor(R.color.status_bar) ?: colorSurface
            }
        }
    }

    override fun onChangeEnded(
        changeHandler: ControllerChangeHandler,
        type: ControllerChangeType,
    ) {
        super.onChangeEnded(changeHandler, type)
        isPushing = false
        if (type == ControllerChangeType.PUSH_ENTER) {
            refreshing = presenter.isLoading
            rebuildUiState()
        }
        if (!type.isEnter) {
            activityBinding?.root?.clearFocus()
        }
    }

    fun isNotOnline(showSnackbar: Boolean = true): Boolean {
        val hostActivity = activity
        if (hostActivity == null || !hostActivity.isOnline()) {
            if (showSnackbar) view?.snack(R.string.no_network_connection)
            return true
        }
        return false
    }

    fun showError(message: String) {
        errorMessage = message
        refreshing = presenter.isLoading
        view?.snack(message)
        rebuildUiState()
    }

    fun showChaptersRemovedPopup(deletedChapters: List<ChapterItem>) {
        val context = activity ?: return
        val deleteRemovedPref = presenter.preferences.deleteRemovedChapters()
        when (deleteRemovedPref.get()) {
            2 -> {
                presenter.deleteChapters(deletedChapters, false)
                return
            }
            1 -> return
            else -> {
                val chapterNames = deletedChapters.map { it.name }
                context
                    .materialAlertDialog()
                    .setCustomTitleAndMessage(
                        R.string.chapters_removed,
                        context.resources.getQuantityString(
                            R.plurals.deleted_chapters,
                            deletedChapters.size,
                            deletedChapters.size,
                            if (deletedChapters.size > 5) {
                                "${chapterNames.take(5 - 1).joinToString(", ")}, " +
                                    context.resources.getQuantityString(
                                        R.plurals.notification_and_n_more,
                                        (chapterNames.size - (4 - 1)),
                                        (chapterNames.size - (4 - 1)),
                                    )
                            } else {
                                chapterNames.joinToString(", ")
                            },
                        ),
                    ).setPositiveButton(R.string.delete) { dialog, _ ->
                        presenter.deleteChapters(deletedChapters, false)
                        if (dialog.isPromptChecked) deleteRemovedPref.set(2)
                    }.setNegativeButton(R.string.keep) { dialog, _ ->
                        if (dialog.isPromptChecked) deleteRemovedPref.set(1)
                    }.setCancelable(false)
                    .addCheckBoxPrompt(R.string.remember_this_choice)
                    .show()
            }
        }
    }

    fun setRefresh(enabled: Boolean) {
        refreshing = enabled
        rebuildUiState()
    }

    fun updateChapterDownload(download: Download) {
        if (uiState == null) return
        val chapterId = download.chapter.id ?: return
        val item = presenter.chapterById(chapterId) ?: return
        val (downloadState, downloadProgress) = MangaDetailsUiMapper.downloadStateFor(item, checked = false)
        chapterDownloadStateHolder.update(chapterId, downloadState, downloadProgress)
        val prevStatus = lastDownloadStatusById.put(chapterId, item.status)
        if (rangeMode == null && chapterSelection.isNotEmpty && prevStatus != item.status) {
            chapterBulkActions = buildChapterBulkActions()
        }
        if (download.status == Download.State.DOWNLOADED || download.status == Download.State.NOT_DOWNLOADED) {
            updateMenuVisibility(activityBinding?.toolbar?.menu)
        }
    }

    fun onSourceResolved(resolved: Source) {
        source = resolved
        updateHeader()
    }

    fun updateHeader() {
        refreshing = presenter.isLoading
        rebuildUiState()
        updateMenuVisibility(activityBinding?.toolbar?.menu)
    }

    fun updateRelatedManga() {
        rebuildUiState()
    }

    fun updateChapters(chapters: List<ChapterItem>) {
        view ?: return
        refreshing = presenter.isLoading
        errorMessage = null
        if (presenter.allChapters.isEmpty() && fromCatalogue && !presenter.hasRequested) {
            refreshing = true
            rebuildUiState()
            presenter.fetchChaptersFromSource()
        }
        rebuildUiState()
        colorToolbar(listState.canScrollBackward)
        updateMenuVisibility(activityBinding?.toolbar?.menu)
    }

    fun refreshAdapter() = rebuildUiState()

    private fun refreshClipboardHasImage(context: Context? = view?.context) {
        val ctx = context ?: return
        cachedClipboardHasImage = presenter.manga.favorite && ctx.clipboardHasImage()
    }

    private fun syncSelectionState() {
        val selectedIds = selectedChapterIds()
        chapterSelectionStateHolder.updateSelection(selectedIds)
        chapterBulkActions =
            if (rangeMode == null && chapterSelection.isNotEmpty) {
                buildChapterBulkActions()
            } else {
                emptyList()
            }
    }

    private fun rebuildUiState() {
        val context =
            if (isBindingInitialized) {
                binding.composeView.context
            } else {
                view?.context ?: return
            }
        val chaptersSnapshot = presenter.chapters
        val missingSnapshot = presenter.missingChapters
        val accentArgb = if (presenter.preferences.themeMangaDetails()) themeColors.accent else null
        val querySnapshot = query
        val descriptionExpandedSnapshot = descriptionExpanded
        val refreshingSnapshot = refreshing
        val errorMessageSnapshot = errorMessage
        val scrollOffsetSnapshot = scrollOffsetPx
        val collapsedProgressSnapshot = collapsedProgress
        val canSearchLocalSnapshot = previousController !is FilteredLibraryController
        val clipboardHasImageSnapshot = cachedClipboardHasImage
        lastShowChapterThumbnails = presenter.manga.showChapterThumbnails(presenter.preferences)
        chapterDownloadStateHolder.syncVisible { chapterId ->
            val item = presenter.chapterById(chapterId) ?: return@syncVisible null
            val (state, progress) = MangaDetailsUiMapper.downloadStateFor(item, checked = false)
            ChapterDownloadProgress(state, progress)
        }
        syncSelectionState()

        rebuildUiStateJob?.cancel()
        if (chaptersSnapshot.size > OFF_MAIN_UI_BUILD_THRESHOLD && uiState != null) {
            rebuildUiStateJob =
                viewScope.launch(Dispatchers.Default) {
                    val built =
                        MangaDetailsUiMapper.buildWithSnapshot(
                            context = context,
                            presenter = presenter,
                            accentArgb = accentArgb,
                            selectedChapterIds = emptySet(),
                            query = querySnapshot,
                            descriptionExpanded = descriptionExpandedSnapshot,
                            isRefreshing = refreshingSnapshot,
                            errorMessage = errorMessageSnapshot,
                            scrollOffsetPx = scrollOffsetSnapshot,
                            collapsedProgress = collapsedProgressSnapshot,
                            canSearchLocal = canSearchLocalSnapshot,
                            clipboardHasImage = clipboardHasImageSnapshot,
                            chaptersSnapshot = chaptersSnapshot,
                            missingChaptersSnapshot = missingSnapshot,
                        )
                    withContext(Dispatchers.Main) {
                        uiState = built
                    }
                }
        } else {
            rebuildUiStateJob = null
            uiState =
                MangaDetailsUiMapper.buildWithSnapshot(
                    context = context,
                    presenter = presenter,
                    accentArgb = accentArgb,
                    selectedChapterIds = emptySet(),
                    query = querySnapshot,
                    descriptionExpanded = descriptionExpandedSnapshot,
                    isRefreshing = refreshingSnapshot,
                    errorMessage = errorMessageSnapshot,
                    scrollOffsetPx = scrollOffsetSnapshot,
                    collapsedProgress = collapsedProgressSnapshot,
                    canSearchLocal = canSearchLocalSnapshot,
                    clipboardHasImage = clipboardHasImageSnapshot,
                    chaptersSnapshot = chaptersSnapshot,
                    missingChaptersSnapshot = missingSnapshot,
                )
        }
    }

    private fun openDescriptionLink(url: String) {
        val context = view?.context ?: return
        val sanitized = DescriptionMarkdownParser.sanitizeUrl(url) ?: return
        if (sanitized.startsWith("http://", ignoreCase = true) || sanitized.startsWith("https://", ignoreCase = true)) {
            context.openInBrowser(sanitized)
        } else {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, sanitized.toUri()))
            } catch (e: Exception) {
                context.toast(e.message)
            }
        }
    }

    private fun openRelatedManga(url: String) {
        val sManga = presenter.findRelatedSourceManga(url) ?: return
        viewScope.launchUI {
            val localManga = presenter.openRelatedManga(sManga)
            router.pushController(
                MangaDetailsController(localManga, fromCatalogue = true).withFadeTransaction(),
            )
        }
    }

    private fun ensureVisibleChapterCache() {
        val sourceChapters = presenter.chapters
        if (cachedVisibleSourceChapters === sourceChapters && cachedVisibleQuery == query) return
        val visible = MangaDetailsUiMapper.visibleChapters(sourceChapters, query)
        val ids = ArrayList<Long>(visible.size)
        val idSet = HashSet<Long>(visible.size * 4 / 3 + 1)
        for (item in visible) {
            val id = item.id ?: continue
            ids.add(id)
            idSet.add(id)
        }
        cachedVisibleSourceChapters = sourceChapters
        cachedVisibleQuery = query
        cachedVisibleChapters = visible
        cachedVisibleIds = ids
        cachedVisibleIdSet = idSet
    }

    private fun visibleChapterItems(): List<ChapterItem> {
        ensureVisibleChapterCache()
        return cachedVisibleChapters
    }

    private fun visibleChapterIds(): List<Long> {
        ensureVisibleChapterCache()
        return cachedVisibleIds
    }

    private fun visibleChapterIdSet(): Set<Long> {
        ensureVisibleChapterCache()
        return cachedVisibleIdSet
    }

    private fun selectedChapterIds(): Set<Long> =
        if (rangeMode != null) {
            startingRangeChapterPos?.let { visibleChapterItems().getOrNull(it)?.id }?.let(::setOf).orEmpty()
        } else {
            chapterSelection.selectedIds
        }

    private fun selectedVisibleChapters(preserveOrder: Boolean = true): List<ChapterItem> {
        val selectedIds = chapterSelection.selectedIds
        if (selectedIds.isEmpty()) return emptyList()
        if (!preserveOrder && query.isBlank() && selectedIds.size <= 32) {
            return selectedIds.mapNotNull { presenter.chapterById(it) }
        }
        return visibleChapterItems().filter { it.id != null && it.id in selectedIds }
    }

    private fun chapterItemById(id: Long): ChapterItem? = presenter.chapterById(id)

    private fun chapterItemAtCompatPosition(position: Int): ChapterItem? =
        visibleChapterItems().getOrNull(position - 1)
            ?: presenter.chapters.getOrNull(position - 1)
            ?: visibleChapterItems().getOrNull(position)

    private fun onListScrolled(
        offsetPx: Float,
        progress: Float,
        isColored: Boolean,
    ) {
        scrollOffsetPx = offsetPx
        collapsedProgress = progress
        applyShellImmersiveState(progress)
        updateToolbarTitleAlpha(progress)
    }

    private fun onChapterClick(chapter: ChapterUiState) {
        val item = chapterItemById(chapter.id) ?: return
        if (rangeMode != null) {
            handleChapterClickInActionMode(item)
            return
        }
        if (chapterSelection.isNotEmpty) {
            toggleChapterSelection(item, fromLongPress = false)
            return
        }
        if (item.chapter.isRestricted()) {
            showLockedChapterSnackbar(item)
            return
        }
        openChapter(item.chapter)
    }

    private fun showLockedChapterSnackbar(item: ChapterItem) {
        val context = view?.context ?: return
        val now = Clock.System.now()
        val message =
            when (val access = item.chapter.contentAccess) {
                is SChapter.ContentAccess.Scheduled ->
                    if (access.unlockAt > now) {
                        context.getString(
                            R.string.chapter_scheduled_snackbar,
                            formatScheduledUnlock(context, access.unlockAt, now),
                        )
                    } else {
                        openChapter(item.chapter)
                        return
                    }
                else -> context.getString(R.string.chapter_locked_snackbar)
            }
        val canOpenInWebView = presenter.source is HttpSource && !presenter.manga.isLocal()
        val actionLabel = if (canOpenInWebView) context.getString(R.string.open_in_webview) else null
        snack?.dismiss()
        val hostState = mainShellState?.snackbarHostState
        if (hostState != null) {
            hostState.currentSnackbarData?.dismiss()
            viewScope.launchUI {
                val result =
                    hostState.showSnackbar(
                        message = message,
                        actionLabel = actionLabel,
                        duration = SnackbarDuration.Long,
                    )
                if (result == SnackbarResult.ActionPerformed && canOpenInWebView) {
                    openChapterInWebView(item)
                }
            }
            return
        }
        snack =
            view?.snack(message, Snackbar.LENGTH_LONG) {
                if (canOpenInWebView) {
                    setAction(R.string.open_in_webview) {
                        openChapterInWebView(item)
                    }
                }
            }
    }

    private fun onChapterSwipeAction(
        chapter: ChapterUiState,
        action: ChapterSwipeAction,
    ) {
        val item = chapterItemById(chapter.id) ?: return
        if (actionMode != null) return
        when (action) {
            ChapterSwipeAction.ToggleRead -> toggleReadChapter(item)
            ChapterSwipeAction.ToggleBookmark -> bookmarkChapter(item)
            ChapterSwipeAction.Download -> downloadChapter(item)
            ChapterSwipeAction.Disabled -> Unit
        }
    }

    private fun onChapterDownloadClick(chapter: ChapterUiState) {
        val item = chapterItemById(chapter.id) ?: return
        if (rangeMode != null) {
            handleChapterClickInActionMode(item)
            return
        }
        if (chapterSelection.isNotEmpty) {
            toggleChapterSelection(item, fromLongPress = false)
            return
        }
        if (item.chapter.isRestricted()) return
        when (item.status) {
            Download.State.NOT_DOWNLOADED, Download.State.ERROR -> downloadChapter(item)
            else -> Unit
        }
    }

    private fun onChapterDownloadMenuAction(
        chapter: ChapterUiState,
        action: ChapterDownloadMenuAction,
    ) {
        val item = chapterItemById(chapter.id) ?: return
        when (action) {
            ChapterDownloadMenuAction.START_NOW -> presenter.startDownloadingNow(item.chapter)
            ChapterDownloadMenuAction.DELETE,
            ChapterDownloadMenuAction.CANCEL,
            -> presenter.deleteChapter(item)
        }
    }

    private fun showPendingDownloadPopup(item: ChapterItem) {
        if (!isBindingInitialized) return
        val anchor = binding.composeView
        val popup = PopupMenu(anchor.context, anchor)
        popup.menu.add(anchor.context.getString(R.string.finding_downloads)).isEnabled = false
        chapterPopupMenu = (visibleChapterItems().indexOfFirst { it.id == item.id }) to popup
        popup.show()
    }

    private fun showDownloadPopup(item: ChapterItem) {
        if (!isBindingInitialized) return
        val anchor = binding.composeView
        val popup = PopupMenu(anchor.context, anchor)
        popup.menuInflater.inflate(R.menu.chapter_download, popup.menu)
        popup.menu.findItem(R.id.action_start)?.isVisible = item.status == Download.State.QUEUE
        if (item.status != Download.State.DOWNLOADED) {
            popup.menu.findItem(R.id.action_delete)?.title =
                anchor.context.getString(R.string.cancel)
        }
        popup.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_delete -> presenter.deleteChapter(item)
                R.id.action_start -> presenter.startDownloadingNow(item.chapter)
            }
            true
        }
        chapterPopupMenu = (visibleChapterItems().indexOfFirst { it.id == item.id }) to popup
        popup.show()
    }

    private fun handleChapterClickInActionMode(item: ChapterItem) {
        val visible = visibleChapterItems()
        val position = visible.indexOfFirst { it.id == item.id }
        if (position == -1) return
        if (startingRangeChapterPos == null) {
            startingRangeChapterPos = position
            actionMode?.invalidate()
            syncSelectionState()
            return
        }
        val mode = rangeMode ?: return
        val startingPosition = startingRangeChapterPos ?: return
        val rangeStart = minOf(startingPosition, position)
        val rangeEnd = maxOf(startingPosition, position)
        val chapterList = (rangeStart..rangeEnd).mapNotNull { visible.getOrNull(it) }
        when (mode) {
            RangeMode.Download -> downloadChapters(chapterList)
            RangeMode.RemoveDownload ->
                massDeleteChapters(
                    chapterList.filter { it.status != Download.State.NOT_DOWNLOADED },
                    false,
                )
            RangeMode.Read -> markAsRead(chapterList)
            RangeMode.Unread -> markAsUnread(chapterList)
        }
        presenter.fetchChapters(false)
        startingRangeChapterPos = null
        rangeMode = null
        destroyActionModeIfNeeded()
        rebuildUiState()
    }

    private fun onChapterLongClick(chapter: ChapterUiState) {
        val item = chapterItemById(chapter.id) ?: return
        if (rangeMode != null) {
            handleChapterClickInActionMode(item)
            return
        }
        toggleChapterSelection(item, fromLongPress = true)
    }

    private fun toggleChapterSelection(
        item: ChapterItem,
        fromLongPress: Boolean,
    ) {
        val chapterId = item.id ?: return
        val orderedIds = visibleChapterIds()
        val orderedIdSet = visibleChapterIdSet()
        chapterSelection =
            SelectionRangeHelper.toggle(
                current = chapterSelection,
                orderedIds = orderedIds,
                targetId = chapterId,
                fromLongPress = fromLongPress,
            )
        if (chapterSelection.selectedIds.none { it in orderedIdSet }) {
            destroyActionModeIfNeeded()
        } else {
            createActionModeIfNeeded()
            actionMode?.invalidate()
            syncSelectionState()
        }
    }

    private fun buildChapterBulkActions(): List<BulkActionItem> {
        val selected = selectedVisibleChapters(preserveOrder = false)
        if (selected.isEmpty()) return emptyList()
        val isLocal = presenter.manga.isLocal()
        return buildList {
            if (selected.any { !it.bookmark }) {
                add(BulkActionItem(ACTION_BOOKMARK, R.drawable.ic_bookmark_24dp, R.string.action_bookmark))
            }
            if (selected.any { it.bookmark }) {
                add(BulkActionItem(ACTION_UNBOOKMARK, R.drawable.ic_bookmark_off_24dp, R.string.action_remove_bookmark))
            }
            if (selected.any { !it.read }) {
                add(BulkActionItem(ACTION_MARK_READ, R.drawable.ic_read_24dp, R.string.mark_as_read))
            }
            if (selected.any { it.read }) {
                add(BulkActionItem(ACTION_MARK_UNREAD, R.drawable.ic_eye_off_24dp, R.string.mark_as_unread))
            }
            if (selected.size == 1) {
                add(
                    BulkActionItem(
                        ACTION_MARK_PREVIOUS_READ,
                        if (presenter.sortDescending()) R.drawable.ic_eye_down_24dp else R.drawable.ic_eye_up_24dp,
                        R.string.mark_previous_as_read,
                    ),
                )
            }
            if (!isLocal && selected.any { !it.chapter.isRestricted() && (it.status == Download.State.NOT_DOWNLOADED || it.status == Download.State.ERROR) }) {
                add(BulkActionItem(ACTION_DOWNLOAD, R.drawable.ic_file_download_24dp, R.string.download))
            }
            if (!isLocal && selected.any { it.status != Download.State.NOT_DOWNLOADED && it.status != Download.State.ERROR }) {
                add(BulkActionItem(ACTION_DELETE, R.drawable.ic_delete_24dp, R.string.delete, isDestructive = true))
            }
        }
    }

    private fun onChapterBulkActionClick(actionId: String) {
        val selected = selectedVisibleChapters()
        if (selected.isEmpty()) {
            destroyActionModeIfNeeded()
            return
        }
        when (actionId) {
            ACTION_BOOKMARK -> {
                bookmarkChapters(selected, true)
                destroyActionModeIfNeeded()
            }
            ACTION_UNBOOKMARK -> {
                bookmarkChapters(selected, false)
                destroyActionModeIfNeeded()
            }
            ACTION_MARK_READ -> {
                markAsRead(selected)
                destroyActionModeIfNeeded()
            }
            ACTION_MARK_UNREAD -> {
                markAsUnread(selected)
                destroyActionModeIfNeeded()
            }
            ACTION_MARK_PREVIOUS_READ -> {
                val target = selected.singleOrNull() ?: return
                markPreviousAs(target, true)
                destroyActionModeIfNeeded()
            }
            ACTION_DOWNLOAD -> {
                downloadChapters(
                    selected.filter {
                        !it.chapter.isRestricted() &&
                            (it.status == Download.State.NOT_DOWNLOADED || it.status == Download.State.ERROR)
                    },
                )
                destroyActionModeIfNeeded()
            }
            ACTION_DELETE -> {
                val toDelete =
                    selected.filter { it.status != Download.State.NOT_DOWNLOADED && it.status != Download.State.ERROR }
                if (toDelete.isEmpty()) return
                massDeleteChapters(toDelete, false)
            }
        }
    }

    fun dismissPopup(position: Int) {
        chapterPopupMenu?.second?.dismiss()
        chapterPopupMenu = null
    }

    private fun markPreviousAs(
        chapter: ChapterItem,
        read: Boolean,
    ) {
        val chapters = if (presenter.sortDescending()) presenter.chapters.reversed() else presenter.chapters
        val chapterPos = chapters.indexOf(chapter)
        if (chapterPos != -1) {
            if (read) {
                markAsRead(chapters.take(chapterPos))
            } else {
                markAsUnread(chapters.take(chapterPos))
            }
        }
    }

    fun bookmarkChapter(position: Int) {
        val item = chapterItemAtCompatPosition(position) ?: return
        bookmarkChapter(item)
    }

    fun bookmarkChapter(item: ChapterItem) {
        val bookmarked = item.bookmark
        bookmarkChapters(listOf(item), !bookmarked)
        snack?.dismiss()
        snack =
            view?.snack(
                if (bookmarked) {
                    R.string.removed_bookmark
                } else {
                    R.string.bookmarked
                },
                Snackbar.LENGTH_INDEFINITE,
            ) {
                setAction(R.string.undo) {
                    bookmarkChapters(listOf(item), bookmarked)
                }
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    fun toggleReadChapter(position: Int) {
        val item = chapterItemAtCompatPosition(position) ?: return
        toggleReadChapter(item)
    }

    fun toggleReadChapter(item: ChapterItem) {
        val preferences = presenter.preferences
        val chapter = item.chapter
        val lastRead = chapter.last_page_read
        val pagesLeft = chapter.pages_left
        val read = item.chapter.read
        presenter.markChaptersRead(listOf(item), !read, false)
        snack?.dismiss()
        snack =
            view?.snack(
                if (read) {
                    R.string.marked_as_unread
                } else {
                    R.string.marked_as_read
                },
                Snackbar.LENGTH_INDEFINITE,
            ) {
                var undoing = false
                setAction(R.string.undo) {
                    presenter.markChaptersRead(listOf(item), read, true, lastRead, pagesLeft)
                    undoing = true
                }
                addCallback(
                    object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                        override fun onDismissed(
                            transientBottomBar: Snackbar?,
                            event: Int,
                        ) {
                            super.onDismissed(transientBottomBar, event)
                            if (!undoing && !read) {
                                if (preferences.removeAfterMarkedAsRead()) {
                                    presenter.deleteChapters(listOf(item))
                                }
                                presenter.onChaptersMarkedReadForTracking(listOf(item))
                            }
                        }
                    },
                )
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    fun showTrackUpdatePrompt(chapter: Chapter) {
        val hostView = view ?: return
        val chapterLabel =
            if (chapter.chapter_number % 1f == 0f) {
                chapter.chapter_number.toInt().toString()
            } else {
                chapter.chapter_number.toString()
            }
        snack?.dismiss()
        snack =
            hostView.snack(
                hostView.context.getString(R.string.confirm_tracker_update, chapterLabel),
                Snackbar.LENGTH_LONG,
            ) {
                setAction(R.string.update) {
                    updateTrackChapterMarkedAsRead(
                        presenter.db,
                        presenter.preferences,
                        chapter,
                        manga?.id,
                        delay = 0,
                        force = true,
                    ) {
                        presenter.fetchTracks()
                    }
                }
            }
        (activity as? MainActivity)?.setUndoSnackBar(snack)
    }

    private fun bookmarkChapters(
        chapters: List<ChapterItem>,
        bookmarked: Boolean,
    ) {
        presenter.bookmarkChapters(chapters, bookmarked)
    }

    private fun markAsRead(chapters: List<ChapterItem>) {
        presenter.markChaptersRead(chapters, true)
    }

    private fun markAsUnread(chapters: List<ChapterItem>) {
        presenter.markChaptersRead(chapters, false)
    }

    private fun openChapter(chapter: Chapter) {
        (activity as? AppCompatActivity)?.apply {
            startActivity(ReaderActivity.newIntent(this, presenter.manga, chapter))
        }
    }

    override fun onCreateOptionsMenu(
        menu: Menu,
        inflater: MenuInflater,
    ) {
        if (manga == null) return
        inflater.inflate(R.menu.manga_details, menu)
        colorToolbar(listState.canScrollBackward)
        updateMenuVisibility(menu)
        view?.context?.let { context ->
            menu.findItem(R.id.action_migrate)?.title =
                context.getString(
                    R.string.migrate_,
                    presenter.manga.seriesType(context),
                )
        }
        menu.findItem(R.id.download_next)?.title =
            view?.resources?.getQuantityString(R.plurals.next_unread_chapters, 1, 1)
        menu.findItem(R.id.download_next_5)?.title =
            view?.resources?.getQuantityString(R.plurals.next_unread_chapters, 5, 5)
        menu.findItem(R.id.download_next_10)?.title =
            view?.resources?.getQuantityString(R.plurals.next_unread_chapters, 10, 10)
        menu.findItem(R.id.download_next_25)?.title =
            view?.resources?.getQuantityString(R.plurals.next_unread_chapters, 25, 25)

        val searchItem = menu.findItem(R.id.action_search)
        val searchView = searchItem?.actionView as? SearchView
        if (searchItem != null && searchView != null) {
            searchView.queryHint = resources?.getString(R.string.search_chapters)
            if (query.isNotEmpty() && (!searchItem.isActionViewExpanded || searchView.query != query)) {
                searchItem.expandActionView()
                setSearchViewListener(searchView)
                searchView.setQuery(query, true)
                searchView.clearFocus()
            } else {
                setSearchViewListener(searchView)
            }

            searchItem.fixExpand(onExpand = { invalidateMenuOnExpand() })
        }
    }

    private fun setSearchViewListener(searchView: SearchView?) {
        setOnQueryTextChangeListener(searchView) {
            query = it ?: ""
            rebuildUiState()
            true
        }
    }

    private fun updateMenuVisibility(menu: Menu?) {
        menu ?: return
        val editItem = menu.findItem(R.id.action_edit)
        editItem?.isVisible = presenter.manga.favorite && !presenter.isLockedFromSearch
        menu.findItem(R.id.action_edit_notes)?.isVisible =
            presenter.manga.id != null &&
            !presenter.isLockedFromSearch
        menu.findItem(R.id.action_download)?.isVisible = !presenter.isLockedFromSearch &&
            !presenter.manga.isLocal()
        menu.findItem(R.id.action_mark_all_as_read)?.isVisible =
            presenter.getNextUnreadChapter() != null &&
            !presenter.isLockedFromSearch
        menu.findItem(R.id.action_mark_all_as_unread)?.isVisible =
            presenter.anyRead() &&
            !presenter.isLockedFromSearch
        menu.findItem(R.id.action_remove_downloads)?.isVisible =
            presenter.hasDownloads() &&
            !presenter.isLockedFromSearch &&
            !presenter.manga.isLocal()
        menu.findItem(R.id.download_bookmarked)?.isVisible =
            presenter.hasBookmark() &&
            !presenter.isLockedFromSearch
        menu.findItem(R.id.remove_non_bookmarked)?.isVisible =
            presenter.hasBookmark() &&
            !presenter.isLockedFromSearch
        menu.findItem(R.id.action_migrate)?.isVisible = !presenter.isLockedFromSearch &&
            !presenter.manga.isLocal() &&
            presenter.manga.favorite
        menu.findItem(R.id.action_export_series)?.isVisible = !presenter.isLockedFromSearch
        (activity as? MainActivity)?.requestShellSync()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (manga == null) return super.onOptionsItemSelected(item)
        when (item.itemId) {
            R.id.action_edit -> openEditMangaDialog()
            R.id.action_edit_notes -> openMangaNotesDialog()
            R.id.action_open_in_web_view -> openInWebView()
            R.id.action_refresh_tracking -> presenter.refreshTracking(true)
            R.id.action_migrate ->
                if (!isNotOnline()) {
                    val mangaId = manga?.id ?: return true
                    PreMigrationController.navigateToMigration(
                        presenter.preferences.skipPreMigration().get(),
                        router,
                        listOf(mangaId),
                    )
                }
            R.id.action_export_series -> showExportSeriesDialog()
            R.id.action_mark_all_as_read -> {
                activity
                    ?.materialAlertDialog()
                    ?.setMessage(R.string.mark_all_chapters_as_read)
                    ?.setPositiveButton(R.string.mark_as_read) { _, _ ->
                        markAsRead(presenter.chapters)
                    }?.setNegativeButton(android.R.string.cancel, null)
                    ?.show()
            }
            R.id.remove_all, R.id.remove_read, R.id.remove_non_bookmarked, R.id.remove_custom -> massDeleteChapters(item.itemId)
            R.id.action_mark_all_as_unread -> {
                activity
                    ?.materialAlertDialog()
                    ?.setMessage(R.string.mark_all_chapters_as_unread)
                    ?.setPositiveButton(R.string.mark_as_unread) { _, _ ->
                        markAsUnread(presenter.chapters)
                    }?.setNegativeButton(android.R.string.cancel, null)
                    ?.show()
            }
            R.id.download_next,
            R.id.download_next_5,
            R.id.download_next_10,
            R.id.download_next_25,
            R.id.download_bookmarked,
            R.id.download_custom,
            R.id.download_unread,
            R.id.download_all,
            ->
                downloadChapters(
                    item.itemId,
                )
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun showExportSeriesDialog() {
        val act = activity ?: return
        val currentManga = manga ?: return
        val mangaId = currentManga.id ?: return
        val isLocal = currentManga.isLocal()
        val formats =
            buildList {
                if (!isLocal) {
                    add(app.akaread.data.export.SeriesExportFormat.LOCAL_SOURCE to act.getString(R.string.storage_export_format_local))
                }
                add(app.akaread.data.export.SeriesExportFormat.FLAT_CBZ to act.getString(R.string.storage_export_format_cbz))
                add(app.akaread.data.export.SeriesExportFormat.FXL_EPUB to act.getString(R.string.storage_export_format_epub))
            }
        act.materialAlertDialog()
            .setTitle(R.string.storage_export_series)
            .setItems(formats.map { it.second }.toTypedArray()) { _, idx ->
                val chosenFormat = formats[idx].first
                if (chosenFormat == app.akaread.data.export.SeriesExportFormat.FXL_EPUB) {
                    showEpubPresetDialog(mangaId)
                } else {
                    app.akaread.data.export.SeriesExportJob.enqueue(
                        context = act,
                        mangaId = mangaId,
                        format = chosenFormat,
                    )
                    act.toast(R.string.storage_export_started)
                }
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showEpubPresetDialog(mangaId: Long) {
        val act = activity ?: return
        val presets = app.akaread.data.export.EreaderExportPreset.entries
        val defaultIdx =
            presets
                .indexOf(app.akaread.data.export.EreaderExportPreset.fromId(presenter.preferences.ereaderExportPreset().get()))
                .coerceAtLeast(0)
        var selectedIdx = defaultIdx
        act.materialAlertDialog()
            .setTitle(R.string.storage_export_preset_label)
            .setSingleChoiceItems(presets.map { it.displayName }.toTypedArray(), defaultIdx) { _, which ->
                selectedIdx = which
            }.setPositiveButton(android.R.string.ok) { _, _ ->
                val preset = presets[selectedIdx]
                presenter.preferences.ereaderExportPreset().set(preset.id)
                app.akaread.data.export.SeriesExportJob.enqueue(
                    context = act,
                    mangaId = mangaId,
                    format = app.akaread.data.export.SeriesExportFormat.FXL_EPUB,
                    preset = preset,
                    rightToLeft = true,
                )
                act.toast(R.string.storage_export_started)
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun saveCover() {
        if (presenter.saveCover()) {
            activity?.toast(R.string.cover_saved)
        } else {
            activity?.toast(R.string.error_saving_cover)
        }
    }

    fun shareCover() {
        val hostActivity = activity ?: return
        val cover = presenter.shareCover()
        if (cover != null) {
            val stream = cover.getUriCompat(hostActivity)
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    putExtra(Intent.EXTRA_STREAM, stream)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                    clipData = ClipData.newRawUri(null, stream)
                    type = "image/*"
                }
            startActivity(Intent.createChooser(intent, hostActivity.getString(R.string.share)))
        } else {
            hostActivity.toast(R.string.error_sharing_cover)
        }
    }

    override fun prepareToShareManga() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            presenter.shareManga()
        } else {
            shareManga()
        }
    }

    fun shareManga(cover: File? = null) {
        val context = view?.context ?: return

        val source = presenter.source as? HttpSource ?: return
        val stream = cover?.getUriCompat(context)
        try {
            val url = source.getMangaUrl(presenter.manga)
            val intent =
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/*"
                    putExtra(Intent.EXTRA_TEXT, url)
                    putExtra(Intent.EXTRA_TITLE, presenter.manga.title)
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    if (stream != null) {
                        clipData = ClipData.newRawUri(null, stream)
                    }
                }
            startActivity(
                Intent.createChooser(intent, context.getString(R.string.share)).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && stream != null) {
                        val shareCoverIntent =
                            Intent(Intent.ACTION_SEND).apply {
                                putExtra(Intent.EXTRA_STREAM, stream)
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                                clipData = ClipData.newRawUri(null, stream)
                                type = "image/*"
                            }
                        val pendingIntent =
                            PendingIntent.getActivity(
                                context,
                                manga?.id?.hashCode() ?: 0,
                                Intent.createChooser(shareCoverIntent, context.getString(R.string.share)),
                                PendingIntent.FLAG_IMMUTABLE,
                                activityOptionsBackgroundOptions(false)?.toBundle(),
                            )
                        val action =
                            ChooserAction
                                .Builder(
                                    Icon.createWithResource(context, R.drawable.ic_photo_24dp),
                                    context.getString(R.string.share_cover),
                                    pendingIntent,
                                ).build()
                        putExtra(Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS, arrayOf(action))
                    }
                },
            )
        } catch (e: Exception) {
            context.toast(e.message)
        }
    }

    override fun openInWebView() {
        if (isNotOnline()) return
        val source = presenter.source as? HttpSource ?: return
        val url =
            try {
                source.getMangaUrl(presenter.manga)
            } catch (_: Exception) {
                return
            }

        val activity = activity ?: return
        val intent =
            WebViewActivity.newIntent(
                activity.applicationContext,
                url,
                source.id,
                presenter.manga
                    .title,
            )
        startActivity(intent)
    }

    private fun openSeriesDiscussions() {
        val currentActivity = activity as? androidx.activity.ComponentActivity ?: return
        if (!presenter.preferences.showChapterDiscussions().get()) return
        val series = presenter.manga
        val mangaDexMangaUuid =
            app.akaread.data.community.ChapterDiscussionService.extractMangaDexMangaUuid(
                mangaUrl = series.url,
                externalLinks = series.externalLinks.map { it.label to it.url },
            )
        val sheet =
            app.akaread.presentation.community.DiscussionBottomSheetDialog(
                activity = currentActivity,
                title = currentActivity.getString(R.string.series_discussions),
                subtitle = series.title,
                onLinkClick = { link ->
                    activity?.openInBrowser(link.url)
                },
            )
        sheet.show()
        val fetchJob =
            viewScope.launch {
                val tracks =
                    withContext(Dispatchers.IO) {
                        series.id?.let { AppGraph.get().trackRepository.getBySeriesId(it) }.orEmpty()
                    }
                val anilistMediaId = tracks.firstOrNull { it.syncId == app.akaread.data.track.TrackManager.ANILIST }?.remoteId
                val malMediaId = tracks.firstOrNull { it.syncId == app.akaread.data.track.TrackManager.MYANIMELIST }?.remoteId
                val request =
                    app.akaread.data.community.SeriesDiscussionRequest(
                        seriesTitle = series.title,
                        anilistMediaId = anilistMediaId,
                        malMediaId = malMediaId,
                        mangaDexMangaUuid = mangaDexMangaUuid,
                    )
                val links =
                    withContext(Dispatchers.IO) {
                        AppGraph.get().chapterDiscussionService.fetchSeriesDiscussions(request, enabled = true)
                    }
                val activeActivity = activity ?: return@launch
                if (activeActivity.isFinishing || activeActivity.isDestroyed || !sheet.isShowing) return@launch
                sheet.updateResults(links)
            }
        sheet.setOnDismissListener { fetchJob.cancel() }
    }

    private fun copyMangaUrl() {
        val source = presenter.source as? HttpSource ?: return
        val url =
            runCatching { source.getMangaUrl(presenter.manga) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return
        copyContentToClipboard(url, R.string.link, useToast = true)
    }

    fun openChapterInWebView(item: ChapterItem) {
        if (isNotOnline()) return
        val source = presenter.source as? HttpSource ?: return
        val url = presenter.getChapterUrl(item.chapter) ?: return

        val activity = activity ?: return
        val intent =
            WebViewActivity.newIntent(
                activity.applicationContext,
                url,
                source.id,
                presenter.manga
                    .title,
            )
        startActivity(intent)
    }

    private fun massDeleteChapters(choice: Int) {
        val chaptersToDelete =
            when (choice) {
                R.id.remove_all -> presenter.allChapters
                R.id.remove_non_bookmarked -> presenter.allChapters.filter { !it.bookmark }
                R.id.remove_read -> presenter.allChapters.filter { it.read }
                R.id.remove_custom -> {
                    rangeMode = RangeMode.RemoveDownload
                    createActionModeIfNeeded()
                    actionMode?.invalidate()
                    return
                }
                else -> emptyList()
            }.filter { it.isDownloaded }
        if (chaptersToDelete.isNotEmpty() || choice == R.id.remove_all) {
            massDeleteChapters(chaptersToDelete, choice == R.id.remove_all)
        } else {
            snack?.dismiss()
            snack = view?.snack(R.string.no_chapters_to_delete)
        }
    }

    private fun massDeleteChapters(
        chapters: List<ChapterItem>,
        isEverything: Boolean,
    ) {
        val context = view?.context ?: return
        context
            .materialAlertDialog()
            .setMessage(
                if (isEverything) {
                    context.getString(R.string.remove_all_downloads)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.remove_n_chapters,
                        chapters.size,
                        chapters.size,
                    )
                },
            ).setPositiveButton(R.string.remove) { _, _ ->
                presenter.deleteChapters(chapters, isEverything = isEverything)
                if (chapterSelection.isNotEmpty) {
                    destroyActionModeIfNeeded()
                }
            }.setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun updateToolbarTitleAlpha(alpha: Float? = null) {
        if (!isControllerVisible && alpha == null) return
        if (isTablet) return
        val toolbarTextView = activityBinding?.toolbar?.toolbarTitle ?: return
        val tbAlpha =
            when {
                alpha != null -> alpha
                listState.firstVisibleItemIndex > 0 -> 1f
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 -> 0f
                else ->
                    (listState.firstVisibleItemScrollOffset - 20.dpToPx)
                        .coerceIn(0, 255) / 255f
            }
        toolbarTextView.setTextColorAlpha((tbAlpha * 255).roundToInt())
    }

    private fun downloadChapters(choice: Int) {
        val chaptersToDownload =
            when (choice) {
                R.id.download_next -> presenter.getUnreadChaptersSorted().take(1)
                R.id.download_next_5 -> presenter.getUnreadChaptersSorted().take(5)
                R.id.download_next_10 -> presenter.getUnreadChaptersSorted().take(10)
                R.id.download_next_25 -> presenter.getUnreadChaptersSorted().take(25)
                R.id.download_bookmarked -> presenter.getBookmarkedChapters()
                R.id.download_custom -> {
                    rangeMode = RangeMode.Download
                    createActionModeIfNeeded()
                    actionMode?.invalidate()
                    return
                }
                R.id.download_unread -> {
                    val sorted = presenter.chapters.filterNot { it.chapter.isRestricted() }.sortedBy { it.chapter_number }
                    val unread = sorted.filter { !it.read }
                    val firstUnread = unread.firstOrNull()
                    if (firstUnread == null) {
                        sorted.takeLast(2)
                    } else {
                        (sorted.filter { abs(it.chapter_number - firstUnread.chapter_number) <= 2 } + unread).distinct()
                    }
                }
                R.id.download_all -> presenter.chapters.filterNot { it.chapter.isRestricted() }
                else -> emptyList()
            }.filterNot { it.chapter.isRestricted() }
        if (chaptersToDownload.isNotEmpty()) {
            downloadChapters(chaptersToDownload)
        }
    }

    private fun needsToBeUnlocked(): Boolean {
        if (presenter.isLockedFromSearch) {
            SecureActivityDelegate.promptLockIfNeeded(activity)
            return SecureActivityDelegate.shouldBeLocked()
        }
        return false
    }

    override fun themeColors(): MangaDetailsColors = themeColors

    override fun topCoverHeight(): Int = headerHeight

    override fun startDownloadNow(position: Int) {
        val chapter = chapterItemAtCompatPosition(position) ?: return
        presenter.startDownloadingNow(chapter.chapter)
    }

    override fun updateScroll() {
        updateToolbarTitleAlpha()
        val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        if (atTop) {
            applyShellImmersiveState(0f)
        }
    }

    private fun downloadChapters(chapters: List<ChapterItem>) {
        val accessible = chapters.filterNot { it.chapter.isRestricted() }
        if (accessible.isEmpty()) return
        val pendingCount = accessible.count { !it.isDownloaded }
        val hostActivity = activity
        if (hostActivity != null &&
            MassDownloadGuard.shouldWarn(
                chapterCount = pendingCount,
                confirmEnabled = presenter.preferences.confirmMassDownload().get(),
            )
        ) {
            hostActivity
                .materialAlertDialog()
                .setTitle(
                    hostActivity.resources.getQuantityString(
                        R.plurals.confirm_mass_download_title,
                        pendingCount,
                        pendingCount,
                    ),
                ).addCheckBoxPrompt(R.string.dont_ask_again)
                .setPositiveButton(R.string.download) { dialog, _ ->
                    if (dialog.isPromptChecked) {
                        presenter.preferences.confirmMassDownload().set(false)
                    }
                    enqueueChapters(accessible)
                }.setNegativeButton(android.R.string.cancel, null)
                .show()
            return
        }
        enqueueChapters(accessible)
    }

    private fun enqueueChapters(chapters: List<ChapterItem>) {
        val view = view ?: return
        (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
        presenter.downloadChapters(chapters)
        val text =
            view.context.getString(
                R.string.add_x_to_library,
                presenter.manga.seriesType(view.context).lowercase(Locale.ROOT),
            )
        if (!presenter.manga.favorite &&
            (
                snack == null ||
                    snack?.getText() != text
            )
        ) {
            snack =
                view.snack(text, Snackbar.LENGTH_INDEFINITE) {
                    setAction(R.string.add) {
                        if (!presenter.manga.favorite) {
                            toggleMangaFavorite()
                        }
                    }
                    addCallback(
                        object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                            override fun onDismissed(
                                transientBottomBar: Snackbar?,
                                event: Int,
                            ) {
                                super.onDismissed(transientBottomBar, event)
                                if (snack == transientBottomBar) snack = null
                            }
                        },
                    )
                }
            (activity as? MainActivity)?.setUndoSnackBar(snack)
        }
    }

    override fun startDownloadRange(position: Int) {
        val chapterItem = chapterItemAtCompatPosition(position) ?: return
        startDownloadRange(chapterItem)
    }

    private fun startDownloadRange(chapterItem: ChapterItem) {
        rangeMode =
            if (chapterItem.status in listOf(Download.State.NOT_DOWNLOADED, Download.State.ERROR)) {
                RangeMode.Download
            } else {
                RangeMode.RemoveDownload
            }
        createActionModeIfNeeded()
        actionMode?.invalidate()
        handleChapterClickInActionMode(chapterItem)
    }

    private fun startReadRange(
        position: Int,
        mode: RangeMode,
    ) {
        rangeMode = mode
        createActionModeIfNeeded()
        actionMode?.invalidate()
        val item = visibleChapterItems().getOrNull(position) ?: return
        handleChapterClickInActionMode(item)
    }

    override fun readNextChapter(readingButton: View) {
        if (activity is SearchActivity && presenter.isLockedFromSearch) {
            SecureActivityDelegate.promptLockIfNeeded(activity)
            return
        }
        val item = presenter.getNextUnreadChapter()
        if (item != null) {
            openChapter(item.chapter)
        } else if (snack == null ||
            snack?.getText() != view?.context?.getString(R.string.next_chapter_not_found)
        ) {
            snack =
                view?.snack(R.string.next_chapter_not_found, Snackbar.LENGTH_LONG) {
                    addCallback(
                        object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                            override fun onDismissed(
                                transientBottomBar: Snackbar?,
                                event: Int,
                            ) {
                                super.onDismissed(transientBottomBar, event)
                                if (snack == transientBottomBar) snack = null
                            }
                        },
                    )
                }
        }
    }

    override fun downloadChapter(position: Int) {
        val chapter = chapterItemAtCompatPosition(position) ?: return
        downloadChapter(chapter)
    }

    private fun downloadChapter(chapter: ChapterItem) {
        val view = view ?: return
        if (actionMode != null) {
            handleChapterClickInActionMode(chapter)
            return
        }
        if (chapter.status != Download.State.NOT_DOWNLOADED && chapter.status != Download.State.ERROR) {
            presenter.deleteChapter(chapter)
        } else {
            if (chapter.chapter.isRestricted()) return
            if (chapter.status == Download.State.ERROR) {
                (activity as? MainActivity)?.showNotificationPermissionPrompt(true)
                DownloadJob.start(view.context)
            } else {
                downloadChapters(listOf(chapter))
            }
        }
    }

    fun localSearch(
        text: String,
        isTag: Boolean,
    ) {
        router.pushController(
            FilteredLibraryController(
                text,
                queryText = text.takeIf { !isTag },
                filterTags = arrayOf(text).takeIf { isTag } ?: emptyArray(),
            ).withFadeTransaction(),
        )
    }

    fun localSearch(tags: List<String>) {
        router.pushController(
            FilteredLibraryController(
                tags.joinToString(", "),
                filterTags = tags.toTypedArray(),
            ).withFadeTransaction(),
        )
    }

    fun sourceSearch(text: String) = sourceSearch(listOf(text))

    fun sourceSearch(tags: List<String>) {
        val catalogueSource = presenter.source as? CatalogueSource ?: return
        when (val previousController = previousController) {
            is BrowseSourceController -> {
                router.getOnBackPressedDispatcher()?.onBackPressed()
                previousController.searchGenres(tags)
            }
            else -> {
                val controller = BrowseSourceController(catalogueSource)
                router.pushController(controller.withFadeTransaction())
                controller.searchGenres(tags)
            }
        }
    }

    fun globalSearch(text: String) {
        if (isNotOnline()) return
        router.pushController(GlobalSearchController(text).withFadeTransaction())
    }

    override fun showFloatingActionMode(
        view: TextView,
        content: String?,
        isTag: Boolean,
    ) {
        finishFloatingActionMode()
        val previousController = previousController
        val hasDifferentAuthors =
            view.id == R.id.manga_author &&
                manga?.hasSameAuthorAndArtist == false &&
                manga?.author != null
        val isInSource =
            !isTag &&
                previousController !is LibraryController &&
                previousController !is RecentsController
        if (!hasDifferentAuthors && isInSource) {
            globalSearch(content ?: view.text.toString())
            return
        }
        val actionModeCallback =
            if (content != null) {
                FloatingMangaDetailsActionModeCallback(
                    content,
                    showCopy = view is Chip,
                    searchSource = isTag,
                )
            } else {
                FloatingMangaDetailsActionModeCallback(view, isTag = isTag)
            }
        if (hasDifferentAuthors) {
            actionModeCallback.authorText = manga?.author
            actionModeCallback.artistText = manga?.artist
            if (isInSource) {
                actionModeCallback.isGlobalSearch = true
            }
        }
        if (view is Chip) {
            view.isActivated = true
        }
        floatingActionMode =
            view.startActionMode(actionModeCallback, android.view.ActionMode.TYPE_FLOATING)
    }

    fun showFloatingActionModeForAllTags() {
        val tags = presenter.manga.genres
        if (tags.isEmpty()) return
        showTagPopup(tags.joinToString(", "), tags)
    }

    private fun showTagPopup(
        text: String,
        allTags: List<String>? = null,
    ) {
        if (!isBindingInitialized) return
        val anchor = binding.composeView
        val context = anchor.context
        val popup = PopupMenu(context, anchor)
        popup.menuInflater.inflate(R.menu.manga_details_tag, popup.menu)
        popup.menu.findItem(R.id.action_copy)?.isVisible = true
        val sourceItem = popup.menu.findItem(R.id.action_source_search)
        sourceItem?.isVisible = presenter.source is CatalogueSource
        sourceItem?.title = context.getString(R.string.search_, presenter.source.name)
        if (allTags != null) {
            sourceItem?.icon = presenter.source.icon()
        }
        val localItem = popup.menu.findItem(R.id.action_local_search)
        localItem?.isVisible = previousController !is FilteredLibraryController
        localItem?.title =
            context.getString(
                R.string.search_,
                context.getString(R.string.library).lowercase(Locale.getDefault()),
            )
        popup.menu.findItem(R.id.action_global_search)?.isVisible = allTags == null
        popup.menu.findItem(R.id.action_select_all_tags)?.isVisible = allTags == null
        popup.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_copy ->
                    copyContentToClipboard(allTags?.joinToString(", ") ?: text, null)
                R.id.action_local_search ->
                    if (allTags != null) {
                        localSearch(allTags)
                    } else {
                        localSearch(text, true)
                    }
                R.id.action_source_search ->
                    if (allTags != null) {
                        sourceSearch(allTags)
                    } else {
                        sourceSearch(text)
                    }
                R.id.action_global_search -> globalSearch(text)
                R.id.action_select_all_tags -> showFloatingActionModeForAllTags()
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    override fun customActionMode(view: TextView): android.view.ActionMode.Callback =
        FloatingMangaDetailsActionModeCallback(view, false, closeMode = false)

    override fun showChapterFilter() {
        ChaptersSortBottomSheet(this).show()
    }

    override fun favoriteManga(longPress: Boolean) {
        if (needsToBeUnlocked()) return
        if (shouldOpenCategoriesOnFavoritePress(presenter.manga.favorite, longPress)) {
            if (longPress) {
                blockFavoriteButtonDrag = true
            }
            showCategoriesSheet()
        } else {
            if (longPress) {
                blockFavoriteButtonDrag = true
            }
            toggleMangaFavorite()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun setFavButtonPopup(popupView: View) {
        if (presenter.isLockedFromSearch) {
            popupView.setOnTouchListener(null)
            return
        }
        val manga = presenter.manga
        if (!manga.favorite) {
            popupView.setOnTouchListener(null)
            return
        }
        val popup = makeFavPopup(popupView, presenter.getCategories())
        val dragToOpenListener = popup?.dragToOpenListener
        popupView.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                blockFavoriteButtonDrag = false
            }
            if (blockFavoriteButtonDrag) {
                false
            } else {
                dragToOpenListener?.onTouch(v, event) ?: false
            }
        }
    }

    private fun makeFavPopup(
        popupView: View,
        categories: List<Category>,
    ): PopupMenu? {
        val view = view ?: return null
        val popup = PopupMenu(view.context, popupView)
        popup.menu.add(0, 1, 0, R.string.remove_from_library)
        if (categories.isNotEmpty()) {
            popup.menu.add(0, 0, 1, R.string.edit_categories)
        }

        popup.setOnMenuItemClickListener { menuItem ->
            if (menuItem.itemId == 0) {
                showCategoriesSheet()
            } else {
                toggleMangaFavorite()
            }
            true
        }
        return popup
    }

    private fun showCategoriesSheet() {
        val activity = activity ?: return
        val adding = !presenter.manga.favorite
        presenter.manga.moveCategories(presenter.db, activity, adding) {
            refreshClipboardHasImage(activity)
            updateHeader()
            if (adding) {
                showAddedSnack()
            }
        }
    }

    private fun toggleMangaFavorite() {
        val view = view ?: return
        val activity = activity ?: return
        snack?.dismiss()
        snack =
            presenter.manga.addOrRemoveToFavorites(
                presenter.db,
                presenter.preferences,
                view,
                activity,
                presenter.sourceManager,
                this,
                onMangaAdded = { migrationInfo ->
                    refreshClipboardHasImage(activity)
                    if (migrationInfo == null) {
                        rebuildUiState()
                    } else {
                        presenter.fetchChapters(andTracking = true)
                    }
                    updateHeader()
                    showAddedSnack()
                },
                onMangaMoved = {
                    refreshClipboardHasImage(activity)
                    updateHeader()
                    presenter.fetchChapters(andTracking = true)
                },
                onMangaDeleted = { presenter.confirmDeletion() },
            )
        if (snack?.duration == Snackbar.LENGTH_INDEFINITE) {
            (activity as? MainActivity)?.setUndoSnackBar(snack)
        }
    }

    private fun showAddedSnack() {
        val view = view ?: return
        snack?.dismiss()
        snack = view.snack(view.context.getString(R.string.added_to_library))
    }

    override fun mangaPresenter(): MangaDetailsPresenter = presenter

    override fun copyContentToClipboard(
        content: String,
        label: Int,
        useToast: Boolean,
    ) {
        val view = view ?: return
        val contentType = if (label != 0) view.context.getString(label) else null
        copyContentToClipboard(content, contentType, useToast)
    }

    override fun copyContentToClipboard(
        content: String,
        label: String?,
        useToast: Boolean,
    ) {
        snack = copyToClipboard(content, label, useToast)
    }

    override fun showTrackingSheet() {
        if (needsToBeUnlocked()) return
        val hostActivity = activity ?: return
        trackingBottomSheet = TrackingBottomSheet(this, hostActivity)
        trackingBottomSheet?.show()
    }

    fun refreshTracking(trackings: List<TrackItem>) {
        trackingBottomSheet?.onNextTrackersUpdate(trackings)
        rebuildUiState()
    }

    fun onTrackSearchResults(results: List<TrackSearch>) {
        trackingBottomSheet?.onSearchResults(results)
    }

    fun refreshTracker() {
        rebuildUiState()
    }

    fun trackRefreshDone() {
        trackingBottomSheet?.onRefreshDone()
        rebuildUiState()
    }

    fun trackRefreshError(error: Exception) {
        Timber.e(error)
        trackingBottomSheet?.onRefreshError(error)
    }

    fun trackSearchError(error: Exception) {
        trackingBottomSheet?.onSearchResultsError(error)
    }

    private fun createActionModeIfNeeded() {
        if (actionMode == null) {
            actionMode = (activity as? AppCompatActivity)?.startSupportActionMode(this)
            val view = activity?.window?.currentFocus ?: return
            val imm =
                activity?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    ?: return
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    private fun destroyActionModeIfNeeded() {
        actionMode?.finish()
    }

    override fun onActionItemClicked(
        mode: ActionMode?,
        item: MenuItem?,
    ): Boolean {
        if (rangeMode != null) return false
        val orderedIds = visibleChapterIds()
        val orderedIdSet = visibleChapterIdSet()
        when (item?.itemId) {
            R.id.action_select_all -> {
                chapterSelection = SelectionRangeHelper.selectAll(orderedIds)
                actionMode?.invalidate()
                syncSelectionState()
            }
            R.id.action_select_inverse -> {
                chapterSelection = SelectionRangeHelper.invert(chapterSelection, orderedIds)
                if (chapterSelection.selectedIds.none { it in orderedIdSet }) {
                    destroyActionModeIfNeeded()
                } else {
                    actionMode?.invalidate()
                    syncSelectionState()
                }
            }
            else -> return false
        }
        return true
    }

    override fun onCreateActionMode(
        mode: ActionMode?,
        menu: Menu?,
    ): Boolean {
        if (mode != null && menu != null) {
            mode.menuInflater.inflate(R.menu.generic_selection, menu)
        }
        actionModeActive = true
        return true
    }

    override fun onPrepareActionMode(
        mode: ActionMode?,
        menu: Menu?,
    ): Boolean {
        val isMultiSelect = rangeMode == null
        menu?.findItem(R.id.action_select_all)?.isVisible = isMultiSelect
        menu?.findItem(R.id.action_select_inverse)?.isVisible = isMultiSelect
        mode?.title =
            if (isMultiSelect) {
                val visibleIdSet = visibleChapterIdSet()
                val count = chapterSelection.selectedIds.count { it in visibleIdSet }
                if (count == 0) {
                    destroyActionModeIfNeeded()
                    null
                } else {
                    view?.context?.getString(R.string.selected_, count)
                }
            } else {
                view?.context?.getString(
                    if (startingRangeChapterPos == null) {
                        R.string.select_starting_chapter
                    } else {
                        R.string.select_ending_chapter
                    },
                )
            }
        return false
    }

    override fun onDestroyActionMode(mode: ActionMode?) {
        actionMode = null
        actionModeActive = false
        setStatusBarAndToolbar()
        rangeMode = null
        startingRangeChapterPos = null
        chapterSelection = SelectionRangeHelper.clear()
        syncSelectionState()
    }

    fun changeCover() {
        if (manga?.favorite == true) {
            val intent = Intent(Intent.ACTION_GET_CONTENT)
            intent.type = "image/*"
            startActivityForResult(
                Intent.createChooser(
                    intent,
                    resources?.getString(R.string.select_cover_image),
                ),
                101,
            )
        } else {
            activity?.toast(R.string.must_be_in_library_to_edit)
        }
    }

    private fun openEditMangaDialog(): EditMangaDialog {
        val dialog =
            EditMangaDialog(
                this,
                presenter.manga,
            )
        editMangaDialog = dialog
        dialog.showDialog(router)
        return dialog
    }

    private fun openMangaNotesDialog() {
        presenter.manga.id ?: return
        MangaNotesDialog(this, presenter.manga).showDialog(router)
    }

    fun onNotesUpdated(notes: String) {
        presenter.manga.notes = notes
        rebuildUiState()
    }

    fun openEditMangaDialogAndPickCover() {
        openEditMangaDialog()
        changeCover()
    }

    fun openEditMangaDialogWithCover(uri: Uri) {
        val dialog = openEditMangaDialog()
        dialog.updateCover(uri)
    }

    override fun showCoverContextMenu(view: View) {
        finishFloatingActionMode()
        floatingActionMode =
            view.startActionMode(
                object : android.view.ActionMode.Callback {
                    override fun onCreateActionMode(
                        mode: android.view.ActionMode?,
                        menu: Menu?,
                    ): Boolean {
                        menu?.add(0, MENU_COPY_COVER, 0, android.R.string.copy)
                        if (manga?.favorite == true && view.context.clipboardHasImage()) {
                            menu?.add(0, MENU_PASTE_COVER, 1, android.R.string.paste)
                        }
                        return true
                    }

                    override fun onPrepareActionMode(
                        mode: android.view.ActionMode?,
                        menu: Menu?,
                    ): Boolean = false

                    override fun onActionItemClicked(
                        mode: android.view.ActionMode?,
                        item: MenuItem?,
                    ): Boolean {
                        when (item?.itemId) {
                            MENU_COPY_COVER -> copyCoverToClipboard()
                            MENU_PASTE_COVER -> pasteCoverFromClipboard()
                            else -> return false
                        }
                        mode?.finish()
                        return true
                    }

                    override fun onDestroyActionMode(mode: android.view.ActionMode?) {
                        floatingActionMode = null
                    }
                },
                android.view.ActionMode.TYPE_FLOATING,
            )
    }

    private fun copyCoverToClipboard() {
        val context = view?.context ?: return
        val cover = presenter.shareCover() ?: return
        val uri = cover.getUriCompat(context)
        context.clipboardManager.setPrimaryClip(ClipData.newUri(context.contentResolver, "Cover", uri))
        refreshClipboardHasImage(context)
    }

    private fun pasteCoverFromClipboard() {
        val context = view?.context ?: return
        val uri = context.getClipboardImageUri() ?: return
        openEditMangaDialogWithCover(uri)
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        if (requestCode == 101) {
            if (data == null || resultCode != Activity.RESULT_OK) return
            val activity = activity ?: return
            try {
                val uri = data.data ?: return
                if (editMangaDialog != null) {
                    editMangaDialog?.updateCover(uri)
                } else {
                    presenter.editCoverWithStream(uri)
                }
            } catch (error: IOException) {
                activity.toast(R.string.failed_to_update_cover)
                Timber.e(error)
            }
        }
    }

    override fun zoomImageFromThumb(thumbView: View) {
        fullCoverVisible = true
    }

    companion object {
        const val UPDATE_EXTRA = "update"
        const val SMART_SEARCH_CONFIG_EXTRA = "smartSearchConfig"
        private const val ACTION_BOOKMARK = "bookmark"
        private const val ACTION_UNBOOKMARK = "unbookmark"
        private const val ACTION_MARK_READ = "mark_read"
        private const val ACTION_MARK_UNREAD = "mark_unread"
        private const val ACTION_MARK_PREVIOUS_READ = "mark_previous_read"
        private const val ACTION_DOWNLOAD = "download"
        private const val ACTION_DELETE = "delete"

        const val FROM_CATALOGUE_EXTRA = "from_catalogue"
        const val MANGA_EXTRA = "manga"

        private const val MENU_COPY_COVER = 1
        private const val MENU_PASTE_COVER = 2
        private const val OFF_MAIN_UI_BUILD_THRESHOLD = 150

        private enum class RangeMode {
            Download,
            RemoveDownload,
            Read,
            Unread,
        }
    }

    inner class FloatingMangaDetailsActionModeCallback(
        private val textView: TextView?,
        private val showCopy: Boolean = true,
        private val isTag: Boolean = false,
        private val closeMode: Boolean = true,
    ) : android.view.ActionMode.Callback {
        constructor(
            text: String,
            showCopy: Boolean = true,
            searchSource: Boolean = false,
            closeMode: Boolean = true,
        ) : this(null, showCopy, searchSource, closeMode) {
            customText = text
        }

        private var customText: String? = null
        var authorText: String? = null
        var artistText: String? = null
        var isGlobalSearch: Boolean? = null
        val text: String
            get() {
                return customText ?: if (textView?.isTextSelectable == true) {
                    textView.text
                        .subSequence(textView.selectionStart, textView.selectionEnd)
                        .toString()
                } else {
                    textView?.text?.toString() ?: ""
                }
            }

        override fun onCreateActionMode(
            mode: android.view.ActionMode?,
            menu: Menu?,
        ): Boolean {
            mode?.menuInflater?.inflate(
                if (isTag) R.menu.manga_details_tag else R.menu.manga_details_title,
                menu,
            )
            menu?.findItem(R.id.action_copy)?.isVisible = showCopy
            var sourceMenuItem = menu?.findItem(R.id.action_source_search)
            sourceMenuItem?.isVisible = isTag && presenter.source is CatalogueSource
            val context = view?.context ?: return false
            val localItem = menu?.findItem(R.id.action_local_search) ?: return true
            localItem.isVisible = previousController !is FilteredLibraryController
            val library = context.getString(R.string.library).lowercase(Locale.getDefault())
            localItem.title = context.getString(R.string.search_, library)
            sourceMenuItem?.title = context.getString(R.string.search_, presenter.source.name)
            menu.findItem(R.id.action_search_author)?.title =
                context.getString(
                    R.string.search_,
                    context.getString(R.string.author).lowercase(Locale.getDefault()),
                )
            menu.findItem(R.id.action_search_artist)?.title =
                context.getString(
                    R.string.search_,
                    context.getString(R.string.artist).lowercase(Locale.getDefault()),
                )
            if (isTag) {
                if (previousController is BrowseSourceController) {
                    menu.removeItem(R.id.action_source_search)
                    sourceMenuItem = menu.add(0, R.id.action_source_search, 1, sourceMenuItem?.title)
                    sourceMenuItem?.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                }
                sourceMenuItem?.icon = presenter.source.icon()
            }
            return true
        }

        override fun onPrepareActionMode(
            mode: android.view.ActionMode?,
            menu: Menu?,
        ): Boolean = false

        override fun onActionItemClicked(
            mode: android.view.ActionMode?,
            item: MenuItem?,
        ): Boolean {
            when (item?.itemId) {
                R.id.action_copy -> copyContentToClipboard(text, null)
                R.id.action_source_search -> sourceSearch(text)
                R.id.action_global_search, R.id.action_local_search -> {
                    if (authorText != null) {
                        mode?.menu?.findItem(R.id.action_copy)?.isVisible = false
                        mode?.menu?.findItem(R.id.action_local_search)?.isVisible = false
                        mode?.menu?.findItem(R.id.action_source_search)?.isVisible = false
                        mode?.menu?.findItem(R.id.action_global_search)?.isVisible = false
                        mode?.menu?.findItem(R.id.action_search_author)?.isVisible = true
                        mode?.menu?.findItem(R.id.action_search_artist)?.isVisible = true
                        isGlobalSearch = item.itemId == R.id.action_global_search
                        mode?.invalidate()
                        return true
                    } else if (item.itemId == R.id.action_global_search) {
                        globalSearch(text)
                    } else {
                        localSearch(text, isTag)
                    }
                }
                R.id.action_search_artist, R.id.action_search_author -> {
                    val subText =
                        (if (item.itemId == R.id.action_search_author) authorText else artistText)
                            ?: return false
                    if (isGlobalSearch == true) {
                        globalSearch(subText)
                    } else {
                        localSearch(subText, isTag)
                    }
                }
                R.id.action_select_all_tags -> {
                    showFloatingActionModeForAllTags()
                    return true
                }
                else -> return false
            }
            if (closeMode) {
                mode?.finish()
            }
            return true
        }

        override fun onDestroyActionMode(mode: android.view.ActionMode?) {
            if (showCopy) {
                floatingActionMode = null
            }
            if (textView is Chip) {
                textView.isActivated = false
            }
        }
    }
}

internal fun shouldOpenCategoriesOnFavoritePress(
    isFavorite: Boolean,
    longPress: Boolean,
): Boolean = if (isFavorite) !longPress else longPress
