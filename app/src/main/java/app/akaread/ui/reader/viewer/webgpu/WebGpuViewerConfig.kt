package app.akaread.ui.reader.viewer.webgpu

import android.graphics.PointF
import app.akaread.ui.reader.settings.ReadingModeType
import app.akaread.ui.reader.viewer.ViewerNavigation

data class WebGpuReadingModeSpec(
    val isContinuous: Boolean,
    val isReversed: Boolean,
    val isVertical: Boolean,
    val useGap: Boolean,
)

fun ReadingModeType.toWebGpuSpec(): WebGpuReadingModeSpec? =
    when (this) {
        ReadingModeType.LEFT_TO_RIGHT ->
            WebGpuReadingModeSpec(isContinuous = false, isReversed = false, isVertical = false, useGap = false)
        ReadingModeType.RIGHT_TO_LEFT ->
            WebGpuReadingModeSpec(isContinuous = false, isReversed = true, isVertical = false, useGap = false)
        ReadingModeType.VERTICAL ->
            WebGpuReadingModeSpec(isContinuous = false, isReversed = false, isVertical = true, useGap = false)
        ReadingModeType.WEBTOON ->
            WebGpuReadingModeSpec(isContinuous = true, isReversed = false, isVertical = true, useGap = false)
        ReadingModeType.CONTINUOUS_VERTICAL ->
            WebGpuReadingModeSpec(isContinuous = true, isReversed = false, isVertical = true, useGap = true)
        ReadingModeType.DEFAULT -> null
    }

fun resolveWebGpuModeSpec(flagValue: Int): WebGpuReadingModeSpec =
    ReadingModeType.fromPreference(flagValue).toWebGpuSpec()
        ?: ReadingModeType.RIGHT_TO_LEFT.toWebGpuSpec()!!

enum class WebGpuUpscaler(
    val prefValue: String,
) {
    CATMULL_ROM("catmull_rom"),
    BOX("box"),
    ;

    companion object {
        fun fromPreference(value: String?): WebGpuUpscaler = entries.find { it.prefValue == value } ?: CATMULL_ROM
    }
}

enum class WebGpuDownscaler(
    val prefValue: String,
) {
    BOX("box"),
    CATMULL_ROM("catmull_rom"),
    ;

    companion object {
        fun fromPreference(value: String?): WebGpuDownscaler = entries.find { it.prefValue == value } ?: BOX
    }
}

enum class WebGpuTransitionAnimation(
    val prefValue: String,
) {
    BASIC("basic"),
    FLIP("flip"),
    FLIP_LEFT("flip_left"),
    FLIP_RIGHT("flip_right"),
    STACK_LEFT("stack_left"),
    STACK_RIGHT("stack_right"),
    STACK_UP("stack_up"),
    STACK_DOWN("stack_down"),
    SPHERE("sphere"),
    CUBE_INSIDE("cube_inside"),
    CUBE_OUTSIDE("cube_outside"),
    FADE("fade"),
    FADE_WHITE("fade_white"),
    NONE("none"),
    ;

    companion object {
        fun fromPreference(value: String?): WebGpuTransitionAnimation = entries.find { it.prefValue == value } ?: BASIC
    }
}

data class WebGpuViewerPreferences(
    val upscaler: WebGpuUpscaler,
    val downscaler: WebGpuDownscaler,
    val transitionAnimation: WebGpuTransitionAnimation,
) {
    companion object {
        fun resolve(
            upscalerPref: String?,
            downscalerPref: String?,
            transitionPref: String?,
        ): WebGpuViewerPreferences =
            WebGpuViewerPreferences(
                upscaler = WebGpuUpscaler.fromPreference(upscalerPref),
                downscaler = WebGpuDownscaler.fromPreference(downscalerPref),
                transitionAnimation = WebGpuTransitionAnimation.fromPreference(transitionPref),
            )
    }
}

sealed class WebGpuTimelineItem<out C, out P> {
    data class Page<C, P>(
        val chapter: C,
        val page: P,
        val pageIndex: Int,
    ) : WebGpuTimelineItem<C, P>()

    data class Transition<C>(
        val prevChapter: C?,
        val nextChapter: C?,
    ) : WebGpuTimelineItem<C, Nothing>()
}

