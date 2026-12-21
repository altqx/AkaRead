package app.akaread.ui.reader

import app.akaread.ui.reader.model.ReaderChapter
import app.akaread.ui.reader.model.ReaderPage

/**
 * Host callbacks invoked by reader viewers on their containing activity.
 */
interface ReaderHost {
    fun onPageSelected(
        page: ReaderPage,
        hasExtraPage: Boolean,
    )

    fun onContinuousProgressChanged(progress: Float) {}

    fun onContinuousScrollPositionChanged(
        page: ReaderPage,
        inPageFraction: Float,
    ) {}

    fun onPageLongTap(
        page: ReaderPage,
        extraPage: ReaderPage? = null,
    )

    fun toggleMenu()

    fun requestPreload(chapter: ReaderChapter)

    fun showMenu()

    fun hideMenu()
}
