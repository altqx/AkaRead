package app.akaread.ui.main

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.app.assist.AssistContent
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.DragAndDropPermissions
import android.view.DragEvent
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.IdRes
import androidx.appcompat.view.ActionMode
import androidx.appcompat.view.menu.ActionMenuItemView
import androidx.appcompat.view.menu.MenuItemImpl
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.animation.doOnEnd
import androidx.core.app.ActivityCompat
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsCompat.Type.tappableElement
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.children
import androidx.core.view.forEach
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.window.layout.DisplayFeature
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.bluelinelabs.conductor.Conductor
import com.bluelinelabs.conductor.Controller
import com.bluelinelabs.conductor.ControllerChangeHandler
import com.bluelinelabs.conductor.Router
import com.bluelinelabs.conductor.RouterTransaction
import com.getkeepsafe.taptargetview.TapTarget
import com.getkeepsafe.taptargetview.TapTargetView
import com.google.android.material.button.MaterialButton
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.navigationrail.NavigationRailView
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.google.android.material.transition.platform.MaterialContainerTransformSharedElementCallback
import com.google.common.primitives.Floats.max
import com.google.common.primitives.Ints.max
import app.akaread.BuildConfig
import app.akaread.Migrations
import app.akaread.R
import app.akaread.crash.ExtensionSafeMode
import app.akaread.data.database.DatabaseHelper
import app.akaread.data.download.DownloadJob
import app.akaread.data.download.DownloadManager
import app.akaread.data.library.LibraryUpdateJob
import app.akaread.data.notification.NotificationReceiver
import app.akaread.data.notification.Notifications
import app.akaread.data.preference.asImmediateFlowIn
import app.akaread.data.preference.toggle
import app.akaread.data.updater.AppUpdateChecker
import app.akaread.data.updater.AppUpdateNotifier
import app.akaread.data.updater.AppUpdateResult
import app.akaread.data.updater.RELEASE_URL
import app.akaread.databinding.MainActivityBinding
import app.akaread.di.AppGraph
import app.akaread.di.fromAppGraph
import app.akaread.extension.ExtensionManager
import app.akaread.extension.api.ExtensionApi
import app.akaread.source.LocalArchiveImporter
import app.akaread.source.LocalSource
import app.akaread.source.isIncognitoModeForSource
import eu.kanade.tachiyomi.source.online.HttpSource
import app.akaread.ui.base.MaterialMenuSheet
import app.akaread.ui.base.SmallToolbarInterface
import app.akaread.ui.base.activity.BaseActivity
import app.akaread.ui.base.controller.BaseController
import app.akaread.ui.base.controller.DialogController
import app.akaread.ui.base.controller.currentIncognitoSourceId
import app.akaread.ui.library.LibraryController
import app.akaread.ui.main.compose.MainRecentsItem
import app.akaread.ui.main.compose.MainShellHost
import app.akaread.ui.webview.compose.CloudflareChallengeDialog
import app.akaread.ui.main.compose.MainShellState
import app.akaread.ui.main.compose.MainTab
import app.akaread.ui.main.compose.ShellMenuItem
import app.akaread.ui.main.compose.resolveRecentsBadge
import app.akaread.ui.manga.MangaDetailsController
import app.akaread.ui.more.AboutController
import app.akaread.ui.more.OverflowDialog
import app.akaread.ui.navigation.AkaNavKey
import app.akaread.ui.navigation.AkaNavigator
import app.akaread.ui.navigation.controllerToNavKey
import app.akaread.ui.navigation.navKeyToController
import app.akaread.ui.onboarding.OnboardingController
import app.akaread.ui.onboarding.OnboardingPolicy
import app.akaread.ui.reader.ReaderActivity
import app.akaread.ui.recents.RecentsController
import app.akaread.ui.recents.RecentsViewType
import app.akaread.ui.security.SecureActivityDelegate
import app.akaread.ui.setting.SettingsController
import app.akaread.ui.source.BrowseController
import app.akaread.ui.source.browse.BrowseSourceController
import app.akaread.util.compose.AppComposeTheme
import app.akaread.util.manga.MangaCoverMetadata
import app.akaread.util.manga.MangaShortcutManager
import app.akaread.util.system.contextCompatDrawable
import app.akaread.util.system.dpToPx
import app.akaread.util.system.end
import app.akaread.util.system.executeOnIO
import app.akaread.util.system.getResourceColor
import app.akaread.util.system.hasSideNavBar
import app.akaread.util.system.ignoredSystemInsets
import app.akaread.util.system.isBottomTappable
import app.akaread.util.system.isLTR
import app.akaread.util.system.isTablet
import app.akaread.util.system.launchIO
import app.akaread.util.system.launchUI
import app.akaread.util.system.materialAlertDialog
import app.akaread.util.system.prepareSideNavContext
import app.akaread.util.system.rootWindowInsetsCompat
import app.akaread.util.system.toast
import app.akaread.util.view.BackHandlerControllerInterface
import app.akaread.util.view.backgroundColor
import app.akaread.util.view.blurBehindWindow
import app.akaread.util.view.canStillGoBack
import app.akaread.util.view.doOnApplyWindowInsetsCompat
import app.akaread.util.view.findChild
import app.akaread.util.view.getItemView
import app.akaread.util.view.gradientBackgroundColor
import app.akaread.util.view.isControllerVisible
import app.akaread.util.view.mainRecyclerView
import app.akaread.util.view.removeQueryListener
import app.akaread.util.view.withFadeTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.time.Duration.Companion.seconds

@SuppressLint("ResourceType")
open class MainActivity : BaseActivity<MainActivityBinding>() {
    protected lateinit var router: Router
    private var recreatingForSettingsChange = false