fun <C, P> flattenChapterTimeline(
    prevChapter: C?,
    prevPages: List<P>,
    currChapter: C,
    currPages: List<P>,
    nextChapter: C?,
    nextPages: List<P>,
    alwaysShowTransition: Boolean,
): List<WebGpuTimelineItem<C, P>> =
    buildList {
        if (prevChapter != null) {
            prevPages.forEachIndexed { index, page ->
                add(WebGpuTimelineItem.Page(prevChapter, page, index))
            }
            if (alwaysShowTransition) {
                add(WebGpuTimelineItem.Transition(prevChapter, currChapter))
            }
        } else {
            add(WebGpuTimelineItem.Transition(null, currChapter))
        }

        currPages.forEachIndexed { index, page ->
            add(WebGpuTimelineItem.Page(currChapter, page, index))
        }

        if (nextChapter != null) {
            if (alwaysShowTransition) {
                add(WebGpuTimelineItem.Transition(currChapter, nextChapter))
            }
            nextPages.forEachIndexed { index, page ->
                add(WebGpuTimelineItem.Page(nextChapter, page, index))
            }
        } else {
            add(WebGpuTimelineItem.Transition(currChapter, null))
        }
    }

fun <C, P> findPageTimelineIndex(
    items: List<WebGpuTimelineItem<C, P>>,
    matchesChapter: (C) -> Boolean,
    pageIndex: Int,
): Int =
    items.indexOfFirst { item ->
        item is WebGpuTimelineItem.Page && matchesChapter(item.chapter) && item.pageIndex == pageIndex
    }

// webgpuviewer emits onTap coordinates already normalized to [0, 1].
internal fun clampWebGpuTapCoordinate(
    normalizedX: Float,
    normalizedY: Float,
): Pair<Float, Float>? {
    if (!normalizedX.isFinite() || !normalizedY.isFinite()) {
        return null
    }
    return normalizedX.coerceIn(0f, 1f) to normalizedY.coerceIn(0f, 1f)
}

internal fun resolveWebGpuTapAction(
    normalizedX: Float,
    normalizedY: Float,
    navigator: ViewerNavigation,
): ViewerNavigation.NavigationRegion {
    val (x, y) = clampWebGpuTapCoordinate(normalizedX, normalizedY) ?: return ViewerNavigation.NavigationRegion.MENU
    return navigator.getAction(PointF(x, y))
}

internal enum class WebGpuChapterUpdateAction {
    INITIAL_LOAD,
    SWITCH_CHAPTER,
    KEEP_CURRENT,
}

internal fun resolveWebGpuChapterUpdate(
    hasCurrentPage: Boolean,
    currentReaderChapterId: Long?,
    isCurrentPageTransition: Boolean,
    previousCurrChapterId: Long?,
    newCurrChapterId: Long?,
): WebGpuChapterUpdateAction {
    if (!hasCurrentPage) return WebGpuChapterUpdateAction.INITIAL_LOAD
    val isSameChapter =
        when {
            currentReaderChapterId != null -> currentReaderChapterId == newCurrChapterId
            isCurrentPageTransition -> previousCurrChapterId == newCurrChapterId
            else -> false
        }
    return if (isSameChapter) {
        WebGpuChapterUpdateAction.KEEP_CURRENT
    } else {
        WebGpuChapterUpdateAction.SWITCH_CHAPTER
    }
}

internal fun shouldInsertWebGpuTransition(
    alwaysShowTransition: Boolean,
    hasMissingChapters: Boolean,
    adjacentPagesLoaded: Boolean,
): Boolean = alwaysShowTransition || hasMissingChapters || !adjacentPagesLoaded

internal fun resolveWebGpuZoomStartPosition(
    pref: Int,
    isVertical: Boolean,
    isReversed: Boolean,
): Int =
    if (pref == 1) {
        when {
            isVertical -> 4
            isReversed -> 3
            else -> 2
        }
    } else {
        pref
    }

// webgpuviewer treats minScale == 0f as locked to homeScale and > 0f as zoom-out enabled.
internal fun resolveWebGpuContinuousMinScale(enableZoomOut: Boolean): Float = if (enableZoomOut) 0.1f else 0f

internal fun computeContinuousInPageFraction(
    scrollOffsetInPagePx: Int,
    itemHeightPx: Int,
    viewportHeightPx: Int,
    isLastPage: Boolean,
): Float {
    if (itemHeightPx <= 0) return 0f
    val denominator =
        if (isLastPage) {
            (itemHeightPx - viewportHeightPx).coerceAtLeast(0)
        } else {
            itemHeightPx
        }
    if (denominator <= 0) return 0f
    return (scrollOffsetInPagePx.toFloat() / denominator.toFloat()).coerceIn(0f, 1f)
}
