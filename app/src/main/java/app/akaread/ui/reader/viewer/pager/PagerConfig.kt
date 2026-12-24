package app.akaread.ui.reader.viewer.pager

import app.akaread.data.preference.PreferencesHelper
import com.fredporciuncula.flow.preferences.Preference
import app.akaread.di.AppGraph
import app.akaread.ui.reader.settings.PageLayout
import app.akaread.ui.reader.viewer.ViewerConfig
import app.akaread.ui.reader.viewer.ViewerNavigation
import app.akaread.ui.reader.viewer.navigation.DisabledNavigation
import app.akaread.ui.reader.viewer.navigation.EdgeNavigation
import app.akaread.ui.reader.viewer.navigation.KindlishNavigation
import app.akaread.ui.reader.viewer.navigation.LNavigation
import app.akaread.ui.reader.viewer.navigation.RightAndLeftNavigation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * Configuration used by pager viewers.
 */
class PagerConfig(
    scope: CoroutineScope,
    private val viewer: PagerViewer,
    preferences: PreferencesHelper = AppGraph.get().preferencesHelper,
) : ViewerConfig(preferences, scope) {
    var usePageTransitions = false
        private set

    var imageScaleType = 1
        private set

    var imageZoomType = ZoomType.Left
        private set

    var imageCropBorders = false
        private set

    var navigateToPan = false
        private set

    var landscapeZoom = false
        private set

    var readerTheme = 0
        private set

    var bookFoldFlipEnabled = preferences.bookFoldShadowEnabled().get()
        private set

    var bookFoldFlipIntensity = preferences.bookFoldShadowIntensity().get()
        private set

    var bookFoldChangedListener: (() -> Unit)? = null

    var spreadGapDp = 0
        private set

    val spreadGapPx: Int
        get() = (spreadGapDp * viewer.activity.resources.displayMetrics.density).toInt().coerceAtLeast(0)

    var virtualBlankPageAtStart = preferences.virtualBlankPageAtStart().get()
        private set

    var cutoutBehavior = 0
        private set

    var isFullscreen = true
        private set

    var shiftDoublePage = preferences.virtualBlankPageAtStart().get()

    var doublePages = preferences.pageLayout().get() == PageLayout.DOUBLE_PAGES.value
        set(value) {
            val changed = field != value
            field = value
            if (!value) {
                shiftDoublePage = false
            }
            if (changed) {
                bookFoldChangedListener?.invoke()
            }
        }

    var hingeGapSize = 0

    var invertDoublePages = false

    var rotateToFit = false
        private set

    var rotateToFitInvert = false
        private set

    var autoDoublePages = preferences.pageLayout().get() == PageLayout.AUTOMATIC.value

    var splitPages = preferences.pageLayout().get() == PageLayout.SPLIT_PAGES.value
    var autoSplitPages = preferences.automaticSplitsPage().get()

    init {
        preferences.pageTransitions().register({ usePageTransitions = it })

        preferences.fullscreen().register({ isFullscreen = it })

        preferences
            .imageScaleType()
            .registerSkipInitial({ imageScaleType = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .navigationModePager()
            .register({ navigationMode = it }, { updateNavigation(navigationMode) })

        preferences
            .pagerNavInverted()
            .register(
                { tappingInverted = it },
                {
                    navigator.invertMode = it
                },
            )

        preferences
            .pagerNavInverted()
            .asFlow()
            .drop(1)
            .onEach {
                navigationModeInvertedListener?.invoke()
            }.launchIn(scope)

        preferences
            .pagerCutoutBehavior()
            .registerSkipInitial({ cutoutBehavior = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .zoomStart()
            .registerSkipInitial({ zoomTypeFromPreference(it) }, { imagePropertyChangedListener?.invoke() })

        preferences
            .cropBorders()
            .registerSkipInitial({ imageCropBorders = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .navigateToPan()
            .register({ navigateToPan = it })

        preferences
            .landscapeZoom()
            .registerSkipInitial({ landscapeZoom = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .readerTheme()
            .registerSkipInitial({ readerTheme = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .bookFoldShadowEnabled()
            .registerSkipInitial({ bookFoldFlipEnabled = it }, { bookFoldChangedListener?.invoke() })

        preferences
            .bookFoldShadowIntensity()
            .registerSkipInitial({ bookFoldFlipIntensity = it }, { bookFoldChangedListener?.invoke() })

        preferences
            .doublePageSpreadGapDp()
            .registerSkipInitial({ spreadGapDp = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .virtualBlankPageAtStart()
            .registerSkipInitial(
                valueAssignment = {
                    virtualBlankPageAtStart = it
                    if (doublePages) {
                        shiftDoublePage = it
                    }
                },
                onChanged = {
                    if (doublePages) {
                        reloadChapterListener?.invoke(doublePages)
                    }
                },
            )

        preferences
            .invertDoublePages()
            .registerSkipInitial({ invertDoublePages = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .dualPageRotateToFit()
            .registerSkipInitial({ rotateToFit = it }, { reloadChapterListener?.invoke(doublePages) })

        preferences
            .dualPageRotateToFitInvert()
            .registerSkipInitial({ rotateToFitInvert = it }, { imagePropertyChangedListener?.invoke() })

        preferences
            .pageLayout()
            .registerSkipInitial(
                valueAssignment = {
                    autoDoublePages = it == PageLayout.AUTOMATIC.value
                    splitPages = it == PageLayout.SPLIT_PAGES.value
                    if (!autoDoublePages) {
                        doublePages = it == PageLayout.DOUBLE_PAGES.value
                    }
                },
                onChanged = { reloadChapterListener?.invoke(doublePages) },
            )

        preferences
            .automaticSplitsPage()
            .register({ autoSplitPages = it })
        navigationOverlayForNewUser = preferences.showNavigationOverlayNewUser().get()
        if (navigationOverlayForNewUser) {
            preferences.showNavigationOverlayNewUser().set(false)
        }
    }

    private fun <T> Preference<T>.registerSkipInitial(
        valueAssignment: (T) -> Unit,
        onChanged: (T) -> Unit,
    ) {
        valueAssignment(get())
        asFlow()
            .drop(1)
            .onEach {
                valueAssignment(it)
                onChanged(it)
            }.launchIn(scope)
    }

    private fun zoomTypeFromPreference(value: Int) {
        imageZoomType =
            when (value) {
                // Auto
                1 ->
                    when (viewer) {
                        is L2RPagerViewer -> ZoomType.Left
                        is R2LPagerViewer -> ZoomType.Right
                        else -> ZoomType.Center
                    }
                // Left
                2 -> ZoomType.Left
                // Right
                3 -> ZoomType.Right
                // Center
                else -> ZoomType.Center
            }
    }

    override var navigator: ViewerNavigation = defaultNavigation()
        set(value) {
            field = value.also { it.invertMode = this.tappingInverted }
        }

    override fun defaultNavigation(): ViewerNavigation =
        when (viewer) {
            is VerticalPagerViewer -> LNavigation()
            else -> RightAndLeftNavigation()
        }

    override fun updateNavigation(navigationMode: Int) {
        navigator =
            when (navigationMode) {
                0 -> defaultNavigation()
                1 -> LNavigation()
                2 -> KindlishNavigation()
                3 -> EdgeNavigation()
                4 -> RightAndLeftNavigation()
                5 -> DisabledNavigation()
                else -> defaultNavigation()
            }
        navigationModeChangedListener?.invoke()
    }

    enum class ZoomType {
        Left,
        Center,
        Right,
    }

    companion object {
        const val CUTOUT_PAD = 0
        const val CUTOUT_START_EXTENDED = 1
        const val CUTOUT_IGNORE = 2
    }
}