    val shellState = MainShellState()
    val navigator = AkaNavigator()
    private val predictiveBackPeekStack = ArrayDeque<Bitmap>()
    private val shellSyncRequests =
        MutableSharedFlow<Unit>(
            replay = 0,
            extraBufferCapacity = 1,
            onBufferOverflow = BufferOverflow.DROP_OLDEST,
        )
    private val shellChromeLayoutListener =
        View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            requestShellSync()
        }
    private val shellTabSelectedListener =
        object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                requestShellSync()
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) = Unit

            override fun onTabReselected(tab: TabLayout.Tab?) = Unit
        }
    private var continueSwitchingTabs = false
    private var shellActionModeCallback: ActionMode.Callback? = null
    private var lastMenuSignature = ""
    private var lastActionModeSignature = ""

    fun observeShellSyncRequests(): SharedFlow<Unit> = shellSyncRequests.asSharedFlow()

    fun requestShellSync() {
        shellSyncRequests.tryEmit(Unit)
    }

    /** Set while [syncRecentsNavSelection] moves the checked item, so it isn't taken as a tap. */
    private var isSyncingNavSelection = false
    private var suppressActionViewCollapseCallback = false

    private val sideNavToggleButton: MaterialButton?
        get() = binding.sideNav?.headerView?.findViewById(R.id.side_nav_toggle_btn)

    protected val searchDrawable by lazy { contextCompatDrawable(R.drawable.ic_search_24dp) }
    protected val backDrawable by lazy { contextCompatDrawable(R.drawable.ic_arrow_back_24dp) }
    private var gestureDetector: GestureDetector? = null

    private var snackBar: Snackbar? = null
    private var extraViewForUndo: View? = null
    private var canDismissSnackBar = false

    private var animationSet: AnimatorSet? = null
    private val downloadManager: DownloadManager by fromAppGraph { it.downloadManager }
    @Volatile
    private var downloadManagerInitialized = false
    private var cachedDownloadQueueSize = 0
    private var cachedHasDownloadQueue = false
    private var cachedIsDownloading = false
    private var downloadBadgeRefreshJob: Job? = null
    private val mangaShortcutManager: MangaShortcutManager by fromAppGraph { it.mangaShortcutManager }
    private val extensionManager: ExtensionManager by fromAppGraph { it.extensionManager }
    private var extensionUpdatesJob: Job? = null
    private val db: DatabaseHelper by fromAppGraph { it.databaseHelper }
    private val hideBottomNav
        get() = router.backstackSize > 1 && router.backstack[1].controller !is DialogController

    private val updateChecker by lazy { AppUpdateChecker() }
    private val isUpdaterEnabled = BuildConfig.INCLUDE_UPDATER
    private var searchBarAnimation: ValueAnimator? = null
    private var overflowDialog: Dialog? = null
    var cachedSystemInsets: Insets = Insets.NONE
        private set
    var currentToolbar: Toolbar? = null
    var ogWidth: Int = Int.MAX_VALUE
    var hingeGapSize = 0
        private set

    val velocityTracker: VelocityTracker by lazy { VelocityTracker.obtain() }
    private val actionButtonSize: Pair<Int, Int> by lazy {
        val attrs = intArrayOf(android.R.attr.minWidth, android.R.attr.minHeight)
        val ta = obtainStyledAttributes(androidx.appcompat.R.style.Widget_AppCompat_ActionButton, attrs)
        val dimenW = ta.getDimensionPixelSize(0, 0.dpToPx)
        val dimenH = ta.getDimensionPixelSize(1, 0.dpToPx)
        ta.recycle()
        dimenW to dimenH
    }

    private var pendingNotificationPermissionCallback: (() -> Unit)? = null

    private val requestNotificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            val callback = pendingNotificationPermissionCallback
            pendingNotificationPermissionCallback = null
            if (!isGranted) {
                materialAlertDialog()
                    .setTitle(R.string.warning)
                    .setMessage(R.string.allow_notifications_recommended)
                    .setPositiveButton(R.string.settings) { _, _ ->
                        openNotificationSettings()
                    }.setNegativeButton(android.R.string.ok, null)
                    .show()
            }
            callback?.invoke()
        }

    fun setUndoSnackBar(
        snackBar: Snackbar?,
        extraViewToCheck: View? = null,
    ) {
        this.snackBar = snackBar
        canDismissSnackBar = false
        launchUI {
            delay(1.seconds)
            if (this@MainActivity.snackBar == snackBar) {
                canDismissSnackBar = true
            }
        }
        extraViewForUndo = extraViewToCheck
    }

    override fun attachBaseContext(newBase: Context?) {
        ogWidth = min(newBase?.resources?.configuration?.screenWidthDp ?: Int.MAX_VALUE, ogWidth)
        super.attachBaseContext(newBase?.prepareSideNavContext())
    }

    val toolbarHeight: Int
        get() =
            if (!isBindingInitialized) {
                attrToolbarHeightPx()
            } else {
                max(binding.toolbar.height, binding.cardFrame.height, binding.appBar.attrToolbarHeight)
            }

    private fun attrToolbarHeightPx(): Int {
        val attrsArray = intArrayOf(R.attr.mainActionBarSize)
        val array = obtainStyledAttributes(attrsArray)
        val height = array.getDimensionPixelSize(0, 56.dpToPx)
        array.recycle()
        return height
    }

    private var actionMode: ActionMode? = null
    private var backPressedCallback: OnBackPressedCallback? = null
    private val backCallback = {
        handleNavBack()
    }

    fun handleNavBack() {
        // Predictive back can deliver a queued back-completed event after the
        // activity has already started finishing/destroying, at which point
        // Conductor's router no longer has a live host and pressingBack() ->
        // router.handleBack() crashes with an NPE deep in Conductor internals.
        if (!isFinishing && !isDestroyed) {
            pressingBack()
            reEnableBackPressedCallBack()
        }
    }

    fun navigate(key: AkaNavKey) {
        if (key is AkaNavKey.MangaDetails && key.mangaId <= 0L) {
            toast(R.string.no_results_found)
            return
        }
        navigator.push(key)
        router.pushController(navKeyToController(key).withFadeTransaction())
    }

    fun replaceRoot(key: AkaNavKey) {
        val tag =
            when (key) {
                AkaNavKey.Library -> R.id.nav_library
                is AkaNavKey.Recents -> R.id.nav_recents
                AkaNavKey.Browse -> R.id.nav_browse
                else -> null
            }
        val transaction = RouterTransaction.with(navKeyToController(key))
        if (tag != null) {
            transaction.tag(tag.toString())
        }
        navigator.replaceRoot(key)
        router.setRoot(transaction)
    }

    fun popNavBack(): Boolean {
        val popped = router.handleBack()
        syncNavigatorFromRouter()
        return popped
    }

    protected fun syncNavigatorFromRouter() {
        if (!this::router.isInitialized) return
        navigator.syncFromKeys(router.backstack.mapNotNull { controllerToNavKey(it.controller) })
    }

    fun bigToolbarHeight(
        includeSearchToolbar: Boolean,
        includeTabs: Boolean,
        includeLargeToolbar: Boolean,
    ): Int {
        val useLarge =
            includeLargeToolbar &&
                if (isBindingInitialized) {
                    binding.appBar.useLargeToolbar
                } else {
                    preferences.useLargeToolbar().get()
                }
        val tabsHeight = if (includeTabs) 56.dpToPx else 0
        return when {
            includeSearchToolbar && !useLarge -> 58.dpToPx
            !useLarge -> 56.dpToPx + tabsHeight
            else -> 56.dpToPx + (if (includeSearchToolbar) 58.dpToPx else 0) + tabsHeight
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Set up shared element transition and disable overlay so views don't show above system bars
        window.requestFeature(Window.FEATURE_ACTIVITY_TRANSITIONS)
        setExitSharedElementCallback(
            object : MaterialContainerTransformSharedElementCallback() {
                override fun onMapSharedElements(
                    names: MutableList<String>,
                    sharedElements: MutableMap<String, View>,
                ) {
                    super.onMapSharedElements(names, sharedElements)
                }
            },
        )
        window.sharedElementsUseOverlay = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            // needed as the XML does not work for this
            val wic = WindowInsetsControllerCompat(window, window.decorView)
            val isLightMode = resources.getBoolean(R.bool.isLightMode)
            wic.isAppearanceLightStatusBars = isLightMode
            wic.isAppearanceLightNavigationBars = isLightMode
        }

        super.onCreate(savedInstanceState)
        if (intent?.action == ExtensionSafeMode.ACTION_SAFE_MODE ||
            intent?.getBooleanExtra(ExtensionSafeMode.EXTRA_START_IN_SAFE_MODE, false) == true
        ) {
            ExtensionSafeMode.enable(this)
        }
        backPressedCallback =
            object : OnBackPressedCallback(enabled = true) {
                var startTime: Long = 0
                var lastX: Float = 0f
                var lastY: Float = 0f
                var controllerHandlesBackPress = false

                override fun handleOnBackPressed() {
                    if (controllerHandlesBackPress &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                        lastX != 0f &&
                        lastY != 0f
                    ) {
                        val motionEvent =
                            MotionEvent.obtain(
                                startTime,
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_UP,
                                lastX,
                                lastY,
                                0,
                            )
                        velocityTracker.addMovement(motionEvent)
                        motionEvent.recycle()
                        velocityTracker.computeCurrentVelocity(1, 5f)
                        backVelocity =
                            max(0.5f, abs(velocityTracker.getAxisVelocity(MotionEvent.AXIS_X)) * 0.5f)
                    }
                    lastX = 0f
                    lastY = 0f
                    shellState.predictiveBackProgress = 0f
                    shellState.predictiveBackPeekBitmap = null
                    backCallback()
                }

                override fun handleOnBackStarted(backEvent: BackEventCompat) {
                    controllerHandlesBackPress = false
                    val controller by lazy { router.backstack.lastOrNull()?.controller }
                    if (!(
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ViewCompat
                                    .getRootWindowInsets(window.decorView)
                                    ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                        ) &&
                        actionMode == null &&
                        !(
                            isShimSearchExpanded() &&
                                controller !is SearchControllerInterface
                        )
                    ) {
                        controllerHandlesBackPress = true
                    }
                    if (controllerHandlesBackPress) {
                        startTime = SystemClock.uptimeMillis()
                        velocityTracker.clear()
                        val motionEvent =
                            MotionEvent.obtain(
                                startTime,
                                startTime,
                                MotionEvent.ACTION_DOWN,
                                backEvent.touchX,
                                backEvent.touchY,
                                0,
                            )
                        velocityTracker.addMovement(motionEvent)
                        motionEvent.recycle()
                        if (router.backstackSize > 1) {
                            shellState.predictiveBackEdge = backEvent.swipeEdge
                            shellState.predictiveBackTouchY = backEvent.touchY
                            shellState.predictiveBackPeekBitmap = predictiveBackPeekStack.lastOrNull()
                        }
                        (controller as? BackHandlerControllerInterface)?.handleOnBackStarted(backEvent)
                    }
                }

                override fun handleOnBackProgressed(backEvent: BackEventCompat) {
                    if (controllerHandlesBackPress) {
                        val motionEvent =
                            MotionEvent.obtain(
                                startTime,
                                SystemClock.uptimeMillis(),
                                MotionEvent.ACTION_MOVE,
                                backEvent.touchX,
                                backEvent.touchY,
                                0,
                            )
                        lastX = backEvent.touchX
                        lastY = backEvent.touchY
                        velocityTracker.addMovement(motionEvent)
                        motionEvent.recycle()
                        if (router.backstackSize > 1) {
                            shellState.predictiveBackEdge = backEvent.swipeEdge
                            shellState.predictiveBackTouchY = backEvent.touchY
                            shellState.predictiveBackProgress = backEvent.progress
                        }
                        val controller = router.backstack.lastOrNull()?.controller as? BackHandlerControllerInterface
                        controller?.handleOnBackProgressed(backEvent)
                    }
                }

                override fun handleOnBackCancelled() {
                    shellState.predictiveBackProgress = 0f
                    shellState.predictiveBackPeekBitmap = null
                    if (controllerHandlesBackPress) {
                        val controller = router.backstack.lastOrNull()?.controller as? BackHandlerControllerInterface
                        controller?.handleOnBackCancelled()
                    }
                }
            }
        onBackPressedDispatcher.addCallback(backPressedCallback!!)
        // Do not let the launcher create a new activity http://stackoverflow.com/questions/16283079
        if (!isTaskRoot &&
            intent.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) &&
            this !is SearchActivity
        ) {
            finish()
            return
        }
        gestureDetector = GestureDetector(this, GestureListener())
        binding = MainActivityBinding.inflate(layoutInflater)

        val controllerContainerView = binding.controllerContainer
        binding.mainContent.removeView(controllerContainerView)
        controllerContainerView.layoutParams =
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val containerHost =
            FrameLayout(this).apply {
                addView(controllerContainerView)
            }
        binding.mainContent.visibility = View.INVISIBLE
        binding.mainContent.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)

        val initialPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        shellState.isSearchActivity = this is SearchActivity
        shellState.isTablet = isTablet()
        shellState.sideRailExpanded = preferences.sideNavExpanded().get() || initialPortrait
        shellState.sideNavIconAlignment = preferences.sideNavIconAlignment().get()
        shellState.showSideRailToggle = !initialPortrait
        shellState.useLargeToolbar = preferences.useLargeToolbar().get()
        shellState.bottomNavVisible = this !is SearchActivity
        shellState.safeModeActive = ExtensionSafeMode.isEnabled(this)
        shellState.onExitSafeModeClick = {
            extensionManager.exitSafeModeAndReload()
            shellState.safeModeActive = false
        }
        extensionManager.safeModeActive
            .onEach { shellState.safeModeActive = it }
            .launchIn(lifecycleScope)
        applyRecentsBadge(downloadQueueSize = 0, hasDownloadQueue = false, downloading = false)
        refreshRecentsBadgeAsync()

        val composeView =
            ComposeView(this).apply {
                setViewTreeLifecycleOwner(this@MainActivity)
                setViewTreeSavedStateRegistryOwner(this@MainActivity)
                setViewTreeViewModelStoreOwner(this@MainActivity)
                setContent {
                    AppComposeTheme {
                        MainShellHost(
                            activity = this@MainActivity,
                            state = shellState,
                            containerHost = containerHost,
                            navBackStack = navigator.backStack,
                            onSearchSubmit = ::onShellSearchSubmit,
                        )
                        CloudflareChallengeDialog()
                    }
                }
            }

        val coordinator =
            CoordinatorLayout(this).apply {
                // containerHost enters the hierarchy only via Compose's AndroidView in
                // MainShellHost; adding it here too reparents it mid-attach and crashes
                // dispatchAttachedToWindow with a null child.
                addView(
                    composeView,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
                addView(
                    binding.mainContent,
                    ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
                )
            }
        setContentView(coordinator)
        coordinator.setOnDragListener(createArchiveDropListener())
        binding.appBar.addOnLayoutChangeListener(shellChromeLayoutListener)
        binding.searchToolbar.addOnLayoutChangeListener(shellChromeLayoutListener)
        binding.toolbarFilterButton.addOnLayoutChangeListener(shellChromeLayoutListener)
        binding.tabsFrameLayout.addOnLayoutChangeListener(shellChromeLayoutListener)
        binding.mainTabs.addOnLayoutChangeListener(shellChromeLayoutListener)
        binding.mainTabs.addOnTabSelectedListener(shellTabSelectedListener)

        binding.toolbar.overflowIcon?.setTint(getResourceColor(R.attr.actionBarTintColor))
        if (isTablet()) {
            binding.sideNav?.let { sideNav ->
                val isPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                if (preferences.sideNavExpanded().get() || isPortrait) {
                    sideNav.expand()
                }
                if (sideNav.headerView == null && !isPortrait) {
                    sideNav.addHeaderView(R.layout.side_nav_header)
                } else if (isPortrait) {
                    binding.sideNav?.removeHeaderView()
                }
                sideNav.headerView?.isVisible = true
                // The rail centers its header, line it up with the icons of the items instead
                sideNav.headerView?.updateLayoutParams<FrameLayout.LayoutParams> {
                    gravity = Gravity.START or Gravity.TOP
                    marginStart = 24.dpToPx
                }
                sideNavToggleButton?.setOnClickListener {
                    preferences.sideNavExpanded().toggle()
                }
            }
        } else {
            binding.sideNav?.removeHeaderView()
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
        }
        nav.getItemView(R.id.nav_library)?.setOnLongClickListener {
            onMainTabLongPress(MainTab.Library)
            true
        }
        nav.getItemView(R.id.nav_recents)?.setOnLongClickListener {
            onMainTabLongPress(MainTab.Recents)
            true
        }
        for (id in listOf(
            R.id.nav_summary,
            R.id.nav_ungrouped,
            R.id.nav_history,
            R.id.nav_updates,
        )) {
            nav.getItemView(id)?.setOnLongClickListener {
                onMainTabLongPress(MainTab.Recents)
                true
            }
        }
        nav.getItemView(R.id.nav_browse)?.setOnLongClickListener {
            onMainTabLongPress(MainTab.Browse)
            true
        }

        val container: ViewGroup = binding.controllerContainer

        val content: ViewGroup = binding.mainContent
        DownloadJob.downloadFlow.onEach(::downloadStatusChanged).launchIn(lifecycleScope)
        lifecycleScope
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayShowCustomEnabled(true)

        setNavBarColor(content.rootWindowInsetsCompat)
        binding.statusBar.gradientBackgroundColor = getColor(R.color.status_bar)
        binding.appBar.mainActivity = this
        nav.isVisible = false
        content.doOnApplyWindowInsetsCompat { v, insets, _ ->
            setNavBarColor(insets)
            val systemInsets = insets.ignoredSystemInsets
            val horizontalInsets = insets.getInsetsIgnoringVisibility(systemBars() or displayCutout())
            val contextView = window?.decorView?.findViewById<View>(R.id.action_mode_bar)
            contextView?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = horizontalInsets.left
                rightMargin = horizontalInsets.right
            }
            // Consume any horizontal insets and pad all content in. There's not much we can do
            // with horizontal insets
            v.updatePadding(
                left = horizontalInsets.left,
                right = horizontalInsets.right,
            )
            binding.appBar.updatePadding(
                top = systemInsets.top,
            )
            binding.statusBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                height = systemInsets.top
            }
            binding.actionModeStatusBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                height = systemInsets.top
            }
            binding.navBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                height = insets.getInsetsIgnoringVisibility(tappableElement()).bottom
            }
            binding.bottomNav?.updatePadding(
                bottom = systemInsets.bottom,
            )
            binding.sideNav?.updatePadding(
                left = 0,
                right = 0,
                bottom = systemInsets.bottom,
                top = systemInsets.top,
            )
            binding.sideNav?.translationX = 0f
            binding.bottomView?.isVisible = systemInsets.bottom > 0
            binding.bottomView?.updateLayoutParams<ViewGroup.LayoutParams> {
                height = systemInsets.bottom
            }
            cachedSystemInsets = systemInsets
            (overflowDialog as? OverflowDialog)?.let {
                it.binding.overflowCardView.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    topMargin = toolbarHeight - 2.dpToPx + cachedSystemInsets.top
                    marginEnd = 14.dpToPx + cachedSystemInsets.end(resources.isLTR)
                }
            }
        }
        // Set this as nav view will try to set its own insets and they're hilariously bad
        ViewCompat.setOnApplyWindowInsetsListener(nav) { _, insets -> insets }

        router = Conductor.attachRouter(this, container, savedInstanceState)

        arrayOf(binding.toolbar, binding.searchToolbar).forEach { toolbar ->
            toolbar.setNavigationIconTint(getResourceColor(R.attr.actionBarTintColor))
            toolbar.router = router
        }
        if (router.hasRootController()) {
            nav.selectedItemId =
                when (router.backstack.firstOrNull()?.controller) {
                    is RecentsController -> R.id.nav_recents
                    is BrowseController -> R.id.nav_browse
                    else -> R.id.nav_library
                }
        }

        nav.setOnItemSelectedListener { item ->
            if (isSyncingNavSelection) return@setOnItemSelectedListener true
            onNavItemChosen(item.itemId)
        }

        if (!router.hasRootController()) {
            // Set start screen
            if (!handleIntentAction(intent)) {
                goToStartingTab()
            }
        }
        syncNavigatorFromRouter()

        binding.toolbar.setNavigationOnClickListener {
            onMainNavIconClick()
        }

        binding.searchToolbar.setNavigationOnClickListener {
            onSearchNavIconClick()
        }

        binding.searchToolbar.searchItem?.setOnActionExpandListener(
            object : MenuItem.OnActionExpandListener {
                override fun onMenuItemActionExpand(item: MenuItem): Boolean {
                    shellState.searchActive = true
                    val controller = router.backstack.lastOrNull()?.controller
                    binding.appBar.compactSearchMode =
                        binding.appBar.useLargeToolbar &&
                        resources.configuration.screenHeightDp < 600
                    shellState.compactSearchMode = binding.appBar.compactSearchMode
                    if (binding.appBar.compactSearchMode) {
                        setFloatingToolbar(true)
                        controller?.mainRecyclerView?.requestApplyInsets()
                        binding.appBar.y = 0f
                        binding.appBar.updateAppBarAfterY(controller?.mainRecyclerView)
                    }
                    binding.searchToolbar.menu.forEach { it.isVisible = false }
                    attachSearchWatcher(activeSearchView())
                    requestShellSync()
                    lifecycleScope.launchUI {
                        (controller as? BaseController<*>)?.onActionViewExpand(item)
                        (controller as? SettingsController)?.onActionViewExpand(item)
                        reEnableBackPressedCallBack()
                        requestShellSync()
                    }
                    return true
                }

                override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                    shellState.searchActive = false
                    val controller = router.backstack.lastOrNull()?.controller
                    binding.appBar.compactSearchMode = false
                    shellState.compactSearchMode = false
                    controller?.mainRecyclerView?.requestApplyInsets()
                    setupSearchTBMenu(binding.toolbar.menu, true)
                    requestShellSync()
                    val suppressCallback = suppressActionViewCollapseCallback
                    lifecycleScope.launchUI {
                        if (!suppressCallback) {
                            (controller as? BaseController<*>)?.onActionViewCollapse(item)
                            (controller as? SettingsController)?.onActionViewCollapse(item)
                        }
                        reEnableBackPressedCallBack()
                        requestShellSync()
                    }
                    return true
                }
            },
        )

        binding.appBar.alpha = 1f

        binding.searchToolbar.setOnClickListener {
            binding.searchToolbar.menu
                .findItem(R.id.action_search)
                ?.expandActionView()
        }

        binding.searchToolbar.setOnMenuItemClickListener {
            if (router.backstack
                    .lastOrNull()
                    ?.controller
                    ?.onOptionsItemSelected(it) == true
            ) {
                return@setOnMenuItemClickListener true
            } else {
                return@setOnMenuItemClickListener onOptionsItemSelected(it)
            }
        }

        nav.isVisible = !hideBottomNav
        updateControllersWithSideNavChanges()
        binding.bottomView?.visibility = if (hideBottomNav) View.GONE else binding.bottomView?.visibility ?: View.GONE
        nav.alpha = if (hideBottomNav) 0f else 1f
        router.addChangeListener(
            object : ControllerChangeHandler.ControllerChangeListener {
                override fun onChangeStarted(
                    to: Controller?,
                    from: Controller?,
                    isPush: Boolean,
                    container: ViewGroup,
                    handler: ControllerChangeHandler,
                ) {
                    val expectedPeekDepth = (router.backstackSize - 1).coerceAtLeast(0)
                    if (isPush && from != null && predictiveBackPeekStack.size < expectedPeekDepth) {
                        capturePredictiveBackPeek(from.view, expectedPeekDepth)
                    } else if (!isPush) {
                        trimPredictiveBackPeekStack(expectedPeekDepth)
                    }
                    to?.view?.alpha = 1f
                    syncNavigatorFromRouter()
                    syncActivityViewWithController(to, from, isPush)
                    updateIncognitoBadge()
                    binding.appBar.isVisible = true
                    binding.appBar.alpha = 1f
                    if (binding.backShadow.isVisible && !isPush) {
                        val bA = ObjectAnimator.ofFloat(binding.backShadow, View.ALPHA, 0f)
                        from?.view?.let { view ->
                            bA.addUpdateListener {
                                binding.backShadow.x = view.x - binding.backShadow.width
                                if (router.backstackSize == 1) {
                                    to?.view?.let { toView ->
                                        nav.translationX = toView.translationX
                                    }
                                }
                            }
                        }
                        bA.doOnEnd {
                            binding.backShadow.alpha = 0.25f
                            binding.backShadow.isVisible = false
                            nav.translationX = 0f
                        }
                        bA.duration = 150
                        bA.interpolator = DecelerateInterpolator(backVelocity.takeIf { it != 0f } ?: 1f)
                        bA.start()
                    }
                    if (!isPush || router.backstackSize == 1) {
                        nav.translationY = 0f
                    }
                    snackBar?.dismiss()
                    requestShellSync()
                }

                override fun onChangeCompleted(
                    to: Controller?,
                    from: Controller?,
                    isPush: Boolean,
                    container: ViewGroup,
                    handler: ControllerChangeHandler,
                ) {
                    trimPredictiveBackPeekStack((router.backstackSize - 1).coerceAtLeast(0))
                    to?.view?.x = 0f
                    nav.translationY = 0f
                    backVelocity = 0f
                    showDLQueueTutorial()
                    if (!(from is DialogController || to is DialogController) && from != null) {
                        from.view?.alpha = 0f
                    }
                    if (router.backstackSize == 1) {
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R && !isPush) {
                            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN)
                        }
                    } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                        @Suppress("DEPRECATION")
                        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                    }
                    requestShellSync()
                }
            },
        )

        syncActivityViewWithController(router.backstack.lastOrNull()?.controller)

        val navIcon = if (router.backstackSize > 1) backDrawable else null
        binding.toolbar.navigationIcon = navIcon
        (router.backstack.lastOrNull()?.controller as? BaseController<*>)?.setTitle()
        (router.backstack.lastOrNull()?.controller as? SettingsController)?.setTitle()

        if (savedInstanceState == null && this !is SearchActivity) {
            // Reset Incognito Mode on relaunch
            preferences.incognitoMode().set(false)

            val previousVersionCode = preferences.lastVersionCode().get()
            val shownOnboarding = preferences.shownOnboardingFlow().get()
            if (!shownOnboarding) {
                if (previousVersionCode > 0) {
                    preferences.shownOnboardingFlow().set(true)
                } else {
                    lifecycleScope.launchIO {
                        val hasLibraryManga =
                            try {
                                db.getFavoriteMangas().executeAsBlocking().isNotEmpty()
                            } catch (_: Exception) {
                                false
                            }
                        if (OnboardingPolicy.shouldMarkCompletedOnUpgrade(false, previousVersionCode, hasLibraryManga)) {
                            preferences.shownOnboardingFlow().set(true)
                        } else if (OnboardingPolicy.shouldShowOnLaunch(false, previousVersionCode, hasLibraryManga)) {
                            withContext(Dispatchers.Main) {
                                if (!isFinishing &&
                                    !isDestroyed &&
                                    router.backstack.lastOrNull()?.controller !is OnboardingController
                                ) {
                                    navigate(AkaNavKey.Onboarding)
                                }
                            }
                        }
                    }
                }
            }

            if (Migrations.upgrade(preferences, AppGraph.get().preferenceStore, lifecycleScope) && previousVersionCode > 0) {
                if (!BuildConfig.DEBUG) {
                    content.post {
                        if (!isFinishing && !isDestroyed) {
                            whatsNewSheet().show()
                        }
                    }
                }
            }
        }
        getExtensionUpdates(false)

        preferences
            .extensionUpdatesCount()
            .asImmediateFlowIn(lifecycleScope) {
                setExtensionsBadge()
            }
        preferences
            .unseenUpdatesCount()
            .asImmediateFlowIn(lifecycleScope) {
                if (downloadManagerInitialized) {
                    updateRecentsBadge(downloadManager.isRunning)
                } else {
                    applyRecentsBadge(cachedDownloadQueueSize, cachedHasDownloadQueue, cachedIsDownloading)
                    refreshRecentsBadgeAsync()
                }
            }
        preferences
            .incognitoMode()
            .asImmediateFlowIn(lifecycleScope) {
                updateIncognitoBadge()
            }
        preferences
            .sideNavIconAlignment()
            .asImmediateFlowIn(lifecycleScope) {
                shellState.sideNavIconAlignment = it
                binding.sideNav?.menuGravity =
                    when (it) {
                        1 -> Gravity.CENTER
                        2 -> Gravity.BOTTOM
                        else -> Gravity.TOP
                    }
            }
        preferences
            .sideNavExpanded()
            .asImmediateFlowIn(lifecycleScope) { expanded ->
                if (!isTablet()) return@asImmediateFlowIn
                val sideNav = binding.sideNav ?: return@asImmediateFlowIn
                val isPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                // Whichever recents entry is about to go away may be the checked one, so hand the
                // selection over before the rail animates rather than during
                val expanded = expanded || isPortrait
                shellState.sideRailExpanded = expanded
                syncRecentsNavSelection(expanded)
                if (sideNav.isExpanded != expanded) {
                    if (expanded) sideNav.expand() else sideNav.collapse()
                }
                sideNavToggleButton?.setIconResource(
                    if (expanded) R.drawable.ic_menu_collapse_24dp else R.drawable.ic_menu_expand_24dp,
                )
                updateControllersWithSideNavChanges()
                requestShellSync()
            }
        setFloatingToolbar(canShowFloatingToolbar(router.backstack.lastOrNull()?.controller), changeBG = false)

        lifecycleScope.launchUI {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker
                    .getOrCreate(this@MainActivity)
                    .windowLayoutInfo(this@MainActivity)
                    .collect { newLayoutInfo ->
                        hingeGapSize = 0
                        for (displayFeature: DisplayFeature in newLayoutInfo.displayFeatures) {
                            if (displayFeature is FoldingFeature &&
                                displayFeature.occlusionType == FoldingFeature.OcclusionType.FULL &&
                                displayFeature.isSeparating &&
                                displayFeature.orientation == FoldingFeature.Orientation.VERTICAL
                            ) {
                                hingeGapSize = displayFeature.bounds.width()
                            }
                        }
                        if (hingeGapSize > 0) {
                            (router.backstack.lastOrNull()?.controller as? HingeSupportedController)?.updateForHinge()
                        }
                    }
            }
        }
    }

    fun reEnableBackPressedCallBack() {
        val returnToStart = preferences.backReturnsToStart().get() && this !is SearchActivity
        val searchExpanded =
            shellState.searchActive ||
                (isBindingInitialized && binding.searchToolbar.hasExpandedActionView() && binding.cardFrame.isVisible)
        backPressedCallback?.isEnabled = actionMode != null ||
            searchExpanded ||
            (this::router.isInitialized && router.canStillGoBack()) ||
            (returnToStart && !isOnStartingTab())
    }

    fun isOnStartingTab(): Boolean =
        if (startingTab() == R.id.nav_recents) {
            currentTabId() in
                listOf(
                    R.id.nav_summary,
                    R.id.nav_ungrouped,
                    R.id.nav_history,
                    R.id.nav_updates,
                    R.id.nav_recents,
                )
        } else {
            startingTab() == currentTabId()
        }

    // The nav view no longer keeps its selected id up to date, so go by what is on screen
    @IdRes
    private fun currentTabId(): Int =
        when (router.backstack.firstOrNull()?.controller) {
            is RecentsController -> R.id.nav_recents
            is BrowseController -> R.id.nav_browse
            else -> R.id.nav_library
        }

    /**
     * Points the side nav at whichever recents entry is showing: the recents item while collapsed,
     * the matching submenu item while expanded. Pass [expanded] while toggling, the rail hasn't
     * taken the new state yet at that point.
     */
    fun syncRecentsNavSelection(expanded: Boolean? = null) {
        if (!isBindingInitialized || !this::router.isInitialized) return
        val sideNav = binding.sideNav ?: return
        val recents = router.backstack.firstOrNull()?.controller as? RecentsController ?: return
        val itemId =
            if (expanded ?: sideNav.isExpanded) {
                when (recents.getViewType()) {
                    RecentsViewType.GroupedAll -> R.id.nav_summary
                    RecentsViewType.UngroupedAll -> R.id.nav_ungrouped
                    RecentsViewType.History -> R.id.nav_history
                    RecentsViewType.Updates -> R.id.nav_updates
                }
            } else {
                R.id.nav_recents
            }
        shellState.recentsItem =
            MainRecentsItem.fromMainValue(
                when (recents.getViewType()) {
                    RecentsViewType.GroupedAll -> 0
                    RecentsViewType.UngroupedAll -> 1
                    RecentsViewType.History -> 2
                    RecentsViewType.Updates -> 3
                },
            )
        // Asking the nav view which item is selected no longer works, but the item itself knows
        if (sideNav.menu.findItem(itemId)?.isChecked == true) return
        isSyncingNavSelection = true
        sideNav.setCheckedItemImmediately(itemId)
        isSyncingNavSelection = false
        requestShellSync()
    }

    override fun onTitleChanged(
        title: CharSequence?,
        color: Int,
    ) {
        super.onTitleChanged(title, color)
        shellState.title = title?.toString().orEmpty()
        if (!isBindingInitialized) return
        binding.searchToolbar.title = searchTitle
        val onExpandedController = if (this::router.isInitialized) router.backstack.lastOrNull()?.controller !is SmallToolbarInterface else false
        binding.appBar.setTitle(title, onExpandedController)
        requestShellSync()
    }

    var searchTitle: String?
        get() {
            return try {
                (router.backstack.lastOrNull()?.controller as? BaseController<*>)?.getSearchTitle()
                    ?: (router.backstack.lastOrNull()?.controller as? SettingsController)?.getSearchTitle()
            } catch (_: Exception) {
                if (isBindingInitialized) binding.searchToolbar.title?.toString() else shellState.searchTitleText
            }
        }
        set(title) {
            shellState.searchTitleText = title
            if (isBindingInitialized) {
                binding.searchToolbar.title = title
            }
            requestShellSync()
        }

    open fun setFloatingToolbar(
        show: Boolean,
        solidBG: Boolean = false,
        changeBG: Boolean = true,
        showSearchAnyway: Boolean = false,
    ) {
        if (!isBindingInitialized) {
            val fallbackController = if (this::router.isInitialized) router.backstack.lastOrNull()?.controller else null
            shellState.floatingSearch = canShowFloatingToolbar(fallbackController)
            shellState.smallToolbar = fallbackController is SmallToolbarInterface
            shellState.useLargeToolbar = preferences.useLargeToolbar().get()
            return
        }
        val controller = if (this::router.isInitialized) router.backstack.lastOrNull()?.controller else null
        val useLargeTB = binding.appBar.useLargeToolbar
        val onSearchController = canShowFloatingToolbar(controller)
        val onSmallerController = controller is SmallToolbarInterface || !useLargeTB
        currentToolbar =
            if (show && ((showSearchAnyway && onSearchController) || onSmallerController)) {
                binding.searchToolbar
            } else {
                binding.toolbar
            }
        binding.toolbar.isVisible = !(onSmallerController && onSearchController)
        setSearchTBLongClick()
        val showSearchBar = (show || showSearchAnyway) && onSearchController
        val isAppBarVisible = binding.appBar.isVisible
        val needsAnim =
            if (showSearchBar) {
                !binding.cardFrame.isVisible || binding.cardFrame.alpha < 1f
            } else {
                binding.cardFrame.isVisible || binding.cardFrame.alpha > 0f
            }
        if (this::router.isInitialized &&
            needsAnim &&
            binding.appBar.useLargeToolbar &&
            !onSmallerController &&
            (showSearchAnyway || isAppBarVisible)
        ) {
            binding.appBar.background = null
            searchBarAnimation?.cancel()
            if (showSearchBar && !binding.cardFrame.isVisible) {
                binding.cardFrame.alpha = 0f
                binding.cardFrame.isVisible = true
            }
            val endValue = if (showSearchBar) 1f else 0f
            val tA = ValueAnimator.ofFloat(binding.cardFrame.alpha, endValue)
            tA.addUpdateListener { binding.cardFrame.alpha = it.animatedValue as Float }
            tA.doOnEnd { binding.cardFrame.isVisible = showSearchBar }
            tA.duration = (abs(binding.cardFrame.alpha - endValue) * 150).roundToLong()
            searchBarAnimation = tA
            tA.start()
        } else if (this::router.isInitialized &&
            (!binding.appBar.useLargeToolbar || onSmallerController || !isAppBarVisible)
        ) {
            binding.cardFrame.alpha = 1f
            binding.cardFrame.isVisible = showSearchBar
        }
        val bgColor = binding.appBar.backgroundColor ?: Color.TRANSPARENT
        if (changeBG && solidBG && bgColor == Color.TRANSPARENT) {
            binding.appBar.setBackgroundColor(getResourceColor(R.attr.colorSurface))
        }
        setupSearchTBMenu(binding.toolbar.menu)
        if (currentToolbar != binding.searchToolbar) {
            binding.searchToolbar.menu?.children?.toList()?.forEach {
                it.isVisible = false
            }
        }
        val onRoot = !this::router.isInitialized || router.backstackSize == 1
        if (!useLargeTB) {
            binding.searchToolbar.navigationIcon = if (onRoot) searchDrawable else backDrawable
        } else if (showSearchAnyway) {
            binding.searchToolbar.navigationIcon = if (!show || onRoot) searchDrawable else backDrawable
        }
        binding.searchToolbar.title = searchTitle
        shellState.floatingSearch = onSearchController
        shellState.smallToolbar = controller is SmallToolbarInterface
        shellState.useLargeToolbar = useLargeTB
        shellState.compactSearchMode = binding.appBar.compactSearchMode
        shellState.hasSearch = currentSearchItem() != null
        refreshMenuSnapshot()
        requestShellSync()
    }

    private fun setSearchTBLongClick() {
        binding.searchToolbar.setOnLongClickListener {
            binding.searchToolbar.menu
                .findItem(R.id.action_search)
                ?.expandActionView()
            val visibleController = router.backstack.lastOrNull()?.controller as? BaseController<*>
            val longClickQuery = visibleController?.onSearchActionViewLongClickQuery()
            if (longClickQuery != null) {
                binding.searchToolbar.searchView?.setQuery(longClickQuery, true)
                return@setOnLongClickListener true
            }
            val clipboard: ClipboardManager? = getSystemService()
            if (clipboard != null && clipboard.hasPrimaryClip()) {
                clipboard.primaryClip?.getItemAt(0)?.text?.let { text ->
                    binding.searchToolbar.searchView?.setQuery(text, true)
                }
            }
            true
        }
    }

    private fun setNavBarColor(insets: WindowInsetsCompat?) {
        if (insets == null) return
        binding.navBar.backgroundColor =
            when {
                // if the android q+ device has gesture nav, transparent nav bar
                // this is here in case some crazy with a notch uses landscape
                insets.isBottomTappable() -> {
                    getColor(android.R.color.transparent)
                }
                // if in landscape with 2/3 button mode, fully opaque nav bar
                insets.hasSideNavBar() -> {
                    getResourceColor(R.attr.colorSurfaceContainer)
                }
                // if in portrait with 2/3 button mode, translucent nav bar
                else -> {
                    ColorUtils.setAlphaComponent(
                        getResourceColor(R.attr.colorSurfaceContainer),
                        179,
                    )
                }
            }
    }

    override fun startSupportActionMode(callback: ActionMode.Callback): ActionMode? {
        shellActionModeCallback = callback
        val wrapper =
            object : ActionMode.Callback {
                override fun onCreateActionMode(
                    mode: ActionMode?,
                    menu: Menu?,
                ): Boolean {
                    val result = callback.onCreateActionMode(mode, menu)
                    syncActionModeSnapshot()
                    return result
                }

                override fun onPrepareActionMode(
                    mode: ActionMode?,
                    menu: Menu?,
                ): Boolean {
                    val result = callback.onPrepareActionMode(mode, menu)
                    syncActionModeSnapshot()
                    return result
                }

                override fun onActionItemClicked(
                    mode: ActionMode?,
                    item: MenuItem?,
                ): Boolean {
                    val result = callback.onActionItemClicked(mode, item)
                    syncActionModeSnapshot()
                    return result
                }

                override fun onDestroyActionMode(mode: ActionMode?) {
                    callback.onDestroyActionMode(mode)
                }
            }
        if (isBindingInitialized) {
            binding.actionModeStatusBar.backgroundColor = getResourceColor(R.attr.colorSurfaceContainer)
            binding.actionModeStatusBar.animate().cancel()
            binding.actionModeStatusBar.alpha = 0f
            binding.actionModeStatusBar.isVisible = true
            binding.actionModeStatusBar
                .animate()
                .alpha(1f)
                .setDuration(ACTION_MODE_FADE_DURATION)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .start()
        }
        actionMode = super.startSupportActionMode(wrapper)
        // AppCompat inflates its own overlay action_mode_bar in decorView because
        // windowActionModeOverlay=true; hide it so only the Compose shell bar renders.
        window?.decorView?.post {
            window?.decorView?.findViewById<View>(androidx.appcompat.R.id.action_mode_bar)?.isVisible = false
        }
        window?.decorView?.findViewById<View>(androidx.appcompat.R.id.action_mode_bar)?.isVisible = false
        lastActionModeSignature = ""
        shellState.actionModeActive = actionMode != null
        syncActionModeSnapshot()
        reEnableBackPressedCallBack()
        requestShellSync()
        return actionMode
    }

    override fun onSupportActionModeFinished(mode: ActionMode) {
        if (isBindingInitialized) {
            binding.actionModeStatusBar.animate().cancel()
            binding.actionModeStatusBar
                .animate()
                .alpha(0f)
                .setDuration(ACTION_MODE_FADE_DURATION)
                .setInterpolator(AccelerateDecelerateInterpolator())
                .withEndAction { binding.actionModeStatusBar.isVisible = false }
                .start()
        }
        actionMode = null
        shellActionModeCallback = null
        shellState.actionModeActive = false
        shellState.actionModeItems = emptyList()
        shellState.actionModeTitle = null
        reEnableBackPressedCallBack()
        requestShellSync()
        super.onSupportActionModeFinished(mode)
    }

    fun setStatusBarColorTransparent(show: Boolean) {
        shellState.statusBarTransparent = show
        requestShellSync()
        if (!isBindingInitialized) return
        binding.statusBar.gradientBackgroundColor =
            if (show) {
                ColorUtils.setAlphaComponent(binding.statusBar.gradientBackgroundColor ?: Color.TRANSPARENT, 0)
            } else {
                val color = getColor(R.color.status_bar)
                ColorUtils.setAlphaComponent(binding.statusBar.gradientBackgroundColor ?: color, Color.alpha(color))
            }
    }

    private fun setExtensionsBadge() {
        val updates = preferences.extensionUpdatesCount().get()
        if (updates != shellState.browseBadge) {
            shellState.browseBadge = updates
        }
        if (!isBindingInitialized) return
        if (updates > 0) {
            val badge = nav.getOrCreateBadge(R.id.nav_browse)
            if (badge.number != updates) {
                badge.number = updates
            }
        } else {
            nav.removeBadge(R.id.nav_browse)
        }
    }

    override fun onResume() {
        super.onResume()
        checkForAppUpdates()
        getExtensionUpdates(false)
        setExtensionsBadge()
        DownloadJob.callListeners(downloadManager = downloadManager)
        showDLQueueTutorial()
        reEnableBackPressedCallBack()
        requestShellSync()
    }

    private fun showDLQueueTutorial() {
        if (router.backstackSize == 1 &&
            this !is SearchActivity &&
            downloadManager.hasQueue() &&
            !preferences.shownDownloadQueueTutorial().get()
        ) {
            if (!isBindingInitialized) return
            val recentsItem =
                if (isTablet() && binding.sideNav != null) {
                    nav.getItemView(R.id.nav_summary)
                } else {
                    nav.getItemView(R.id.nav_recents)
                } ?: return
            preferences.shownDownloadQueueTutorial().set(true)
            TapTargetView.showFor(
                this,
                TapTarget
                    .forView(
                        recentsItem,
                        getString(R.string.manage_whats_downloading),
                        getString(R.string.visit_recents_for_download_queue),
                    ).outerCircleColorInt(getResourceColor(R.attr.colorPrimary))
                    .outerCircleAlpha(0.95f)
                    .titleTextSize(
                        20,
                    ).titleTextColorInt(getResourceColor(R.attr.colorOnPrimary))
                    .descriptionTextSize(16)
                    .descriptionTextColorInt(getResourceColor(R.attr.colorOnPrimary))
                    .icon(contextCompatDrawable(R.drawable.ic_recent_read_32dp))
                    .targetCircleColor(android.R.color.white)
                    .targetRadius(45),
                object : TapTargetView.Listener() {
                    override fun onTargetClick(view: TapTargetView) {
                        super.onTargetClick(view)
                        nav.selectedItemId = R.id.nav_recents
                    }
                },
            )
        }
    }

    override fun onPause() {
        super.onPause()
        snackBar?.dismiss()
        setStartingTab()
        saveExtras()
    }

    private fun saveExtras() {
        mangaShortcutManager.updateShortcuts(this)
        MangaCoverMetadata.savePrefs()
    }

    private fun checkForAppUpdates() {
        if (isUpdaterEnabled) {
            lifecycleScope.launchIO {
                try {
                    val result = updateChecker.checkForUpdate(this@MainActivity)
                    if (result is AppUpdateResult.NewUpdate) {
                        val body = result.release.info
                        val url = result.release.downloadLink
                        val isBeta = result.release.preRelease == true

                        // Create confirmation window
                        withContext(Dispatchers.Main) {
                            if (!isFinishing && !isDestroyed && ::router.isInitialized) {
                                showNotificationPermissionPrompt()
                                AppUpdateNotifier.releasePageUrl = result.release.releaseLink
                                AboutController.NewUpdateDialogController(body, url, isBeta, result.release.version).showDialog(router)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (error: Exception) {
                    Timber.e(error)
                }
            }
        }
    }

    fun getExtensionUpdates(force: Boolean) {
        if (extensionUpdatesJob?.isActive == true) return
        if (shouldCheckExtensionUpdates(
                force = force,
                hasAvailableExtensions = extensionManager.availableExtensionsFlow.value.isNotEmpty(),
                lastCheckMillis = preferences.lastExtCheck().get(),
                nowMillis = Date().time,
            )
        ) {
            extensionUpdatesJob =
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        extensionManager.findAvailableExtensions()
                        val pendingUpdates =
                            ExtensionApi().checkForUpdates(
                                this@MainActivity,
                                extensionManager.availableExtensionsFlow.value.takeIf { it.isNotEmpty() },
                            )
                        preferences.extensionUpdatesCount().set(pendingUpdates.size)
                        preferences.lastExtCheck().set(Date().time)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
        }
    }

    fun showNotificationPermissionPrompt(
        showAnyway: Boolean = false,
        onResult: (() -> Unit)? = null,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onResult?.invoke()
            return
        }
        val notificationPermission = Manifest.permission.POST_NOTIFICATIONS
        val hasPermission = ActivityCompat.checkSelfPermission(this, notificationPermission)
        if (hasPermission != PackageManager.PERMISSION_GRANTED &&
            (!preferences.hasShownNotifPermission().get() || showAnyway)
        ) {
            preferences.hasShownNotifPermission().set(true)
            val previous = pendingNotificationPermissionCallback
            pendingNotificationPermissionCallback =
                if (previous != null && onResult != null) {
                    {
                        previous()
                        onResult()
                    }
                } else {
                    onResult ?: previous
                }
            requestNotificationPermissionLauncher.launch(notificationPermission)
        } else {
            onResult?.invoke()
        }
    }

    private fun openNotificationSettings() {
        val intent =
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            }
        runCatching { startActivity(intent) }.onFailure {
            val fallback =
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:$packageName".toUri(),
                )
            runCatching { startActivity(fallback) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        if (!handleIntentAction(intent)) {
            super.onNewIntent(intent)
        }
    }

    protected open fun handleIntentAction(intent: Intent): Boolean {
        if (intent.action == ExtensionSafeMode.ACTION_SAFE_MODE ||
            intent.getBooleanExtra(ExtensionSafeMode.EXTRA_START_IN_SAFE_MODE, false)
        ) {
            extensionManager.enterSafeMode()
            shellState.safeModeActive = true
            return true
        }
        val notificationId = intent.getIntExtra("notificationId", -1)
        if (notificationId > -1) {
            NotificationReceiver.dismissNotification(
                applicationContext,
                notificationId,
                intent.getIntExtra("groupId", 0),
            )
        }
        when (intent.action) {
            SHORTCUT_LIBRARY -> selectNavId(R.id.nav_library)
            SHORTCUT_RECENTLY_UPDATED, SHORTCUT_RECENTLY_READ, SHORTCUT_RECENTS -> {
                if (currentTabId() != R.id.nav_recents) {
                    selectNavId(R.id.nav_recents)
                } else {
                    router.popToRoot()
                }
                if (intent.action == SHORTCUT_RECENTS) return true
                postToMain {
                    val controller =
                        router.backstack.firstOrNull()?.controller as? RecentsController
                    controller?.tempJumpTo(
                        when (intent.action) {
                            SHORTCUT_RECENTLY_UPDATED -> RecentsViewType.Updates
                            else -> RecentsViewType.History
                        },
                    )
                }
            }
            SHORTCUT_BROWSE -> selectNavId(R.id.nav_browse)
            SHORTCUT_EXTENSIONS -> {
                if (currentTabId() != R.id.nav_browse) {
                    selectNavId(R.id.nav_browse)
                } else {
                    router.popToRoot()
                }
                val runUpdateAll = intent.getBooleanExtra(EXTRA_UPDATE_ALL_EXTENSIONS, false)
                postToMain {
                    val controller =
                        router.backstack.firstOrNull()?.controller as? BrowseController
                    controller?.showSheet()
                    if (runUpdateAll) {
                        controller?.updateAllPendingExtensions()
                    }
                }
            }
            SHORTCUT_MANGA -> {
                val extras = intent.extras ?: return false
                val mangaId = extras.getLong(MangaDetailsController.MANGA_EXTRA, 0L)
                if (mangaId <= 0L) {
                    toast(R.string.no_results_found)
                    return false
                }
                val fromCatalogue = extras.getBoolean(MangaDetailsController.FROM_CATALOGUE_EXTRA, false)
                if (router.backstack.isEmpty()) selectNavId(R.id.nav_library)
                lifecycleScope.launchUI {
                    val manga = db.getManga(mangaId).executeOnIO()
                    if (isFinishing || isDestroyed || !::router.isInitialized) return@launchUI
                    if (manga == null) {
                        toast(R.string.no_results_found)
                        return@launchUI
                    }
                    if (router.backstack.isEmpty()) selectNavId(R.id.nav_library)
                    navigate(
                        AkaNavKey.MangaDetails(
                            mangaId = mangaId,
                            fromCatalogue = fromCatalogue,
                        ),
                    )
                }
            }
            SHORTCUT_UPDATE_NOTES -> {
                val extras = intent.extras ?: return false
                if (router.backstack.isEmpty()) selectNavId(R.id.nav_library)
                if (router.backstack.lastOrNull()?.controller !is AboutController.NewUpdateDialogController) {
                    AboutController.NewUpdateDialogController(extras).showDialog(router)
                }
            }
            SHORTCUT_SOURCE -> {
                val extras = intent.extras ?: return false
                if (router.backstack.isEmpty()) selectNavId(R.id.nav_library)
                navigate(
                    AkaNavKey.SourceBrowse(
                        sourceId = extras.getLong(BrowseSourceController.SOURCE_ID_KEY),
                        query = extras.getString(BrowseSourceController.SEARCH_QUERY_KEY),
                        useLatest = extras.getBoolean(BrowseSourceController.USE_LATEST_KEY),
                    ),
                )
            }
            SHORTCUT_DOWNLOADS -> {
                selectNavId(R.id.nav_recents)
                router.popToRoot()
                postToMain {
                    val controller =
                        router.backstack.firstOrNull()?.controller as? RecentsController
                    controller?.showSheet()
                }
            }
            Intent.ACTION_VIEW -> {
                if (intent.isAddExtensionRepoIntent()) {
                    val repoUrl = intent.data?.getQueryParameter("url")?.takeIf { it.isNotBlank() } ?: return false
                    if (!router.hasRootController()) goToStartingTab()
                    router.popToRoot()
                    navigate(AkaNavKey.Repo(repoUrl))
                } else {
                    val archiveUri = intent.data ?: return false
                    if (!LocalArchiveImporter.canImportIntent(this, archiveUri, intent.type)) return false
                    if (!router.hasRootController()) goToStartingTab()
                    importLocalArchiveUris(listOf(archiveUri), navigateToLocalSource = true)
                }
            }
            else -> return false
        }
        return true
    }

    private fun Intent.isAddExtensionRepoIntent(): Boolean =
        (scheme == "akaread" && (data?.host == "add-repo" || data?.host == "extension-store")) ||
            (scheme == "tachiyomi" && data?.host == "add-repo") ||
            (scheme == "mihon" && data?.host == "extension-store")

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val action =
            resolveMainKeyboardAction(
                keyCode = event.keyCode,
                isCtrlPressed = event.isCtrlPressed,
                isAltPressed = event.isAltPressed,
                isMetaPressed = event.isMetaPressed,
                isTextInputFocused = currentFocus is EditText,
            )
        if (action != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && handleMainKeyboardAction(action)) {
                return true
            }
            if (event.action == KeyEvent.ACTION_UP && canHandleMainKeyboardAction(action)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun canHandleMainKeyboardAction(action: MainKeyboardAction): Boolean =
        when (action) {
            MainKeyboardAction.SEARCH -> canTriggerSearchShortcut()
            MainKeyboardAction.TAB_1,
            MainKeyboardAction.TAB_2,
            MainKeyboardAction.TAB_3,
            MainKeyboardAction.TAB_4,
            -> isBindingInitialized && ::router.isInitialized && this !is SearchActivity
            MainKeyboardAction.ESCAPE -> isBindingInitialized && ::router.isInitialized
        }

    private fun handleMainKeyboardAction(action: MainKeyboardAction): Boolean =
        when (action) {
            MainKeyboardAction.SEARCH -> triggerSearchShortcut()
            MainKeyboardAction.TAB_1 -> {
                if (!canHandleMainKeyboardAction(action)) return false
                onMainTabSelected(MainTab.Library)
                true
            }
            MainKeyboardAction.TAB_2 -> {
                if (!canHandleMainKeyboardAction(action)) return false
                onMainTabSelected(MainTab.Recents)
                true
            }
            MainKeyboardAction.TAB_3 -> {
                if (!canHandleMainKeyboardAction(action)) return false
                onMainTabSelected(MainTab.Browse)
                true
            }
            MainKeyboardAction.TAB_4 -> {
                if (!canHandleMainKeyboardAction(action)) return false
                navigate(AkaNavKey.SettingsMain)
                true
            }
            MainKeyboardAction.ESCAPE -> {
                if (!canHandleMainKeyboardAction(action)) return false
                when {
                    overflowDialog?.isShowing == true -> {
                        overflowDialog?.dismiss()
                        true
                    }
                    actionMode != null -> {
                        actionMode?.finish()
                        true
                    }
                    shellState.searchActive || isShimSearchExpanded() -> {
                        collapseSearchFromShell()
                        true
                    }
                    else -> {
                        onBackPressedDispatcher.onBackPressed()
                        true
                    }
                }
            }
        }

    private fun canTriggerSearchShortcut(): Boolean {
        if (!isBindingInitialized || !::router.isInitialized) return false
        if (actionMode != null) return false
        val controller = router.backstack.lastOrNull()?.controller
        return controller is RootSearchInterface || currentSearchItem() != null
    }

    private fun triggerSearchShortcut(): Boolean {
        if (!canTriggerSearchShortcut()) return false
        if (shellState.searchActive) {
            activeSearchView()?.requestFocus()
            return true
        }
        if (currentSearchItem() != null) {
            expandSearchNow()
            return true
        }
        val controller = router.backstack.lastOrNull()?.controller
        if (controller is RootSearchInterface) {
            controller.expandSearch()
            return true
        }
        return false
    }

    private fun createArchiveDropListener(): View.OnDragListener =
        View.OnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> {
                    val description = event.clipDescription
                    description == null || LocalArchiveImporter.canAcceptDragDescription(description)
                }
                DragEvent.ACTION_DRAG_ENTERED,
                DragEvent.ACTION_DRAG_LOCATION,
                DragEvent.ACTION_DRAG_EXITED,
                DragEvent.ACTION_DRAG_ENDED,
                -> true
                DragEvent.ACTION_DROP -> {
                    val clipData = event.clipData ?: return@OnDragListener false
                    val uris =
                        buildList {
                            for (i in 0 until clipData.itemCount) {
                                clipData.getItemAt(i)?.uri?.let(::add)
                            }
                        }
                    if (uris.isEmpty()) return@OnDragListener false
                    val dragPermissions = requestDragAndDropPermissions(event)
                    importLocalArchiveUris(
                        uris = uris,
                        navigateToLocalSource = false,
                        dragPermissions = dragPermissions,
                    )
                    true
                }
                else -> false
            }
        }

    private fun importLocalArchiveUris(
        uris: List<Uri>,
        navigateToLocalSource: Boolean,
        dragPermissions: DragAndDropPermissions? = null,
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            val results =
                try {
                    uris.map { uri -> LocalArchiveImporter.importArchive(applicationContext, uri) }
                } finally {
                    dragPermissions?.release()
                }
            val successes = results.filterIsInstance<LocalArchiveImporter.ImportResult.Success>()
            val failures = results.filterIsInstance<LocalArchiveImporter.ImportResult.Failure>()
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                when {
                    successes.size == 1 -> toast("Imported ${successes.first().fileName} to Local source")
                    successes.size > 1 -> toast("Imported ${successes.size} archives to Local source")
                    failures.isNotEmpty() -> toast(failures.first().reason)
                }
                if (successes.isNotEmpty() && ::router.isInitialized) {
                    val top = router.backstack.lastOrNull()?.controller
                    if (top is BrowseSourceController &&
                        top.presenter.sourceIsInitialized &&
                        top.presenter.source.id == LocalSource.ID
                    ) {
                        top.presenter.restartPager("")
                    } else if (navigateToLocalSource) {
                        navigate(AkaNavKey.SourceBrowse(sourceId = LocalSource.ID))
                    }
                }
            }
        }
    }

    override fun onProvideAssistContent(outContent: AssistContent) {
        super.onProvideAssistContent(outContent)
        if (!::router.isInitialized) return
        when (val controller = router.backstack.lastOrNull()?.controller) {
            is MangaDetailsController -> {
                val source = controller.presenter.source as? HttpSource ?: return
                try {
                    val url = source.getMangaUrl(controller.presenter.manga)
                    if (url.isNotBlank()) {
                        outContent.webUri = url.toUri()
                    }
                } catch (t: Throwable) {
                    if (t is VirtualMachineError && t !is StackOverflowError) throw t
                    Timber.w(t, "Failed to resolve assist content URL for %s", source::class.java.name)
                }
            }
            is BrowseSourceController -> {
                if (!controller.presenter.sourceIsInitialized) return
                val source = controller.presenter.source as? HttpSource ?: return
                try {
                    val url = source.baseUrl
                    if (url.isNotBlank()) {
                        outContent.webUri = url.toUri()
                    }
                } catch (t: Throwable) {
                    if (t is VirtualMachineError && t !is StackOverflowError) throw t
                    Timber.w(t, "Failed to resolve assist content URL for %s", source::class.java.name)
                }
            }
        }
    }

    /**
     * Conductor treats [Activity.recreate] the same as a real configuration change (the
     * framework reports [isChangingConfigurations] as true during it either way), and only
     * fully destroys its Controller backstack when that's false. That's correct for a genuine
     * rotation, but when we trigger `recreate()` ourselves (e.g. from a settings change) it
     * means the entire old Controller/view graph is retained instead of released, leaking one
     * screen's worth of views per call. [recreateFully] forces the real-destroy path for those
     * self-triggered recreates while leaving rotation handling untouched.
     */
    fun recreateFully() {
        LibraryController.clearCachedUiState()
        RecentsController.clearCachedUiState()
        BrowseController.clearCachedUiState()
        recreatingForSettingsChange = true
        recreate()
    }

    override fun isChangingConfigurations(): Boolean = !recreatingForSettingsChange && super.isChangingConfigurations()

    private fun capturePredictiveBackPeek(
        view: View?,
        targetDepth: Int,
    ) {
        val target = view ?: return
        val activeWindow = window ?: return
        if (!target.isLaidOut || target.width <= 0 || target.height <= 0) return
        val decor = activeWindow.decorView
        if (decor.width <= 0 || decor.height <= 0) return

        val loc = IntArray(2)
        target.getLocationInWindow(loc)
        val left = loc[0].coerceIn(0, decor.width)
        val top = loc[1].coerceIn(0, decor.height)
        val right = (loc[0] + target.width).coerceIn(left, decor.width)
        val bottom = (loc[1] + target.height).coerceIn(top, decor.height)
        if (right <= left || bottom <= top) return

        val sourceRect = Rect(left, top, right, bottom)
        val scaledWidth = ((right - left) * 0.5f).toInt().coerceAtLeast(1)
        val scaledHeight = ((bottom - top) * 0.5f).toInt().coerceAtLeast(1)
        val bitmap =
            runCatching {
                Bitmap.createBitmap(scaledWidth, scaledHeight, Bitmap.Config.RGB_565)
            }.getOrNull() ?: return

        try {
            // PixelCopy reads GPU-backed RenderNodes and hardware bitmaps on API 26+ without crashing.
            PixelCopy.request(
                activeWindow,
                sourceRect,
                bitmap,
                { copyResult ->
                    if (copyResult != PixelCopy.SUCCESS || isFinishing || isDestroyed) {
                        bitmap.recycle()
                        return@request
                    }
                    val currentExpected =
                        if (this::router.isInitialized) (router.backstackSize - 1).coerceAtLeast(0) else 0
                    if (currentExpected < targetDepth || predictiveBackPeekStack.size >= currentExpected) {
                        bitmap.recycle()
                        return@request
                    }
                    while (predictiveBackPeekStack.size >= 8) {
                        val evicted = predictiveBackPeekStack.removeFirst()
                        if (shellState.predictiveBackPeekBitmap === evicted) {
                            shellState.predictiveBackPeekBitmap = null
                        }
                        evicted.recycle()
                    }
                    predictiveBackPeekStack.addLast(bitmap)
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (_: Exception) {
            bitmap.recycle()
        }
    }

    private fun trimPredictiveBackPeekStack(maxSize: Int) {
        val clamped = maxSize.coerceAtLeast(0)
        while (predictiveBackPeekStack.size > clamped) {
            val removed = predictiveBackPeekStack.removeLast()
            if (shellState.predictiveBackPeekBitmap === removed) {
                shellState.predictiveBackPeekBitmap = null
            }
            removed.recycle()
        }
    }

    private fun clearPredictiveBackPeekStack() {
        trimPredictiveBackPeekStack(0)
    }

    override fun onDestroy() {
        super.onDestroy()
        clearPredictiveBackPeekStack()
        overflowDialog?.dismiss()
        overflowDialog = null
        if (isBindingInitialized) {
            binding.appBar.mainActivity = null
            binding.toolbar.setNavigationOnClickListener(null)
            binding.searchToolbar.setNavigationOnClickListener(null)
        }
    }

    private fun pressingBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ViewCompat
                .getRootWindowInsets(window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
        ) {
            val target = if (isBindingInitialized) binding.root else window.decorView
            WindowInsetsControllerCompat(window, target).hide(WindowInsetsCompat.Type.ime())
        } else if (actionMode != null) {
            actionMode?.finish()
        } else if (isShimSearchExpanded() && (!isBindingInitialized || binding.cardFrame.isVisible)) {
            collapseSearchFromShell()
        } else if (shellState.searchActive && !isBindingInitialized) {
            collapseSearchFromShell()
        } else {
            backPress()
        }
    }

    override fun finish() {
        if (!preferences.backReturnsToStart().get() && this !is SearchActivity) {
            setStartingTab()
        }
        if (this !is SearchActivity) {
            SecureActivityDelegate.locked = true
        }
        saveExtras()
        super.finish()
    }

    @Suppress("DEPRECATION")
    protected open fun backPress() {
        val controller = router.backstack.lastOrNull()?.controller
        if (if (router.backstackSize == 1) controller?.handleBack() != true else !router.handleBack()) {
            if (preferences.backReturnsToStart().get() &&
                this !is SearchActivity &&
                !isOnStartingTab()
            ) {
                goToStartingTab()
            }
        }
    }

    protected val nav: NavigationBarView
        get() = binding.bottomNav ?: binding.sideNav!!

    private fun setStartingTab() {
        if (this is SearchActivity || !isBindingInitialized) return
        val tabId = currentTabId()
        if (tabId != R.id.nav_browse &&
            preferences.startingTab().get() >= 0
        ) {
            preferences.startingTab().set(
                when (tabId) {
                    R.id.nav_library -> 0
                    else -> 1
                },
            )
        }
    }

    @IdRes
    private fun startingTab(): Int =
        when (preferences.startingTab().get()) {
            0, -1 -> R.id.nav_library
            1, -2 -> R.id.nav_recents
            -3 -> R.id.nav_browse
            else -> R.id.nav_library
        }

    private fun goToStartingTab() {
        selectNavId(startingTab())
    }

    override fun invalidateOptionsMenu() {
        super.invalidateOptionsMenu()
        requestShellSync()
    }

    override fun onPreparePanel(
        featureId: Int,
        view: View?,
        menu: Menu,
    ): Boolean {
        val prepare = super.onPreparePanel(featureId, view, menu)
        if (canShowFloatingToolbar(router.backstack.lastOrNull()?.controller)) {
            val searchItem = menu.findItem(R.id.action_search)
            searchItem?.isVisible = false
        }
        setupSearchTBMenu(menu)
        requestShellSync()
        return prepare
    }

    fun setSearchTBMenuIfInvalid() {
        if (isBindingInitialized) setupSearchTBMenu(binding.toolbar.menu)
    }

    private fun setupSearchTBMenu(
        menu: Menu?,
        showAnyway: Boolean = false,
    ) {
        val toolbar = binding.searchToolbar
        val currentItemsId =
            toolbar.menu.children
                .toList()
                .map { it.itemId }
        val newMenuIds =
            menu
                ?.children
                ?.toList()
                ?.map { it.itemId }
                .orEmpty()
        menu?.children?.toList()?.let { menuItems ->
            val searchActive = toolbar.isSearchExpanded
            menuItems.forEachIndexed { index, oldMenuItem ->
                if (oldMenuItem.itemId == R.id.action_search) return@forEachIndexed
                val isVisible =
                    oldMenuItem.isVisible &&
                        (currentToolbar == toolbar || !binding.appBar.useLargeToolbar) &&
                        (!searchActive || showAnyway)
                addOrUpdateMenuItem(oldMenuItem, toolbar.menu, isVisible, currentItemsId, index)
            }
        }
        toolbar.menu.children.toList().forEach {
            if (it.itemId != R.id.action_search && !newMenuIds.contains(it.itemId)) {
                toolbar.menu.removeItem(it.itemId)
            }
        }

        // Done because sometimes ActionMenuItemViews have a width/height of 0 and never update
        val actionMenuView = toolbar.findChild<ActionMenuView>()
        if (binding.appBar.isVisible &&
            toolbar.isVisible &&
            toolbar.width > 0 &&
            actionMenuView?.children?.any { it.width == 0 } == true
        ) {
            actionMenuView.children.forEach {
                if (it !is ActionMenuItemView) return@forEach
                it.updateLayoutParams<ViewGroup.LayoutParams> {
                    width = actionButtonSize.first
                    height = actionButtonSize.second
                }
            }
            actionMenuView.requestLayout()
        }

        val controller = if (this::router.isInitialized) router.backstack.lastOrNull()?.controller else null
        if (canShowFloatingToolbar(controller)) {
            binding.toolbar.menu.removeItem(R.id.action_search)
        }
        refreshMenuSnapshot()
    }

    private fun addOrUpdateMenuItem(
        oldMenuItem: MenuItem,
        menu: Menu,
        isVisible: Boolean,
        currentItemsId: List<Int>,
        index: Int,
    ) {
        if (currentItemsId.contains(oldMenuItem.itemId)) {
            val newItem = menu.findItem(oldMenuItem.itemId) ?: return
            if (newItem.icon != oldMenuItem.icon) {
                newItem.icon = oldMenuItem.icon
            }
            if (newItem.isVisible != isVisible) {
                newItem.isVisible = isVisible
            }
            updateSubMenu(oldMenuItem, newItem)
            return
        }
        val menuItem =
            if (oldMenuItem.hasSubMenu()) {
                menu
                    .addSubMenu(
                        oldMenuItem.groupId,
                        oldMenuItem.itemId,
                        index,
                        oldMenuItem.title,
                    ).item
            } else {
                menu.add(
                    oldMenuItem.groupId,
                    oldMenuItem.itemId,
                    index,
                    oldMenuItem.title,
                )
            }
        menuItem.isVisible = isVisible
        menuItem.actionView = oldMenuItem.actionView
        menuItem.icon = oldMenuItem.icon
        menuItem.isChecked = oldMenuItem.isChecked
        updateSubMenu(oldMenuItem, menuItem)
        menuItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
    }

    @SuppressLint("RestrictedApi")
    private fun updateSubMenu(
        oldMenuItem: MenuItem,
        menuItem: MenuItem,
    ) {
        if (oldMenuItem.hasSubMenu()) {
            val oldSubMenu = oldMenuItem.subMenu ?: return
            val newMenuIds = oldSubMenu.children.toList().map { it.itemId }
            val currentItemsId =
                menuItem.subMenu
                    ?.children
                    ?.toList()
                    ?.map { it.itemId } ?: return
            var isExclusiveCheckable = false
            var isCheckable = false
            oldSubMenu.children.toList().forEachIndexed { index, oldSubMenuItem ->
                val isSubVisible = oldSubMenuItem.isVisible
                addOrUpdateMenuItem(oldSubMenuItem, menuItem.subMenu!!, isSubVisible, currentItemsId, index)
                if (!isExclusiveCheckable) {
                    isExclusiveCheckable = (oldSubMenuItem as? MenuItemImpl)?.isExclusiveCheckable ?: false
                }
                if (!isCheckable) {
                    isCheckable = oldSubMenuItem.isCheckable
                }
            }
            oldSubMenu.children.firstOrNull()?.let { firstItem ->
                menuItem.subMenu?.setGroupCheckable(firstItem.groupId, isCheckable, isExclusiveCheckable)
            }
            menuItem.subMenu?.children?.toList()?.forEach {
                if (!newMenuIds.contains(it.itemId)) {
                    menuItem.subMenu?.removeItem(it.itemId)
                }
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            // Initialize option to open catalogue settings.
            R.id.action_more -> {
                if (overflowDialog != null) return false
                val overflowDialog = OverflowDialog(this)
                this.overflowDialog = overflowDialog
                overflowDialog.blurBehindWindow(
                    window,
                    onDismiss = {
                        this.overflowDialog = null
                    },
                )
                overflowDialog.show()
            }
            else -> return super.onOptionsItemSelected(item)
        }
        return super.onOptionsItemSelected(item)
    }

    fun showSettings() {
        navigate(AkaNavKey.SettingsMain)
    }

    fun showAbout() {
        navigate(AkaNavKey.About)
    }

    fun showStats() {
        navigate(AkaNavKey.Stats)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        ev?.let {
            gestureDetector?.onTouchEvent(it)
            if (::router.isInitialized) {
                (router.backstack.lastOrNull()?.controller as? LibraryController)?.handleGeneralEvent(it)
            }
        }
        if (ev?.action == MotionEvent.ACTION_DOWN) {
            if (snackBar != null && snackBar!!.isShown) {
                val sRect = Rect()
                snackBar!!.view.getGlobalVisibleRect(sRect)

                val extRect: Rect? = if (extraViewForUndo != null) Rect() else null
                extraViewForUndo?.getGlobalVisibleRect(extRect)
                // This way the snackbar will only be dismissed if
                // the user clicks outside it.
                if (canDismissSnackBar &&
                    !sRect.contains(ev.x.toInt(), ev.y.toInt()) &&
                    (extRect == null || !extRect.contains(ev.x.toInt(), ev.y.toInt()))
                ) {
                    snackBar?.dismiss()
                    snackBar = null
                    extraViewForUndo = null
                }
            } else if (snackBar != null) {
                snackBar = null
                extraViewForUndo = null
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    protected fun canShowFloatingToolbar(controller: Controller?) = (controller is FloatingSearchInterface && controller.showFloatingBar())

    /**
     * Resyncs the app bar's toolbar mode and the floating search toolbar's menu with the
     * currently visible controller. Needed after a config change (e.g. entering/exiting
     * split screen or a smaller freeform window) since [ExpandedAppBarLayout] can't reach
     * [router] itself to know which controller is actually showing.
     */
    fun refreshToolbarMode() {
        val controller = if (this::router.isInitialized) router.backstack.lastOrNull()?.controller else null
        binding.appBar.setToolbarModeBy(controller)
        setFloatingToolbar(canShowFloatingToolbar(controller), changeBG = false)
        requestShellSync()
    }

    /**
     * Source id the topmost controller is showing content for, if any. Used to combine the
     * global incognito toggle with per-extension incognito state - e.g. by [MiniSearchView]
     * to put the keyboard into incognito mode while searching on such a screen.
     */
    fun currentIncognitoSourceId(): Long? = if (this::router.isInitialized) router.currentIncognitoSourceId() else null

    /**
     * Updates the toolbar incognito badge, taking into account both the global incognito
     * toggle and any per-extension incognito state for the source currently on screen.
     */
    private fun updateIncognitoBadge() {
        if (!isBindingInitialized) return
        val sourceId = currentIncognitoSourceId()
        val incognito = isIncognitoModeForSource(sourceId, preferences)
        if (incognito != shellState.incognitoVisible) {
            shellState.incognitoVisible = incognito
        }
        binding.toolbar.setIncognitoMode(incognito)
        binding.searchToolbar.setIncognitoMode(incognito)
        SecureActivityDelegate.setSecure(this, sourceId)
        requestShellSync()
    }

    protected open fun syncActivityViewWithController(
        to: Controller?,
        from: Controller? = null,
        isPush: Boolean = false,
    ) {
        if (from is DialogController || to is DialogController) {
            return
        }
        val isControllerSwitch = from != null && from != to
        val leavingSearch = isControllerSwitch && to !is SearchControllerInterface
        val expectsTabs = (to as? TabbedInterface)?.showTabs() == true
        val onRoot = router.backstackSize == 1

        if (isBindingInitialized) {
            if (leavingSearch) {
                from.removeQueryListener()
                suppressActionViewCollapseCallback = true
                try {
                    if (binding.searchToolbar.searchItem?.isActionViewExpanded == true) {
                        binding.searchToolbar.searchItem?.collapseActionView()
                    }
                    val toolbarSearch = binding.toolbar.menu.findItem(R.id.action_search)
                    if (toolbarSearch?.isActionViewExpanded == true) {
                        toolbarSearch.collapseActionView()
                    }
                } finally {
                    suppressActionViewCollapseCallback = false
                }
            }
            if (isControllerSwitch) {
                binding.searchToolbar.searchView?.queryHint = null
            }
            if (!expectsTabs) {
                binding.tabsFrameLayout.alpha = 0f
                binding.tabsFrameLayout.isVisible = false
                binding.mainTabs.clearOnTabSelectedListeners()
                binding.mainTabs.removeAllTabs()
            }
            if (to !is LibraryController) {
                binding.toolbarFilterButton.isVisible = false
            }
            val navIcon = if (onRoot) searchDrawable else backDrawable
            binding.toolbar.navigationIcon = if (onRoot) null else backDrawable
            binding.searchToolbar.navigationIcon =
                when {
                    to is SmallToolbarInterface && canShowFloatingToolbar(to) -> backDrawable
                    binding.appBar.useLargeToolbar -> searchDrawable
                    else -> navIcon
                }
            binding.searchToolbar.subtitle = null
        }

        val nextTitle =
            runCatching {
                (to as? BaseController<*>)?.getTitle()
                    ?: (to as? SettingsController)?.getTitle()
            }.getOrNull()
        val nextSearchTitle =
            runCatching {
                (to as? BaseController<*>)?.getSearchTitle()
                    ?: (to as? SettingsController)?.getSearchTitle()
            }.getOrNull()
        val nextSubtitle =
            if (isBindingInitialized) {
                binding.searchToolbar.subtitle?.toString()?.takeIf { it.isNotBlank() }
            } else {
                null
            }

        Snapshot.withMutableSnapshot {
            setFloatingToolbar(canShowFloatingToolbar(to))
            if (nextTitle != null) {
                shellState.title = nextTitle
            }
            shellState.subtitle = nextSubtitle
            if (nextSearchTitle != null) {
                shellState.searchTitleText = nextSearchTitle
                shellState.searchHint = nextSearchTitle
            } else if (isControllerSwitch) {
                shellState.searchTitleText = null
                shellState.searchHint = ""
            }
            if (leavingSearch) {
                shellState.searchActive = false
                shellState.compactSearchMode = false
                if (onRoot) {
                    shellState.searchQuery = ""
                }
            }
            if (to !is LibraryController) {
                shellState.filterButtonVisible = false
                shellState.searchShowAllCategoriesVisible = false
                shellState.searchShowAllCategoriesChecked = false
                shellState.onSearchShowAllCategoriesClick = null
            }
            shellState.showTabs = expectsTabs
            if (!expectsTabs) {
                shellState.tabs = emptyList()
            } else if (isBindingInitialized && binding.tabsFrameLayout.isVisible && binding.mainTabs.tabCount > 0) {
                syncTabsFromShim()
            }
            shellState.stackSize = router.backstackSize
            shellState.bottomNavVisible = this !is SearchActivity && !hideBottomNav
            shellState.selectedMainTab =
                when (currentTabId()) {
                    R.id.nav_recents -> MainTab.Recents
                    R.id.nav_browse -> MainTab.Browse
                    else -> MainTab.Library
                }
            shellState.appBarVisible = to !is OnboardingController
            shellState.appBarContainerColor = null
            shellState.toolbarTitleAlpha = null
            shellState.statusBarTransparent = false
            shellState.clearSheetBackdrop()
            shellState.appBarScrollProgress = 0f
            shellState.bottomBarHiddenProgress = 0f
            refreshMenuSnapshot()
        }
        reEnableBackPressedCallBack()
        requestShellSync()

        nav.visibility = if (!hideBottomNav) View.VISIBLE else nav.visibility
        if (nav == binding.sideNav) {
            nav.isVisible = !hideBottomNav
            updateControllersWithSideNavChanges(from)
            nav.alpha = 1f
        } else {
            animationSet?.cancel()
            animationSet = AnimatorSet()
            val alphaAnimation =
                ValueAnimator.ofFloat(
                    nav.alpha,
                    if (hideBottomNav) 0f else 1f,
                )
            alphaAnimation.addUpdateListener { valueAnimator ->
                nav.alpha = valueAnimator.animatedValue as Float
            }
            alphaAnimation.doOnEnd {
                nav.isVisible = !hideBottomNav
                binding.bottomView?.visibility =
                    if (hideBottomNav) {
                        View.GONE
                    } else {
                        binding.bottomView?.visibility
                            ?: View.GONE
                    }
            }
            alphaAnimation.duration = 150
            animationSet?.playTogether(alphaAnimation)
            animationSet?.start()
        }
    }

    private fun updateControllersWithSideNavChanges(extraController: Controller? = null) {
        if (!isBindingInitialized || !this::router.isInitialized || this is SearchActivity) return
        val controllers =
            (router.backstack.map { it?.controller } + extraController)
                .filterNotNull()
                .distinct()
        controllers.forEach { controller ->
            if (controller.view?.layoutParams is ViewGroup.MarginLayoutParams) {
                controller.view?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    if (marginStart != 0) marginStart = 0
                }
            }
            when (controller) {
                is LibraryController -> controller.onSideNavWidthChanged()
                is RecentsController -> if (controller.isControllerVisible) controller.setupTabs(false)
                else -> Unit
            }
        }
    }

    fun showTabBar(
        show: Boolean,
        @Suppress("UNUSED_PARAMETER") animate: Boolean = true,
    ) {
        if (!isBindingInitialized) {
            Snapshot.withMutableSnapshot {
                shellState.showTabs = show
                if (!show) shellState.tabs = emptyList()
            }
            requestShellSync()
            return
        }
        if (show) {
            binding.tabsFrameLayout.alpha = 1f
            binding.tabsFrameLayout.isVisible = true
            binding.mainTabs.removeOnTabSelectedListener(shellTabSelectedListener)
            binding.mainTabs.addOnTabSelectedListener(shellTabSelectedListener)
            Snapshot.withMutableSnapshot {
                syncTabsFromShim()
            }
        } else {
            binding.tabsFrameLayout.alpha = 0f
            binding.tabsFrameLayout.isVisible = false
            binding.mainTabs.clearOnTabSelectedListeners()
            binding.mainTabs.removeAllTabs()
            Snapshot.withMutableSnapshot {
                shellState.showTabs = false
                shellState.tabs = emptyList()
            }
        }
        requestShellSync()
    }

    private fun updateRecentsBadge(downloading: Boolean = downloadManager.isRunning) {
        val manager = downloadManager
        downloadManagerInitialized = true
        val hasQueue = downloading || manager.hasQueue()
        val queueSize = manager.queue.size
        cachedDownloadQueueSize = queueSize
        cachedHasDownloadQueue = hasQueue
        cachedIsDownloading = downloading
        applyRecentsBadge(
            downloadQueueSize = queueSize,
            hasDownloadQueue = hasQueue,
            downloading = downloading,
        )
    }

    private fun applyRecentsBadge(
        downloadQueueSize: Int,
        hasDownloadQueue: Boolean,
        downloading: Boolean,
    ) {
        val spec =
            resolveRecentsBadge(
                downloadQueueSize = downloadQueueSize,
                hasDownloadQueue = hasDownloadQueue,
                isDownloading = downloading,
                unseenUpdatesCount = preferences.unseenUpdatesCount().get(),
            )
        if (spec.count == shellState.recentsBadge &&
            downloading == shellState.recentsBadgeIsDownloading &&
            spec.muted == shellState.recentsBadgeMuted
        ) {
            return
        }
        shellState.recentsBadge = spec.count
        shellState.recentsBadgeIsDownloading = downloading
        shellState.recentsBadgeMuted = spec.muted
        if (!isBindingInitialized) return
        if (spec.count > 0) {
            val badge = nav.getOrCreateBadge(R.id.nav_recents)
            badge.number = spec.count
            badge.backgroundColor = if (spec.muted) Color.GRAY else -870219
        } else {
            nav.removeBadge(R.id.nav_recents)
        }
    }

    private fun refreshRecentsBadgeAsync() {
        if (downloadBadgeRefreshJob?.isActive == true) return
        downloadBadgeRefreshJob =
            lifecycleScope.launch(AppGraph.get().dispatchers.io) {
                val manager = downloadManager
                downloadManagerInitialized = true
                val downloading = manager.isRunning
                val queueSize = manager.queue.size
                val hasQueue = downloading || manager.hasQueue()
                withContext(Dispatchers.Main) {
                    cachedDownloadQueueSize = queueSize
                    cachedHasDownloadQueue = hasQueue
                    cachedIsDownloading = downloading
                    applyRecentsBadge(
                        downloadQueueSize = queueSize,
                        hasDownloadQueue = hasQueue,
                        downloading = downloading,
                    )
                }
            }
    }

    fun downloadStatusChanged(downloading: Boolean) {
        lifecycleScope.launchUI {
            val hasQueue = downloading || downloadManager.hasQueue()
            updateRecentsBadge(downloading)
            if (isBindingInitialized && hasQueue) {
                showDLQueueTutorial()
            }
        }
    }

    private fun postToMain(block: () -> Unit) {
        window.decorView.post(block)
    }

    private fun navGestureRect(): Rect {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val navHeight =
            if (isBindingInitialized) {
                nav.height.takeIf { it > 0 } ?: 80.dpToPx
            } else {
                80.dpToPx
            }
        val navWidth =
            if (isBindingInitialized) {
                nav.width.takeIf { it > 0 } ?: 80.dpToPx
            } else {
                80.dpToPx
            }
        return if (shellState.isTablet) {
            Rect(0, 0, navWidth, height)
        } else {
            Rect(0, height - navHeight, width, height)
        }
    }

    private fun selectNavId(
        @IdRes id: Int,
    ): Boolean {
        if (!isBindingInitialized) {
            shellState.selectedMainTab =
                when (id) {
                    R.id.nav_recents, R.id.nav_summary, R.id.nav_ungrouped, R.id.nav_history, R.id.nav_updates -> MainTab.Recents
                    R.id.nav_browse -> MainTab.Browse
                    else -> MainTab.Library
                }
            return true
        }
        nav.selectedItemId = id
        return true
    }

    private fun onNavItemChosen(id: Int): Boolean {
        val currentController = router.backstack.lastOrNull()?.controller
        if (id == R.id.nav_settings) {
            showSettings()
            return false
        }
        if (!continueSwitchingTabs && currentController is BottomNavBarInterface) {
            if (!currentController.canChangeTabs {
                    continueSwitchingTabs = true
                    if (isBindingInitialized) nav.selectedItemId = id
                }
            ) {
                return false
            }
        }
        continueSwitchingTabs = false
        val currentRoot = router.backstack.firstOrNull()
        when (id) {
            R.id.nav_summary, R.id.nav_ungrouped, R.id.nav_history, R.id.nav_updates -> {
                val recentsType =
                    when (id) {
                        R.id.nav_summary -> RecentsViewType.GroupedAll
                        R.id.nav_ungrouped -> RecentsViewType.UngroupedAll
                        R.id.nav_history -> RecentsViewType.History
                        else -> RecentsViewType.Updates
                    }
                val updatePlace = {
                    val controller =
                        router.backstack.firstOrNull()?.controller as? RecentsController
                    controller?.setViewType(recentsType)
                    controller?.hideSheet()
                    if (isBindingInitialized) {
                        binding.mainTabs.run { selectTab(getTabAt(recentsType.mainValue)) }
                    }
                }
                if (currentRoot?.tag()?.toIntOrNull() != R.id.nav_recents) {
                    replaceRoot(AkaNavKey.Recents(viewType = recentsType.mainValue))
                } else {
                    val controller =
                        router.backstack.firstOrNull()?.controller as? RecentsController
                    if (controller?.presenter?.viewType != recentsType) {
                        updatePlace()
                    } else if (router.backstackSize == 1) {
                        controller.toggleSheet()
                    }
                }
                return true
            }
        }
        if (currentRoot?.tag()?.toIntOrNull() != id) {
            replaceRoot(
                when (id) {
                    R.id.nav_library -> AkaNavKey.Library
                    R.id.nav_recents -> AkaNavKey.Recents()
                    else -> AkaNavKey.Browse
                },
            )
        } else if (currentRoot.tag()?.toIntOrNull() == id) {
            if (router.backstackSize == 1) {
                val controller =
                    router.getControllerWithTag(id.toString()) as? BottomSheetController
                controller?.toggleSheet()
            }
        }
        return id != R.id.nav_recents || (isBindingInitialized && (nav as? NavigationRailView)?.isExpanded != true)
    }

    fun onMainTabSelected(tab: MainTab) {
        if (this is SearchActivity) return
        val id =
            when (tab) {
                MainTab.Library -> R.id.nav_library
                MainTab.Recents -> R.id.nav_recents
                MainTab.Browse -> R.id.nav_browse
            }
        navigateToNavId(id)
    }

    fun onMainRecentsSubSelected(item: MainRecentsItem) {
        if (this is SearchActivity) return
        val id =
            when (item) {
                MainRecentsItem.Summary -> R.id.nav_summary
                MainRecentsItem.Ungrouped -> R.id.nav_ungrouped
                MainRecentsItem.History -> R.id.nav_history
                MainRecentsItem.Updates -> R.id.nav_updates
            }
        navigateToNavId(id)
    }

    private fun navigateToNavId(
        @IdRes id: Int,
    ) {
        if (!isBindingInitialized) {
            selectNavId(id)
            return
        }
        if (nav.selectedItemId != id) {
            nav.selectedItemId = id
        } else {
            onNavItemChosen(id)
        }
    }

    fun onMainTabLongPress(tab: MainTab) {
        when (tab) {
            MainTab.Library -> {
                showNotificationPermissionPrompt(true) {
                    if (!LibraryUpdateJob.isRunning(this)) {
                        LibraryUpdateJob.startNow(this)
                        lifecycleScope.launch {
                            val result =
                                shellState.snackbarHostState.showSnackbar(
                                    message = getString(R.string.updating_library),
                                    actionLabel = getString(R.string.cancel),
                                    duration = SnackbarDuration.Long,
                                )
                            if (result == SnackbarResult.ActionPerformed) {
                                LibraryUpdateJob.stop(this@MainActivity)
                                lifecycleScope.launchUI {
                                    NotificationReceiver.dismissNotification(
                                        this@MainActivity,
                                        Notifications.ID_LIBRARY_PROGRESS,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            MainTab.Recents -> {
                if (shellState.isTablet && shellState.sideRailExpanded) {
                    selectNavId(R.id.nav_recents)
                    postToMain {
                        val controller =
                            router.backstack.firstOrNull()?.controller as? BottomSheetController
                        controller?.showSheet()
                    }
                } else {
                    lifecycleScope.launchUI {
                        val lastReadChapter =
                            db.getHistoryUngrouped("", 0, true).executeOnIO().maxByOrNull { it.history.last_read }
                        lastReadChapter ?: return@launchUI
                        val manga = lastReadChapter.manga
                        val activity = this@MainActivity
                        val chapter = lastReadChapter.chapter
                        activity.apply { startActivity(ReaderActivity.newIntent(activity, manga, chapter)) }
                    }
                    if (currentTabId() != R.id.nav_recents) {
                        selectNavId(R.id.nav_recents)
                    }
                }
            }
            MainTab.Browse -> {
                if (currentTabId() != R.id.nav_browse) {
                    selectNavId(R.id.nav_browse)
                }
                navigate(AkaNavKey.GlobalSearch())
            }
        }
    }

    fun onSideRailToggle() {
        preferences.sideNavExpanded().toggle()
    }

    fun onShellTabSelected(index: Int) {
        if (!isBindingInitialized) return
        binding.mainTabs.getTabAt(index)?.let { binding.mainTabs.selectTab(it) }
        requestShellSync()
    }

    fun onShellFilterClick() {
        if (!isBindingInitialized) return
        binding.toolbarFilterButton.performClick()
        requestShellSync()
    }

    open fun onMainNavIconClick() {
        onBackPressedDispatcher.onBackPressed()
    }

    open fun onSearchNavIconClick() {
        if (shellState.searchActive) {
            collapseSearchFromShell()
            return
        }
        if (!this::router.isInitialized) return
        val rootSearchController = router.backstack.lastOrNull()?.controller
        val useLarge =
            if (isBindingInitialized) binding.appBar.useLargeToolbar else shellState.useLargeToolbar
        if ((
                rootSearchController is RootSearchInterface ||
                    (isBindingInitialized && currentToolbar != binding.searchToolbar && useLarge)
            ) &&
            rootSearchController !is SmallToolbarInterface
        ) {
            expandSearchNow()
        } else {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    fun handleAppBarNavigationClick() {
        if (shellState.searchActive) {
            onSearchNavIconClick()
        } else {
            onMainNavIconClick()
        }
    }

    private fun isShimSearchExpanded(): Boolean {
        if (!isBindingInitialized) return shellState.searchActive
        val searchToolbarExpanded = binding.searchToolbar.searchItem?.isActionViewExpanded == true
        val toolbarExpanded =
            binding.toolbar.menu
                .findItem(R.id.action_search)
                ?.isActionViewExpanded == true
        return searchToolbarExpanded || toolbarExpanded
    }

    private fun currentSearchItem(): MenuItem? {
        if (!isBindingInitialized) return null
        val searchToolbarItem = binding.searchToolbar.searchItem
        val toolbarItem = binding.toolbar.menu.findItem(R.id.action_search)
        return if (shellState.floatingSearch) {
            searchToolbarItem ?: toolbarItem
        } else {
            toolbarItem ?: searchToolbarItem
        }
    }

    private fun activeSearchView(): androidx.appcompat.widget.SearchView? {
        if (!isBindingInitialized) return null
        return if (shellState.floatingSearch) {
            binding.searchToolbar.searchView ?: binding.toolbar.searchViewCompat()
        } else {
            binding.toolbar.searchViewCompat() ?: binding.searchToolbar.searchView
        }
    }

    private fun Toolbar.searchViewCompat(): androidx.appcompat.widget.SearchView? =
        menu.findItem(R.id.action_search)?.actionView as? androidx.appcompat.widget.SearchView

    fun expandSearchNow() {
        if (!isBindingInitialized) return
        val item = currentSearchItem() ?: return
        if (!item.isActionViewExpanded) {
            item.expandActionView()
        }
        shellState.searchActive = true
        requestShellSync()
    }

    fun collapseSearchFromShell() {
        if (!isBindingInitialized) {
            shellState.searchActive = false
            shellState.searchQuery = ""
            requestShellSync()
            return
        }
        activeSearchView()?.setQuery("", false)
        val item = currentSearchItem()
        if (item?.isActionViewExpanded == true) {
            item.collapseActionView()
        } else {
            shellState.searchActive = false
        }
        requestShellSync()
    }

    fun onShellSearchQueryChange(text: String) {
        shellState.searchQuery = text
        if (!isBindingInitialized) return
        if (!shellState.searchActive) {
            expandSearchNow()
        }
        val searchView = activeSearchView() ?: return
        if (searchView.query.toString() != text) {
            searchView.setQuery(text, false)
        }
    }

    private fun onShellSearchSubmit(text: String) {
        shellState.searchQuery = text
        if (isBindingInitialized) {
            if (!shellState.searchActive) {
                expandSearchNow()
            }
            activeSearchView()?.setQuery(text, true)
        }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val token = currentFocus?.windowToken ?: window.decorView.windowToken
        imm?.hideSoftInputFromWindow(token, 0)
        val target = if (isBindingInitialized) binding.root else window.decorView
        WindowInsetsControllerCompat(window, target).hide(WindowInsetsCompat.Type.ime())
    }

    fun onShellSearchLongPress() {
        if (!isBindingInitialized || !this::router.isInitialized) return
        expandSearchNow()
        val visibleController = router.backstack.lastOrNull()?.controller as? BaseController<*>
        val longClickQuery = visibleController?.onSearchActionViewLongClickQuery()
        val searchView = activeSearchView()
        if (longClickQuery != null) {
            searchView?.setQuery(longClickQuery, true)
            return
        }
        val clipboard: ClipboardManager? = getSystemService()
        if (clipboard != null && clipboard.hasPrimaryClip()) {
            clipboard.primaryClip?.getItemAt(0)?.text?.let { text ->
                searchView?.setQuery(text, true)
            }
        }
    }

    fun dispatchShellMenuItem(id: Int) {
        if (!isBindingInitialized) return
        val item =
            currentToolbar?.menu?.findItem(id)
                ?: binding.toolbar.menu.findItem(id)
                ?: binding.searchToolbar.menu.findItem(id)
                ?: return
        val controller = if (this::router.isInitialized) router.backstack.lastOrNull()?.controller else null
        if (controller?.onOptionsItemSelected(item) != true) {
            onOptionsItemSelected(item)
        }
        requestShellSync()
    }

    fun finishShellActionMode() {
        actionMode?.finish()
        requestShellSync()
    }

    fun dispatchShellActionModeItem(id: Int) {
        val mode = actionMode ?: return
        val item = mode.menu.findItem(id) ?: return
        shellActionModeCallback?.onActionItemClicked(mode, item)
        requestShellSync()
    }

    @SuppressLint("RestrictedApi")
    private fun MenuItem.wantsActionButton(): Boolean {
        val impl = this as? MenuItemImpl
        return if (impl != null) {
            impl.requiresActionButton() || impl.requestsActionButton() || impl.isActionButton
        } else {
            icon != null
        }
    }

    @SuppressLint("RestrictedApi")
    private fun MenuItem.toShellMenuItem(): ShellMenuItem {
        val subItems =
            if (hasSubMenu()) {
                subMenu
                    ?.let { menuSnapshotFrom(it, excludeSearch = false) }
                    .orEmpty()
            } else {
                emptyList()
            }
        return ShellMenuItem(
            id = itemId,
            title = title?.toString(),
            icon = icon,
            enabled = isEnabled,
            isActionButton = wantsActionButton(),
            isCheckable = isCheckable,
            isChecked = isChecked,
            hasSubMenu = hasSubMenu(),
            subMenuItems = subItems,
        )
    }

    private fun menuMatchesSnapshot(
        menu: Menu?,
        existing: List<ShellMenuItem>,
        excludeSearch: Boolean,
    ): Boolean {
        if (menu == null) return existing.isEmpty()
        var matchIndex = 0
        val size = menu.size()
        for (i in 0 until size) {
            val item = menu.getItem(i)
            if (!item.isVisible || (excludeSearch && item.itemId == R.id.action_search)) continue
            if (matchIndex >= existing.size) return false
            val current = existing[matchIndex]
            if (item.itemId != current.id ||
                item.isEnabled != current.enabled ||
                item.wantsActionButton() != current.isActionButton ||
                item.isCheckable != current.isCheckable ||
                item.isChecked != current.isChecked ||
                item.hasSubMenu() != current.hasSubMenu ||
                item.icon !== current.icon ||
                item.title?.toString() != current.title
            ) {
                return false
            }
            if (item.hasSubMenu() && !menuMatchesSnapshot(item.subMenu, current.subMenuItems, excludeSearch = false)) {
                return false
            }
            matchIndex++
        }
        return matchIndex == existing.size
    }

    private fun menuSnapshotFrom(
        menu: Menu?,
        excludeSearch: Boolean = true,
    ): List<ShellMenuItem> {
        if (menu == null) return emptyList()
        val result = ArrayList<ShellMenuItem>(menu.size())
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            if (!item.isVisible || (excludeSearch && item.itemId == R.id.action_search)) continue
            result.add(item.toShellMenuItem())
        }
        return result
    }

    private fun syncActionModeSnapshot() {
        val mode = actionMode ?: return
        val title = mode.title?.toString()
        if (title != shellState.actionModeTitle) {
            shellState.actionModeTitle = title
        }
        if (lastActionModeSignature.isNotEmpty() && menuMatchesSnapshot(mode.menu, shellState.actionModeItems, excludeSearch = false)) {
            return
        }
        val items = menuSnapshotFrom(mode.menu, excludeSearch = false)
        lastActionModeSignature = "synced"
        shellState.actionModeItems = items
    }

    private fun refreshMenuSnapshot() {
        if (!isBindingInitialized) return
        val menu = currentToolbar?.menu ?: binding.toolbar.menu
        if (lastMenuSignature.isNotEmpty() && menuMatchesSnapshot(menu, shellState.menuItems, excludeSearch = true)) {
            val hasSearch = currentSearchItem() != null
            if (hasSearch != shellState.hasSearch) {
                shellState.hasSearch = hasSearch
            }
            return
        }
        val items = menuSnapshotFrom(menu, excludeSearch = true)
        lastMenuSignature = "synced"
        shellState.menuItems = items
        val hasSearch = currentSearchItem() != null
        if (hasSearch != shellState.hasSearch) {
            shellState.hasSearch = hasSearch
        }
    }

    private fun attachSearchWatcher(searchView: androidx.appcompat.widget.SearchView?) {
        if (searchView == null) return
        val editText =
            searchView.findViewById<EditText>(androidx.appcompat.R.id.search_src_text) ?: return
        if (editText.getTag(R.id.action_search) == true) return
        editText.setTag(R.id.action_search, true)
        editText.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence?,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {
                }

                override fun onTextChanged(
                    s: CharSequence?,
                    start: Int,
                    before: Int,
                    count: Int,
                ) {
                }

                override fun afterTextChanged(s: Editable?) {
                    val text = s?.toString().orEmpty()
                    if (text != shellState.searchQuery) {
                        shellState.searchQuery = text
                    }
                }
            },
        )
    }

    private fun syncTabsFromShim() {
        val tabsVisible = binding.tabsFrameLayout.isVisible && binding.mainTabs.tabCount > 0
        if (!tabsVisible) {
            if (shellState.showTabs) {
                shellState.showTabs = false
                shellState.tabs = emptyList()
            }
            return
        }
        val count = binding.mainTabs.tabCount
        val existing = shellState.tabs
        var changed = existing.size != count
        if (!changed) {
            for (i in 0 until count) {
                val label = binding.mainTabs.getTabAt(i)?.text?.toString().orEmpty()
                if (label != existing[i]) {
                    changed = true
                    break
                }
            }
        }
        if (changed) {
            shellState.tabs =
                List(count) { i ->
                    binding.mainTabs.getTabAt(i)?.text?.toString().orEmpty()
                }
        }
        val selectedTab = binding.mainTabs.selectedTabPosition.coerceIn(0, count - 1)
        if (selectedTab != shellState.selectedTabIndex) {
            shellState.selectedTabIndex = selectedTab
        }
        if (!shellState.showTabs) {
            shellState.showTabs = true
        }
    }

    fun syncShellFromShim() {
        if (!isBindingInitialized || !this::router.isInitialized) return
        attachSearchWatcher(binding.searchToolbar.searchView)
        attachSearchWatcher(binding.toolbar.searchViewCompat())
        Snapshot.withMutableSnapshot {
            val topController = router.backstack.lastOrNull()?.controller
            val stackSize = router.backstackSize
            if (stackSize != shellState.stackSize) shellState.stackSize = stackSize
            val isSearch = this is SearchActivity
            if (isSearch != shellState.isSearchActivity) shellState.isSearchActivity = isSearch
            val useLarge = binding.appBar.useLargeToolbar
            if (useLarge != shellState.useLargeToolbar) shellState.useLargeToolbar = useLarge
            val floatingSearch = canShowFloatingToolbar(topController)
            if (floatingSearch != shellState.floatingSearch) shellState.floatingSearch = floatingSearch
            val smallToolbar = topController is SmallToolbarInterface
            if (smallToolbar != shellState.smallToolbar) shellState.smallToolbar = smallToolbar
            val hasSearch = currentSearchItem() != null
            if (hasSearch != shellState.hasSearch) shellState.hasSearch = hasSearch
            val appBarVisible = topController !is OnboardingController && binding.appBar.isVisible
            if (appBarVisible != shellState.appBarVisible) shellState.appBarVisible = appBarVisible
            val bg = binding.appBar.backgroundColor
            val appBarSolid = bg == null || Color.alpha(bg) > 0
            if (appBarSolid != shellState.appBarSolid) shellState.appBarSolid = appBarSolid
            val tablet = isTablet()
            if (tablet != shellState.isTablet) shellState.isTablet = tablet
            val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val sideRailExpanded = preferences.sideNavExpanded().get() || portrait
            if (sideRailExpanded != shellState.sideRailExpanded) shellState.sideRailExpanded = sideRailExpanded
            val sideNavIconAlignment = preferences.sideNavIconAlignment().get()
            if (sideNavIconAlignment != shellState.sideNavIconAlignment) shellState.sideNavIconAlignment = sideNavIconAlignment
            val showSideRailToggle = !portrait
            if (showSideRailToggle != shellState.showSideRailToggle) shellState.showSideRailToggle = showSideRailToggle
            val bottomNavVisible = !isSearch && !hideBottomNav
            if (bottomNavVisible != shellState.bottomNavVisible) shellState.bottomNavVisible = bottomNavVisible
            val selectedMainTab =
                when (currentTabId()) {
                    R.id.nav_recents -> MainTab.Recents
                    R.id.nav_browse -> MainTab.Browse
                    else -> MainTab.Library
                }
            if (selectedMainTab != shellState.selectedMainTab) shellState.selectedMainTab = selectedMainTab
            val recentsController = router.backstack.firstOrNull()?.controller as? RecentsController
            val recentsItem = recentsController?.getViewType()?.let { MainRecentsItem.fromMainValue(it.mainValue) }
            if (recentsItem != shellState.recentsItem) shellState.recentsItem = recentsItem
            val incognitoVisible = isIncognitoModeForSource(currentIncognitoSourceId(), preferences)
            if (incognitoVisible != shellState.incognitoVisible) shellState.incognitoVisible = incognitoVisible
            val browseBadge = preferences.extensionUpdatesCount().get()
            if (browseBadge != shellState.browseBadge) shellState.browseBadge = browseBadge
            if (downloadManagerInitialized) {
                updateRecentsBadge(downloadManager.isRunning)
            } else {
                applyRecentsBadge(cachedDownloadQueueSize, cachedHasDownloadQueue, cachedIsDownloading)
                refreshRecentsBadgeAsync()
            }

            val expanded = isShimSearchExpanded()
            if (expanded != shellState.searchActive) {
                shellState.searchActive = expanded
            }
            val searchView = activeSearchView()
            val query = searchView?.query?.toString()
            if (query != null && query != shellState.searchQuery && !expanded) {
                shellState.searchQuery = query
            }
            val hint = searchView?.queryHint?.toString()
            val effectiveHint =
                hint?.takeIf { it.isNotEmpty() }
                    ?: shellState.searchTitleText?.takeIf { it.isNotEmpty() }
                    ?: ""
            if (effectiveHint != shellState.searchHint) {
                shellState.searchHint = effectiveHint
            }
            val compactSearch = binding.appBar.compactSearchMode
            if (compactSearch != shellState.compactSearchMode) shellState.compactSearchMode = compactSearch
            val filterVisible = binding.toolbarFilterButton.isVisible
            if (filterVisible != shellState.filterButtonVisible) shellState.filterButtonVisible = filterVisible

            syncTabsFromShim()

            val activityTitle = title?.toString().orEmpty()
            if (activityTitle != shellState.title) {
                shellState.title = activityTitle
            }
            val subtitle = binding.searchToolbar.subtitle?.toString()?.takeIf { it.isNotBlank() }
            if (subtitle != shellState.subtitle) {
                shellState.subtitle = subtitle
            }
            if (topController !is LibraryController && topController !is DialogController) {
                if (shellState.searchShowAllCategoriesVisible) shellState.searchShowAllCategoriesVisible = false
                if (shellState.searchShowAllCategoriesChecked) shellState.searchShowAllCategoriesChecked = false
                if (shellState.onSearchShowAllCategoriesClick != null) shellState.onSearchShowAllCategoriesClick = null
            }

            refreshMenuSnapshot()
            if (actionMode != null) {
                syncActionModeSnapshot()
            }
        }
    }

    private fun whatsNewSheet() =
        MaterialMenuSheet(
            this,
            listOf(
                MaterialMenuSheet.MenuSheetItem(
                    0,
                    textRes = R.string.whats_new_this_release,
                    drawable = R.drawable.ic_new_releases_outline_24dp,
                ),
                MaterialMenuSheet.MenuSheetItem(
                    1,
                    textRes = R.string.close,
                    drawable = R.drawable.ic_close_24dp,
                ),
            ),
            title = getString(R.string.updated_to_, BuildConfig.VERSION_NAME),
            showDivider = true,
            selectedId = 0,
            onMenuItemClicked = { _, item ->
                if (item == 0) {
                    try {
                        val intent =
                            Intent(
                                Intent.ACTION_VIEW,
                                RELEASE_URL.toUri(),
                            )
                        startActivity(intent)
                    } catch (e: Throwable) {
                        toast(e.message)
                    }
                }
                true
            },
        )

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        private var startingX = 0f
        private var startingY = 0f

        override fun onDown(e: MotionEvent): Boolean {
            startingX = e.x
            startingY = e.y
            return true
        }

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float,
        ): Boolean {
            if (!::router.isInitialized) return false
            var result = false
            val diffY = e2.y - startingY
            val diffX = e2.x - startingX
            if (abs(diffX) <= abs(diffY)) {
                val sheetRect = navGestureRect()
                if (sheetRect.contains(startingX.toInt(), startingY.toInt()) &&
                    abs(diffY) > Companion.SWIPE_THRESHOLD &&
                    abs(velocityY) > Companion.SWIPE_VELOCITY_THRESHOLD &&
                    diffY <= 0
                ) {
                    val bottomSheetController =
                        router.backstack.lastOrNull()?.controller as? BottomSheetController
                    bottomSheetController?.showSheet()
                } else if (nav == binding.sideNav &&
                    sheetRect.contains(startingX.toInt(), startingY.toInt()) &&
                    abs(diffY) > Companion.SWIPE_THRESHOLD &&
                    abs(velocityY) > Companion.SWIPE_VELOCITY_THRESHOLD &&
                    diffY > 0
                ) {
                    val bottomSheetController =
                        router.backstack.lastOrNull()?.controller as? BottomSheetController
                    bottomSheetController?.hideSheet()
                }
                result = true
            }
            return result
        }
    }

    companion object {
        private const val SWIPE_THRESHOLD = 100
        private const val SWIPE_VELOCITY_THRESHOLD = 100

        // Matches AppCompat's unset ViewPropertyAnimator default (ValueAnimator.DURATION) used to fade mActionModeView
        private const val ACTION_MODE_FADE_DURATION = 300L

        const val MAIN_ACTIVITY = "app.akaread.ui.main.MainActivity"

        // Shortcut actions
        const val SHORTCUT_LIBRARY = "eu.kanade.tachiyomi.SHOW_LIBRARY"
        const val SHORTCUT_RECENTS = "eu.kanade.tachiyomi.SHOW_RECENTS"
        const val SHORTCUT_RECENTLY_UPDATED = "eu.kanade.tachiyomi.SHOW_RECENTLY_UPDATED"
        const val SHORTCUT_RECENTLY_READ = "eu.kanade.tachiyomi.SHOW_RECENTLY_READ"
        const val SHORTCUT_BROWSE = "eu.kanade.tachiyomi.SHOW_BROWSE"
        const val SHORTCUT_DOWNLOADS = "eu.kanade.tachiyomi.SHOW_DOWNLOADS"
        const val SHORTCUT_MANGA = "eu.kanade.tachiyomi.SHOW_MANGA"
        const val SHORTCUT_MANGA_BACK = "eu.kanade.tachiyomi.SHOW_MANGA_BACK"
        const val SHORTCUT_UPDATE_NOTES = "eu.kanade.tachiyomi.SHOW_UPDATE_NOTES"
        const val SHORTCUT_SOURCE = "eu.kanade.tachiyomi.SHOW_SOURCE"
        const val SHORTCUT_READER_SETTINGS = "eu.kanade.tachiyomi.READER_SETTINGS"
        const val SHORTCUT_EXTENSIONS = "eu.kanade.tachiyomi.EXTENSIONS"
        const val EXTRA_UPDATE_ALL_EXTENSIONS = "eu.kanade.tachiyomi.UPDATE_ALL_EXTENSIONS"

        const val INTENT_SEARCH = "eu.kanade.tachiyomi.SEARCH"
        const val INTENT_SEARCH_QUERY = "query"
        const val INTENT_SEARCH_FILTER = "filter"

        var chapterIdToExitTo = 0L
        var backVelocity = 0f
    }
}

interface BottomNavBarInterface {
    fun canChangeTabs(block: () -> Unit): Boolean
}

internal enum class MainKeyboardAction {
    TAB_1,
    TAB_2,
    TAB_3,
    TAB_4,
    SEARCH,
    ESCAPE,
}

internal fun isSearchShortcut(
    keyCode: Int,
    isCtrlPressed: Boolean,
    isAltPressed: Boolean = false,
    isMetaPressed: Boolean = false,
): Boolean = keyCode == KeyEvent.KEYCODE_F && isCtrlPressed && !isAltPressed && !isMetaPressed

internal fun resolveMainKeyboardAction(
    keyCode: Int,
    isCtrlPressed: Boolean,
    isAltPressed: Boolean = false,
    isMetaPressed: Boolean = false,
    isTextInputFocused: Boolean = false,
): MainKeyboardAction? {
    if (isAltPressed || isMetaPressed) return null
    if (isSearchShortcut(keyCode, isCtrlPressed, isAltPressed, isMetaPressed)) {
        return MainKeyboardAction.SEARCH
    }
    if (isCtrlPressed) {
        return when (keyCode) {
            KeyEvent.KEYCODE_1 -> MainKeyboardAction.TAB_1
            KeyEvent.KEYCODE_2 -> MainKeyboardAction.TAB_2
            KeyEvent.KEYCODE_3 -> MainKeyboardAction.TAB_3
            KeyEvent.KEYCODE_4 -> MainKeyboardAction.TAB_4
            else -> null
        }
    }
    return when (keyCode) {
        KeyEvent.KEYCODE_SLASH -> if (isTextInputFocused) null else MainKeyboardAction.SEARCH
        KeyEvent.KEYCODE_ESCAPE -> MainKeyboardAction.ESCAPE
        else -> null
    }
}

interface RootSearchInterface {
    fun expandSearch() {
        if (this is Controller) {
            (activity as? MainActivity)?.expandSearchNow()
        }
    }
}

interface TabbedInterface {
    fun showTabs(): Boolean = true
}

interface HingeSupportedController {
    fun updateForHinge()
}

interface SearchControllerInterface :
    FloatingSearchInterface,
    SmallToolbarInterface

interface FloatingSearchInterface {
    fun searchTitle(title: String?): String? {
        if (this is Controller) {
            return activity?.getString(R.string.search_, title)
        }
        return title
    }

    fun showFloatingBar() = true
}

interface BottomSheetController {
    fun showSheet()

    fun hideSheet()

    fun toggleSheet()
}

internal fun shouldCheckExtensionUpdates(
    force: Boolean,
    hasAvailableExtensions: Boolean,
    lastCheckMillis: Long,
    nowMillis: Long,
    minIntervalMillis: Long = TimeUnit.HOURS.toMillis(6),
): Boolean =
    (force && !hasAvailableExtensions) ||
        nowMillis >= lastCheckMillis + minIntervalMillis
