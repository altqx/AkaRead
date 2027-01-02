package app.akaread.ui.reader.viewer.pager

import app.akaread.ui.reader.ReaderActivity

class L2RPagerViewer(
    activity: ReaderActivity,
) : PagerViewer(activity) {
    override fun createPager(): Pager = Pager(activity)
}

class R2LPagerViewer(
    activity: ReaderActivity,
) : PagerViewer(activity) {
    override val isReversed: Boolean = true

    override fun createPager(): Pager = Pager(activity)

    override fun moveToNext() {
        moveLeft()
    }

    override fun moveToPrevious() {
        moveRight()
    }
}

class VerticalPagerViewer(
    activity: ReaderActivity,
) : PagerViewer(activity) {
    override fun createPager(): Pager = Pager(activity, isHorizontal = false)
}
