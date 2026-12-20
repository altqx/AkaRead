package eu.kanade.tachiyomi.ui.reader.chapter

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewParent
import android.widget.LinearLayout
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.mikepenz.fastadapter.FastAdapter
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.databinding.ReaderChaptersSheetBinding
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.ReaderViewModel
import eu.kanade.tachiyomi.ui.reader.chapter.compose.ReaderChapterSheetContent
import eu.kanade.tachiyomi.util.compose.AppComposeTheme
import eu.kanade.tachiyomi.util.system.dpToPx
import eu.kanade.tachiyomi.util.system.getResourceColor
import eu.kanade.tachiyomi.util.system.launchUI
import eu.kanade.tachiyomi.util.system.powerManager
import eu.kanade.tachiyomi.util.view.backgroundColor
import eu.kanade.tachiyomi.util.view.collapse
import eu.kanade.tachiyomi.util.view.expand
import eu.kanade.tachiyomi.util.view.isCollapsed
import eu.kanade.tachiyomi.util.view.isExpanded
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class ReaderChapterSheet
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs) {
        var sheetBehavior: BottomSheetBehavior<View>? = null
        lateinit var viewModel: ReaderViewModel
        var adapter: FastAdapter<ReaderChapterItem>? = null
        var selectedChapterId = -1L

        var loadingPos = 0
        lateinit var binding: ReaderChaptersSheetBinding
        var lastScale = 1f
        var composeChromeActive = false

        private val listState = LazyListState()
        private var chapterItems by mutableStateOf<List<ReaderChapterItem>>(emptyList())
        private var loadingChapterId by mutableStateOf(-1L)
        private val currentItemFocusRequester = FocusRequester()
        private var scrollScope: CoroutineScope? = null

        override fun onFinishInflate() {
            super.onFinishInflate()
            binding = ReaderChaptersSheetBinding.bind(this)
        }

        fun setup(activity: ReaderActivity) {
            viewModel = activity.viewModel
            scrollScope = activity.lifecycleScope
            val fullPrimary = activity.getResourceColor(R.attr.colorSurface)
            val primary = ColorUtils.setAlphaComponent(fullPrimary, 200)
            val navPrimary =
                ColorUtils.setAlphaComponent(
                    fullPrimary,
                    200,
                )
            sheetBehavior = BottomSheetBehavior.from(this)
            binding.chaptersButton.setOnClickListener {
                if (sheetBehavior.isExpanded()) {
                    sheetBehavior?.collapse()
                } else {
                    sheetBehavior?.expand()
                }
            }

            viewTreeObserver.addOnGlobalFocusChangeListener { _, newFocus ->
                if (!activity.menuVisible || newFocus == null || isInTouchMode) return@addOnGlobalFocusChangeListener
                if (sheetBehavior?.state == BottomSheetBehavior.STATE_SETTLING ||
                    sheetBehavior?.state == BottomSheetBehavior.STATE_DRAGGING
                ) {
                    return@addOnGlobalFocusChangeListener
                }
                when {
                    newFocus.isOrDescendantOf(binding.chapterRecycler) -> {
                        if (sheetBehavior?.isCollapsed() == true) {
                            sheetBehavior?.expand()
                        }
                    }
                    newFocus.isOrDescendantOf(binding.topbarLayout) -> {
                        if (sheetBehavior?.isExpanded() == true) {
                            sheetBehavior?.collapse()
                        }
                    }
                }
            }

            post {
                binding.chapterRecycler.alpha = if (sheetBehavior.isExpanded()) 1f else 0f
                binding.chapterRecycler.isInvisible = !sheetBehavior.isExpanded()
                binding.chapterRecycler.isClickable = sheetBehavior.isExpanded()
                val canShowNav = (viewModel.getCurrentChapter()?.pages?.size ?: 1) > 1
                if (canShowNav) {
                    activity.binding.readerNav.root.isVisible = sheetBehavior.isCollapsed()
                }
            }

            binding.chapterRecycler.setViewCompositionStrategy(
                ViewCompositionStrategy.DisposeOnDetachedFromWindow,
            )
            binding.chapterRecycler.setContent {
                AppComposeTheme {
                    LaunchedEffect(listState) {
                        snapshotFlow {
                            listState.isScrollInProgress to listState.canScrollBackward
                        }.collect { (inProgress, canScrollBackward) ->
                            sheetBehavior?.isDraggable = if (!inProgress) true else !canScrollBackward
                        }
                    }
                    ReaderChapterSheetContent(
                        chapters = chapterItems,
                        listState = listState,
                        loadingChapterId = loadingChapterId,
                        onChapterClick = { item, position ->
                            if (sheetBehavior.isExpanded() && !activity.isLoading) {
                                if (item.chapter.id != viewModel.getCurrentChapter()?.chapter?.id) {
                                    activity.binding.readerNav.leftChapter.isInvisible = true
                                    activity.binding.readerNav.rightChapter.isInvisible = true
                                    activity.isScrollingThroughPagesOrChapters = true
                                    loadingPos = position
                                    loadingChapterId = item.chapter.id ?: -1L
                                    activity.lifecycleScope.launch {
                                        activity.loadChapter(item.chapter)
                                    }
                                }
                            }
                        },
                        onChapterLongClick = { item ->
                            if (sheetBehavior.isExpanded() && !activity.isLoading) {
                                if (item.chapter.id != viewModel.getCurrentChapter()?.chapter?.id) {
                                    viewModel.toggleRead(item.chapter)
                                    refreshList()
                                }
                            }
                        },
                        onBookmarkClick = { item ->
                            if (!activity.isLoading && sheetBehavior.isExpanded()) {
                                viewModel.toggleBookmark(item.chapter)
                                activity.onChapterBookmarkChanged(item.chapter)
                                refreshList()
                            }
                        },
                        currentItemFocusRequester = currentItemFocusRequester,
                        contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                    )
                }
            }

            fun updateReaderBackdropBlur(progress: Float) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
                val blurEnabled =
                    activity.preferences.blurBarsEnabled().get() && !activity.powerManager.isPowerSaveMode
                val radius = if (blurEnabled && progress > 0.02f) (progress * 18f).coerceIn(0.5f, 18f) else 0f
                activity.binding.viewerContainer.setRenderEffect(
                    if (radius > 0f) {
                        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
                    } else {
                        null
                    },
                )
            }

            sheetBehavior?.addBottomSheetCallback(
                object : BottomSheetBehavior.BottomSheetCallback() {
                    override fun onSlide(
                        bottomSheet: View,
                        progress: Float,
                    ) {
                        activity.binding.touchView.isVisible = progress > 0f
                        binding.root.isInvisible = composeChromeActive && progress <= 0f
                        binding.pill.alpha = (1 - max(0f, progress)) * 0.25f
                        val trueProgress = max(progress, 0f)
                        updateReaderBackdropBlur(trueProgress)
                        activity.binding.readerNav.root.alpha = (1 - abs(progress)).coerceIn(0f, 1f)
                        backgroundTintList =
                            ColorStateList.valueOf(lerpColor(primary, fullPrimary, trueProgress))
                        binding.chapterRecycler.alpha = trueProgress
                        binding.chapterRecycler.isInvisible = progress <= 0f
                        if (activity.sheetManageNavColor && progress > 0f) {
                            activity.binding.navBar.backgroundColor =
                                lerpColor(ColorUtils.setAlphaComponent(navPrimary, 0), navPrimary, trueProgress)
                        }
                        if (lastScale != 1f && scaleY != 1f) {
                            val scaleProgress = ((1f - progress) * (1f - lastScale)) + lastScale
                            scaleX = scaleProgress
                            scaleY = scaleProgress
                            for (i in 0 until childCount) {
                                val childView = getChildAt(i)
                                childView.scaleY = scaleProgress
                            }
                        }
                    }

                    override fun onStateChanged(
                        p0: View,
                        state: Int,
                    ) {
                        val canShowNav = (viewModel.getCurrentChapter()?.pages?.size ?: 1) > 1
                        if (state == BottomSheetBehavior.STATE_COLLAPSED) {
                            updateReaderBackdropBlur(0f)
                            activity.binding.touchView.isVisible = false
                            sheetBehavior?.isHideable = false
                            if (canShowNav) {
                                activity.binding.readerNav.root.isVisible = true
                            }
                            activity.binding.readerNav.root.alpha = 1f
                            binding.chapterRecycler.alpha = 0f
                            binding.chapterRecycler.isInvisible = true
                            if (composeChromeActive) {
                                binding.root.isInvisible = true
                            }
                        }
                        if (state == BottomSheetBehavior.STATE_DRAGGING || state == BottomSheetBehavior.STATE_SETTLING) {
                            if (canShowNav) {
                                activity.binding.readerNav.root.isVisible = true
                            }
                        }
                        if (state == BottomSheetBehavior.STATE_EXPANDED) {
                            updateReaderBackdropBlur(1f)
                            activity.binding.touchView.isVisible = true
                            binding.root.isVisible = true
                            binding.chapterRecycler.isInvisible = false
                            binding.chapterRecycler.alpha = 1f
                            scrollToCurrentChapter()
                            if (canShowNav) {
                                activity.binding.readerNav.root.isInvisible = true
                            }
                            activity.binding.readerNav.root.alpha = 0f
                            if (activity.sheetManageNavColor) {
                                activity.binding.navBar.backgroundColor =
                                    navPrimary
                            }
                        }
                        if (state == BottomSheetBehavior.STATE_HIDDEN) {
                            updateReaderBackdropBlur(0f)
                            activity.binding.touchView.isVisible = false
                            activity.binding.readerNav.root.alpha = 0f
                            if (canShowNav) {
                                activity.binding.readerNav.root.isInvisible = true
                            }
                            binding.chapterRecycler.alpha = 0f
                            binding.chapterRecycler.isInvisible = true
                            binding.root.isInvisible = true
                        } else if (!composeChromeActive && binding.root.isVisible) {
                            binding.root.isVisible = true
                        }
                        binding.chapterRecycler.isClickable =
                            state == BottomSheetBehavior.STATE_EXPANDED
                        activity.reEnableBackPressedCallBack()

                        if ((
                                state == BottomSheetBehavior.STATE_COLLAPSED ||
                                    state == BottomSheetBehavior.STATE_EXPANDED ||
                                    state == BottomSheetBehavior.STATE_HIDDEN
                            ) &&
                            scaleY != 1f
                        ) {
                            scaleX = 1f
                            scaleY = 1f
                            pivotY = 0f
                            translationX = 0f
                            for (i in 0 until childCount) {
                                val childView = getChildAt(i)
                                childView.scaleY = 1f
                            }
                            lastScale = 1f
                        }
                    }
                },
            )

            backgroundTintList =
                ColorStateList.valueOf(
                    if (!sheetBehavior.isExpanded()) {
                        primary
                    } else {
                        fullPrimary
                    },
                )

            refreshList()
        }

        fun resetChapter() {
            loadingChapterId = -1L
        }

        fun focusCurrentChapter() {
            if (isInTouchMode) return
            binding.chapterRecycler.post {
                try {
                    currentItemFocusRequester.requestFocus()
                } catch (_: Exception) {
                }
            }
        }

        fun focusFirstReaderBottomButton() {
            binding.buttonGroup.children
                .firstOrNull { it.isVisible }
                ?.requestFocus()
        }

        fun refreshList() {
            launchUI {
                val chapters = viewModel.getChapters()

                selectedChapterId = chapters.find { it.isCurrent }?.chapter?.id ?: -1L
                chapterItems = chapters

                scrollToCurrentChapter(chapters)
            }
        }

        private fun scrollToCurrentChapter(chapters: List<ReaderChapterItem> = chapterItems) {
            if (chapters.isEmpty()) return
            val currentId = viewModel.getCurrentChapter()?.chapter?.id ?: 0L
            val position = chapters.indexOfFirst { it.chapter.id == currentId }.takeIf { it >= 0 } ?: 0
            val containerHeight = binding.chapterRecycler.height
            if (containerHeight == 0) {
                binding.chapterRecycler.post { scrollToCurrentChapter(chapters) }
                return
            }
            val offset = -(containerHeight / 2 - 30.dpToPx)
            scrollScope?.launch {
                listState.scrollToItem(position, offset)
            } ?: launchUI {
                listState.scrollToItem(position, offset)
            }
        }

        fun lerpColor(
            colorStart: Int,
            colorEnd: Int,
            percent: Float,
        ): Int {
            val perc = (percent * 100).roundToInt()
            return Color.argb(
                lerpColorCalc(Color.alpha(colorStart), Color.alpha(colorEnd), perc),
                lerpColorCalc(Color.red(colorStart), Color.red(colorEnd), perc),
                lerpColorCalc(Color.green(colorStart), Color.green(colorEnd), perc),
                lerpColorCalc(Color.blue(colorStart), Color.blue(colorEnd), perc),
            )
        }

        fun lerpColorCalc(
            colorStart: Int,
            colorEnd: Int,
            percent: Int,
        ): Int =
            (
                min(colorStart, colorEnd) * (100 - percent) + max(
                    colorStart,
                    colorEnd,
                ) * percent
            ) / 100
    }

private fun View.isOrDescendantOf(ancestor: View): Boolean {
    if (this === ancestor) return true
    var current: ViewParent? = parent
    while (current != null) {
        if (current === ancestor) return true
        current = current.parent
    }
    return false
}
