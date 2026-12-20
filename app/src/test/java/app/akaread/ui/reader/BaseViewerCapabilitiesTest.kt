package app.akaread.ui.reader

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import app.akaread.ui.reader.model.ReaderPage
import app.akaread.ui.reader.model.ViewerChapters
import app.akaread.ui.reader.viewer.BaseViewer
import app.akaread.ui.reader.viewer.usesPagedCropBorders
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseViewerCapabilitiesTest {
    private open class MinimalViewer : BaseViewer {
        override fun getView(): View = throw UnsupportedOperationException()

        override fun setChapters(chapters: ViewerChapters) = Unit

        override fun moveToPage(
            page: ReaderPage,
            animated: Boolean,
        ) = Unit

        override fun moveToNext() = Unit

        override fun moveToPrevious() = Unit

        override fun handleKeyEvent(event: KeyEvent): Boolean = false

        override fun handleGenericMotionEvent(event: MotionEvent): Boolean = false
    }

    @Test
    fun defaultCapabilitiesAreDisabledAndShiftIsNoOp() {
        val viewer = MinimalViewer()

        assertFalse(viewer.supportsCropBorders)
        assertFalse(viewer.supportsDoublePages)
        assertFalse(viewer.supportsShiftDoublePage)
        assertFalse(viewer.isReversed)
        assertFalse(viewer.isContinuous)
        assertFalse(viewer.isDoublePageShifted)
        assertFalse(viewer.hasVisibleMargins())
        assertFalse(viewer.supportsContinuousAutoScroll)

        viewer.toggleDoublePageShift()
        assertFalse(viewer.isDoublePageShifted)
    }

    @Test
    fun usesPagedCropBordersForPagedOrMarginContinuousViewers() {
        val paged =
            object : MinimalViewer() {
                override val supportsCropBorders: Boolean = true
                override val supportsDoublePages: Boolean = true
                override val isContinuous: Boolean = false
            }
        val webtoonNoMargins =
            object : MinimalViewer() {
                override val supportsCropBorders: Boolean = true
                override val isContinuous: Boolean = true

                override fun hasVisibleMargins(): Boolean = false
            }
        val webtoonWithMargins =
            object : MinimalViewer() {
                override val supportsCropBorders: Boolean = true
                override val isContinuous: Boolean = true

                override fun hasVisibleMargins(): Boolean = true
            }

        assertTrue(paged.usesPagedCropBorders)
        assertFalse(webtoonNoMargins.usesPagedCropBorders)
        assertTrue(webtoonWithMargins.usesPagedCropBorders)
    }
}
