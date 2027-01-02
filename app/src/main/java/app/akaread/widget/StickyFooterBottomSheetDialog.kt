package app.akaread.widget

import android.app.Activity
import android.view.View
import android.view.ViewTreeObserver
import androidx.viewbinding.ViewBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior

/**
 * An [E2EBottomSheetDialog] with a header or button row that should stay flush with the real
 * bottom edge of the window as the sheet is dragged/resized, instead of assuming its position
 * from independently-tracked heights (which don't always compose cleanly with the window's own
 * bounds, e.g. in desktop windowing mode).
 */
@Suppress("LeakingThis")
abstract class StickyFooterBottomSheetDialog<VB : ViewBinding>(
    private val activity: Activity,
) : E2EBottomSheetDialog<VB>(activity) {
    protected abstract val stickyFooterView: View

    private var currentSlideOffset = 0f
    private val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener { updateStickyFooterPosition() }

    init {
        updateStickyFooterPosition()
        setOnShowListener { updateStickyFooterPosition() }
        sheetBehavior.addBottomSheetCallback(
            object : BottomSheetBehavior.BottomSheetCallback() {
                override fun onSlide(
                    bottomSheet: View,
                    slideOffset: Float,
                ) {
                    currentSlideOffset = slideOffset
                    updateStickyFooterPosition()
                }

                override fun onStateChanged(
                    bottomSheet: View,
                    newState: Int,
                ) = updateStickyFooterPosition()
            },
        )
    }

    override fun onStart() {
        super.onStart()
        stickyFooterView.viewTreeObserver.addOnGlobalLayoutListener(globalLayoutListener)
    }

    override fun onStop() {
        stickyFooterView.viewTreeObserver.removeOnGlobalLayoutListener(globalLayoutListener)
        super.onStop()
    }

    protected fun updateStickyFooterPosition() {
        if (currentSlideOffset < 0f && sheetBehavior.skipCollapsed) {
            stickyFooterView.translationY = 0f
            return
        }
        val footerLoc = IntArray(2)
        stickyFooterView.getLocationOnScreen(footerLoc)
        val naturalBottom = footerLoc[1] - stickyFooterView.translationY + stickyFooterView.height

        val decorLoc = IntArray(2)
        activity.window.decorView.getLocationOnScreen(decorLoc)
        val decorBottom = decorLoc[1] + activity.window.decorView.height

        val targetTranslation = decorBottom - naturalBottom
        stickyFooterView.translationY = if (currentSlideOffset < 0f) targetTranslation.coerceAtLeast(0f) else targetTranslation
    }
}
